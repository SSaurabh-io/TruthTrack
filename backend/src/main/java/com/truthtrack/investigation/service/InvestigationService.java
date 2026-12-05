package com.truthtrack.investigation.service;

import com.truthtrack.identity.entity.User;
import com.truthtrack.investigation.entity.Investigation;
import com.truthtrack.investigation.enums.InvestigationCategory;
import com.truthtrack.investigation.enums.ResearchDepth;
import com.truthtrack.investigation.repository.InvestigationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class InvestigationService {

    private final InvestigationRepository investigationRepository;

    public InvestigationService(
            InvestigationRepository investigationRepository) {
        this.investigationRepository = investigationRepository;
    }

    public Investigation createInvestigation(
            User user,
            String title,
            String question,
            InvestigationCategory category,
            ResearchDepth researchDepth) {

        Investigation investigation = new Investigation(
                user,
                title,
                question,
                category,
                researchDepth
        );

        return investigationRepository.save(investigation);
    }

    @Transactional(readOnly = true)
    public List<Investigation> getUserInvestigations(User user) {
        return investigationRepository
                .findByUserIdOrderByCreatedAtDesc(user.getId());
    }
}