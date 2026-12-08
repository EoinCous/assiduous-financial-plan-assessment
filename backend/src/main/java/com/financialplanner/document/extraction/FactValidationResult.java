package com.financialplanner.document.extraction;

import java.util.List;

public record FactValidationResult(
        List<ValidatedFact> validFacts, List<FactValidationFailure> failures) {

    public FactValidationResult {
        validFacts = List.copyOf(validFacts);
        failures = List.copyOf(failures);
    }
}
