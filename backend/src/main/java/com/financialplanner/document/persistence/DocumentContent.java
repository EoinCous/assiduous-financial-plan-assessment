package com.financialplanner.document.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "document_contents")
public class DocumentContent {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_version_id", nullable = false, updatable = false)
    private UUID documentVersionId;

    @Column(name = "parse_run_id", nullable = false, updatable = false)
    private UUID parseRunId;

    @Column(name = "canonical_text", nullable = false, updatable = false)
    private String canonicalText;

    @Column(name = "metadata_json", nullable = false, updatable = false)
    private String metadataJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DocumentContent() {
    }

    public DocumentContent(
            UUID id,
            UUID organisationId,
            UUID documentVersionId,
            UUID parseRunId,
            String canonicalText,
            String metadataJson,
            Instant createdAt) {
        this.id = id;
        this.organisationId = organisationId;
        this.documentVersionId = documentVersionId;
        this.parseRunId = parseRunId;
        this.canonicalText = canonicalText;
        this.metadataJson = metadataJson;
        this.createdAt = createdAt;
    }
}
