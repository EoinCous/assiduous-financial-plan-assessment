package com.financialplanner.document.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface FactReviewHistoryRepository extends Repository<FactReviewHistory, UUID> {

    <S extends FactReviewHistory> S save(S history);

    List<FactReviewHistory> findAllByOrganisationIdAndDocumentVersionIdAndFactIdOrderByCreatedAtAsc(
            UUID organisationId, UUID documentVersionId, UUID factId);
}
