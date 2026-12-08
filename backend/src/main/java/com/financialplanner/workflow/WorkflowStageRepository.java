package com.financialplanner.workflow;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface WorkflowStageRepository extends Repository<WorkflowStage, UUID> {

    <S extends WorkflowStage> S save(S stage);

    <S extends WorkflowStage> List<S> saveAll(Iterable<S> stages);

    Optional<WorkflowStage> findByIdAndOrganisationIdAndWorkflowId(
            UUID id,
            UUID organisationId,
            UUID workflowId);

    List<WorkflowStage> findAllByOrganisationIdAndWorkflowIdOrderBySequenceOrderAsc(
            UUID organisationId,
            UUID workflowId);
}
