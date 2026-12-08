package com.financialplanner.document.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface DocumentSourceFragmentRepository
        extends Repository<DocumentSourceFragment, UUID> {

    <S extends DocumentSourceFragment> List<S> saveAll(Iterable<S> fragments);

    List<DocumentSourceFragment> findAllByOrganisationIdAndDocumentVersionIdOrderByOrdinalAsc(
            UUID organisationId, UUID documentVersionId);

    Optional<DocumentSourceFragment> findByOrganisationIdAndDocumentVersionIdAndId(
            UUID organisationId, UUID documentVersionId, UUID id);
}
