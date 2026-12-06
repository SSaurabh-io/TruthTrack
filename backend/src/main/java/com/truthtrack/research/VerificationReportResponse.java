package com.truthtrack.research;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.truthtrack.investigation.enums.InvestigationStatus;
import java.time.OffsetDateTime;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record VerificationReportResponse(
        long investigationId,
        String question,
        InvestigationStatus status,
        String verdict,
        String summary,
        String explanation,
        String uncertaintyAndMissingInfo,
        String medicalDisclaimer,
        String model,
        OffsetDateTime generatedAt,
        List<String> queries,
        List<EvidenceCitation> supportingEvidence,
        List<EvidenceCitation> contradictingEvidence,
        List<EvidenceCitation> neutralEvidence,
        List<ContradictionSummary> contradictions,
        List<SourceSummary> sources
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EvidenceCitation(
            long passageId,
            String sourceTitle,
            String sourceUrl,
            String publisher,
            Integer pageNumber,
            String passageText,
            String quote,
            String stance,
            double relevance,
            String reasoning
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ContradictionSummary(
            String supportingSourceTitle,
            String supportingSourceUrl,
            String contradictingSourceTitle,
            String contradictingSourceUrl,
            String explanation
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SourceSummary(
            long sourceId,
            String title,
            String url,
            String publisher,
            String provider
    ) {
    }
}
