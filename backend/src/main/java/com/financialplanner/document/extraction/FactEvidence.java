package com.financialplanner.document.extraction;

import java.util.UUID;

public record FactEvidence(UUID sourceFragmentId, String evidenceQuote) {
}
