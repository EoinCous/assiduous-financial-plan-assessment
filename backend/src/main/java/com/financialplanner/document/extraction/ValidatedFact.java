package com.financialplanner.document.extraction;

import java.time.LocalDate;
import java.util.UUID;

public record ValidatedFact(
        CandidateFact candidate,
        UUID sourceFragmentId,
        LocalDate periodStart,
        LocalDate periodEnd) {
}
