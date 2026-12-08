package com.financialplanner.workflow;

import com.financialplanner.organisation.OrganisationAuthorizationService;
import com.financialplanner.organisation.OrganisationPermission;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkflowApplicationService {

    private final WorkflowRepository workflowRepository;
    private final WorkflowStageRepository stageRepository;
    private final WorkflowTransitionService transitionService;
    private final OrganisationAuthorizationService organisationAuthorizationService;

    public WorkflowApplicationService(
            WorkflowRepository workflowRepository,
            WorkflowStageRepository stageRepository,
            WorkflowTransitionService transitionService,
            OrganisationAuthorizationService organisationAuthorizationService) {
        this.workflowRepository = workflowRepository;
        this.stageRepository = stageRepository;
        this.transitionService = transitionService;
        this.organisationAuthorizationService = organisationAuthorizationService;
    }

    @Transactional
    public Workflow createWorkflow(UUID organisationId, UUID authenticatedUserId, String name) {
        organisationAuthorizationService.requirePermission(
                authenticatedUserId,
                organisationId,
                OrganisationPermission.ANALYSE);
        Workflow workflow = workflowRepository.save(
                Workflow.create(organisationId, name, authenticatedUserId));
        stageRepository.saveAll(WorkflowStage.initialStages(workflow));
        return workflow;
    }

    @Transactional
    public WorkflowStatus transitionStage(
            UUID organisationId,
            UUID authenticatedUserId,
            UUID workflowId,
            UUID stageId,
            WorkflowStageStatus targetStatus) {
        organisationAuthorizationService.requirePermission(
                authenticatedUserId,
                organisationId,
                OrganisationPermission.ANALYSE);
        Workflow workflow = workflowRepository.findByIdAndOrganisationId(workflowId, organisationId)
                .orElseThrow(WorkflowNotFoundException::new);
        List<WorkflowStage> stages = stageRepository
                .findAllByOrganisationIdAndWorkflowIdOrderBySequenceOrderAsc(organisationId, workflowId);
        return transitionService.transitionStage(workflow, stages, stageId, targetStatus);
    }

    @Transactional
    public WorkflowStatus cancel(
            UUID organisationId,
            UUID authenticatedUserId,
            UUID workflowId) {
        organisationAuthorizationService.requirePermission(
                authenticatedUserId,
                organisationId,
                OrganisationPermission.ANALYSE);
        Workflow workflow = workflowRepository.findByIdAndOrganisationId(workflowId, organisationId)
                .orElseThrow(WorkflowNotFoundException::new);
        return transitionService.cancel(workflow);
    }
}
