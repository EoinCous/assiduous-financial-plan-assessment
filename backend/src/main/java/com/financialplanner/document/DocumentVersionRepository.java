package com.financialplanner.document;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface DocumentVersionRepository extends Repository<DocumentVersion, UUID> {

    <S extends DocumentVersion> S save(S documentVersion);

    Optional<DocumentVersion> findByOrganisationIdAndIdempotencyKey(
            UUID organisationId, String idempotencyKey);

    List<DocumentVersion> findAllByOrganisationIdAndDocumentIdOrderByVersionNumberDesc(
            UUID organisationId, UUID documentId);

    List<DocumentVersion> findAllByOrganisationIdAndDocumentIdInOrderByVersionNumberDesc(
            UUID organisationId, List<UUID> documentIds);

    Optional<DocumentVersion> findByOrganisationIdAndDocumentIdAndId(
            UUID organisationId, UUID documentId, UUID id);

    Optional<DocumentVersion> findFirstByOrganisationIdAndDocumentIdAndSha256AndIdNot(
            UUID organisationId, UUID documentId, String sha256, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select v from DocumentVersion v
            where v.organisationId = :organisationId
              and v.documentId = :documentId
              and v.id = :versionId
            """)
    Optional<DocumentVersion> lockByScope(
            @Param("organisationId") UUID organisationId,
            @Param("documentId") UUID documentId,
            @Param("versionId") UUID versionId);

    @Query("""
            select coalesce(max(v.versionNumber), 0)
            from DocumentVersion v
            where v.organisationId = :organisationId
              and v.documentId = :documentId
            """)
    int findMaximumVersionNumber(
            @Param("organisationId") UUID organisationId,
            @Param("documentId") UUID documentId);
}
