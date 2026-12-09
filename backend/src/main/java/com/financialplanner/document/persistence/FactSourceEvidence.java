package com.financialplanner.document.persistence;

import com.financialplanner.document.extraction.FactEvidence;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "extracted_fact_source_evidence")
public class FactSourceEvidence {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_version_id", nullable = false, updatable = false)
    private UUID documentVersionId;

    @Column(name = "fact_id", nullable = false, updatable = false)
    private UUID factId;

    @Column(name = "source_fragment_id", nullable = false, updatable = false)
    private UUID sourceFragmentId;

    @Column(name = "evidence_quote", nullable = false, updatable = false)
    private String evidenceQuote;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected FactSourceEvidence() {
    }

    public FactSourceEvidence(
            UUID id,
            UUID organisationId,
            UUID documentVersionId,
            UUID factId,
            FactEvidence evidence,
            Instant now) {
        this.id = id;
        this.organisationId = organisationId;
        this.documentVersionId = documentVersionId;
        this.factId = factId;
        this.sourceFragmentId = evidence.sourceFragmentId();
        this.evidenceQuote = evidence.evidenceQuote();
        this.createdAt = now;
    }

    public UUID getSourceFragmentId() {
        return sourceFragmentId;
    }

    public String getEvidenceQuote() {
        return evidenceQuote;
    }
}
