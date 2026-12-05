package com.truthtrack.research;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.truthtrack.ai.OllamaClient;
import com.truthtrack.identity.entity.User;
import com.truthtrack.investigation.entity.Investigation;
import com.truthtrack.investigation.enums.InvestigationCategory;
import com.truthtrack.investigation.enums.InvestigationStatus;
import com.truthtrack.investigation.enums.ResearchDepth;
import com.truthtrack.investigation.repository.InvestigationRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InvestigationRunnerService {

    private static final String PROMPT_VERSION = "phase3-grounded-v1";
    private static final Set<String> ALLOWED_VERDICTS = Set.of(
            "SUPPORTED",
            "PARTIALLY_SUPPORTED",
            "CONTRADICTED",
            "MIXED_EVIDENCE",
            "INSUFFICIENT_EVIDENCE"
    );
    private static final Set<String> ALLOWED_STANCES = Set.of(
            "SUPPORTS",
            "CONTRADICTS",
            "NEUTRAL",
            "IRRELEVANT"
    );

    private final InvestigationRepository investigationRepository;
    private final OllamaClient ollamaClient;
    private final WikipediaSearchClient wikipediaSearchClient;
    private final EuropePmcClient europePmcClient;
    private final PdfExtractionService pdfExtractionService;
    private final EvidencePersistenceRepository evidenceRepository;
    private final ObjectMapper objectMapper;

    public InvestigationRunnerService(
            InvestigationRepository investigationRepository,
            OllamaClient ollamaClient,
            WikipediaSearchClient wikipediaSearchClient,
            EuropePmcClient europePmcClient,
            PdfExtractionService pdfExtractionService,
            EvidencePersistenceRepository evidenceRepository,
            ObjectMapper objectMapper) {
        this.investigationRepository = investigationRepository;
        this.ollamaClient = ollamaClient;
        this.wikipediaSearchClient = wikipediaSearchClient;
        this.europePmcClient = europePmcClient;
        this.pdfExtractionService = pdfExtractionService;
        this.evidenceRepository = evidenceRepository;
        this.objectMapper = objectMapper;
    }

    public VerificationReportResponse runInvestigation(long investigationId, User user) {
        Investigation investigation = requireOwnedInvestigation(investigationId, user);

        try {
            updateStatus(investigation, InvestigationStatus.CLASSIFYING);
            QueryPlan plan = generateQueryPlan(investigation.getQuestion(), investigation.getResearchDepth());
            long claimId = evidenceRepository.saveClaim(investigationId, plan.claim(), "FACTUAL");

            updateStatus(investigation, InvestigationStatus.SEARCHING);
            int perQueryLimit = switch (investigation.getResearchDepth()) {
                case QUICK -> 2;
                case STANDARD -> 2;
                case DEEP -> 3;
            };

            boolean scientificFocus = investigation.getCategory() == InvestigationCategory.MEDICAL
                    || investigation.getCategory() == InvestigationCategory.SCIENCE;

            Map<String, RetrievedSource> uniqueSources = new LinkedHashMap<>();

            for (int i = 0; i < plan.queries().size(); i++) {
                String query = plan.queries().get(i);

                if (scientificFocus || (i == 0 && investigation.getResearchDepth() != ResearchDepth.QUICK)) {
                    searchProviderSafely(
                            investigationId,
                            "EUROPE_PMC",
                            query,
                            () -> europePmcClient.search(query, perQueryLimit),
                            uniqueSources
                    );
                }

                searchProviderSafely(
                        investigationId,
                        "WIKIPEDIA",
                        query,
                        () -> wikipediaSearchClient.search(query, perQueryLimit),
                        uniqueSources
                );
            }

            updateStatus(investigation, InvestigationStatus.EXTRACTING);
            List<VerificationReportResponse.SourceSummary> savedSources = new ArrayList<>();
            List<StoredPassage> storedPassages = new ArrayList<>();

            for (RetrievedSource source : uniqueSources.values()) {
                long sourceId = evidenceRepository.upsertSource(source);
                String hash = sha256(source.extractText());
                String method = "EUROPE_PMC".equals(source.provider())
                        ? "EUROPE_PMC_ABSTRACT"
                        : "WIKIPEDIA_API_EXTRACT";
                long versionId = evidenceRepository.upsertSourceVersion(sourceId, hash, method);

                savedSources.add(new VerificationReportResponse.SourceSummary(
                        sourceId,
                        source.title(),
                        source.url(),
                        source.publisher(),
                        source.provider()
                ));

                List<String> paragraphs = splitIntoPassages(source.extractText(), 2);
                for (int i = 0; i < paragraphs.size(); i++) {
                    String text = paragraphs.get(i);
                    long passageId = evidenceRepository.savePassage(versionId, null, i, text);
                    storedPassages.add(new StoredPassage(
                            passageId,
                            source.title(),
                            source.url(),
                            source.publisher(),
                            null,
                            text
                    ));
                }
            }

            if (storedPassages.isEmpty()) {
                return finalizeAndSaveReport(
                        investigation,
                        "INSUFFICIENT_EVIDENCE",
                        "No relevant external sources were retrieved for this claim.",
                        "TruthTrack searched external sources using the generated queries but found no extractable passages to verify or contradict the claim.",
                        "External retrieval returned zero usable passages. Try rephrasing the claim with more specific terms.",
                        plan.queries(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        savedSources
                );
            }

            updateStatus(investigation, InvestigationStatus.ANALYZING);
            int maxPassagesToScore = switch (investigation.getResearchDepth()) {
                case QUICK -> 4;
                case STANDARD -> 6;
                case DEEP -> 8;
            };

            List<StoredPassage> candidatePassages = storedPassages.subList(
                    0,
                    Math.min(storedPassages.size(), maxPassagesToScore)
            );

            return evaluateAndSynthesize(
                    investigation,
                    claimId,
                    plan,
                    candidatePassages,
                    savedSources
            );
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            updateStatus(investigation, InvestigationStatus.FAILED);
            throw new IllegalStateException("Investigation pipeline failed: " + ex.getMessage(), ex);
        }
    }

    public VerificationReportResponse runInvestigationWithPdf(
            long investigationId,
            User user,
            MultipartFile pdfFile) {
        Investigation investigation = requireOwnedInvestigation(investigationId, user);

        try {
            updateStatus(investigation, InvestigationStatus.EXTRACTING);
            PdfExtractionService.ExtractedPdf extracted = pdfExtractionService.extract(pdfFile);
            long claimId = evidenceRepository.saveClaim(
                    investigationId,
                    investigation.getQuestion().trim(),
                    "FACTUAL"
            );

            String contentHash = sha256(extracted.fullText());
            String canonicalUrl = "pdf://" + contentHash;
            String publisher = "Uploaded PDF (" + extracted.totalPages() + " pages)";

            RetrievedSource pdfSource = new RetrievedSource(
                    "PDF_UPLOAD",
                    "PDF",
                    canonicalUrl,
                    canonicalUrl,
                    extracted.filename(),
                    publisher,
                    extracted.fullText()
            );

            long sourceId = evidenceRepository.upsertSource(pdfSource);
            long versionId = evidenceRepository.upsertSourceVersion(sourceId, contentHash, "PDFBOX_TEXT");

            List<VerificationReportResponse.SourceSummary> savedSources = List.of(
                    new VerificationReportResponse.SourceSummary(
                            sourceId,
                            extracted.filename(),
                            canonicalUrl,
                            publisher,
                            "PDF_UPLOAD"
                    )
            );

            List<StoredPassage> storedPassages = new ArrayList<>();
            for (PdfExtractionService.PagePassage p : extracted.passages()) {
                long passageId = evidenceRepository.savePassage(
                        versionId,
                        p.pageNumber(),
                        p.passageIndex(),
                        p.text()
                );
                storedPassages.add(new StoredPassage(
                        passageId,
                        extracted.filename(),
                        canonicalUrl,
                        publisher,
                        p.pageNumber(),
                        p.text()
                ));
            }

            updateStatus(investigation, InvestigationStatus.ANALYZING);
            int maxPassagesToScore = switch (investigation.getResearchDepth()) {
                case QUICK -> 6;
                case STANDARD -> 8;
                case DEEP -> 12;
            };

            List<StoredPassage> candidatePassages = storedPassages.subList(
                    0,
                    Math.min(storedPassages.size(), maxPassagesToScore)
            );

            return evaluateAndSynthesize(
                    investigation,
                    claimId,
                    new QueryPlan(investigation.getQuestion().trim(), List.of("PDF: " + extracted.filename())),
                    candidatePassages,
                    savedSources
            );
        } catch (ResponseStatusException ex) {
            updateStatus(investigation, InvestigationStatus.FAILED);
            throw ex;
        } catch (Exception ex) {
            updateStatus(investigation, InvestigationStatus.FAILED);
            throw new IllegalStateException("PDF verification failed: " + ex.getMessage(), ex);
        }
    }

    public Optional<VerificationReportResponse> getLatestReport(long investigationId, User user) {
        requireOwnedInvestigation(investigationId, user);
        return evidenceRepository.findLatestAnalysis(investigationId)
                .map(saved -> {
                    try {
                        return objectMapper.readValue(saved.resultJson(), VerificationReportResponse.class);
                    } catch (Exception ex) {
                        throw new IllegalStateException("Failed to read saved verification report", ex);
                    }
                });
    }

    private void searchProviderSafely(
            long investigationId,
            String provider,
            String query,
            ProviderSearchCall call,
            Map<String, RetrievedSource> uniqueSources) {
        try {
            List<RetrievedSource> found = call.execute();
            evidenceRepository.saveResearchQuery(
                    investigationId,
                    provider,
                    query,
                    "COMPLETED",
                    found.size()
            );
            for (RetrievedSource src : found) {
                uniqueSources.putIfAbsent(src.canonicalUrl(), src);
            }
        } catch (Exception ex) {
            evidenceRepository.saveResearchQuery(
                    investigationId,
                    provider,
                    query,
                    "FAILED",
                    0
            );
        }
    }

    private VerificationReportResponse evaluateAndSynthesize(
            Investigation investigation,
            long claimId,
            QueryPlan plan,
            List<StoredPassage> candidatePassages,
            List<VerificationReportResponse.SourceSummary> savedSources) {

        List<ScoredEvidence> supporting = new ArrayList<>();
        List<ScoredEvidence> contradicting = new ArrayList<>();
        List<ScoredEvidence> neutral = new ArrayList<>();

        for (StoredPassage passage : candidatePassages) {
            PassageEvaluation eval = evaluateSinglePassageIsolated(plan.claim(), passage);

            String finalStance = eval.stance();
            String finalReasoning = eval.reasoning();
            String verifiedQuote = eval.quote();

            if (("SUPPORTS".equals(finalStance) || "CONTRADICTS".equals(finalStance))
                    && !isQuoteGroundedInPassage(verifiedQuote, passage.passageText())) {
                finalStance = "NEUTRAL";
                verifiedQuote = "";
                finalReasoning = "Downgraded to NEUTRAL because the passage did not contain a direct verbatim quote proving or contradicting the claim.";
            }

            long evidenceId = evidenceRepository.saveEvidenceItem(
                    claimId,
                    passage.passageId(),
                    finalStance,
                    eval.relevance(),
                    finalReasoning
            );

            if ("IRRELEVANT".equals(finalStance)) {
                continue;
            }

            VerificationReportResponse.EvidenceCitation citation =
                    new VerificationReportResponse.EvidenceCitation(
                            passage.passageId(),
                            passage.sourceTitle(),
                            passage.sourceUrl(),
                            passage.publisher(),
                            passage.pageNumber(),
                            passage.passageText(),
                            verifiedQuote,
                            finalStance,
                            eval.relevance(),
                            finalReasoning
                    );

            ScoredEvidence scored = new ScoredEvidence(evidenceId, citation);
            switch (finalStance) {
                case "SUPPORTS" -> supporting.add(scored);
                case "CONTRADICTS" -> contradicting.add(scored);
                default -> neutral.add(scored);
            }
        }

        List<VerificationReportResponse.ContradictionSummary> contradictions =
                detectAndSaveContradictions(claimId, supporting, contradicting);

        List<VerificationReportResponse.EvidenceCitation> supportingCitations =
                supporting.stream().map(ScoredEvidence::citation).toList();
        List<VerificationReportResponse.EvidenceCitation> contradictingCitations =
                contradicting.stream().map(ScoredEvidence::citation).toList();
        List<VerificationReportResponse.EvidenceCitation> neutralCitations =
                neutral.stream().map(ScoredEvidence::citation).toList();

        if (supportingCitations.isEmpty() && contradictingCitations.isEmpty()) {
            return finalizeAndSaveReport(
                    investigation,
                    "INSUFFICIENT_EVIDENCE",
                    "Retrieved passages did not contain direct evidence proving or contradicting the claim.",
                    "TruthTrack retrieved sources and checked each passage in isolation, but none contained a verifiable quote directly supporting or contradicting the claim.",
                    "Additional primary or domain-specific sources are needed to reach a conclusion.",
                    plan.queries(),
                    supportingCitations,
                    contradictingCitations,
                    neutralCitations,
                    contradictions,
                    savedSources
            );
        }

        SynthesisResult synthesis = synthesizeVerdict(
                plan.claim(),
                supportingCitations,
                contradictingCitations,
                neutralCitations
        );

        return finalizeAndSaveReport(
                investigation,
                synthesis.verdict(),
                synthesis.summary(),
                synthesis.explanation(),
                synthesis.uncertainty(),
                plan.queries(),
                supportingCitations,
                contradictingCitations,
                neutralCitations,
                contradictions,
                savedSources
        );
    }

    private PassageEvaluation evaluateSinglePassageIsolated(String claim, StoredPassage passage) {
        String systemPrompt = """
                You are an impartial evidence evaluator.
                Judge ONLY whether THIS SINGLE PASSAGE directly supports or contradicts the claim.
                Do NOT use outside knowledge or assume facts not explicitly written in the passage.
                If the passage does not explicitly state facts proving or disproving the claim, mark it NEUTRAL or IRRELEVANT.
                Return ONLY valid JSON:
                {
                  "stance": "SUPPORTS | CONTRADICTS | NEUTRAL | IRRELEVANT",
                  "relevance": 0.0 to 1.0,
                  "quote": "exact verbatim substring copied word-for-word from the passage (empty string if NEUTRAL or IRRELEVANT)",
                  "reasoning": "1 concise sentence grounded ONLY in this passage"
                }
                """;

        String userPrompt = "Claim: " + claim
                + "\n\nSource: " + passage.sourceTitle()
                + "\nPassage:\n" + passage.passageText();

        try {
            String raw = ollamaClient.chatJson(systemPrompt, userPrompt);
            JsonNode node = objectMapper.readTree(raw);

            String stance = node.path("stance").asText("NEUTRAL").trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_STANCES.contains(stance)) {
                stance = "NEUTRAL";
            }

            double relevance = node.path("relevance").asDouble(0.5);
            relevance = Math.max(0.0, Math.min(1.0, relevance));

            String quote = node.path("quote").asText("").trim();
            String reasoning = node.path("reasoning").asText("").trim();
            return new PassageEvaluation(stance, relevance, quote, reasoning);
        } catch (Exception ex) {
            return new PassageEvaluation("NEUTRAL", 0.3, "", "Unable to parse structured evaluation for this passage.");
        }
    }

    private boolean isQuoteGroundedInPassage(String quote, String passageText) {
        if (quote == null || passageText == null) {
            return false;
        }
        String normalizedQuote = normalizeForMatch(quote);
        if (normalizedQuote.length() < 15) {
            return false;
        }
        String normalizedPassage = normalizeForMatch(passageText);
        return normalizedPassage.contains(normalizedQuote);
    }

    private String normalizeForMatch(String text) {
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[\"'“”‘’]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private List<VerificationReportResponse.ContradictionSummary> detectAndSaveContradictions(
            long claimId,
            List<ScoredEvidence> supporting,
            List<ScoredEvidence> contradicting) {
        List<VerificationReportResponse.ContradictionSummary> summaries = new ArrayList<>();
        if (supporting.isEmpty() || contradicting.isEmpty()) {
            return summaries;
        }

        int maxPairs = Math.min(3, supporting.size() * contradicting.size());
        for (ScoredEvidence sup : supporting) {
            for (ScoredEvidence con : contradicting) {
                if (summaries.size() >= maxPairs) {
                    return summaries;
                }
                String explanation = sup.citation().sourceTitle()
                        + " supports the claim (" + sup.citation().reasoning() + "), whereas "
                        + con.citation().sourceTitle()
                        + " contradicts it (" + con.citation().reasoning() + ").";

                evidenceRepository.saveContradiction(
                        claimId,
                        sup.evidenceId(),
                        con.evidenceId(),
                        explanation
                );

                summaries.add(new VerificationReportResponse.ContradictionSummary(
                        sup.citation().sourceTitle(),
                        sup.citation().sourceUrl(),
                        con.citation().sourceTitle(),
                        con.citation().sourceUrl(),
                        explanation
                ));
            }
        }
        return summaries;
    }

    private SynthesisResult synthesizeVerdict(
            String claim,
            List<VerificationReportResponse.EvidenceCitation> supporting,
            List<VerificationReportResponse.EvidenceCitation> contradicting,
            List<VerificationReportResponse.EvidenceCitation> neutral) {

        StringBuilder digest = new StringBuilder();
        digest.append("Supporting passages (").append(supporting.size()).append("):\n");
        for (var item : supporting) {
            digest.append("- [").append(item.sourceTitle()).append("] Quote: \"")
                    .append(item.quote()).append("\" | Analysis: ").append(item.reasoning()).append("\n");
        }
        digest.append("\nContradicting passages (").append(contradicting.size()).append("):\n");
        for (var item : contradicting) {
            digest.append("- [").append(item.sourceTitle()).append("] Quote: \"")
                    .append(item.quote()).append("\" | Analysis: ").append(item.reasoning()).append("\n");
        }
        digest.append("\nNeutral passages: ").append(neutral.size()).append("\n");

        String systemPrompt = """
                You are the final verification report writer for TruthTrack.
                Write a balanced verdict using ONLY the verified evidence listed below.
                If there is both supporting and contradicting evidence, prefer MIXED_EVIDENCE or PARTIALLY_SUPPORTED.
                Return ONLY valid JSON:
                {
                  "verdict": "SUPPORTED | PARTIALLY_SUPPORTED | CONTRADICTED | MIXED_EVIDENCE | INSUFFICIENT_EVIDENCE",
                  "summary": "2-3 clear sentences summarizing the findings",
                  "explanation": "Clear explanation referencing the specific sources",
                  "uncertainty": "Explicitly note source limitations, missing studies, or uncertainty"
                }
                """;

        try {
            String raw = ollamaClient.chatJson(systemPrompt, "Claim: " + claim + "\n\n" + digest);
            JsonNode root = objectMapper.readTree(raw);

            String verdict = root.path("verdict").asText("INSUFFICIENT_EVIDENCE").trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_VERDICTS.contains(verdict)) {
                verdict = defaultVerdict(supporting, contradicting);
            }

            String summary = root.path("summary").asText("Evidence analysis completed.").trim();
            String explanation = root.path("explanation").asText("").trim();
            String uncertainty = root.path("uncertainty")
                    .asText("Findings reflect only the retrieved sources and abstracts; full-text primary studies may add nuance.")
                    .trim();

            return new SynthesisResult(verdict, summary, explanation, uncertainty);
        } catch (Exception ex) {
            return new SynthesisResult(
                    defaultVerdict(supporting, contradicting),
                    "Verified evidence was evaluated across retrieved sources.",
                    "See the supporting and contradicting citations below for direct quotes.",
                    "Automated synthesis encountered a formatting fallback; inspect the individual source quotes directly."
            );
        }
    }

    private String defaultVerdict(
            List<VerificationReportResponse.EvidenceCitation> supporting,
            List<VerificationReportResponse.EvidenceCitation> contradicting) {
        if (!supporting.isEmpty() && !contradicting.isEmpty()) {
            return "MIXED_EVIDENCE";
        }
        if (!supporting.isEmpty()) {
            return "SUPPORTED";
        }
        if (!contradicting.isEmpty()) {
            return "CONTRADICTED";
        }
        return "INSUFFICIENT_EVIDENCE";
    }

    private QueryPlan generateQueryPlan(String question, ResearchDepth depth) {
        int queryCount = depth == ResearchDepth.QUICK ? 2 : 3;
        String systemPrompt = """
                You are a research query planner for a fact-verification system.
                Return ONLY valid JSON with keys:
                - "claim": a concise factual statement or question to verify
                - "queries": an array of 2 to 3 short search queries (3 to 6 words each)
                """;
        String userPrompt = "Question/Claim: " + question + "\nGenerate " + queryCount + " search queries.";

        try {
            String raw = ollamaClient.chatJson(systemPrompt, userPrompt);
            JsonNode root = objectMapper.readTree(raw);
            String claim = root.path("claim").asText(question).trim();
            if (claim.isBlank()) {
                claim = question.trim();
            }

            Set<String> queries = new LinkedHashSet<>();
            JsonNode queriesNode = root.path("queries");
            if (queriesNode.isArray()) {
                for (JsonNode q : queriesNode) {
                    String text = q.asText("").trim();
                    if (!text.isBlank()) {
                        queries.add(text);
                    }
                    if (queries.size() >= queryCount) {
                        break;
                    }
                }
            }

            if (queries.isEmpty()) {
                queries.add(question.trim());
            }

            return new QueryPlan(claim, new ArrayList<>(queries));
        } catch (Exception ex) {
            return new QueryPlan(question.trim(), List.of(question.trim()));
        }
    }

    private VerificationReportResponse finalizeAndSaveReport(
            Investigation investigation,
            String verdict,
            String summary,
            String explanation,
            String uncertainty,
            List<String> queries,
            List<VerificationReportResponse.EvidenceCitation> supporting,
            List<VerificationReportResponse.EvidenceCitation> contradicting,
            List<VerificationReportResponse.EvidenceCitation> neutral,
            List<VerificationReportResponse.ContradictionSummary> contradictions,
            List<VerificationReportResponse.SourceSummary> sources) {

        updateStatus(investigation, InvestigationStatus.COMPLETED);

        VerificationReportResponse report = new VerificationReportResponse(
                investigation.getId(),
                investigation.getQuestion(),
                InvestigationStatus.COMPLETED,
                verdict,
                summary,
                explanation,
                uncertainty,
                ollamaClient.getModel(),
                OffsetDateTime.now(),
                queries,
                supporting,
                contradicting,
                neutral,
                contradictions,
                sources
        );

        try {
            String resultJson = objectMapper.writeValueAsString(report);
            evidenceRepository.saveAnalysis(
                    investigation.getId(),
                    ollamaClient.getModel(),
                    PROMPT_VERSION,
                    verdict,
                    resultJson
            );
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize verification report", ex);
        }

        return report;
    }

    private Investigation requireOwnedInvestigation(long investigationId, User user) {
        Investigation investigation = investigationRepository.findById(investigationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Investigation not found"));

        if (investigation.getUser() == null || !investigation.getUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Investigation not found");
        }
        return investigation;
    }

    private void updateStatus(Investigation investigation, InvestigationStatus status) {
        investigation.setStatus(status);
        investigationRepository.save(investigation);
    }

    private List<String> splitIntoPassages(String text, int maxPassages) {
        String[] rawParagraphs = text.split("\\R+");
        List<String> passages = new ArrayList<>();
        for (String p : rawParagraphs) {
            String trimmed = p.trim();
            if (trimmed.length() < 40) {
                continue;
            }
            if (trimmed.length() > 900) {
                trimmed = trimmed.substring(0, 900) + "...";
            }
            passages.add(trimmed);
            if (passages.size() >= maxPassages) {
                break;
            }
        }
        if (passages.isEmpty() && !text.isBlank()) {
            String fallback = text.trim();
            passages.add(fallback.length() > 900 ? fallback.substring(0, 900) + "..." : fallback);
        }
        return passages;
    }

    private String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    @FunctionalInterface
    private interface ProviderSearchCall {
        List<RetrievedSource> execute();
    }

    private record QueryPlan(String claim, List<String> queries) {
    }

    private record StoredPassage(
            long passageId,
            String sourceTitle,
            String sourceUrl,
            String publisher,
            Integer pageNumber,
            String passageText
    ) {
    }

    private record PassageEvaluation(
            String stance,
            double relevance,
            String quote,
            String reasoning
    ) {
    }

    private record ScoredEvidence(
            long evidenceId,
            VerificationReportResponse.EvidenceCitation citation
    ) {
    }

    private record SynthesisResult(
            String verdict,
            String summary,
            String explanation,
            String uncertainty
    ) {
    }
}
