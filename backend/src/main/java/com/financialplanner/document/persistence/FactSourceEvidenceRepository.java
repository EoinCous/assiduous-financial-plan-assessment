package com.financialplanner.document.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface FactSourceEvidenceRepository extends Repository<FactSourceEvidence, UUID> {

    <S extends FactSourceEvidence> List<S> saveAll(Iterable<S> evidence);

    List<FactSourceEvidence> findAllByOrganisationIdAndDocumentVersionIdAndFactIdOrderByCreatedAtAsc(
            UUID organisationId, UUID documentVersionId, UUID factId);

    boolean existsByOrganisationIdAndDocumentVersionIdAndFactIdAndSourceFragmentIdAndEvidenceQuote(
            UUID organisationId,
            UUID documentVersionId,
            UUID factId,
            UUID sourceFragmentId,
            String evidenceQuote);
}
