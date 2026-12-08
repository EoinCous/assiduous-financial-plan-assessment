package com.financialplanner.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorkflowTransitionServiceTest {

    private final WorkflowTransitionService transitionService = new WorkflowTransitionService();
    private Workflow workflow;
    private List<WorkflowStage> stages;

    @BeforeEach
    void setUp() {
        workflow = Workflow.create(UUID.randomUUID(), "Quarterly plan", UUID.randomUUID());
        stages = WorkflowStage.initialStages(workflow);
    }

    @Test
    void approvedStagesReleaseTheNextStageAndCompleteTheWorkflow() {
        assertThat(workflow.getStatus()).isEqualTo(WorkflowStatus.READY);
        assertThat(stages).extracting(WorkflowStage::getStatus)
                .containsExactly(
                        WorkflowStageStatus.READY,
                        WorkflowStageStatus.BLOCKED,
                        WorkflowStageStatus.BLOCKED,
                        WorkflowStageStatus.BLOCKED,
                        WorkflowStageStatus.BLOCKED);

        for (int index = 0; index < stages.size(); index++) {
            WorkflowStage stage = stages.get(index);
            transition(stage, WorkflowStageStatus.IN_PROGRESS);
            assertThat(transition(stage, WorkflowStageStatus.AWAITING_REVIEW))
                    .isEqualTo(WorkflowStatus.AWAITING_REVIEW);
            assertThat(stage.getStatus()).isEqualTo(WorkflowStageStatus.AWAITING_REVIEW);
            assertThat(workflow.getStatus()).isNotEqualTo(WorkflowStatus.COMPLETED);

            WorkflowStatus status = transition(stage, WorkflowStageStatus.APPROVED);
            if (index < stages.size() - 1) {
                assertThat(status).isEqualTo(WorkflowStatus.READY);
                assertThat(stages.get(index + 1).getStatus()).isEqualTo(WorkflowStageStatus.READY);
            } else {
                assertThat(status).isEqualTo(WorkflowStatus.COMPLETED);
            }
        }
    }

    @Test
    void laterStagesCannotStartOrBecomeReadyBeforeEarlierStagesAreApproved() {
        WorkflowStage assumptions = stages.get(1);

        assertThatThrownBy(() -> transition(assumptions, WorkflowStageStatus.READY))
                .isInstanceOf(InvalidWorkflowTransitionException.class);
        assertThatThrownBy(() -> transition(assumptions, WorkflowStageStatus.IN_PROGRESS))
                .isInstanceOf(InvalidWorkflowTransitionException.class);
        assertThat(assumptions.getStatus()).isEqualTo(WorkflowStageStatus.BLOCKED);
    }

    @Test
    void awaitingReviewRequiresAnExplicitApprovalAndNeedsChangesCanBeRevised() {
        WorkflowStage firstStage = stages.get(0);
        transition(firstStage, WorkflowStageStatus.IN_PROGRESS);
        transition(firstStage, WorkflowStageStatus.AWAITING_REVIEW);

        assertThat(workflow.getStatus()).isEqualTo(WorkflowStatus.AWAITING_REVIEW);
        assertThatThrownBy(() -> transition(firstStage, WorkflowStageStatus.READY))
                .isInstanceOf(InvalidWorkflowTransitionException.class);

        transition(firstStage, WorkflowStageStatus.NEEDS_CHANGES);
        assertThat(workflow.getStatus()).isEqualTo(WorkflowStatus.NEEDS_CHANGES);
        assertThat(transition(firstStage, WorkflowStageStatus.READY)).isEqualTo(WorkflowStatus.READY);
        assertThat(transition(firstStage, WorkflowStageStatus.IN_PROGRESS))
                .isEqualTo(WorkflowStatus.IN_PROGRESS);
    }

    @Test
    void failedStageDoesNotAdvanceAndCanOnlyResumeThroughAnExplicitRetry() {
        WorkflowStage firstStage = stages.get(0);
        transition(firstStage, WorkflowStageStatus.IN_PROGRESS);

        assertThat(transition(firstStage, WorkflowStageStatus.FAILED)).isEqualTo(WorkflowStatus.FAILED);
        assertThat(stages.get(1).getStatus()).isEqualTo(WorkflowStageStatus.BLOCKED);

        assertThat(transition(firstStage, WorkflowStageStatus.READY)).isEqualTo(WorkflowStatus.READY);
        assertThat(stages.get(1).getStatus()).isEqualTo(WorkflowStageStatus.BLOCKED);
    }

    @Test
    void rejectsTransitionsFromTerminalStageStatesAndSupportsWorkflowCancellation() {
        WorkflowStage firstStage = stages.get(0);
        transition(firstStage, WorkflowStageStatus.SKIPPED);
        assertThat(workflow.getStatus()).isEqualTo(WorkflowStatus.BLOCKED);
        assertThatThrownBy(() -> transition(firstStage, WorkflowStageStatus.READY))
                .isInstanceOf(InvalidWorkflowTransitionException.class);

        assertThat(transitionService.cancel(workflow)).isEqualTo(WorkflowStatus.CANCELLED);
        assertThatThrownBy(() -> transition(stages.get(1), WorkflowStageStatus.READY))
                .isInstanceOf(InvalidWorkflowTransitionException.class);
    }

    private WorkflowStatus transition(WorkflowStage stage, WorkflowStageStatus target) {
        return transitionService.transitionStage(workflow, stages, stage.getId(), target);
    }
}
