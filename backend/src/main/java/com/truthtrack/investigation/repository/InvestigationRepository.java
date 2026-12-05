package com.truthtrack.investigation.repository;

import com.truthtrack.investigation.entity.Investigation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InvestigationRepository
        extends JpaRepository<Investigation, Long> {

    List<Investigation> findByUserIdOrderByCreatedAtDesc(Long userId);
}