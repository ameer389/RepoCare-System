package com.repocare.backend.report.structured;

import com.repocare.backend.firebase.document.ValueComparator;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class RawNumericValueParser {

    private static final Pattern NUMERIC_PATTERN = Pattern.compile("^(?<comp><=|>=|<|>)?\\s*(?<value>[+-]?(?:\\d+|\\d{1,3}(?:,\\d{3})+)(?:\\.\\d+)?)$");

    Optional<ParsedNumericValue> parse(String rawValueText, ValueComparator comparatorEvidence) {
        if (rawValueText == null || rawValueText.isBlank()) {
            return Optional.empty();
        }
        String candidate = rawValueText.trim();
        if (candidate.matches(".*\\d,\\d{1,2}(?:\\D|$).*")) {
            return Optional.empty();
        }
        Matcher matcher = NUMERIC_PATTERN.matcher(candidate);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String textualComparator = matcher.group("comp");
        ValueComparator parsedComparator = comparator(textualComparator);
        if (textualComparator == null && comparatorEvidence != null) {
            parsedComparator = comparatorEvidence;
        } else if (comparatorEvidence != null && parsedComparator != comparatorEvidence) {
            return Optional.empty();
        }
        String numeric = matcher.group("value").replace(",", "");
        BigDecimal value;
        try {
            value = new BigDecimal(numeric);
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
        // No v1 analyte can be negative; a leading dash is a separator or OCR noise (shared/domain/medical-reports.md,
        // Numeric Value Validation). Rejected input leaves the biomarker null, with no flag.
        if (value.signum() < 0) {
            return Optional.empty();
        }
        return Optional.of(new ParsedNumericValue(value, parsedComparator));
    }

    private ValueComparator comparator(String value) {
        return switch (value == null ? "" : value) {
            case "<" -> ValueComparator.LT;
            case "<=" -> ValueComparator.LTE;
            case ">" -> ValueComparator.GT;
            case ">=" -> ValueComparator.GTE;
            default -> ValueComparator.EQ;
        };
    }
}
