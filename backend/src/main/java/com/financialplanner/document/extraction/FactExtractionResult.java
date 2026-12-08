package com.financialplanner.document.extraction;

import java.util.List;

public record FactExtractionResult(
        String provider,
        String model,
        String schemaVersion,
        String extractionMethod,
        String pipelineVersion,
        List<CandidateFact> candidates) {

    public FactExtractionResult {
        candidates = List.copyOf(candidates);
    }
}
