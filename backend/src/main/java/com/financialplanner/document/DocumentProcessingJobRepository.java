package com.financialplanner.document;

import java.util.UUID;
import java.util.Optional;
import org.springframework.data.repository.Repository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DocumentProcessingJobRepository extends Repository<DocumentProcessingJob, UUID> {

    <S extends DocumentProcessingJob> S save(S job);

    Optional<DocumentProcessingJob> findById(UUID id);

    Optional<DocumentProcessingJob> findByOrganisationIdAndDocumentVersionIdAndJobType(
            UUID organisationId, UUID documentVersionId, String jobType);

    java.util.List<DocumentProcessingJob> findAllByOrganisationIdAndDocumentId(
            UUID organisationId, UUID documentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select j from DocumentProcessingJob j
            where j.id = :id
              and j.lockedBy = :lockedBy
              and j.status = :status
            """)
    Optional<DocumentProcessingJob> lockOwnedJob(
            @Param("id") UUID id,
            @Param("lockedBy") UUID lockedBy,
            @Param("status") DocumentProcessingJobStatus status);
}
