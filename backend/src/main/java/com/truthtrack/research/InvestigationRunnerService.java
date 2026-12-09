package com.truthtrack.research;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.truthtrack.ai.LlmRouterService;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InvestigationRunnerService {

    private static final String PROMPT_VERSION = "phase4-gemini-web-v1";
    private static final String MEDICAL_DISCLAIMER =
            "Medical Research Notice: This report summarizes retrieved research literature and trial registrations for informational verification only. "
                    + "It is not medical advice, diagnosis, or treatment guidance. Clinical trial registration does not prove efficacy, and individual study findings may differ from established medical consensus.";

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
    private final LlmRouterService llmRouterService;
    private final WikipediaSearchClient wikipediaSearchClient;
    private final TavilyWebSearchClient tavilyWebSearchClient;
    private final EuropePmcClient europePmcClient;
    private final CrossrefClient crossrefClient;
    private final ClinicalTrialsClient clinicalTrialsClient;
    private final PdfExtractionService pdfExtractionService;
    private final EvidencePersistenceRepository evidenceRepository;
    private final ObjectMapper objectMapper;

    public InvestigationRunnerService(
            InvestigationRepository investigationRepository,
            LlmRouterService llmRouterService,
            WikipediaSearchClient wikipediaSearchClient,
            TavilyWebSearchClient tavilyWebSearchClient,
            EuropePmcClient europePmcClient,
            CrossrefClient crossrefClient,
            ClinicalTrialsClient clinicalTrialsClient,
            PdfExtractionService pdfExtractionService,
            EvidencePersistenceRepository evidenceRepository,
            ObjectMapper objectMapper) {
        this.investigationRepository = investigationRepository;
        this.llmRouterService = llmRouterService;
        this.wikipediaSearchClient = wikipediaSearchClient;
        this.tavilyWebSearchClient = tavilyWebSearchClient;
        this.europePmcClient = europePmcClient;
        this.crossrefClient = crossrefClient;
        this.clinicalTrialsClient = clinicalTrialsClient;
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
                case STANDARD -> 3;
                case DEEP -> 4;
            };

            InvestigationCategory category = investigation.getCategory();
            boolean medicalFocus = category == InvestigationCategory.MEDICAL;
            boolean scienceFocus = medicalFocus || category == InvestigationCategory.SCIENCE;
            boolean deepGeneral = !scienceFocus && investigation.getResearchDepth() == ResearchDepth.DEEP;

            List<CompletableFuture<ProviderResult>> futures = new ArrayList<>();

            for (int i = 0; i < plan.queries().size(); i++) {
                final String query = plan.queries().get(i);

                if (tavilyWebSearchClient.isConfigured()) {
                    futures.add(runProviderAsync("TAVILY_WEB", query, () -> tavilyWebSearchClient.search(query, perQueryLimit)));
                }

                futures.add(runProviderAsync("WIKIPEDIA", query, () -> wikipediaSearchClient.search(query, perQueryLimit)));

                if (scienceFocus) {
                    futures.add(runProviderAsync("EUROPE_PMC", query, () -> europePmcClient.search(query, perQueryLimit)));
                }

                if (medicalFocus && i == 0) {
                    futures.add(runProviderAsync("CLINICAL_TRIALS", query, () -> clinicalTrialsClient.search(query, perQueryLimit)));
                }

                if ((!medicalFocus && scienceFocus) || (deepGeneral && i == 0)) {
                    futures.add(runProviderAsync("CROSSREF", query, () -> crossrefClient.search(query, perQueryLimit)));
                }
            }

            Map<String, RetrievedSource> uniqueSources = new LinkedHashMap<>();
            List<ProviderResult> providerResults = futures.stream()
                    .map(CompletableFuture::join)
                    .toList();
            for (ProviderResult result : providerResults) {
                for (RetrievedSource srcItem : result.sources()) {
                    uniqueSources.putIfAbsent(srcItem.canonicalUrl(), srcItem);
                }
            }

            updateStatus(investigation, InvestigationStatus.EXTRACTING);
            List<VerificationReportResponse.SourceSummary> savedSources = new ArrayList<>();
            List<StoredPassage> storedPassages = new ArrayList<>();

            record SourcePersistResult(
                    VerificationReportResponse.SourceSummary summary,
                    List<StoredPassage> passages
            ) {}

            try (java.util.concurrent.ExecutorService dbPool = java.util.concurrent.Executors.newFixedThreadPool(5)) {
                List<CompletableFuture<Void>> querySaves = providerResults.stream()
                        .map(result -> CompletableFuture.runAsync(() -> evidenceRepository.saveResearchQuery(
                                investigationId,
                                result.provider(),
                                result.query(),
                                result.status(),
                                result.sources().size()
                        ), dbPool))
                        .toList();

                List<CompletableFuture<SourcePersistResult>> sourceSaves = uniqueSources.values().stream()
                        .map(source -> CompletableFuture.supplyAsync(() -> {
                            long sourceId = evidenceRepository.upsertSource(source);
                            String hash = sha256(source.extractText());
                            String method = switch (source.provider()) {
                                case "TAVILY_WEB" -> "TAVILY_WEB_EXTRACT";
                                case "EUROPE_PMC" -> "EUROPE_PMC_ABSTRACT";
                                case "CROSSREF" -> "CROSSREF_ABSTRACT";
                                case "CLINICAL_TRIALS" -> "CLINICAL_TRIALS_V2";
                                default -> "WIKIPEDIA_API_EXTRACT";
                            };
                            long versionId = evidenceRepository.upsertSourceVersion(sourceId, hash, method);
                            VerificationReportResponse.SourceSummary summary = new VerificationReportResponse.SourceSummary(
                                    sourceId,
                                    source.title(),
                                    source.url(),
                                    source.publisher(),
                                    source.provider()
                            );
                            List<String> paragraphs = splitIntoPassages(source.extractText(), 2);
                            List<StoredPassage> sourcePassages = new ArrayList<>();
                            for (int i = 0; i < paragraphs.size(); i++) {
                                String text = paragraphs.get(i);
                                long passageId = evidenceRepository.savePassage(versionId, null, i, text);
                                sourcePassages.add(new StoredPassage(
                                        passageId,
                                        source.title(),
                                        source.url(),
                                        source.publisher(),
                                        null,
                                        text
                                ));
                            }
                            return new SourcePersistResult(summary, sourcePassages);
                        }, dbPool))
                        .toList();

                querySaves.forEach(CompletableFuture::join);
                for (CompletableFuture<SourcePersistResult> f : sourceSaves) {
                    SourcePersistResult persisted = f.join();
                    savedSources.add(persisted.summary());
                    storedPassages.addAll(persisted.passages());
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
                case STANDARD -> 5;
                case DEEP -> 8;
            };

            List<StoredPassage> rankedPassages = rankPassagesByRelevance(plan.claim(), storedPassages, scienceFocus);
            List<StoredPassage> candidatePassages = rankedPassages.subList(
                    0,
                    Math.min(rankedPassages.size(), maxPassagesToScore)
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
                case QUICK -> 4;
                case STANDARD -> 6;
                case DEEP -> 10;
            };

            List<StoredPassage> rankedPassages =
                    rankPassagesByRelevance(investigation.getQuestion(), storedPassages, false);
            List<StoredPassage> candidatePassages = rankedPassages.subList(
                    0,
                    Math.min(rankedPassages.size(), maxPassagesToScore)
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

    private CompletableFuture<ProviderResult> runProviderAsync(
            String provider,
            String query,
            ProviderSearchCall call) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                List<RetrievedSource> found = call.execute();
                return new ProviderResult(provider, query, "COMPLETED", found);
            } catch (Exception ex) {
                return new ProviderResult(provider, query, "FAILED", List.of());
            }
        });
    }

    private VerificationReportResponse evaluateAndSynthesize(
            Investigation investigation,
            long claimId,
            QueryPlan plan,
            List<StoredPassage> candidatePassages,
            List<VerificationReportResponse.SourceSummary> savedSources) {

        boolean medicalMode = investigation.getCategory() == InvestigationCategory.MEDICAL;
        List<ScoredEvidence> supporting = new ArrayList<>();
        List<ScoredEvidence> contradicting = new ArrayList<>();
        List<ScoredEvidence> neutral = new ArrayList<>();

        List<PassageEvaluation> evaluations;
        try (java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(Math.min(Math.max(candidatePassages.size(), 1), 5))) {
            List<CompletableFuture<PassageEvaluation>> evalFutures = candidatePassages.stream()
                    .map(passage -> CompletableFuture.supplyAsync(
                            () -> evaluateSinglePassageIsolated(plan.claim(), passage, medicalMode),
                            pool))
                    .toList();
            evaluations = evalFutures.stream()
                    .map(CompletableFuture::join)
                    .toList();
        }

        record PreparedEvidence(
                StoredPassage passage,
                PassageEvaluation eval,
                String finalStance,
                String finalReasoning,
                String verifiedQuote
        ) {}

        List<PreparedEvidence> prepared = new ArrayList<>();
        for (int i = 0; i < candidatePassages.size(); i++) {
            StoredPassage passage = candidatePassages.get(i);
            PassageEvaluation eval = evaluations.get(i);

            String finalStance = eval.stance();
            String finalReasoning = eval.reasoning();
            String verifiedQuote = eval.quote();

            if (("SUPPORTS".equals(finalStance) || "CONTRADICTS".equals(finalStance))
                    && !isQuoteGroundedInPassage(verifiedQuote, passage.passageText())) {
                finalStance = "NEUTRAL";
                verifiedQuote = "";
                finalReasoning = "Downgraded to NEUTRAL because the passage did not contain a direct verbatim quote proving or contradicting the claim.";
            }
            prepared.add(new PreparedEvidence(passage, eval, finalStance, finalReasoning, verifiedQuote));
        }

        List<Long> evidenceIds;
        try (java.util.concurrent.ExecutorService dbPool = java.util.concurrent.Executors.newFixedThreadPool(Math.min(Math.max(prepared.size(), 1), 5))) {
            List<CompletableFuture<Long>> idFutures = prepared.stream()
                    .map(item -> CompletableFuture.supplyAsync(() -> evidenceRepository.saveEvidenceItem(
                            claimId,
                            item.passage().passageId(),
                            item.finalStance(),
                            item.eval().relevance(),
                            item.finalReasoning()
                    ), dbPool))
                    .toList();
            evidenceIds = idFutures.stream().map(CompletableFuture::join).toList();
        }

        for (int i = 0; i < prepared.size(); i++) {
            PreparedEvidence item = prepared.get(i);
            long evidenceId = evidenceIds.get(i);
            if ("IRRELEVANT".equals(item.finalStance())) {
                continue;
            }
            StoredPassage passage = item.passage();
            VerificationReportResponse.EvidenceCitation citation =
                    new VerificationReportResponse.EvidenceCitation(
                            passage.passageId(),
                            passage.sourceTitle(),
                            passage.sourceUrl(),
                            passage.publisher(),
                            passage.pageNumber(),
                            passage.passageText(),
                            item.verifiedQuote(),
                            item.finalStance(),
                            item.eval().relevance(),
                            item.finalReasoning()
                    );

            ScoredEvidence scored = new ScoredEvidence(evidenceId, citation);
            switch (item.finalStance()) {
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
                neutralCitations,
                medicalMode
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

    private PassageEvaluation evaluateSinglePassageIsolated(
            String claim,
            StoredPassage passage,
            boolean medicalMode) {
        String medicalRules = medicalMode
                ? "\nMedical rules: Do NOT treat a clinical trial registration (especially with Results Posted: No) as proof of efficacy; mark mere trial registrations as NEUTRAL. Do not give diagnoses or treatment instructions."
                : "";

        String systemPrompt = """
                You are an impartial, precise evidence evaluator.
                Judge ONLY whether THIS SINGLE PASSAGE supports or contradicts the claim based on meaning (recognize equivalent wording, e.g., 'used to treat fever' supports 'helps in fever').
                Do NOT use outside knowledge not present in the passage.
                    Mark CONTRADICTS ONLY if the passage explicitly states facts that make the claim false (such as a different winner, conflicting number, or direct negation). If a passage only states a narrower scope or partial fact (e.g., 'most populated state in India' when the claim says 'in the world') without disproving the claim, mark it NEUTRAL — NEVER CONTRADICTS.
                If the passage truly does not address the claim, mark it NEUTRAL or IRRELEVANT.
                Return ONLY valid JSON:
                {
                  "stance": "SUPPORTS | CONTRADICTS | NEUTRAL | IRRELEVANT",
                  "relevance": 0.0 to 1.0,
                  "quote": "exact verbatim substring copied word-for-word from THIS passage (empty string if NEUTRAL or IRRELEVANT)",
                  "reasoning": "1 concise sentence grounded ONLY in this passage"
                }
                """ + medicalRules;

        String userPrompt = "Claim: " + claim
                + "\n\nSource: " + passage.sourceTitle()
                + "\nPassage:\n" + passage.passageText();

        try {
            String temporalScorePrefix = "Today's date is " + LocalDate.now() + " (year " + LocalDate.now().getYear() + "). "
                + "CRITICAL TEMPORAL RULE: For claims about 'latest', 'current', or recent releases/facts, check the date in the passage. "
                + "An older article from a previous year (e.g. 2023 or 2024 announcing an older model as 'latest' back then) MUST be marked NEUTRAL (outdated), NEVER CONTRADICTS.\n\n";
        String raw = llmRouterService.chatJson(temporalScorePrefix + systemPrompt, userPrompt);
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
        if (normalizedQuote.length() < 10) {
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
            List<VerificationReportResponse.EvidenceCitation> neutral,
            boolean medicalMode) {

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

        String medicalRules = medicalMode
                ? "\nMedical rules: Distinguish individual study findings from established medical consensus. Never give diagnoses or treatment instructions."
                : "";

        String systemPrompt = """
                You are the final verification report writer for TruthTrack.
                Write a clear, direct verdict using ONLY the verified evidence listed below.
                If there is both supporting and contradicting evidence, prefer MIXED_EVIDENCE or PARTIALLY_SUPPORTED.
                Return ONLY valid JSON:
                {
                  "verdict": "SUPPORTED | PARTIALLY_SUPPORTED | CONTRADICTED | MIXED_EVIDENCE | INSUFFICIENT_EVIDENCE",
                  "summary": "2-3 clear sentences directly answering the question/claim",
                  "explanation": "Clear explanation referencing the specific sources",
                  "uncertainty": "Explicitly note source limitations, missing studies, or uncertainty"
                }
                """ + medicalRules;

        try {
            String temporalSynthPrefix = "Today's date is " + LocalDate.now() + " (year " + LocalDate.now().getYear() + "). "
                + "CRITICAL RECENCY RULE: When sources span different years for a time-sensitive claim ('latest', 'current', 'newest'), "
                + "always prioritize the most recently dated sources and disregard superseded announcements from earlier years.\n\n";
        String raw = llmRouterService.chatJson(temporalSynthPrefix + systemPrompt, "Claim: " + claim + "\n\n" + digest);
            JsonNode root = objectMapper.readTree(raw);

            String verdict = root.path("verdict").asText("INSUFFICIENT_EVIDENCE").trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_VERDICTS.contains(verdict)) {
                verdict = defaultVerdict(supporting, contradicting);
            }

            String summary = root.path("summary").asText("Evidence analysis completed.").trim();
            String explanation = root.path("explanation").asText("").trim();
            String uncertainty = root.path("uncertainty")
                    .asText("Findings reflect only the retrieved sources; additional independent primary sources may add nuance.")
                    .trim();

            return new SynthesisResult(verdict, summary, explanation, uncertainty);
        } catch (Exception ex) {
            String fallbackVerdict = defaultVerdict(supporting, contradicting);
            StringBuilder summaryBuilder = new StringBuilder();
            summaryBuilder.append("Based on ")
                    .append(supporting.size()).append(" supporting and ")
                    .append(contradicting.size()).append(" contradicting verified passage(s), the evidence indicates ")
                    .append(fallbackVerdict.replace('_', ' ').toLowerCase(Locale.ROOT)).append(".");

            StringBuilder explanationBuilder = new StringBuilder();
            for (VerificationReportResponse.EvidenceCitation item : supporting) {
                if (!item.reasoning().isBlank()) {
                    explanationBuilder.append(item.sourceTitle()).append(": ").append(item.reasoning()).append(" ");
                }
            }
            for (VerificationReportResponse.EvidenceCitation item : contradicting) {
                if (!item.reasoning().isBlank()) {
                    explanationBuilder.append(item.sourceTitle()).append(": ").append(item.reasoning()).append(" ");
                }
            }
            String fallbackExplanation = explanationBuilder.toString().trim();
            if (fallbackExplanation.isBlank()) {
                fallbackExplanation = "See the verified supporting and contradicting citations below.";
            }

            return new SynthesisResult(
                    fallbackVerdict,
                    summaryBuilder.toString(),
                    fallbackExplanation,
                    "Findings reflect only the retrieved sources; additional independent primary sources may add nuance."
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
        int queryCount = depth == ResearchDepth.DEEP ? 3 : 2;
        String systemPrompt = """
                You are a research query planner for a fact-verification system.
                Return ONLY valid JSON with keys:
                - "claim": a concise factual statement or question to verify
                - "queries": an array of 2 short, focused search queries (3 to 7 words each) that preserve exact scope words like "world", "global", dates, or superlatives (e.g., "most populous subdivision in the world")
                """;
        String userPrompt = "Question/Claim: " + question + "\nGenerate " + queryCount + " focused search queries.";

        try {
            String temporalPlanPrefix = "Today's date is " + LocalDate.now() + " (year " + LocalDate.now().getYear() + "). "
                + "CRITICAL TEMPORAL RULE: For any time-sensitive claim ('latest', 'current', 'newest', product models, rankings, officeholders, or records), "
                + "ALWAYS include the current year (" + LocalDate.now().getYear() + ") in at least 2 of your search queries so search returns up-to-date sources instead of outdated articles.\n\n";
        String raw = llmRouterService.chatJson(temporalPlanPrefix + systemPrompt, userPrompt);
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

        String activeModel = llmRouterService.getActiveModel();
        String medicalDisclaimer = investigation.getCategory() == InvestigationCategory.MEDICAL
                ? MEDICAL_DISCLAIMER
                : null;

        VerificationReportResponse report = new VerificationReportResponse(
                investigation.getId(),
                investigation.getQuestion(),
                InvestigationStatus.COMPLETED,
                verdict,
                summary,
                explanation,
                uncertainty,
                medicalDisclaimer,
                activeModel,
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
                    activeModel,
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

    private List<StoredPassage> rankPassagesByRelevance(
            String claim,
            List<StoredPassage> passages,
            boolean preferScientific) {
        Set<String> stopWords = Set.of(
                "the", "and", "for", "that", "this", "with", "from", "are", "was", "were",
                "does", "did", "has", "have", "had", "not", "but", "into", "about", "what",
                "how", "why", "when", "where", "which", "their", "there", "they", "them",
                "good", "bad", "true", "false"
        );
        Set<String> claimTerms = new LinkedHashSet<>();
        for (String token : claim.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (token.length() >= 3 && !stopWords.contains(token)) {
                claimTerms.add(token);
            }
        }
        if (claimTerms.isEmpty()) {
            return passages;
        }

        List<StoredPassage> ranked = new ArrayList<>(passages);
        ranked.sort((a, b) -> Integer.compare(
                keywordOverlapScore(b, claimTerms, preferScientific),
                keywordOverlapScore(a, claimTerms, preferScientific)
        ));
        return ranked;
    }

    private int keywordOverlapScore(
            StoredPassage passage,
            Set<String> claimTerms,
            boolean preferScientific) {
        String titleLower = passage.sourceTitle().toLowerCase(Locale.ROOT);
        String bodyLower = passage.passageText().toLowerCase(Locale.ROOT);
        int score = 0;
        for (String term : claimTerms) {
            if (titleLower.contains(term)) {
                score += 3;
            } else if (bodyLower.contains(term)) {
                score += 1;
            }
        }
        if (preferScientific && passage.sourceUrl().contains("europepmc.org")) {
            score += 2;
        } else if (passage.sourceUrl().contains("wikipedia.org")) {
            score += 1;
        }
        return score;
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

    private record ProviderResult(
            String provider,
            String query,
            String status,
            List<RetrievedSource> sources
    ) {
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
