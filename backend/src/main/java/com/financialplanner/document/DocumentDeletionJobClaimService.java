package com.financialplanner.document;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DocumentDeletionJobClaimService {

    private static final String READY_JOB_SQL = """
            select * from document_deletion_jobs
            where cleanup_not_before <= current_timestamp
              and (
                  (status in ('QUEUED', 'RETRY_WAIT') and next_attempt_at <= current_timestamp)
                  or (status = 'PROCESSING' and lock_expires_at <= current_timestamp)
              )
            order by next_attempt_at, created_at
            limit 1
            for update skip locked
            """;

    private final UUID workerId = UUID.randomUUID();
    private final EntityManager entityManager;
    private final DocumentDeletionJobRepository jobRepository;
    private final DocumentProcessingProperties processingProperties;

    public DocumentDeletionJobClaimService(
            EntityManager entityManager,
            DocumentDeletionJobRepository jobRepository,
            DocumentProcessingProperties processingProperties) {
        this.entityManager = entityManager;
        this.jobRepository = jobRepository;
        this.processingProperties = processingProperties;
    }

    @Transactional
    public Optional<ClaimedDocumentDeletionJob> claim() {
        List<?> readyJobs = entityManager
                .createNativeQuery(READY_JOB_SQL, DocumentDeletionJob.class)
                .getResultList();
        if (readyJobs.isEmpty()) {
            return Optional.empty();
        }
        DocumentDeletionJob job = (DocumentDeletionJob) readyJobs.get(0);
        Instant now = Instant.now();
        job.claim(workerId, now, processingProperties.getLeaseDurationSeconds());
        jobRepository.save(job);
        return Optional.of(new ClaimedDocumentDeletionJob(
                job.getId(), job.getOrganisationId(), job.getDocumentId(), workerId));
    }
}
