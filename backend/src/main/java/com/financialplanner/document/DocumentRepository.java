package com.financialplanner.document;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface DocumentRepository extends Repository<Document, UUID> {

    <S extends Document> S save(S document);

    Optional<Document> findByIdAndOrganisationId(UUID id, UUID organisationId);

    List<Document> findAllByOrganisationIdOrderByUpdatedAtDesc(UUID organisationId);

    List<Document> findAllByOrganisationIdAndWorkflowIdOrderByUpdatedAtDesc(
            UUID organisationId, UUID workflowId);
}
