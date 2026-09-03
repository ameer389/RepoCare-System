package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.BiomarkerDefinition;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ReportRowExtractor {

    private static final String NUMBER = "-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?";
    private static final Pattern VALUE_PATTERN = Pattern.compile("^(?:[:=]\\s*)?(?:(?<preflag>[hl])\\s+)?(?<comp><=|>=|<|>)?\\s*(?<value>" + NUMBER + ")(?:\\s+(?<tail>.*))?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FIRST_VALUE_PATTERN = Pattern.compile("(?<![\\p{Alnum}])(?<comp><=|>=|<|>)?\\s*(?<value>" + NUMBER + ")(?![\\p{Alnum}])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCE_PATTERN = Pattern.compile("(?i)(?:\\bref(?:erence)?\\b|\\brange\\b|\\bnormal\\b|\\bexpected\\b)?\\s*(?:<?\\s*" + NUMBER + "\\s*[-\\u2013]\\s*" + NUMBER + "|[<>]=?\\s*" + NUMBER + ")");
    private static final Pattern DEMOGRAPHIC_REFERENCE_START_PATTERN = Pattern.compile("(?i)\\b(?:male|female)\\s*:");
    private static final Pattern LAB_FLAG_PATTERN = Pattern.compile("(?i)(?:^|\\s)(?<flag>[HL])(?:\\s|$)");
    private static final Pattern BLOOD_GLUCOSE_VALUE_BEFORE_LABEL_PATTERN = Pattern.compile("^(?<value>" + NUMBER + ")(?<label>[\\p{Alpha}].*)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BLOOD_GLUCOSE_REFERENCE_THEN_UNIT_PATTERN = Pattern.compile("^(?<reference>(?:<?\\s*" + NUMBER + "\\s*[-\\u2013]\\s*" + NUMBER + "|[<>]=?\\s*" + NUMBER + "))\\s+(?<unit>mg/dl)\\b(?:\\s+.*)?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BLOOD_GLUCOSE_UNIT_THEN_REFERENCE_PATTERN = Pattern.compile("^(?<unit>mg\\s*%)\\s+(?<reference>(?:<?\\s*" + NUMBER + "\\s*[-\\u2013]\\s*" + NUMBER + "|[<>]=?\\s*" + NUMBER + "))\\s+mg\\s*%(?:\\s+.*)?$",
            Pattern.CASE_INSENSITIVE);
    private static final List<String> BLOOD_GLUCOSE_CONCENTRATION_CODES = List.of(
            "GLUCOSE_FASTING", "GLUCOSE_RANDOM", "GLUCOSE_UNSPECIFIED", "GLUCOSE_POSTPRANDIAL_2H");
    private static final List<String> NEGATIVE_SPECIMEN_TERMS = List.of("urine", "urinalysis", "csf", "cerebrospinal", "pleural", "ascitic", "synovial", "fluid");

    private final BiomarkerCatalog catalog;

    ReportRowExtractor(BiomarkerCatalog catalog) {
        this.catalog = catalog;
    }

    List<ParsedRow> extract(NormalizedDocument document, DetectedReportType panelType) {
        if (document == null || panelType == null) {
            return List.of();
        }
        List<AliasEntry> aliases = aliases(panelType);
        List<ParsedRow> rows = new ArrayList<>();
        for (NormalizedLine line : document.lines()) {
            matchLine(line, panelType, aliases).ifPresent(rows::add);
        }
        return List.copyOf(rows);
    }

    private Optional<ParsedRow> matchLine(NormalizedLine line, DetectedReportType panelType, List<AliasEntry> aliases) {
        String normalizedLine = normalizeForAlias(line.text());
        for (AliasEntry alias : aliases) {
            Optional<RowMatch> rowMatch = matchKnownAlias(normalizedLine, line.text(), panelType, alias);
            if (rowMatch.isPresent()) {
                RowMatch match = rowMatch.get();
                RawBiomarkerCandidate candidate = new RawBiomarkerCandidate(
                        panelType,
                        match.rawLabel(),
                        match.rawValue(),
                        match.comparator(),
                        match.unit(),
                        match.reference(),
                        match.labFlag(),
                        line.pageNumber(),
                        line.lineNumber(),
                        line.text());
                return Optional.of(new ParsedRow(line, alias.definition(), candidate, hasNegativeSpecimen(line.text())));
            }
        }
        return Optional.empty();
    }

    private Optional<RowMatch> matchKnownAlias(String normalizedLine, String lineText, DetectedReportType panelType, AliasEntry alias) {
        if (startsWithAlias(normalizedLine, alias.normalizedAlias())) {
            String remainder = normalizedLine.substring(alias.normalizedAlias().length()).trim();
            return matchRemainder(remainder, lineText, alias, null);
        }
        Optional<RowMatch> commaSuffixMatch = commaSuffixRemainder(normalizedLine, alias)
                .flatMap(remainder -> matchRemainder(remainder, lineText, alias, alias.originalAlias()));
        if (commaSuffixMatch.isPresent()) {
            return commaSuffixMatch;
        }
        if (panelType == DetectedReportType.BLOOD_GLUCOSE) {
            return bloodGlucoseValueBeforeLabel(normalizedLine, alias);
        }
        return Optional.empty();
    }

    private Optional<RowMatch> matchRemainder(String remainder, String lineText, AliasEntry alias, String rawLabelOverride) {
        Optional<RemainderMatch> prepared = prepareRemainder(remainder, alias.definition());
        if (prepared.isEmpty()) {
            return Optional.empty();
        }
        Matcher matcher = VALUE_PATTERN.matcher(prepared.get().remainder());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        ValueComparator comparator = comparator(matcher.group("comp"));
        String rawValue = prefix(matcher.group("comp")) + matcher.group("value");
        String preValueFlag = flag(matcher.group("preflag"));
        String tail = matcher.group("tail") == null ? "" : matcher.group("tail").trim();
        RawTail rawTail = splitTail(tail);
        if (!preValueFlag.isBlank() && !rawTail.labFlag().isBlank() && !preValueFlag.equals(rawTail.labFlag())) {
            return Optional.empty();
        }
        String labFlag = !preValueFlag.isBlank() ? preValueFlag : rawTail.labFlag();
        String rawLabel = rawLabelOverride == null ? prepared.get().rawLabelOverride() : rawLabelOverride;
        if (rawLabel == null) {
            rawLabel = rawLabel(lineText, rawValue, labFlag);
        }
        return Optional.of(new RowMatch(rawLabel, rawValue, comparator, rawTail.unit(), rawTail.reference(), labFlag));
    }

    private Optional<RemainderMatch> prepareRemainder(String remainder, BiomarkerDefinition definition) {
        Matcher direct = VALUE_PATTERN.matcher(remainder);
        if (direct.matches()) {
            return Optional.of(new RemainderMatch(remainder, null));
        }
        Matcher firstValue = FIRST_VALUE_PATTERN.matcher(remainder);
        if (!firstValue.find()) {
            return Optional.empty();
        }
        LabelPrefix prefix = stripTrailingFlag(remainder.substring(0, firstValue.start()).trim());
        if (!suffixAliasMatches(prefix.label(), definition)) {
            return Optional.empty();
        }
        String prepared = (prefix.labFlag().isBlank() ? "" : prefix.labFlag().toLowerCase(Locale.ROOT) + " ")
                + remainder.substring(firstValue.start()).trim();
        return Optional.of(new RemainderMatch(prepared, originalAliasForSuffix(prefix.label(), definition)));
    }

    private Optional<String> commaSuffixRemainder(String normalizedLine, AliasEntry alias) {
        Matcher firstValue = FIRST_VALUE_PATTERN.matcher(normalizedLine);
        if (!firstValue.find()) {
            return Optional.empty();
        }
        LabelPrefix prefix = stripTrailingFlag(normalizedLine.substring(0, firstValue.start()).trim());
        if (!suffixAliasMatches(prefix.label(), alias.definition())) {
            return Optional.empty();
        }
        if (!suffixAliases(prefix.label()).contains(alias.normalizedAlias())) {
            return Optional.empty();
        }
        return Optional.of((prefix.labFlag().isBlank() ? "" : prefix.labFlag().toLowerCase(Locale.ROOT) + " ")
                + normalizedLine.substring(firstValue.start()).trim());
    }

    private List<AliasEntry> aliases(DetectedReportType panelType) {
        List<AliasEntry> aliases = new ArrayList<>();
        for (BiomarkerDefinition definition : catalog.byPanel(panelType)) {
            for (String alias : definition.aliases()) {
                aliases.add(new AliasEntry(normalizeForAlias(alias), alias, definition));
            }
        }
        aliases.sort(Comparator.comparingInt((AliasEntry alias) -> alias.normalizedAlias().length()).reversed());
        return aliases;
    }

    private boolean startsWithAlias(String line, String alias) {
        if (!line.equals(alias) && !line.startsWith(alias + " ") && !line.startsWith(alias + ":") && !line.startsWith(alias + "=") && !line.startsWith(alias + ",")) {
            return false;
        }
        return line.length() > alias.length();
    }

    private String rawLabel(String lineText, String rawValue, String labFlag) {
        int valueIndex = lineText.indexOf(rawValue);
        if (valueIndex >= 0) {
            return stripTrailingLabFlag(lineText.substring(0, valueIndex), labFlag);
        }
        Matcher matcher = Pattern.compile("(<=|>=|<|>)?\\s*" + NUMBER).matcher(lineText);
        if (matcher.find()) {
            return stripTrailingLabFlag(lineText.substring(0, matcher.start()), labFlag);
        }
        return lineText.trim();
    }

    private String stripTrailingLabFlag(String value, String labFlag) {
        String label = value.replaceAll("[:=\\s]+$", "").trim();
        if (!labFlag.isBlank()) {
            label = label.replaceAll("(?i)(?:^|\\s)" + Pattern.quote(labFlag) + "$", "").trim();
        }
        return label;
    }

    private RawTail splitTail(String tail) {
        if (tail.isBlank()) {
            return new RawTail("", "", "");
        }
        String labFlag = "";
        Matcher flagMatcher = LAB_FLAG_PATTERN.matcher(tail);
        if (flagMatcher.find()) {
            labFlag = flagMatcher.group("flag").toUpperCase(Locale.ROOT);
            tail = (tail.substring(0, flagMatcher.start()) + " " + tail.substring(flagMatcher.end())).trim();
        }
        Matcher demographicReferenceMatcher = DEMOGRAPHIC_REFERENCE_START_PATTERN.matcher(tail);
        if (demographicReferenceMatcher.find()) {
            String unit = tail.substring(0, demographicReferenceMatcher.start()).trim();
            String reference = tail.substring(demographicReferenceMatcher.start()).trim();
            return new RawTail(unit, reference, labFlag);
        }
        Matcher referenceMatcher = REFERENCE_PATTERN.matcher(tail);
        if (referenceMatcher.find()) {
            String unit = tail.substring(0, referenceMatcher.start()).trim();
            String reference = tail.substring(referenceMatcher.start()).trim();
            return new RawTail(unit, reference, labFlag);
        }
        return new RawTail(tail, "", labFlag);
    }

    private Optional<RowMatch> bloodGlucoseValueBeforeLabel(String normalizedLine, AliasEntry alias) {
        if (!BLOOD_GLUCOSE_CONCENTRATION_CODES.contains(alias.definition().code())) {
            return Optional.empty();
        }
        Matcher matcher = BLOOD_GLUCOSE_VALUE_BEFORE_LABEL_PATTERN.matcher(normalizedLine);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String labelAndTail = matcher.group("label").trim();
        if (!startsWithAlias(labelAndTail, alias.normalizedAlias())) {
            return Optional.empty();
        }
        String tail = labelAndTail.substring(alias.normalizedAlias().length()).trim();
        return bloodGlucoseFlattenedTail(tail)
                .map(rawTail -> new RowMatch(
                        alias.originalAlias(),
                        matcher.group("value"),
                        ValueComparator.EQ,
                        rawTail.unit(),
                        rawTail.reference(),
                        ""));
    }

    private Optional<RawTail> bloodGlucoseFlattenedTail(String tail) {
        Matcher referenceThenUnit = BLOOD_GLUCOSE_REFERENCE_THEN_UNIT_PATTERN.matcher(tail);
        if (referenceThenUnit.matches()) {
            return Optional.of(new RawTail(referenceThenUnit.group("unit"), referenceThenUnit.group("reference"), ""));
        }
        Matcher unitThenReference = BLOOD_GLUCOSE_UNIT_THEN_REFERENCE_PATTERN.matcher(tail);
        if (unitThenReference.matches()) {
            return Optional.of(new RawTail(unitThenReference.group("unit"), unitThenReference.group("reference"), ""));
        }
        return Optional.empty();
    }

    static boolean hasNegativeSpecimen(String text) {
        String normalized = normalizeForAlias(text);
        return NEGATIVE_SPECIMEN_TERMS.stream().anyMatch(term -> normalized.contains(term));
    }

    static boolean hasBloodChemistryContext(NormalizedDocument document, NormalizedLine line) {
        String nearby = nearbyText(document, line, 2).toLowerCase(Locale.ROOT);
        return nearby.contains("blood")
                || nearby.contains("serum")
                || nearby.contains("plasma")
                || nearby.contains("chemistry")
                || nearby.contains("biochemistry");
    }

    static String normalizeForAlias(String value) {
        return MedicalReportTextNormalizer.normalizeLine(value)
                .replace('\u00b5', 'u')
                .replace('\u03bc', 'u')
                .replaceAll("\\s*([/:])\\s*", "$1")
                .replaceAll("\\s*-\\s*", "-")
                .replaceAll("[.,;]+$", "")
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    static String nearbyText(NormalizedDocument document, NormalizedLine line, int radius) {
        StringBuilder builder = new StringBuilder();
        for (NormalizedLine candidate : document.lines()) {
            if (candidate.pageNumber() == line.pageNumber()
                    && Math.abs(candidate.lineNumber() - line.lineNumber()) <= radius) {
                builder.append(candidate.text()).append(' ');
            }
        }
        return builder.toString();
    }

    private LabelPrefix stripTrailingFlag(String value) {
        Matcher matcher = Pattern.compile("(?i)(?:^|\\s)(?<flag>[HL])$").matcher(value);
        if (!matcher.find()) {
            return new LabelPrefix(value, "");
        }
        return new LabelPrefix(value.substring(0, matcher.start()).trim(), matcher.group("flag").toUpperCase(Locale.ROOT));
    }

    private boolean suffixAliasMatches(String prefix, BiomarkerDefinition definition) {
        List<String> suffixAliases = suffixAliases(prefix);
        if (suffixAliases.isEmpty()) {
            return false;
        }
        for (String alias : definition.aliases()) {
            if (suffixAliases.contains(normalizeForAlias(alias))) {
                return true;
            }
        }
        return false;
    }

    private List<String> suffixAliases(String value) {
        int comma = value.lastIndexOf(',');
        if (comma >= 0) {
            return List.of(value.substring(comma + 1).trim());
        }
        Matcher parenthesized = Pattern.compile("\\((?<aliases>[^()]*)\\)\\s*$").matcher(value);
        if (!parenthesized.find()) {
            return List.of();
        }
        List<String> aliases = new ArrayList<>();
        for (String alias : parenthesized.group("aliases").split("/")) {
            String normalizedAlias = alias.trim();
            if (!normalizedAlias.isBlank()) {
                aliases.add(normalizedAlias);
            }
        }
        return List.copyOf(aliases);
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

    private String prefix(String comparator) {
        return comparator == null ? "" : comparator;
    }

    private String flag(String value) {
        return value == null ? "" : value.toUpperCase(Locale.ROOT);
    }

    private record AliasEntry(String normalizedAlias, String originalAlias, BiomarkerDefinition definition) {
    }

    private record RowMatch(
            String rawLabel,
            String rawValue,
            ValueComparator comparator,
            String unit,
            String reference,
            String labFlag
    ) {
    }

    private String originalAliasForSuffix(String prefix, BiomarkerDefinition definition) {
        List<String> suffixAliases = suffixAliases(prefix);
        for (String alias : definition.aliases()) {
            if (suffixAliases.contains(normalizeForAlias(alias))) {
                return alias;
            }
        }
        return definition.code();
    }

    private record RemainderMatch(String remainder, String rawLabelOverride) {
    }

    private record LabelPrefix(String label, String labFlag) {
    }

    private record RawTail(String unit, String reference, String labFlag) {
    }
}
