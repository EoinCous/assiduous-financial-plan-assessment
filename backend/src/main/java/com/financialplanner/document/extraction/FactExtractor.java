package com.financialplanner.document.extraction;

public interface FactExtractor {

    FactExtractionResult extract(FactExtractionRequest request);
}
