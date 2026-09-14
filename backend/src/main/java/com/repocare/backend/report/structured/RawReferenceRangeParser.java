package com.repocare.backend.report.structured;

import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.report.rules.BiologicalSex;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.rules.ReferenceRange;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class RawReferenceRangeParser {

    private static final String NUMBER = "[+-]?(?:\\d+|\\d{1,3}(?:,\\d{3})+)(?:\\.\\d+)?";
    private static final Pattern RANGE_PATTERN = Pattern.compile("^(?:ref(?:erence)?|range|normal|expected)?\\s*(?<min>" + NUMBER + ")\\s*[-]\\s*(?<max>" + NUMBER + ")$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ONE_SIDED_PATTERN = Pattern.compile("^(?:ref(?:erence)?|range|normal|expected)?\\s*(?<op><=|>=|<|>)\\s*(?<value>" + NUMBER + ")$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UP_TO_PATTERN = Pattern.compile("^up\\s+to\\s+(?<value>" + NUMBER + ")$",
            Pattern.CASE_INSENSITIVE);
    private static final String SIMPLE_REFERENCE = "(?:(?:<=|>=|<|>)\\s*" + NUMBER + "|" + NUMBER + "\\s*[-]\\s*" + NUMBER + ")";
    private static final Pattern DEMOGRAPHIC_PATTERN = Pattern.compile("^\\s*male\\s*:\\s*(?<male>" + SIMPLE_REFERENCE + ")\\s*,\\s*female\\s*:\\s*(?<female>" + SIMPLE_REFERENCE + ")\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TRAILING_PARENTHETICAL_ANNOTATION = Pattern.compile("^(?<reference>.+?)\\s*\\((?<annotation>[^()]*)\\)\\s*$");

    Optional<ReferenceRange> parse(String rawReferenceRangeText, String inheritedUnit) {
        return parseSimple(rawReferenceRangeText, inheritedUnit);
    }

    Optional<ReferenceRange> parse(String rawReferenceRangeText, String inheritedUnit, DemographicContext demographics) {
        Optional<ReferenceRange> demographicReference = parseDemographic(rawReferenceRangeText, inheritedUnit, demographics);
        if (demographicReference.isPresent()) {
            return demographicReference;
        }
        if (isDemographicReference(rawReferenceRangeText)) {
            return Optional.empty();
        }
        return parseSimple(rawReferenceRangeText, inheritedUnit);
    }

    private Optional<ReferenceRange> parseSimple(String rawReferenceRangeText, String inheritedUnit) {
        if (rawReferenceRangeText == null || rawReferenceRangeText.isBlank()) {
            return Optional.empty();
        }
        String candidate = rawReferenceRangeText.trim()
                .replace('\u2010', '-')
                .replace('\u2011', '-')
                .replace('\u2012', '-')
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replace('\u2212', '-');
        candidate = stripSafeTrailingAnnotation(candidate);
        if (candidate.matches(".*\\d,\\d{1,2}(?:\\D|$).*")) {
            return Optional.empty();
        }
        Matcher range = RANGE_PATTERN.matcher(candidate);
        if (range.matches()) {
            BigDecimal minimum = decimal(range.group("min"));
            BigDecimal maximum = decimal(range.group("max"));
            if (minimum == null || maximum == null) {
                return Optional.empty();
            }
            return Optional.of(new ReferenceRange(
                    minimum,
                    maximum,
                    ReferenceRule.RANGE,
                    ReferenceSource.REPORT,
                    blankToNull(inheritedUnit),
                    rawReferenceRangeText,
                    null,
                    null));
        }
        Matcher oneSided = ONE_SIDED_PATTERN.matcher(candidate);
        if (oneSided.matches()) {
            BigDecimal value = decimal(oneSided.group("value"));
            if (value == null) {
                return Optional.empty();
            }
            return Optional.of(oneSidedRange(oneSided.group("op"), value, inheritedUnit, rawReferenceRangeText));
        }
        Matcher upTo = UP_TO_PATTERN.matcher(candidate);
        if (!upTo.matches()) {
            return Optional.empty();
        }
        BigDecimal value = decimal(upTo.group("value"));
        return value == null
                ? Optional.empty()
                : Optional.of(oneSidedRange("<=", value, inheritedUnit, rawReferenceRangeText));
    }

    private Optional<ReferenceRange> parseDemographic(String rawReferenceRangeText, String inheritedUnit, DemographicContext demographics) {
        if (rawReferenceRangeText == null || rawReferenceRangeText.isBlank() || demographics == null || demographics.sex() == null) {
            return Optional.empty();
        }
        Matcher matcher = DEMOGRAPHIC_PATTERN.matcher(rawReferenceRangeText.trim());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String branch = demographics.sex() == BiologicalSex.MALE ? matcher.group("male") : matcher.group("female");
        return parseSimple(branch, inheritedUnit)
                .map(reference -> new ReferenceRange(
                        reference.minimum(),
                        reference.maximum(),
                        reference.rule(),
                        reference.source(),
                        reference.unit(),
                        rawReferenceRangeText,
                        null,
                        null));
    }

    private boolean isDemographicReference(String rawReferenceRangeText) {
        if (rawReferenceRangeText == null) {
            return false;
        }
        String normalized = rawReferenceRangeText.toLowerCase();
        return normalized.contains("male") || normalized.contains("female");
    }

    private ReferenceRange oneSidedRange(String operator, BigDecimal value, String inheritedUnit, String rawRange) {
        return switch (operator) {
            case "<" -> new ReferenceRange(null, value, ReferenceRule.LT, ReferenceSource.REPORT, blankToNull(inheritedUnit), rawRange, null, null);
            case "<=" -> new ReferenceRange(null, value, ReferenceRule.LTE, ReferenceSource.REPORT, blankToNull(inheritedUnit), rawRange, null, null);
            case ">" -> new ReferenceRange(value, null, ReferenceRule.GT, ReferenceSource.REPORT, blankToNull(inheritedUnit), rawRange, null, null);
            case ">=" -> new ReferenceRange(value, null, ReferenceRule.GTE, ReferenceSource.REPORT, blankToNull(inheritedUnit), rawRange, null, null);
            default -> throw new IllegalStateException("Unsupported reference operator.");
        };
    }

    private String stripSafeTrailingAnnotation(String candidate) {
        Matcher annotation = TRAILING_PARENTHETICAL_ANNOTATION.matcher(candidate);
        if (!annotation.matches()) {
            return candidate;
        }
        String annotationText = annotation.group("annotation");
        if (annotationText.matches(".*(?:\\d|<|>).*")) {
            return candidate;
        }
        return annotation.group("reference").trim();
    }

    private BigDecimal decimal(String value) {
        try {
            return new BigDecimal(value.replace(",", ""));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
