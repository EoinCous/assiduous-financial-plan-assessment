package com.financialplanner.document.extraction;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ValidatedFact(
        CandidateFact candidate,
        UUID sourceFragmentId,
        LocalDate periodStart,
        LocalDate periodEnd,
        List<FactEvidence> evidence) {

    public ValidatedFact {
        evidence = List.copyOf(evidence);
    }

    public ValidatedFact(
            CandidateFact candidate,
            UUID sourceFragmentId,
            LocalDate periodStart,
            LocalDate periodEnd) {
        this(
                candidate,
                sourceFragmentId,
                periodStart,
                periodEnd,
                List.of(new FactEvidence(sourceFragmentId, candidate.evidenceQuote())));
    }
}
