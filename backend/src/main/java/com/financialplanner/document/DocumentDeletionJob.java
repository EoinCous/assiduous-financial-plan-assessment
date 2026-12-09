package com.financialplanner.document;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "document_deletion_jobs")
public class DocumentDeletionJob {

    @Id
    private UUID id;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private UUID organisationId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private DocumentDeletionJobStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "cleanup_not_before", nullable = false)
    private Instant cleanupNotBefore;

    @Column(name = "locked_by")
    private UUID lockedBy;

    @Column(name = "lock_expires_at")
    private Instant lockExpiresAt;

    @Column(name = "last_error_code", length = 64)
    private String lastErrorCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected DocumentDeletionJob() {
    }

    private DocumentDeletionJob(
            UUID id,
            UUID organisationId,
            UUID documentId,
            Instant cleanupNotBefore,
            Instant now) {
        this.id = id;
        this.organisationId = organisationId;
        this.documentId = documentId;
        this.status = DocumentDeletionJobStatus.QUEUED;
        this.attemptCount = 0;
        this.nextAttemptAt = cleanupNotBefore;
        this.cleanupNotBefore = cleanupNotBefore;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static DocumentDeletionJob queued(
            UUID organisationId, UUID documentId, Instant cleanupNotBefore) {
        Instant now = Instant.now();
        return new DocumentDeletionJob(
                UUID.randomUUID(), organisationId, documentId, cleanupNotBefore, now);
    }

    public void claim(UUID workerId, Instant now, long leaseDurationSeconds) {
        boolean available = status == DocumentDeletionJobStatus.QUEUED
                || status == DocumentDeletionJobStatus.RETRY_WAIT;
        boolean expiredLease = status == DocumentDeletionJobStatus.PROCESSING
                && lockExpiresAt != null
                && !lockExpiresAt.isAfter(now);
        if ((!available && !expiredLease)
                || nextAttemptAt.isAfter(now)
                || cleanupNotBefore.isAfter(now)) {
            throw new IllegalStateException("The document deletion job is not ready to claim.");
        }
        status = DocumentDeletionJobStatus.PROCESSING;
        attemptCount = Math.incrementExact(attemptCount);
        lockedBy = workerId;
        lockExpiresAt = now.plusSeconds(leaseDurationSeconds);
        updatedAt = now;
    }

    public void retry(UUID workerId, Instant now, long delaySeconds, String errorCode) {
        requireLeaseOwner(workerId);
        status = DocumentDeletionJobStatus.RETRY_WAIT;
        lastErrorCode = errorCode;
        nextAttemptAt = now.plusSeconds(delaySeconds);
        clearLease();
        updatedAt = now;
    }

    public void complete(UUID workerId, Instant now) {
        requireLeaseOwner(workerId);
        status = DocumentDeletionJobStatus.COMPLETED;
        lastErrorCode = null;
        completedAt = now;
        clearLease();
        updatedAt = now;
    }

    public void retryImmediately(Instant now) {
        if (status == DocumentDeletionJobStatus.RETRY_WAIT
                || status == DocumentDeletionJobStatus.QUEUED) {
            status = DocumentDeletionJobStatus.QUEUED;
            nextAttemptAt = now.isBefore(cleanupNotBefore) ? cleanupNotBefore : now;
            lastErrorCode = null;
            updatedAt = now;
        }
    }

    private void requireLeaseOwner(UUID workerId) {
        if (status != DocumentDeletionJobStatus.PROCESSING
                || lockedBy == null
                || !lockedBy.equals(workerId)) {
            throw new IllegalStateException("The deletion worker no longer owns this job.");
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

    public DocumentDeletionJobStatus getStatus() {
        return status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public Instant getCleanupNotBefore() {
        return cleanupNotBefore;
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
}
