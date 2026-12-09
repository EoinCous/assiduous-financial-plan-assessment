package com.financialplanner.document;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "document_processing_jobs")
public class DocumentProcessingJob {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "document_version_id", nullable = false, updatable = false)
    private UUID documentVersionId;

    @Column(name = "job_type", nullable = false, length = 32, updatable = false)
    private String jobType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private DocumentProcessingJobStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "locked_by")
    private UUID lockedBy;

    @Column(name = "lock_expires_at")
    private Instant lockExpiresAt;

    @Column(name = "last_error_code", length = 64)
    private String lastErrorCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DocumentProcessingJob() {
    }

    private DocumentProcessingJob(
            UUID id,
            UUID organisationId,
            UUID documentId,
            UUID documentVersionId,
            int maxAttempts,
            Instant createdAt) {
        this.id = id;
        this.organisationId = organisationId;
        this.documentId = documentId;
        this.documentVersionId = documentVersionId;
        this.jobType = "DOCUMENT_INGESTION";
        this.status = DocumentProcessingJobStatus.QUEUED;
        this.attemptCount = 0;
        this.maxAttempts = maxAttempts;
        this.nextAttemptAt = createdAt;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    public static DocumentProcessingJob queued(
            UUID organisationId, UUID documentId, UUID documentVersionId, int maxAttempts) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("The job must allow at least one processing attempt.");
        }
        Instant now = Instant.now();
        return new DocumentProcessingJob(
                UUID.randomUUID(), organisationId, documentId, documentVersionId, maxAttempts, now);
    }

    public void claim(UUID workerId, Instant now, Duration lease) {
        if ((status != DocumentProcessingJobStatus.QUEUED
                        && status != DocumentProcessingJobStatus.RETRY_WAIT)
                || attemptCount >= maxAttempts) {
            throw new IllegalStateException("The processing job is not available to claim.");
        }
        status = DocumentProcessingJobStatus.PROCESSING;
        attemptCount++;
        lockedBy = workerId;
        lockExpiresAt = now.plus(lease);
        nextAttemptAt = now;
        startedAt = startedAt == null ? now : startedAt;
        updatedAt = now;
    }

    public void complete(UUID workerId, Instant now) {
        requireLeaseOwner(workerId);
        status = DocumentProcessingJobStatus.COMPLETED;
        clearLease();
        completedAt = now;
        updatedAt = now;
    }

    public boolean fail(UUID workerId, String errorCode, Instant now, Duration retryDelay) {
        requireLeaseOwner(workerId);
        lastErrorCode = errorCode;
        clearLease();
        updatedAt = now;
        if (attemptCount >= maxAttempts) {
            status = DocumentProcessingJobStatus.FAILED;
            completedAt = now;
            return false;
        }
        status = DocumentProcessingJobStatus.RETRY_WAIT;
        nextAttemptAt = now.plus(retryDelay);
        return true;
    }

    public boolean recoverExpiredLease(Instant now, Duration retryDelay) {
        if (status != DocumentProcessingJobStatus.PROCESSING
                || lockExpiresAt == null || lockExpiresAt.isAfter(now)) {
            throw new IllegalStateException("The processing job has no expired lease.");
        }

        lastErrorCode = "WORKER_LEASE_EXPIRED";
        clearLease();
        updatedAt = now;
        if (attemptCount >= maxAttempts) {
            status = DocumentProcessingJobStatus.FAILED;
            completedAt = now;
            return false;
        }
        status = DocumentProcessingJobStatus.RETRY_WAIT;
        nextAttemptAt = now.plus(retryDelay);
        return true;
    }

    public void cancel(Instant now) {
        if (status == DocumentProcessingJobStatus.QUEUED
                || status == DocumentProcessingJobStatus.RETRY_WAIT
                || status == DocumentProcessingJobStatus.PROCESSING) {
            status = DocumentProcessingJobStatus.CANCELLED;
            clearLease();
            lastErrorCode = "DOCUMENT_DELETION_PENDING";
            completedAt = now;
            updatedAt = now;
        }
    }

    public void queueAgain(int newMaxAttempts) {
        if (status != DocumentProcessingJobStatus.COMPLETED
                && status != DocumentProcessingJobStatus.FAILED) {
            throw new IllegalStateException("Only a terminal processing job can be queued again.");
        }
        if (newMaxAttempts < 1) {
            throw new IllegalArgumentException("The job must allow at least one processing attempt.");
        }
        status = DocumentProcessingJobStatus.QUEUED;
        attemptCount = 0;
        maxAttempts = newMaxAttempts;
        nextAttemptAt = Instant.now();
        lastErrorCode = null;
        completedAt = null;
        startedAt = null;
        updatedAt = Instant.now();
    }

    private void requireLeaseOwner(UUID workerId) {
        if (status != DocumentProcessingJobStatus.PROCESSING || lockedBy == null
                || !lockedBy.equals(workerId)) {
            throw new IllegalStateException("The worker no longer owns this processing job.");
        }
    }

    private void clearLease() {
        lockedBy = null;
        lockExpiresAt = null;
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

    public String getJobType() {
        return jobType;
    }

    public DocumentProcessingJobStatus getStatus() {
        return status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public UUID getLockedBy() {
        return lockedBy;
    }

    public Instant getLockExpiresAt() {
        return lockExpiresAt;
    }

    public String getLastErrorCode() {
        return lastErrorCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
