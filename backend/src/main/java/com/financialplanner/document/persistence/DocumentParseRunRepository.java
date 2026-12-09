package com.financialplanner.document.persistence;

import java.util.UUID;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface DocumentParseRunRepository extends Repository<DocumentParseRun, UUID> {

    <S extends DocumentParseRun> S save(S run);

    Optional<DocumentParseRun> findTopByOrganisationIdAndDocumentVersionIdOrderByCreatedAtDesc(
            UUID organisationId, UUID documentVersionId);
}
