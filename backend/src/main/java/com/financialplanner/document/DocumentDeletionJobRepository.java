package com.financialplanner.document;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface DocumentDeletionJobRepository extends Repository<DocumentDeletionJob, UUID> {

    <S extends DocumentDeletionJob> S save(S job);

    Optional<DocumentDeletionJob> findByOrganisationIdAndDocumentId(
            UUID organisationId, UUID documentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select j from DocumentDeletionJob j
            where j.organisationId = :organisationId
              and j.documentId = :documentId
            """)
    Optional<DocumentDeletionJob> lockByScope(
            @Param("organisationId") UUID organisationId,
            @Param("documentId") UUID documentId);
}
