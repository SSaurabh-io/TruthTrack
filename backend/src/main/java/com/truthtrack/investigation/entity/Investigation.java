
package com.truthtrack.investigation.entity;

import com.truthtrack.identity.entity.User;
import com.truthtrack.investigation.enums.InvestigationCategory;
import com.truthtrack.investigation.enums.InvestigationStatus;
import com.truthtrack.investigation.enums.ResearchDepth;
import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "investigations")
public class Investigation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String question;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private InvestigationCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "research_depth", nullable = false, length = 30)
    private ResearchDepth researchDepth;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private InvestigationStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Investigation() {
    }

    public Investigation(
            User user,
            String title,
            String question,
            InvestigationCategory category,
            ResearchDepth researchDepth
    ) {
        this.user = user;
        this.title = title;
        this.question = question;
        this.category = category;
        this.researchDepth = researchDepth;
        this.status = InvestigationStatus.CREATED;
    }

    @PrePersist
    protected void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = OffsetDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public InvestigationCategory getCategory() {
        return category;
    }

    public void setCategory(InvestigationCategory category) {
        this.category = category;
    }

    public ResearchDepth getResearchDepth() {
        return researchDepth;
    }

    public void setResearchDepth(ResearchDepth researchDepth) {
        this.researchDepth = researchDepth;
    }

    public InvestigationStatus getStatus() {
        return status;
    }

    public void setStatus(InvestigationStatus status) {
        this.status = status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
