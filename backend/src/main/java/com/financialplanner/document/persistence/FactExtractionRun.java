package com.financialplanner.document.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "fact_extraction_runs")
public class FactExtractionRun {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "document_version_id", nullable = false, updatable = false)
    private UUID documentVersionId;

    @Column(name = "parse_run_id", nullable = false, updatable = false)
    private UUID parseRunId;

    @Column(name = "provider", nullable = false, length = 64, updatable = false)
    private String provider;

    @Column(name = "model", length = 128, updatable = false)
    private String model;

    @Column(name = "schema_version", nullable = false, length = 32, updatable = false)
    private String schemaVersion;

    @Column(name = "pipeline_version", nullable = false, length = 64, updatable = false)
    private String pipelineVersion;

    @Column(name = "status", nullable = false, length = 24, updatable = false)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at", updatable = false)
    private Instant completedAt;

    protected FactExtractionRun() {
    }

    public FactExtractionRun(
            UUID id,
            UUID organisationId,
            UUID documentId,
            UUID documentVersionId,
            UUID parseRunId,
            String provider,
            String model,
            String schemaVersion,
            String pipelineVersion,
            String status,
            Instant now) {
        this.id = id;
        this.organisationId = organisationId;
        this.documentId = documentId;
        this.documentVersionId = documentVersionId;
        this.parseRunId = parseRunId;
        this.provider = provider;
        this.model = model;
        this.schemaVersion = schemaVersion;
        this.pipelineVersion = pipelineVersion;
        this.status = status;
        this.createdAt = now;
        this.completedAt = now;
    }
}
