package com.financialplanner.document.persistence;

import com.financialplanner.document.extraction.FactValidationFailure;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "fact_extraction_validation_failures")
public class FactExtractionValidationFailure {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_version_id", nullable = false, updatable = false)
    private UUID documentVersionId;

    @Column(name = "extraction_run_id", nullable = false, updatable = false)
    private UUID extractionRunId;

    @Column(name = "candidate_index", nullable = false, updatable = false)
    private int candidateIndex;

    @Column(name = "field_name", length = 128, updatable = false)
    private String fieldName;

    @Column(name = "error_code", nullable = false, length = 64, updatable = false)
    private String errorCode;

    @Column(name = "safe_message", nullable = false, length = 500, updatable = false)
    private String safeMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected FactExtractionValidationFailure() {
    }

    public FactExtractionValidationFailure(
            UUID id,
            UUID organisationId,
            UUID documentVersionId,
            UUID extractionRunId,
            FactValidationFailure failure,
            Instant now) {
        this.id = id;
        this.organisationId = organisationId;
        this.documentVersionId = documentVersionId;
        this.extractionRunId = extractionRunId;
        this.candidateIndex = failure.candidateIndex();
        this.fieldName = failure.fieldName();
        this.errorCode = failure.errorCode();
        this.safeMessage = failure.safeMessage();
        this.createdAt = now;
    }
}
