package com.financialplanner.workflow;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class WorkflowTransitionService {

    private static final Map<WorkflowStageStatus, Set<WorkflowStageStatus>> ALLOWED_TRANSITIONS =
            allowedTransitions();

    public WorkflowStatus transitionStage(
            Workflow workflow,
            List<WorkflowStage> stages,
            UUID stageId,
            WorkflowStageStatus targetStatus) {
        validateWorkflowAndStages(workflow, stages);
        if (workflow.getStatus() == WorkflowStatus.COMPLETED
                || workflow.getStatus() == WorkflowStatus.CANCELLED) {
            throw new InvalidWorkflowTransitionException(
                    "A completed or cancelled workflow cannot change stages.");
        }

        WorkflowStage stage = stages.stream()
                .filter(candidate -> candidate.getId().equals(stageId))
                .findFirst()
                .orElseThrow(() -> new InvalidWorkflowTransitionException(
                        "The stage does not belong to this workflow."));

        Set<WorkflowStageStatus> allowed = ALLOWED_TRANSITIONS.get(stage.getStatus());
        if (targetStatus == null || !allowed.contains(targetStatus)) {
            throw new InvalidWorkflowTransitionException(
                    "The requested workflow-stage transition is not allowed.");
        }

        if (targetStatus == WorkflowStageStatus.READY
                && !prerequisitesApproved(stage, stages)) {
            throw new InvalidWorkflowTransitionException(
                    "A stage can become ready only after all earlier stages are approved.");
        }

        stage.changeStatus(targetStatus);
        releaseReadyStages(stages);
        WorkflowStatus workflowStatus = calculateWorkflowStatus(stages);
        workflow.changeStatus(workflowStatus);
        return workflowStatus;
    }

    public WorkflowStatus cancel(Workflow workflow) {
        if (workflow.getStatus() == WorkflowStatus.COMPLETED
                || workflow.getStatus() == WorkflowStatus.CANCELLED) {
            throw new InvalidWorkflowTransitionException(
                    "A completed or cancelled workflow cannot be cancelled.");
        }
        workflow.changeStatus(WorkflowStatus.CANCELLED);
        return WorkflowStatus.CANCELLED;
    }

    private void validateWorkflowAndStages(Workflow workflow, List<WorkflowStage> stages) {
        if (workflow == null || stages == null || stages.size() != WorkflowStageType.values().length) {
            throw new InvalidWorkflowTransitionException(
                    "The workflow must include each configured stage exactly once.");
        }

        EnumSet<WorkflowStageType> foundTypes = EnumSet.noneOf(WorkflowStageType.class);
        for (WorkflowStage stage : stages) {
            if (!workflow.getId().equals(stage.getWorkflowId())
                    || !workflow.getOrganisationId().equals(stage.getOrganisationId())
                    || !foundTypes.add(stage.getStageType())
                    || stage.getSequenceOrder() != stage.getStageType().sequenceOrder()) {
                throw new InvalidWorkflowTransitionException(
                        "Workflow stages must have unique types and match the workflow tenant and order.");
            }
        }
    }

    private boolean prerequisitesApproved(WorkflowStage stage, List<WorkflowStage> stages) {
        return stage.getStageType().prerequisites().stream()
                .allMatch(prerequisite -> stages.stream()
                        .anyMatch(candidate -> candidate.getStageType() == prerequisite
                                && candidate.getStatus() == WorkflowStageStatus.APPROVED));
    }

    private void releaseReadyStages(List<WorkflowStage> stages) {
        stages.stream()
                .filter(stage -> stage.getStatus() == WorkflowStageStatus.BLOCKED)
                .filter(stage -> prerequisitesApproved(stage, stages))
                .forEach(stage -> stage.changeStatus(WorkflowStageStatus.READY));
    }

    private WorkflowStatus calculateWorkflowStatus(List<WorkflowStage> stages) {
        if (stages.stream().anyMatch(stage -> stage.getStatus() == WorkflowStageStatus.FAILED)) {
            return WorkflowStatus.FAILED;
        }
        if (stages.stream().anyMatch(stage -> stage.getStatus() == WorkflowStageStatus.NEEDS_CHANGES)) {
            return WorkflowStatus.NEEDS_CHANGES;
        }
        if (stages.stream().anyMatch(stage -> stage.getStatus() == WorkflowStageStatus.AWAITING_REVIEW)) {
            return WorkflowStatus.AWAITING_REVIEW;
        }
        if (stages.stream().anyMatch(stage -> stage.getStatus() == WorkflowStageStatus.IN_PROGRESS)) {
            return WorkflowStatus.IN_PROGRESS;
        }
        if (stages.stream().allMatch(stage -> stage.getStatus() == WorkflowStageStatus.APPROVED
                || stage.getStatus() == WorkflowStageStatus.SKIPPED)) {
            return WorkflowStatus.COMPLETED;
        }
        if (stages.stream().anyMatch(stage -> stage.getStatus() == WorkflowStageStatus.READY)) {
            return WorkflowStatus.READY;
        }
        return WorkflowStatus.BLOCKED;
    }

    private static Map<WorkflowStageStatus, Set<WorkflowStageStatus>> allowedTransitions() {
        Map<WorkflowStageStatus, Set<WorkflowStageStatus>> transitions =
                new EnumMap<>(WorkflowStageStatus.class);
        transitions.put(WorkflowStageStatus.BLOCKED, EnumSet.of(WorkflowStageStatus.READY));
        transitions.put(
                WorkflowStageStatus.READY,
                EnumSet.of(WorkflowStageStatus.IN_PROGRESS, WorkflowStageStatus.SKIPPED));
        transitions.put(
                WorkflowStageStatus.IN_PROGRESS,
                EnumSet.of(
                        WorkflowStageStatus.AWAITING_REVIEW,
                        WorkflowStageStatus.FAILED,
                        WorkflowStageStatus.SKIPPED));
        transitions.put(
                WorkflowStageStatus.AWAITING_REVIEW,
                EnumSet.of(WorkflowStageStatus.APPROVED, WorkflowStageStatus.NEEDS_CHANGES));
        transitions.put(WorkflowStageStatus.NEEDS_CHANGES, EnumSet.of(WorkflowStageStatus.READY));
        transitions.put(WorkflowStageStatus.FAILED, EnumSet.of(WorkflowStageStatus.READY));
        transitions.put(WorkflowStageStatus.APPROVED, EnumSet.noneOf(WorkflowStageStatus.class));
        transitions.put(WorkflowStageStatus.SKIPPED, EnumSet.noneOf(WorkflowStageStatus.class));
        return Map.copyOf(transitions);
    }
}
