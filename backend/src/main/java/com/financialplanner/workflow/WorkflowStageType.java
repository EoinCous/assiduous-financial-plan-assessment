package com.financialplanner.workflow;

import java.util.Arrays;
import java.util.List;

public enum WorkflowStageType {
    DOCUMENT_INGESTION,
    ASSUMPTIONS,
    HISTORICAL_FINANCIALS,
    FORECAST,
    REPORTING;

    public int sequenceOrder() {
        return ordinal() + 1;
    }

    public List<WorkflowStageType> prerequisites() {
        return Arrays.stream(values())
                .limit(ordinal())
                .toList();
    }
}
