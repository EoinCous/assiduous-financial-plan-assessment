package com.financialplanner.document;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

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

    @Modifying
    @Transactional
    @Query("""
            update DocumentVersion v set
              v.totalPages = :totalPages,
              v.parsedPages = :parsedPages,
              v.pagesWithoutText = :pagesWithoutText,
              v.pagesProcessedWithOcr = :pagesProcessedWithOcr,
              v.totalChunks = :totalChunks,
              v.processedChunks = :processedChunks,
              v.failedChunks = :failedChunks,
              v.factsGenerated = :factsGenerated,
              v.factsAccepted = :factsAccepted,
              v.factsRejected = :factsRejected,
              v.rejectionReasonsJson = :rejectionReasonsJson
            where v.organisationId = :organisationId
              and v.documentId = :documentId
              and v.id = :versionId
              and exists (
                  select d.id from Document d
                  where d.id = v.documentId
                    and d.organisationId = v.organisationId
                    and d.lifecycleStatus = com.financialplanner.document.DocumentLifecycleStatus.ACTIVE
              )
            """)
    int updateProcessingMetrics(
            @Param("organisationId") UUID organisationId,
            @Param("documentId") UUID documentId,
            @Param("versionId") UUID versionId,
            @Param("totalPages") int totalPages,
            @Param("parsedPages") int parsedPages,
            @Param("pagesWithoutText") int pagesWithoutText,
            @Param("pagesProcessedWithOcr") int pagesProcessedWithOcr,
            @Param("totalChunks") int totalChunks,
            @Param("processedChunks") int processedChunks,
            @Param("failedChunks") int failedChunks,
            @Param("factsGenerated") int factsGenerated,
            @Param("factsAccepted") int factsAccepted,
            @Param("factsRejected") int factsRejected,
            @Param("rejectionReasonsJson") String rejectionReasonsJson);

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
