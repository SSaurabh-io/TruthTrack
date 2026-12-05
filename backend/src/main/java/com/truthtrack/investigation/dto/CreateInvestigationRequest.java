package com.truthtrack.investigation.dto;

import com.truthtrack.investigation.enums.InvestigationCategory;
import com.truthtrack.investigation.enums.ResearchDepth;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateInvestigationRequest(

        @NotBlank
        @Size(max = 200)
        String title,

        @NotBlank
        @Size(max = 10000)
        String question,

        @NotNull
        InvestigationCategory category,

        @NotNull
        ResearchDepth researchDepth

) {
}