package com.financialplanner.document;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "documents")
public class Document {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "workflow_id")
    private UUID workflowId;

    @Column(name = "display_name", nullable = false, length = 255)
    private String displayName;

    @Column(name = "created_by_user_id")
    private UUID createdByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_status", nullable = false, length = 24)
    private DocumentLifecycleStatus lifecycleStatus = DocumentLifecycleStatus.ACTIVE;

    @Column(name = "deletion_error_code", length = 64)
    private String deletionErrorCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Document() {
    }

    private Document(
            UUID id,
            UUID organisationId,
            UUID workflowId,
            String displayName,
            UUID createdByUserId,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organisationId = organisationId;
        this.workflowId = workflowId;
        this.displayName = displayName;
        this.createdByUserId = createdByUserId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Document create(
            UUID organisationId,
            UUID workflowId,
            String displayName,
            UUID createdByUserId) {
        if (organisationId == null || createdByUserId == null || displayName == null
                || displayName.isBlank() || displayName.length() > 255) {
            throw new IllegalArgumentException("Document tenant, creator, and a valid display name are required.");
        }
        Instant now = Instant.now();
        return new Document(
                UUID.randomUUID(),
                organisationId,
                workflowId,
                displayName.trim(),
                createdByUserId,
                now,
                now);
    }

    @PreUpdate
    private void updateTimestamp() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganisationId() {
        return organisationId;
    }

    public UUID getWorkflowId() {
        return workflowId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public UUID getCreatedByUserId() {
        return createdByUserId;
    }

    public DocumentLifecycleStatus getLifecycleStatus() {
        return lifecycleStatus;
    }

    public String getDeletionErrorCode() {
        return deletionErrorCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void touch() {
        updatedAt = Instant.now();
    }

    public void beginDeletion() {
        if (lifecycleStatus == DocumentLifecycleStatus.ACTIVE) {
            lifecycleStatus = DocumentLifecycleStatus.DELETION_PENDING;
            deletionErrorCode = null;
            touch();
        }
    }

    public void recordDeletionFailure(String errorCode) {
        if (lifecycleStatus != DocumentLifecycleStatus.DELETION_PENDING) {
            throw new IllegalStateException("Only a pending document can record a deletion failure.");
        }
        deletionErrorCode = errorCode;
        touch();
    }

    public void markDeleted() {
        if (lifecycleStatus != DocumentLifecycleStatus.DELETION_PENDING) {
            throw new IllegalStateException("Only a pending document can be marked deleted.");
        }
        lifecycleStatus = DocumentLifecycleStatus.DELETED;
        deletionErrorCode = null;
        displayName = "Deleted document";
        workflowId = null;
        createdByUserId = null;
        touch();
    }
}
