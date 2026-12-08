package com.financialplanner.document.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "fact_review_history")
public class FactReviewHistory {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_version_id", nullable = false, updatable = false)
    private UUID documentVersionId;

    @Column(name = "fact_id", nullable = false, updatable = false)
    private UUID factId;

    @Column(name = "reviewer_user_id", nullable = false, updatable = false)
    private UUID reviewerUserId;

    @Column(name = "reviewer_role", nullable = false, length = 16, updatable = false)
    private String reviewerRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 16, updatable = false)
    private FactReviewAction action;

    @Column(name = "previous_value", updatable = false)
    private String previousValue;

    @Column(name = "new_value", updatable = false)
    private String newValue;

    @Column(name = "reason", length = 1000, updatable = false)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected FactReviewHistory() {
    }

    public FactReviewHistory(
            UUID id,
            UUID organisationId,
            UUID documentVersionId,
            UUID factId,
            UUID reviewerUserId,
            String reviewerRole,
            FactReviewAction action,
            String previousValue,
            String newValue,
            String reason,
            Instant createdAt) {
        this.id = id;
        this.organisationId = organisationId;
        this.documentVersionId = documentVersionId;
        this.factId = factId;
        this.reviewerUserId = reviewerUserId;
        this.reviewerRole = reviewerRole;
        this.action = action;
        this.previousValue = previousValue;
        this.newValue = newValue;
        this.reason = reason;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getReviewerUserId() {
        return reviewerUserId;
    }

    public String getReviewerRole() {
        return reviewerRole;
    }

    public FactReviewAction getAction() {
        return action;
    }

    public String getPreviousValue() {
        return previousValue;
    }

    public String getNewValue() {
        return newValue;
    }

    public String getReason() {
        return reason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
