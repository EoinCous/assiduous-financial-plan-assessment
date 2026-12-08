package com.financialplanner.workflow;

/**
 * Aggregate state derived from stages, except for explicit cancellation.
 * COMPLETED means every stage is APPROVED or SKIPPED; SKIPPED does not unlock
 * dependent stages.
 */
public enum WorkflowStatus {
    BLOCKED,
    READY,
    IN_PROGRESS,
    AWAITING_REVIEW,
    NEEDS_CHANGES,
    COMPLETED,
    FAILED,
    CANCELLED
}
