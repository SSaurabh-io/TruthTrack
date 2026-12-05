package com.truthtrack.investigation.controller;

import com.truthtrack.identity.entity.User;
import com.truthtrack.identity.service.UserService;
import com.truthtrack.investigation.dto.CreateInvestigationRequest;
import com.truthtrack.investigation.dto.InvestigationResponse;
import com.truthtrack.investigation.entity.Investigation;
import com.truthtrack.investigation.service.InvestigationService;
import com.truthtrack.research.InvestigationRunnerService;
import com.truthtrack.research.VerificationReportResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/investigations")
public class InvestigationController {

    private final InvestigationService investigationService;
    private final InvestigationRunnerService investigationRunnerService;
    private final UserService userService;

    public InvestigationController(
            InvestigationService investigationService,
            InvestigationRunnerService investigationRunnerService,
            UserService userService) {
        this.investigationService = investigationService;
        this.investigationRunnerService = investigationRunnerService;
        this.userService = userService;
    }

    @PostMapping
    public ResponseEntity<InvestigationResponse> createInvestigation(
            @Valid @RequestBody CreateInvestigationRequest request,
            Authentication authentication) {

        User user = userService.getUserByEmail(authentication.getName());

        Investigation investigation =
                investigationService.createInvestigation(
                        user,
                        request.title(),
                        request.question(),
                        request.category(),
                        request.researchDepth()
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(toResponse(investigation));
    }

    @GetMapping
    public ResponseEntity<List<InvestigationResponse>> getUserInvestigations(
            Authentication authentication) {

        User user = userService.getUserByEmail(authentication.getName());

        List<InvestigationResponse> investigations =
                investigationService.getUserInvestigations(user)
                        .stream()
                        .map(this::toResponse)
                        .toList();

        return ResponseEntity.ok(investigations);
    }

    @PostMapping("/{id}/run")
    public ResponseEntity<VerificationReportResponse> runInvestigation(
            @PathVariable Long id,
            Authentication authentication) {

        User user = userService.getUserByEmail(authentication.getName());
        VerificationReportResponse report =
                investigationRunnerService.runInvestigation(id, user);

        return ResponseEntity.ok(report);
    }

    @PostMapping(value = "/{id}/run-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<VerificationReportResponse> runInvestigationWithPdf(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            Authentication authentication) {

        User user = userService.getUserByEmail(authentication.getName());
        VerificationReportResponse report =
                investigationRunnerService.runInvestigationWithPdf(id, user, file);

        return ResponseEntity.ok(report);
    }

    @GetMapping("/{id}/report")
    public ResponseEntity<VerificationReportResponse> getInvestigationReport(
            @PathVariable Long id,
            Authentication authentication) {

        User user = userService.getUserByEmail(authentication.getName());
        return investigationRunnerService.getLatestReport(id, user)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private InvestigationResponse toResponse(Investigation investigation) {
        return new InvestigationResponse(
                investigation.getId(),
                investigation.getTitle(),
                investigation.getQuestion(),
                investigation.getCategory(),
                investigation.getResearchDepth(),
                investigation.getStatus(),
                investigation.getCreatedAt(),
                investigation.getUpdatedAt()
        );
    }
}
