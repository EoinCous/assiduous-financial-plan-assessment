package com.financialplanner.document.extraction;

public record FactValidationFailure(
        int candidateIndex, String fieldName, String errorCode, String safeMessage) {
}
