package com.truthtrack.investigation.dto;

import com.truthtrack.investigation.enums.InvestigationCategory;
import com.truthtrack.investigation.enums.InvestigationStatus;
import com.truthtrack.investigation.enums.ResearchDepth;

import java.time.OffsetDateTime;

public record InvestigationResponse(
        Long id,
        String title,
        String question,
        InvestigationCategory category,
        ResearchDepth researchDepth,
        InvestigationStatus status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}