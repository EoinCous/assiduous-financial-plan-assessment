package com.financialplanner.document;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "document_processing_jobs")
public class DocumentProcessingJob {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_version_id", nullable = false, updatable = false)
    private UUID documentVersionId;

    @Column(name = "job_type", nullable = false, length = 32, updatable = false)
    private String jobType;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DocumentProcessingJob() {
    }

    private DocumentProcessingJob(
            UUID id, UUID organisationId, UUID documentVersionId, Instant createdAt) {
        this.id = id;
        this.organisationId = organisationId;
        this.documentVersionId = documentVersionId;
        this.jobType = "DOCUMENT_INGESTION";
        this.status = "QUEUED";
        this.createdAt = createdAt;
    }

    public static DocumentProcessingJob queued(UUID organisationId, UUID documentVersionId) {
        return new DocumentProcessingJob(
                UUID.randomUUID(), organisationId, documentVersionId, Instant.now());
    }
}
