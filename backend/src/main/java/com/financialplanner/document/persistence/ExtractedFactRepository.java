package com.financialplanner.document.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ExtractedFactRepository extends Repository<ExtractedFact, UUID> {

    <S extends ExtractedFact> S save(S fact);

    List<ExtractedFact> findAllByOrganisationIdAndDocumentIdAndDocumentVersionIdOrderByCreatedAtAsc(
            UUID organisationId, UUID documentId, UUID documentVersionId);

    List<ExtractedFact> findAllByOrganisationIdAndDocumentVersionId(
            UUID organisationId, UUID documentVersionId);

    Optional<ExtractedFact> findByOrganisationIdAndDocumentIdAndDocumentVersionIdAndId(
            UUID organisationId, UUID documentId, UUID documentVersionId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select f from ExtractedFact f
            where f.organisationId = :organisationId
              and f.documentId = :documentId
              and f.documentVersionId = :versionId
              and f.id = :factId
            """)
    Optional<ExtractedFact> lockByScope(
            @Param("organisationId") UUID organisationId,
            @Param("documentId") UUID documentId,
            @Param("versionId") UUID versionId,
            @Param("factId") UUID factId);
}
