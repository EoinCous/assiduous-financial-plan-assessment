package com.financialplanner.workflow;

import com.financialplanner.document.Document;
import com.financialplanner.document.DocumentRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkflowDocumentStageUpdater {

    private final DocumentRepository documentRepository;
    private final WorkflowRepository workflowRepository;
    private final WorkflowStageRepository stageRepository;
    private final WorkflowTransitionService transitionService;

    public WorkflowDocumentStageUpdater(
            DocumentRepository documentRepository,
            WorkflowRepository workflowRepository,
            WorkflowStageRepository stageRepository,
            WorkflowTransitionService transitionService) {
        this.documentRepository = documentRepository;
        this.workflowRepository = workflowRepository;
        this.stageRepository = stageRepository;
        this.transitionService = transitionService;
    }

    @Transactional
    public void markProcessing(UUID organisationId, UUID documentId) {
        transition(organisationId, documentId, WorkflowStageStatus.IN_PROGRESS);
    }

    @Transactional
    public void markAwaitingReview(UUID organisationId, UUID documentId) {
        transition(organisationId, documentId, WorkflowStageStatus.AWAITING_REVIEW);
    }

    @Transactional
    public void markFailed(UUID organisationId, UUID documentId) {
        transition(organisationId, documentId, WorkflowStageStatus.FAILED);
    }

    private void transition(
            UUID organisationId, UUID documentId, WorkflowStageStatus target) {
        Document document = documentRepository.findByIdAndOrganisationId(documentId, organisationId)
                .orElseThrow(() -> new WorkflowNotFoundException());
        UUID workflowId = document.getWorkflowId();
        if (workflowId == null) {
            return;
        }
        Workflow workflow = workflowRepository.findByIdAndOrganisationId(workflowId, organisationId)
                .orElseThrow(WorkflowNotFoundException::new);
        List<WorkflowStage> stages =
                stageRepository.findAllByOrganisationIdAndWorkflowIdOrderBySequenceOrderAsc(
                        organisationId, workflowId);
        WorkflowStage stage = stages.stream()
                .filter(candidate -> candidate.getStageType() == WorkflowStageType.DOCUMENT_INGESTION)
                .findFirst()
                .orElseThrow(WorkflowNotFoundException::new);

        if (stage.getStatus() == target || stage.getStatus() == WorkflowStageStatus.AWAITING_REVIEW
                || stage.getStatus() == WorkflowStageStatus.APPROVED
                || stage.getStatus() == WorkflowStageStatus.SKIPPED) {
            return;
        }
        if (target == WorkflowStageStatus.IN_PROGRESS) {
            if (stage.getStatus() == WorkflowStageStatus.READY) {
                transitionService.transitionStage(workflow, stages, stage.getId(), target);
            } else if (stage.getStatus() == WorkflowStageStatus.FAILED
                    || stage.getStatus() == WorkflowStageStatus.NEEDS_CHANGES) {
                transitionService.transitionStage(
                        workflow, stages, stage.getId(), WorkflowStageStatus.READY);
                transitionService.transitionStage(
                        workflow, stages, stage.getId(), WorkflowStageStatus.IN_PROGRESS);
            }
        } else if (stage.getStatus() == WorkflowStageStatus.READY) {
            transitionService.transitionStage(
                    workflow, stages, stage.getId(), WorkflowStageStatus.IN_PROGRESS);
            transitionService.transitionStage(workflow, stages, stage.getId(), target);
        } else if (stage.getStatus() == WorkflowStageStatus.IN_PROGRESS) {
            transitionService.transitionStage(workflow, stages, stage.getId(), target);
        } else if (target == WorkflowStageStatus.FAILED
                && (stage.getStatus() == WorkflowStageStatus.NEEDS_CHANGES
                        || stage.getStatus() == WorkflowStageStatus.FAILED)) {
            if (stage.getStatus() == WorkflowStageStatus.NEEDS_CHANGES) {
                transitionService.transitionStage(
                        workflow, stages, stage.getId(), WorkflowStageStatus.READY);
                transitionService.transitionStage(
                        workflow, stages, stage.getId(), WorkflowStageStatus.IN_PROGRESS);
                transitionService.transitionStage(
                        workflow, stages, stage.getId(), WorkflowStageStatus.FAILED);
            }
        }
        workflowRepository.save(workflow);
        stageRepository.saveAll(stages);
    }
}
