package com.financialplanner.document.persistence;

import com.financialplanner.document.extraction.CandidateFact;
import com.financialplanner.document.extraction.ValidatedFact;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "extracted_facts")
public class ExtractedFact {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "document_version_id", nullable = false, updatable = false)
    private UUID documentVersionId;

    @Column(name = "extraction_run_id", nullable = false, updatable = false)
    private UUID extractionRunId;

    @Column(name = "source_fragment_id", nullable = false, updatable = false)
    private UUID sourceFragmentId;

    @Column(name = "fact_name", nullable = false, length = 128, updatable = false)
    private String factName;

    @Column(name = "value_type", nullable = false, length = 16, updatable = false)
    private String valueType;

    @Column(name = "original_value", nullable = false, updatable = false)
    private String originalValue;

    @Column(name = "current_value")
    private String currentValue;

    @Column(name = "currency", length = 3, updatable = false)
    private String currency;

    @Column(name = "unit", length = 64, updatable = false)
    private String unit;

    @Column(name = "scale", length = 32, updatable = false)
    private String scale;

    @Column(name = "period_start", updatable = false)
    private java.time.LocalDate periodStart;

    @Column(name = "period_end", updatable = false)
    private java.time.LocalDate periodEnd;

    @Column(name = "period_label", length = 128, updatable = false)
    private String periodLabel;

    @Column(name = "entity_scope", length = 255, updatable = false)
    private String entityScope;

    @Column(name = "category", nullable = false, length = 32, updatable = false)
    private String category;

    @Column(name = "fact_type", nullable = false, length = 24, updatable = false)
    private String factType;

    @Column(name = "evidence_quote", nullable = false, updatable = false)
    private String evidenceQuote;

    @Column(name = "confidence")
    private BigDecimal confidence;

    @Column(name = "extraction_method", nullable = false, length = 64, updatable = false)
    private String extractionMethod;

    @Column(name = "pipeline_version", nullable = false, length = 64, updatable = false)
    private String pipelineVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", nullable = false, length = 24)
    private FactReviewStatus reviewStatus;

    @Column(name = "reviewed_by_user_id")
    private UUID reviewedByUserId;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ExtractedFact() {
    }

    public ExtractedFact(
            UUID id,
            UUID organisationId,
            UUID documentId,
            UUID documentVersionId,
            UUID extractionRunId,
            ValidatedFact validated,
            String serializedValue,
            String extractionMethod,
            String pipelineVersion,
            Instant now) {
        CandidateFact candidate = validated.candidate();
        this.id = id;
        this.organisationId = organisationId;
        this.documentId = documentId;
        this.documentVersionId = documentVersionId;
        this.extractionRunId = extractionRunId;
        this.sourceFragmentId = validated.sourceFragmentId();
        this.factName = candidate.factName();
        this.valueType = candidate.valueType();
        this.originalValue = serializedValue;
        this.currency = candidate.currency();
        this.unit = candidate.unit();
        this.scale = candidate.scale();
        this.periodStart = validated.periodStart();
        this.periodEnd = validated.periodEnd();
        this.periodLabel = candidate.periodLabel();
        this.entityScope = candidate.entityScope();
        this.category = candidate.category();
        this.factType = candidate.factType();
        this.evidenceQuote = candidate.evidenceQuote();
        this.confidence = candidate.confidence() == null
                ? null
                : BigDecimal.valueOf(candidate.confidence());
        this.extractionMethod = extractionMethod;
        this.pipelineVersion = pipelineVersion;
        this.reviewStatus = FactReviewStatus.PENDING_REVIEW;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public String getCurrentValue() {
        return currentValue;
    }

    public String getOriginalValue() {
        return originalValue;
    }

    public FactReviewStatus getReviewStatus() {
        return reviewStatus;
    }

    public void review(
            FactReviewAction action, String newValue, UUID reviewerId, Instant reviewedAt) {
        if (reviewStatus == FactReviewStatus.REJECTED) {
            throw new IllegalStateException("A rejected fact cannot be reviewed again.");
        }
        switch (action) {
            case ACCEPT -> {
                if (reviewStatus == FactReviewStatus.ACCEPTED) {
                    throw new IllegalStateException("The fact is already accepted.");
                }
                currentValue = currentValue == null ? originalValue : currentValue;
                reviewStatus = FactReviewStatus.ACCEPTED;
            }
            case CORRECT -> {
                if (newValue == null) {
                    throw new IllegalArgumentException("A corrected fact must include a new value.");
                }
                if (newValue.equals(currentValue)) {
                    throw new IllegalArgumentException("The corrected fact value must change.");
                }
                currentValue = newValue;
                reviewStatus = FactReviewStatus.CORRECTED;
            }
            case REJECT -> {
                if (reviewStatus == FactReviewStatus.REJECTED) {
                    throw new IllegalStateException("The fact is already rejected.");
                }
                currentValue = null;
                reviewStatus = FactReviewStatus.REJECTED;
            }
        }
        reviewedByUserId = reviewerId;
        this.reviewedAt = reviewedAt;
        updatedAt = reviewedAt;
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

    public UUID getDocumentId() {
        return documentId;
    }

    public UUID getDocumentVersionId() {
        return documentVersionId;
    }

    public UUID getExtractionRunId() {
        return extractionRunId;
    }

    public UUID getSourceFragmentId() {
        return sourceFragmentId;
    }

    public String getFactName() {
        return factName;
    }

    public String getValueType() {
        return valueType;
    }

    public String getCurrency() {
        return currency;
    }

    public String getUnit() {
        return unit;
    }

    public String getScale() {
        return scale;
    }

    public java.time.LocalDate getPeriodStart() {
        return periodStart;
    }

    public java.time.LocalDate getPeriodEnd() {
        return periodEnd;
    }

    public String getPeriodLabel() {
        return periodLabel;
    }

    public String getEntityScope() {
        return entityScope;
    }

    public String getCategory() {
        return category;
    }

    public String getFactType() {
        return factType;
    }

    public String getEvidenceQuote() {
        return evidenceQuote;
    }

    public BigDecimal getConfidence() {
        return confidence;
    }

    public String getExtractionMethod() {
        return extractionMethod;
    }

    public String getPipelineVersion() {
        return pipelineVersion;
    }

    public UUID getReviewedByUserId() {
        return reviewedByUserId;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
