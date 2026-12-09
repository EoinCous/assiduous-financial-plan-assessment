package com.financialplanner.document;

import com.financialplanner.workflow.WorkflowDocumentStageUpdater;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DocumentJobClaimService {

    private static final String EXPIRED_JOBS_SQL = """
            select * from document_processing_jobs
            where status = 'PROCESSING' and lock_expires_at <= current_timestamp
            order by lock_expires_at
            limit 50
            for update skip locked
            """;

    private static final String READY_JOB_SQL = """
            select * from document_processing_jobs
            where status in ('QUEUED', 'RETRY_WAIT') and next_attempt_at <= current_timestamp
              and exists (
                  select 1 from documents d
                  where d.id = document_processing_jobs.document_id
                    and d.organisation_id = document_processing_jobs.organisation_id
                    and d.lifecycle_status = 'ACTIVE'
              )
            order by created_at
            limit 1
            for update skip locked
            """;

    private final EntityManager entityManager;
    private final DocumentVersionRepository versionRepository;
    private final WorkflowDocumentStageUpdater workflowUpdater;
    private final DocumentProcessingProperties properties;

    public DocumentJobClaimService(
            EntityManager entityManager,
            DocumentVersionRepository versionRepository,
            WorkflowDocumentStageUpdater workflowUpdater,
            DocumentProcessingProperties properties) {
        this.entityManager = entityManager;
        this.versionRepository = versionRepository;
        this.workflowUpdater = workflowUpdater;
        this.properties = properties;
    }

    @Transactional
    public Optional<ClaimedDocumentJob> claim(UUID workerId) {
        Instant now = Instant.now();
        recoverExpiredJobs(now);
        List<?> readyJobs = entityManager.createNativeQuery(READY_JOB_SQL, DocumentProcessingJob.class)
                .getResultList();
        if (readyJobs.isEmpty()) {
            return Optional.empty();
        }
        DocumentProcessingJob job = (DocumentProcessingJob) readyJobs.get(0);
        job.claim(workerId, now, Duration.ofSeconds(properties.getLeaseDurationSeconds()));
        DocumentVersion version = versionRepository
                .findByOrganisationIdAndDocumentIdAndId(
                        job.getOrganisationId(), job.getDocumentId(), job.getDocumentVersionId())
                .orElseThrow(DocumentNotFoundException::new);
        version.markProcessing();
        versionRepository.save(version);
        workflowUpdater.markProcessing(job.getOrganisationId(), job.getDocumentId());
        return Optional.of(new ClaimedDocumentJob(
                job.getId(),
                job.getOrganisationId(),
                job.getDocumentId(),
                job.getDocumentVersionId(),
                workerId));
    }

    @Transactional
    public boolean renewLease(ClaimedDocumentJob claimed) {
        Instant now = Instant.now();
        int updated = entityManager.createQuery("""
                        update DocumentProcessingJob j
                        set j.lockExpiresAt = :expiresAt, j.updatedAt = :now
                        where j.id = :jobId
                          and j.lockedBy = :workerId
                          and j.status = :status
                          and j.lockExpiresAt > :now
                        """)
                .setParameter("expiresAt", now.plusSeconds(properties.getLeaseDurationSeconds()))
                .setParameter("now", now)
                .setParameter("jobId", claimed.jobId())
                .setParameter("workerId", claimed.workerId())
                .setParameter("status", DocumentProcessingJobStatus.PROCESSING)
                .executeUpdate();
        entityManager.clear();
        return updated == 1;
    }

    private void recoverExpiredJobs(Instant now) {
        List<?> expired = entityManager
                .createNativeQuery(EXPIRED_JOBS_SQL, DocumentProcessingJob.class)
                .getResultList();
        for (Object value : expired) {
            DocumentProcessingJob job = (DocumentProcessingJob) value;
            boolean retry = job.recoverExpiredLease(
                    now, Duration.ofSeconds(retryDelaySeconds(job.getAttemptCount())));
            DocumentVersion version = versionRepository
                    .findByOrganisationIdAndDocumentIdAndId(
                            job.getOrganisationId(), job.getDocumentId(), job.getDocumentVersionId())
                    .orElseThrow(DocumentNotFoundException::new);
            if (retry) {
                version.markRetryQueued("WORKER_LEASE_EXPIRED",
                        "A processing worker stopped before completing this document.");
            } else {
                version.markProcessingFailed("WORKER_LEASE_EXPIRED",
                        "Processing stopped before the configured retry limit.");
                workflowUpdater.markFailed(job.getOrganisationId(), job.getDocumentId());
            }
        }
    }

    long retryDelaySeconds(int attemptCount) {
        int shift = Math.min(Math.max(attemptCount - 1, 0), 30);
        long multiplier = 1L << shift;
        long base = properties.getRetryBaseDelaySeconds();
        long delay = base > Long.MAX_VALUE / multiplier ? Long.MAX_VALUE : base * multiplier;
        return Math.min(delay, properties.getRetryMaxDelaySeconds());
    }
}
