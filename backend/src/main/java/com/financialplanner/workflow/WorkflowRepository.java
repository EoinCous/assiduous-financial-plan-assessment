package com.financialplanner.workflow;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface WorkflowRepository extends Repository<Workflow, UUID> {

    <S extends Workflow> S save(S workflow);

    Optional<Workflow> findByIdAndOrganisationId(UUID id, UUID organisationId);

    List<Workflow> findAllByOrganisationId(UUID organisationId);
}
