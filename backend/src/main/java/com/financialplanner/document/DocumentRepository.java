package com.financialplanner.document;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

public interface DocumentRepository extends Repository<Document, UUID> {

    <S extends Document> S save(S document);

    Optional<Document> findById(UUID id);

    Optional<Document> findByIdAndOrganisationId(UUID id, UUID organisationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select d from Document d
            where d.id = :documentId
              and d.organisationId = :organisationId
            """)
    Optional<Document> lockByIdAndOrganisationId(
            @Param("documentId") UUID documentId,
            @Param("organisationId") UUID organisationId);

    List<Document> findAllByOrganisationIdAndLifecycleStatusNotOrderByUpdatedAtDesc(
            UUID organisationId, DocumentLifecycleStatus lifecycleStatus);

    List<Document> findAllByOrganisationIdAndWorkflowIdAndLifecycleStatusNotOrderByUpdatedAtDesc(
            UUID organisationId, UUID workflowId, DocumentLifecycleStatus lifecycleStatus);
}
