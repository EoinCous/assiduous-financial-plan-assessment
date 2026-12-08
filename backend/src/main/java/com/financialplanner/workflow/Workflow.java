package com.financialplanner.workflow;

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
@Table(name = "workflows")
public class Workflow {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private WorkflowStatus status;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private UUID createdByUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Workflow() {
    }

    private Workflow(
            UUID id,
            UUID organisationId,
            String name,
            WorkflowStatus status,
            UUID createdByUserId,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organisationId = organisationId;
        this.name = name;
        this.status = status;
        this.createdByUserId = createdByUserId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Workflow create(UUID organisationId, String name, UUID createdByUserId) {
        if (organisationId == null || createdByUserId == null || name == null) {
            throw new IllegalArgumentException("Workflow tenant, creator, and name are required.");
        }
        String normalizedName = name.trim();
        if (normalizedName.isEmpty() || normalizedName.length() > 255) {
            throw new IllegalArgumentException("Workflow name must contain 1 to 255 characters.");
        }
        Instant now = Instant.now();
        return new Workflow(
                UUID.randomUUID(),
                organisationId,
                normalizedName,
                WorkflowStatus.READY,
                createdByUserId,
                now,
                now);
    }

    @PreUpdate
    private void updateTimestamp() {
        updatedAt = Instant.now();
    }

    void changeStatus(WorkflowStatus status) {
        this.status = status;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganisationId() {
        return organisationId;
    }

    public String getName() {
        return name;
    }

    public WorkflowStatus getStatus() {
        return status;
    }

    public UUID getCreatedByUserId() {
        return createdByUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version;
    }
}
