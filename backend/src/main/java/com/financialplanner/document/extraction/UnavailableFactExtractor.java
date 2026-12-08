package com.financialplanner.document.extraction;

public class UnavailableFactExtractor implements FactExtractor {

    @Override
    public FactExtractionResult extract(FactExtractionRequest request) {
        throw new FactExtractionException(
                "FACT_EXTRACTOR_UNAVAILABLE",
                "Fact extraction is not configured for this deployment.",
                false);
    }
}
