package com.financialplanner.workflow;

public enum WorkflowStageStatus {
    BLOCKED,
    READY,
    IN_PROGRESS,
    AWAITING_REVIEW,
    APPROVED,
    NEEDS_CHANGES,
    FAILED,
    SKIPPED
}
