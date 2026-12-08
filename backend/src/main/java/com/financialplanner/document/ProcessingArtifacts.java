package com.financialplanner.document;

import com.financialplanner.document.extraction.FactExtractionResult;
import com.financialplanner.document.extraction.FactValidationResult;
import com.financialplanner.document.parser.ParsedDocument;

public record ProcessingArtifacts(
        ParsedDocument parsedDocument,
        FactExtractionResult extractionResult,
        FactValidationResult validationResult,
        DocumentProcessingStatus finalStatus) {
}
