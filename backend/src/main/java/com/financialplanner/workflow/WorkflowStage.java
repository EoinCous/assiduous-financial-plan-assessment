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
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "workflow_stages")
public class WorkflowStage {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "workflow_id", nullable = false, updatable = false)
    private UUID workflowId;

    @Enumerated(EnumType.STRING)
    @Column(name = "stage_type", nullable = false, length = 32, updatable = false)
    private WorkflowStageType stageType;

    @Column(name = "sequence_order", nullable = false, updatable = false)
    private int sequenceOrder;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private WorkflowStageStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected WorkflowStage() {
    }

    private WorkflowStage(
            UUID id,
            UUID organisationId,
            UUID workflowId,
            WorkflowStageType stageType,
            int sequenceOrder,
            WorkflowStageStatus status,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organisationId = organisationId;
        this.workflowId = workflowId;
        this.stageType = stageType;
        this.sequenceOrder = sequenceOrder;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static List<WorkflowStage> initialStages(Workflow workflow) {
        return List.of(WorkflowStageType.values()).stream()
                .map(stageType -> create(
                        workflow.getId(),
                        workflow.getOrganisationId(),
                        stageType,
                        stageType == WorkflowStageType.DOCUMENT_INGESTION
                                ? WorkflowStageStatus.READY
                                : WorkflowStageStatus.BLOCKED))
                .toList();
    }

    static WorkflowStage create(
            UUID workflowId,
            UUID organisationId,
            WorkflowStageType stageType,
            WorkflowStageStatus status) {
        Instant now = Instant.now();
        return new WorkflowStage(
                UUID.randomUUID(),
                organisationId,
                workflowId,
                stageType,
                stageType.sequenceOrder(),
                status,
                now,
                now);
    }

    @PreUpdate
    private void updateTimestamp() {
        updatedAt = Instant.now();
    }

    void changeStatus(WorkflowStageStatus status) {
        this.status = status;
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

    public WorkflowStageType getStageType() {
        return stageType;
    }

    public int getSequenceOrder() {
        return sequenceOrder;
    }

    public WorkflowStageStatus getStatus() {
        return status;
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
