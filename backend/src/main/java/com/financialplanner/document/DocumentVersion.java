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
@Table(name = "document_versions")
public class DocumentVersion {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @Column(name = "original_filename", nullable = false, length = 255, updatable = false)
    private String originalFilename;

    @Column(name = "declared_mime_type", nullable = false, length = 127, updatable = false)
    private String declaredMimeType;

    @Column(name = "detected_mime_type", length = 127)
    private String detectedMimeType;

    @Column(name = "file_size_bytes", nullable = false, updatable = false)
    private long fileSizeBytes;

    @Column(name = "sha256", length = 64)
    private String sha256;

    @Column(name = "duplicate_of_version_id")
    private UUID duplicateOfVersionId;

    @Column(name = "storage_bucket", nullable = false, length = 100, updatable = false)
    private String storageBucket;

    @Column(name = "storage_object_key", nullable = false, length = 512, updatable = false)
    private String storageObjectKey;

    @Column(name = "uploaded_by_user_id", nullable = false, updatable = false)
    private UUID uploadedByUserId;

    @Column(name = "idempotency_key", length = 128, updatable = false)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false, length = 32)
    private DocumentProcessingStatus processingStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "last_error_code", length = 64)
    private String lastErrorCode;

    @Column(name = "total_pages", nullable = false)
    private int totalPages;

    @Column(name = "parsed_pages", nullable = false)
    private int parsedPages;

    @Column(name = "pages_without_text", nullable = false)
    private int pagesWithoutText;

    @Column(name = "pages_processed_with_ocr", nullable = false)
    private int pagesProcessedWithOcr;

    @Column(name = "total_chunks", nullable = false)
    private int totalChunks;

    @Column(name = "processed_chunks", nullable = false)
    private int processedChunks;

    @Column(name = "failed_chunks", nullable = false)
    private int failedChunks;

    @Column(name = "facts_generated", nullable = false)
    private int factsGenerated;

    @Column(name = "facts_accepted", nullable = false)
    private int factsAccepted;

    @Column(name = "facts_rejected", nullable = false)
    private int factsRejected;

    @Column(name = "rejection_reasons_json", nullable = false, length = 4000)
    private String rejectionReasonsJson = "{}";

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    protected DocumentVersion() {
    }

    private DocumentVersion(
            UUID id,
            UUID organisationId,
            UUID documentId,
            int versionNumber,
            String originalFilename,
            String declaredMimeType,
            long fileSizeBytes,
            String storageBucket,
            String storageObjectKey,
            UUID uploadedByUserId,
            String idempotencyKey,
            Instant now) {
        this.id = id;
        this.organisationId = organisationId;
        this.documentId = documentId;
        this.versionNumber = versionNumber;
        this.originalFilename = originalFilename;
        this.declaredMimeType = declaredMimeType;
        this.fileSizeBytes = fileSizeBytes;
        this.storageBucket = storageBucket;
        this.storageObjectKey = storageObjectKey;
        this.uploadedByUserId = uploadedByUserId;
        this.idempotencyKey = idempotencyKey;
        this.processingStatus = DocumentProcessingStatus.UPLOAD_PENDING;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static DocumentVersion create(
            UUID id,
            UUID organisationId,
            UUID documentId,
            int versionNumber,
            String originalFilename,
            String declaredMimeType,
            long fileSizeBytes,
            String storageBucket,
            String storageObjectKey,
            UUID uploadedByUserId,
            String idempotencyKey) {
        Instant now = Instant.now();
        return new DocumentVersion(
                id,
                organisationId,
                documentId,
                versionNumber,
                originalFilename,
                declaredMimeType,
                fileSizeBytes,
                storageBucket,
                storageObjectKey,
                uploadedByUserId,
                idempotencyKey,
                now);
    }

    public void markQueued(String detectedMimeType, String sha256) {
        if (processingStatus != DocumentProcessingStatus.UPLOAD_PENDING) {
            throw new IllegalStateException("Only a pending document version can be completed.");
        }
        this.detectedMimeType = detectedMimeType;
        this.sha256 = sha256;
        this.processingStatus = DocumentProcessingStatus.QUEUED;
    }

    public void markDuplicate(String detectedMimeType, String sha256, UUID duplicateOfVersionId) {
        if (processingStatus != DocumentProcessingStatus.UPLOAD_PENDING
                || duplicateOfVersionId == null || duplicateOfVersionId.equals(id)) {
            throw new IllegalStateException("The document version cannot be marked as a duplicate.");
        }
        this.detectedMimeType = detectedMimeType;
        this.sha256 = sha256;
        this.duplicateOfVersionId = duplicateOfVersionId;
        this.processingStatus = DocumentProcessingStatus.DUPLICATE;
    }

    public void markFailed(String reason) {
        if (processingStatus != DocumentProcessingStatus.UPLOAD_PENDING) {
            throw new IllegalStateException("Only a pending document version can fail validation.");
        }
        this.processingStatus = DocumentProcessingStatus.FAILED;
        this.failureReason = reason.length() > 500 ? reason.substring(0, 500) : reason;
        this.lastErrorCode = "DOCUMENT_VALIDATION_FAILED";
    }

    public void markProcessing() {
        if (processingStatus != DocumentProcessingStatus.QUEUED) {
            throw new IllegalStateException("Only a queued document version can be processed.");
        }
        processingStatus = DocumentProcessingStatus.PROCESSING;
        failureReason = null;
        lastErrorCode = null;
    }

    public void markReviewRequired() {
        if (processingStatus != DocumentProcessingStatus.PROCESSING) {
            throw new IllegalStateException("Only a processing document version can require review.");
        }
        processingStatus = DocumentProcessingStatus.REVIEW_REQUIRED;
    }

    public void markPartial() {
        if (processingStatus != DocumentProcessingStatus.PROCESSING) {
            throw new IllegalStateException("Only a processing document version can be partially processed.");
        }
        processingStatus = DocumentProcessingStatus.PARTIAL;
        lastErrorCode = "PARTIAL_EXTRACTION";
        failureReason = "Some extraction chunks failed; review the processing metrics before using these facts.";
    }

    public void markCompleted() {
        if (processingStatus != DocumentProcessingStatus.PROCESSING) {
            throw new IllegalStateException("Only a processing document version can complete.");
        }
        processingStatus = DocumentProcessingStatus.COMPLETED;
    }

    public void markOcrRequired() {
        if (processingStatus != DocumentProcessingStatus.PROCESSING) {
            throw new IllegalStateException("Only a processing document version can require OCR.");
        }
        processingStatus = DocumentProcessingStatus.OCR_REQUIRED;
        lastErrorCode = "OCR_ADAPTER_UNAVAILABLE";
        failureReason = "Optical character recognition is not available for this document.";
    }

    public void markUnsupported(String errorCode, String safeReason) {
        if (processingStatus != DocumentProcessingStatus.PROCESSING) {
            throw new IllegalStateException("Only a processing document version can be unsupported.");
        }
        processingStatus = DocumentProcessingStatus.UNSUPPORTED;
        lastErrorCode = errorCode;
        failureReason = safeReason.length() > 500 ? safeReason.substring(0, 500) : safeReason;
    }

    public void markRetryQueued(String errorCode, String safeReason) {
        if (processingStatus != DocumentProcessingStatus.PROCESSING) {
            throw new IllegalStateException("Only a processing document version can be retried.");
        }
        processingStatus = DocumentProcessingStatus.QUEUED;
        lastErrorCode = errorCode;
        failureReason = safeReason.length() > 500 ? safeReason.substring(0, 500) : safeReason;
    }

    public void queueForReprocessing() {
        if (processingStatus != DocumentProcessingStatus.REVIEW_REQUIRED
                && processingStatus != DocumentProcessingStatus.PARTIAL
                && processingStatus != DocumentProcessingStatus.COMPLETED
                && processingStatus != DocumentProcessingStatus.FAILED
                && processingStatus != DocumentProcessingStatus.OCR_REQUIRED) {
            throw new IllegalStateException("This document version cannot be reprocessed in its current state.");
        }
        processingStatus = DocumentProcessingStatus.QUEUED;
        failureReason = null;
        lastErrorCode = null;
        updateProcessingMetrics(DocumentProcessingMetrics.empty());
    }

    public void markProcessingFailed(String errorCode, String safeReason) {
        if (processingStatus != DocumentProcessingStatus.PROCESSING
                && processingStatus != DocumentProcessingStatus.QUEUED) {
            throw new IllegalStateException("The document version cannot be marked as processing failed.");
        }
        processingStatus = DocumentProcessingStatus.FAILED;
        lastErrorCode = errorCode;
        failureReason = safeReason.length() > 500 ? safeReason.substring(0, 500) : safeReason;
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

    public int getVersionNumber() {
        return versionNumber;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getDeclaredMimeType() {
        return declaredMimeType;
    }

    public String getDetectedMimeType() {
        return detectedMimeType;
    }

    public long getFileSizeBytes() {
        return fileSizeBytes;
    }

    public String getSha256() {
        return sha256;
    }

    public UUID getDuplicateOfVersionId() {
        return duplicateOfVersionId;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public String getLastErrorCode() {
        return lastErrorCode;
    }

    public String getStorageBucket() {
        return storageBucket;
    }

    public String getStorageObjectKey() {
        return storageObjectKey;
    }

    public UUID getUploadedByUserId() {
        return uploadedByUserId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public DocumentProcessingStatus getProcessingStatus() {
        return processingStatus;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public DocumentProcessingMetrics getProcessingMetrics() {
        return new DocumentProcessingMetrics(
                totalPages,
                parsedPages,
                pagesWithoutText,
                pagesProcessedWithOcr,
                totalChunks,
                processedChunks,
                failedChunks,
                factsGenerated,
                factsAccepted,
                factsRejected,
                rejectionReasonsJson);
    }

    public void updateProcessingMetrics(DocumentProcessingMetrics metrics) {
        totalPages = metrics.totalPages();
        parsedPages = metrics.parsedPages();
        pagesWithoutText = metrics.pagesWithoutText();
        pagesProcessedWithOcr = metrics.pagesProcessedWithOcr();
        totalChunks = metrics.totalChunks();
        processedChunks = metrics.processedChunks();
        failedChunks = metrics.failedChunks();
        factsGenerated = metrics.factsGenerated();
        factsAccepted = metrics.factsAccepted();
        factsRejected = metrics.factsRejected();
        rejectionReasonsJson = metrics.rejectionReasonsJson();
    }
}
