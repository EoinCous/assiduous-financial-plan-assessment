package com.financialplanner.document.extraction;

import com.financialplanner.document.parser.SourceFragment;
import java.text.Normalizer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class FactSchemaValidator {

    public FactValidationResult validate(
            FactExtractionResult result,
            String expectedSchemaVersion,
            List<SourceFragment> fragments) {
        Map<UUID, SourceFragment> byId = new HashMap<>();
        fragments.forEach(fragment -> byId.put(fragment.id(), fragment));
        List<ValidatedFact> valid = new ArrayList<>();
        List<FactValidationFailure> failures = new ArrayList<>();
        if (!expectedSchemaVersion.equals(result.schemaVersion())) {
            failures.add(new FactValidationFailure(
                    0, "schemaVersion", "SCHEMA_VERSION_MISMATCH",
                    "The extractor returned a different fact schema version."));
            return new FactValidationResult(valid, failures);
        }

        for (int index = 0; index < result.candidates().size(); index++) {
            CandidateFact candidate = result.candidates().get(index);
            int failureCountBeforeCandidate = failures.size();
            validateCandidate(index, candidate, byId, failures);
            if (failures.size() == failureCountBeforeCandidate) {
                valid.add(new ValidatedFact(
                        candidate,
                        UUID.fromString(candidate.sourceFragmentId()),
                        parseOptionalDate(candidate.periodStart()),
                        parseOptionalDate(candidate.periodEnd()),
                        List.of(new FactEvidence(
                                UUID.fromString(candidate.sourceFragmentId()), candidate.evidenceQuote()))));
            }
        }
        return new FactValidationResult(valid, failures);
    }

    private void validateCandidate(
            int index,
            CandidateFact candidate,
            Map<UUID, SourceFragment> fragments,
            List<FactValidationFailure> failures) {
        if (candidate == null) {
            failure(failures, index, "candidate", "INVALID_CANDIDATE", "The candidate fact is missing.");
            return;
        }
        if (candidate.factName() == null
                || !candidate.factName().matches("[A-Za-z][A-Za-z0-9_.-]{0,127}")) {
            failure(failures, index, "factName", "INVALID_FACT_NAME", "The fact name is invalid.");
        }
        if (candidate.valueType() == null || candidate.value() == null
                || !valueMatches(candidate.valueType(), candidate.value())) {
            failure(failures, index, "value", "INVALID_FACT_VALUE", "The fact value does not match its type.");
        }
        if (candidate.currency() != null
                && !candidate.currency().matches("[A-Z]{3}")) {
            failure(failures, index, "currency", "INVALID_CURRENCY", "The currency code is invalid.");
        }
        validateLength(index, "unit", candidate.unit(), 64, failures);
        validateLength(index, "scale", candidate.scale(), 32, failures);
        validateLength(index, "periodLabel", candidate.periodLabel(), 128, failures);
        validateLength(index, "entityScope", candidate.entityScope(), 255, failures);
        if (candidate.category() == null || !candidate.category().matches(
                "COMPANY_INFORMATION|FINANCIAL_PERFORMANCE|BALANCE_SHEET|CASH_FLOW|OPERATIONS|COSTS|MANAGEMENT_COMMENTARY|OTHER")) {
            failure(failures, index, "category", "INVALID_FACT_CATEGORY", "The fact category is invalid.");
        }
        if (candidate.factType() == null
                || !candidate.factType().matches("REPORTED|CALCULATED|MANAGEMENT_STATED")) {
            failure(failures, index, "factType", "INVALID_FACT_TYPE", "The fact type is invalid.");
        }
        if (candidate.confidence() != null
                && (!Double.isFinite(candidate.confidence())
                        || candidate.confidence() < 0
                        || candidate.confidence() > 1
                        || BigDecimal.valueOf(candidate.confidence()).scale() > 6)) {
            failure(failures, index, "confidence", "INVALID_CONFIDENCE",
                    "The confidence must be between zero and one.");
        }

        LocalDate start = validateDate(index, "periodStart", candidate.periodStart(), failures);
        LocalDate end = validateDate(index, "periodEnd", candidate.periodEnd(), failures);
        if (start != null && end != null && start.isAfter(end)) {
            failure(failures, index, "periodEnd", "INVALID_PERIOD",
                    "The period end must not precede the period start.");
        }

        UUID fragmentId = parseFragmentId(index, candidate.sourceFragmentId(), failures);
        SourceFragment fragment = fragmentId == null ? null : fragments.get(fragmentId);
        if (fragmentId != null && fragment == null) {
            failure(failures, index, "sourceFragmentId", "UNKNOWN_SOURCE_FRAGMENT",
                    "The fact references a fragment outside this document version.");
        }
        validateEvidence(index, candidate.evidenceQuote(), fragment, failures);
        validateValueSupport(index, candidate, failures);
    }

    private static boolean valueMatches(String valueType, com.fasterxml.jackson.databind.JsonNode value) {
        return switch (valueType) {
            case "NUMBER" -> value.isNumber();
            case "STRING" -> value.isTextual() && !value.asText().isBlank();
            case "BOOLEAN" -> value.isBoolean();
            default -> false;
        };
    }

    private static LocalDate validateDate(
            int index, String field, String value, List<FactValidationFailure> failures) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            failure(failures, index, field, "INVALID_PERIOD_DATE", "The period date must use ISO format.");
            return null;
        }
    }

    private static LocalDate parseOptionalDate(String value) {
        return value == null ? null : LocalDate.parse(value);
    }

    private static UUID parseFragmentId(
            int index, String value, List<FactValidationFailure> failures) {
        try {
            return UUID.fromString(value);
        } catch (RuntimeException exception) {
            failure(failures, index, "sourceFragmentId", "INVALID_SOURCE_FRAGMENT_ID",
                    "The source fragment reference is invalid.");
            return null;
        }
    }

    private static void validateEvidence(
            int index,
            String quote,
            SourceFragment fragment,
            List<FactValidationFailure> failures) {
        if (quote == null || quote.isBlank() || quote.length() > 5000) {
            failure(failures, index, "evidenceQuote", "INVALID_EVIDENCE_QUOTE",
                    "The evidence quote is missing or too long.");
            return;
        }
        if (fragment == null) {
            return;
        }
        if (!fragment.contentText().contains(quote)
                && !normalize(fragment.contentText()).contains(normalize(quote))) {
            failure(failures, index, "evidenceQuote", "EVIDENCE_NOT_IN_SOURCE",
                    "The evidence quote does not match the referenced source fragment.");
        }
    }

    private static void validateValueSupport(
            int index, CandidateFact candidate, List<FactValidationFailure> failures) {
        if (candidate.valueType() == null
                || candidate.value() == null
                || !valueMatches(candidate.valueType(), candidate.value())) {
            return;
        }
        String quote = normalize(candidate.evidenceQuote() == null ? "" : candidate.evidenceQuote())
                .toLowerCase(java.util.Locale.ROOT);
        boolean supported = switch (candidate.valueType()) {
            case "NUMBER" -> containsNumber(candidate.value().decimalValue(), quote);
            case "STRING" -> quote.contains(normalize(candidate.value().asText())
                    .toLowerCase(java.util.Locale.ROOT));
            case "BOOLEAN" -> quote.contains(candidate.value().asText().toLowerCase(java.util.Locale.ROOT));
            default -> false;
        };
        if (!supported) {
            failure(failures, index, "value", "VALUE_NOT_IN_EVIDENCE",
                    "The extracted value does not appear in the supporting source quote.");
        }
    }

    private static boolean containsNumber(BigDecimal value, String quote) {
        BigDecimal expected = value.stripTrailingZeros();
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("-?\\d+(?:[.,]\\d+)*")
                .matcher(quote);
        while (matcher.find()) {
            String token = matcher.group();
            if (token.contains(".")) {
                token = token.replace(",", "");
            } else if (token.matches("-?\\d{1,3}(,\\d{3})+")) {
                token = token.replace(",", "");
            } else {
                token = token.replace(',', '.');
            }
            try {
                if (new BigDecimal(token).compareTo(expected) == 0) {
                    return true;
                }
            } catch (NumberFormatException ignored) {
                // Skip malformed numeric runs; the parser still validates the full source quote.
            }
        }
        return false;
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).replaceAll("\\s+", " ").strip();
    }

    private static void validateLength(
            int index, String field, String value, int maximum, List<FactValidationFailure> failures) {
        if (value != null && value.length() > maximum) {
            failure(failures, index, field, "FIELD_TOO_LONG",
                    "The extracted field exceeds the schema limit.");
        }
    }

    private static void failure(
            List<FactValidationFailure> failures,
            int index,
            String field,
            String code,
            String message) {
        failures.add(new FactValidationFailure(index, field, code, message));
    }
}
