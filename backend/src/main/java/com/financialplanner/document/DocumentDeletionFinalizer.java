package com.financialplanner.document;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DocumentDeletionFinalizer {

    private static final List<String> DOCUMENT_SCOPED_TABLES = List.of(
            "extracted_facts",
            "fact_extraction_runs",
            "document_source_fragments",
            "document_parse_runs");

    private final EntityManager entityManager;
    private final DocumentRepository documentRepository;
    private final DocumentDeletionJobRepository jobRepository;
    private final DocumentProcessingProperties processingProperties;

    public DocumentDeletionFinalizer(
            EntityManager entityManager,
            DocumentRepository documentRepository,
            DocumentDeletionJobRepository jobRepository,
            DocumentProcessingProperties processingProperties) {
        this.entityManager = entityManager;
        this.documentRepository = documentRepository;
        this.jobRepository = jobRepository;
        this.processingProperties = processingProperties;
    }

    @Transactional
    public void complete(ClaimedDocumentDeletionJob claimed) {
        Document document = lockDocument(claimed);
        DocumentDeletionJob job = lockJob(claimed);
        if (document.getLifecycleStatus() != DocumentLifecycleStatus.DELETION_PENDING) {
            throw new IllegalStateException("The document is not pending deletion.");
        }
        deleteVersionScoped("fact_review_history", claimed);
        deleteVersionScoped("extracted_fact_source_evidence", claimed);
        deleteVersionScoped("fact_extraction_validation_failures", claimed);
        deleteVersionScoped("document_contents", claimed);
        for (String table : DOCUMENT_SCOPED_TABLES) {
            deleteByDocument(table, claimed);
        }
        deleteVersionScoped("document_processing_jobs", claimed);
        clearDuplicateVersionReferences(claimed);
        deleteByDocument("document_versions", claimed);
        Instant now = Instant.now();
        job.complete(claimed.workerId(), now);
        document.markDeleted();
        documentRepository.save(document);
        jobRepository.save(job);
        entityManager.flush();
    }

    @Transactional
    public void retry(ClaimedDocumentDeletionJob claimed, String safeErrorCode) {
        Document document = lockDocument(claimed);
        DocumentDeletionJob job = lockJob(claimed);
        Instant now = Instant.now();
        job.retry(
                claimed.workerId(),
                now,
                retryDelaySeconds(job.getAttemptCount()),
                safeErrorCode);
        document.recordDeletionFailure(safeErrorCode);
        documentRepository.save(document);
        jobRepository.save(job);
    }

    private Document lockDocument(ClaimedDocumentDeletionJob claimed) {
        return documentRepository
                .lockByIdAndOrganisationId(claimed.documentId(), claimed.organisationId())
                .orElseThrow(DocumentNotFoundException::new);
    }

    private DocumentDeletionJob lockJob(ClaimedDocumentDeletionJob claimed) {
        DocumentDeletionJob job = jobRepository
                .lockByScope(claimed.organisationId(), claimed.documentId())
                .orElseThrow(DocumentNotFoundException::new);
        if (!job.getId().equals(claimed.jobId())
                || job.getStatus() != DocumentDeletionJobStatus.PROCESSING
                || !claimed.workerId().equals(job.getLockedBy())) {
            throw new IllegalStateException("The deletion worker no longer owns this job.");
        }
        return job;
    }

    private void deleteByDocument(String table, ClaimedDocumentDeletionJob claimed) {
        entityManager.createNativeQuery("""
                        delete from %s
                        where organisation_id = :organisationId
                          and document_id = :documentId
                        """.formatted(table))
                .setParameter("organisationId", claimed.organisationId())
                .setParameter("documentId", claimed.documentId())
                .executeUpdate();
    }

    private void deleteVersionScoped(String table, ClaimedDocumentDeletionJob claimed) {
        entityManager.createNativeQuery("""
                        delete from %s
                        where organisation_id = :organisationId
                          and document_version_id in (
                              select id from document_versions
                              where organisation_id = :organisationId
                                and document_id = :documentId
                          )
                        """.formatted(table))
                .setParameter("organisationId", claimed.organisationId())
                .setParameter("documentId", claimed.documentId())
                .executeUpdate();
    }

    private void clearDuplicateVersionReferences(ClaimedDocumentDeletionJob claimed) {
        entityManager.createNativeQuery("""
                        update document_versions
                        set duplicate_of_version_id = null
                        where organisation_id = :organisationId
                          and duplicate_of_version_id in (
                              select id from document_versions
                              where organisation_id = :organisationId
                                and document_id = :documentId
                          )
                        """)
                .setParameter("organisationId", claimed.organisationId())
                .setParameter("documentId", claimed.documentId())
                .executeUpdate();
    }

    private long retryDelaySeconds(int attemptCount) {
        int shift = Math.min(Math.max(attemptCount - 1, 0), 30);
        long multiplier = 1L << shift;
        long base = processingProperties.getRetryBaseDelaySeconds();
        long delay = base > Long.MAX_VALUE / multiplier ? Long.MAX_VALUE : base * multiplier;
        return Math.min(delay, processingProperties.getRetryMaxDelaySeconds());
    }
}
