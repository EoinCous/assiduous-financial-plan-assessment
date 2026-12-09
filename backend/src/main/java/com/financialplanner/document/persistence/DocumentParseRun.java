package com.financialplanner.document.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "document_parse_runs")
public class DocumentParseRun {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "document_version_id", nullable = false, updatable = false)
    private UUID documentVersionId;

    @Column(name = "format_type", nullable = false, length = 16, updatable = false)
    private String formatType;

    @Column(name = "parser_name", nullable = false, length = 100, updatable = false)
    private String parserName;

    @Column(name = "parser_version", nullable = false, length = 64, updatable = false)
    private String parserVersion;

    @Column(name = "layout_schema_version", nullable = false, length = 32, updatable = false)
    private String layoutSchemaVersion;

    @Column(name = "status", nullable = false, length = 24, updatable = false)
    private String status;

    @Column(name = "requires_ocr", nullable = false, updatable = false)
    private boolean requiresOcr;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "completed_at", updatable = false)
    private Instant completedAt;

    protected DocumentParseRun() {
    }

    public DocumentParseRun(
            UUID id,
            UUID organisationId,
            UUID documentId,
            UUID documentVersionId,
            String formatType,
            String parserName,
            String parserVersion,
            String status,
            boolean requiresOcr,
            Instant now) {
        this.id = id;
        this.organisationId = organisationId;
        this.documentId = documentId;
        this.documentVersionId = documentVersionId;
        this.formatType = formatType;
        this.parserName = parserName;
        this.parserVersion = parserVersion;
        this.layoutSchemaVersion = "source-layout-v1";
        this.status = status;
        this.requiresOcr = requiresOcr;
        this.createdAt = now;
        this.completedAt = now;
    }

    public UUID getId() {
        return id;
    }
}
