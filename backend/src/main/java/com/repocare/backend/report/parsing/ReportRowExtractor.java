package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.report.extraction.LogicalLabRow;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.BiomarkerDefinition;
import com.repocare.backend.report.rules.BiomarkerMeasurement;
import com.repocare.backend.report.rules.UnitConversionService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ReportRowExtractor {

    private static final String NUMBER = "-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?";
    private static final Pattern VALUE_PATTERN = Pattern.compile("^(?:[:=]\\s*)?(?:(?<preflag>[hl])\\s+)?(?<comp><=|>=|<|>)?\\s*(?<value>" + NUMBER + ")(?:\\s+(?<tail>.*))?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FIRST_VALUE_PATTERN = Pattern.compile("(?<![\\p{Alnum}])(?<comp><=|>=|<|>)?\\s*(?<value>" + NUMBER + ")(?![\\p{Alnum}])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCE_PATTERN = Pattern.compile("(?i)(?:\\bref(?:erence)?\\b|\\brange\\b|\\bnormal\\b|\\bexpected\\b)?\\s*(?:<?\\s*" + NUMBER + "\\s*[-\\u2013]\\s*" + NUMBER + "|[<>]=?\\s*" + NUMBER + "|\\bup\\s+to\\s+" + NUMBER + ")");
    private static final Pattern DEMOGRAPHIC_REFERENCE_START_PATTERN = Pattern.compile("(?i)\\b(?:male|female)\\s*:");
    private static final Pattern LAB_FLAG_PATTERN = Pattern.compile("(?i)(?:^|\\s)(?<flag>[HL\\u0397\\u03B7])(?:\\*+)?(?:\\s|$)");
    private static final Pattern NUMERIC_REFERENCE_THEN_UNIT_PATTERN = Pattern.compile(
            "^(?<reference>[+\\-<>=\\d.,\\s\\u2013]+?)\\s+(?<unit>(?:10(?:\\^|\\*)?\\d+/(?:u|µ|μ)l|x10(?:\\^|\\*)?\\d+/(?:u|µ|μ)l|"
                    + "mg/dl|g(?:m|ms)?/dl|i?u/l|mmol/l|meq/l|fl|pg|%))(?:\\s+(?<trailing>[\\p{L}][\\p{L}\\p{N}\\s./()_\\-]*))?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LFT_UNIT_THEN_NUMERIC_REFERENCE_PATTERN = Pattern.compile(
            "^(?<unit>(?:i?u/l|g(?:m)?/dl|mg/dl))\\s+(?<reference>[+\\-<>=\\d.,\\s\\u2013]+)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern EXACT_UNIT_PREFIX_PATTERN = Pattern.compile(
            "^(?<unit>(?:10(?:\\^|\\*)?\\d+/(?:u|µ|μ)l|x10(?:\\^|\\*)?\\d+/(?:u|µ|μ)l|"
                    + "mg/dl|g(?:m|ms)?/dl|i?u/l|mmol/l|meq/l|fl|pg|%))(?=$|\\s|\\()\\s*(?<remaining>.*)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern INTERPRETATION_BEFORE_UNIT_PATTERN = Pattern.compile(
            "^(?:normal|high|low)\\s+(?=(?:10(?:\\^|\\*)?\\d+/(?:u|µ|μ)l|x10(?:\\^|\\*)?\\d+/(?:u|µ|μ)l|"
                    + "mg/dl|g(?:m|ms)?/dl|i?u/l|mmol/l|meq/l|fl|pg|%)(?:$|\\s|\\())",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UNKNOWN_MARKER_BEFORE_UNIT_PATTERN = Pattern.compile(
            "^[?\\uFFFD\\u2191\\u2193]\\s+(?=(?:10(?:\\^|\\*)?\\d+/(?:u|µ|μ)l|x10(?:\\^|\\*)?\\d+/(?:u|µ|μ)l|"
                    + "mg/dl|g(?:m|ms)?/dl|i?u/l|mmol/l|meq/l|fl|pg|%)(?:$|\\s|\\())",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PARENTHESIZED_REFERENCE_PATTERN = Pattern.compile(
            "^\\(\\s*(?<reference>(?:[<>]=?\\s*)?" + NUMBER + "(?:\\s*[-\\u2013]\\s*" + NUMBER + ")?)\\s*\\)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BLOOD_GLUCOSE_VALUE_BEFORE_LABEL_PATTERN = Pattern.compile("^(?<value>" + NUMBER + ")(?<label>[\\p{Alpha}].*)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BLOOD_GLUCOSE_REFERENCE_THEN_UNIT_PATTERN = Pattern.compile("^(?<reference>(?:<?\\s*" + NUMBER + "\\s*[-\\u2013]\\s*" + NUMBER + "|[<>]=?\\s*" + NUMBER + "))\\s+(?<unit>mg/dl)\\b(?:\\s+.*)?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BLOOD_GLUCOSE_UNIT_THEN_REFERENCE_PATTERN = Pattern.compile("^(?<unit>mg\\s*%)\\s+(?<reference>(?:<?\\s*" + NUMBER + "\\s*[-\\u2013]\\s*" + NUMBER + "|[<>]=?\\s*" + NUMBER + "))\\s+mg\\s*%(?:\\s+.*)?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LABEL_REGION_PROSE_PATTERN = Pattern.compile(
            "(?i)\\b(?:was|were|is|are|been|being|discussed|patient|reviewed|visit|visited|recommendation|recommended|note|pending|history|result|ratio)\\b");
    private static final Pattern ATTACHED_RAW_COUNT_UNIT_PATTERN = Pattern.compile(
            "^(?<value>(?:<=|>=|<|>)?\\s*" + NUMBER + ")(?<tail>/(?:u?l|c(?:\\.)?mm\\.?|cumm)(?:\\s+.*)?)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern METHOD_THEN_VALUE_PATTERN = Pattern.compile(
            "^(?<method>[\\p{L}][\\p{L}\\s.,()/\\-]{0,63})\\s*:\\s*(?<measurement>.+)$",
            Pattern.CASE_INSENSITIVE);
    private static final List<String> BLOOD_GLUCOSE_CONCENTRATION_CODES = List.of(
            "GLUCOSE_FASTING", "GLUCOSE_RANDOM", "GLUCOSE_UNSPECIFIED", "GLUCOSE_POSTPRANDIAL_2H");
    private static final List<String> NEGATIVE_SPECIMEN_TERMS = List.of("urine", "urinalysis", "csf", "cerebrospinal", "pleural", "ascitic", "synovial", "fluid");

    private final BiomarkerCatalog catalog;
    private final UnitConversionService unitConversionService = new UnitConversionService();

    ReportRowExtractor(BiomarkerCatalog catalog) {
        this.catalog = catalog;
    }

    List<ParsedRow> extract(NormalizedDocument document, DetectedReportType panelType) {
        if (document == null || panelType == null) {
            return List.of();
        }
        List<AliasEntry> aliases = aliases(panelType);
        List<ParsedRow> legacyRows = new ArrayList<>();
        List<NormalizedLine> lines = document.lines();
        for (int index = 0; index < lines.size(); index++) {
            NormalizedLine line = lines.get(index);
            Optional<ParsedRow> direct = matchLine(line, panelType, aliases, ParsedRow.Source.LEGACY);
            if (direct.isPresent()) {
                legacyRows.add(direct.get());
                continue;
            }
            if (index + 1 < lines.size()) {
                matchWrappedMeasurementLine(line, lines.get(index + 1), panelType, aliases)
                        .ifPresent(legacyRows::add);
            }
        }
        List<ParsedRow> structuredRows = new ArrayList<>();
        for (LogicalLabRow logicalRow : document.logicalLabRows()) {
            if (logicalRow.associationStatus() == LogicalLabRow.AssociationStatus.RELIABLE) {
                if (logicalRow.measurementGroups().isEmpty()) {
                    matchLogicalRow(document, logicalRow, panelType, aliases).ifPresent(structuredRows::add);
                } else if (panelType == DetectedReportType.CBC) {
                    for (var group : logicalRow.measurementGroups()) {
                        String header = group.headerText().toLowerCase(Locale.ROOT);
                        boolean relative = header.matches(".*\\b(?:relative|percent)\\b.*") && group.unitText().equals("%");
                        boolean absolute = header.matches(".*\\babsolute\\b.*") && !group.unitText().equals("%");
                        if (!relative && !absolute) continue;
                        // K/u is used only with explicit absolute-count header ownership.
                        String unit = absolute && group.unitText().equalsIgnoreCase("K/u") ? "10^3/µL" : group.unitText();
                        if (absolute && unit.replace(" ", "").equalsIgnoreCase("/ccm")) {
                            unit = "/cmm"; // Only explicit absolute-group ownership licenses this spelling.
                        }
                        LogicalLabRow single = new LogicalLabRow(logicalRow.rowId(), logicalRow.pageNumber(),
                                logicalRow.regionId(), logicalRow.readingOrder(), logicalRow.labelRegionText(),
                                group.resultText(), unit, group.interpretationText(), group.referenceText(),
                                logicalRow.sourceIdsByRole(), logicalRow.associationStatus(), List.of());
                        matchLogicalRow(document, single, panelType, aliases)
                                .filter(r -> r.definition().code().endsWith(absolute ? "_ABS" : "_PCT"))
                                .filter(this::supportedMeasurement)
                                .ifPresent(structuredRows::add);
                    }
                }
            }
        }
        return mergeRows(structuredRows, legacyRows);
    }

    private Optional<ParsedRow> matchWrappedMeasurementLine(
            NormalizedLine labelLine,
            NormalizedLine measurementLine,
            DetectedReportType panelType,
            List<AliasEntry> aliases
    ) {
        if (panelType != DetectedReportType.KFT && panelType != DetectedReportType.LFT) {
            return Optional.empty();
        }
        if (labelLine.pageNumber() != measurementLine.pageNumber()) {
            return Optional.empty();
        }
        String normalizedLabel = normalizeForAlias(labelLine.text())
                .replaceAll("[:=]+$", "")
                .trim();
        boolean exactAliasOnly = aliases.stream()
                .anyMatch(alias -> normalizedLabel.equals(alias.normalizedAlias()));
        if (!exactAliasOnly || FIRST_VALUE_PATTERN.matcher(normalizedLabel).find()) {
            return Optional.empty();
        }

        String normalizedMeasurement = normalizeForAlias(measurementLine.text());
        if (!normalizedMeasurement.matches(
                "^[:=]?\\s*(?:<=|>=|<|>)?\\s*" + NUMBER + "(?:\\s+.+)?$")) {
            return Optional.empty();
        }

        NormalizedLine combined = new NormalizedLine(
                labelLine.pageNumber(),
                labelLine.lineNumber(),
                labelLine.text() + " " + measurementLine.text());
        return matchLine(combined, panelType, aliases, ParsedRow.Source.LEGACY);
    }

    private Optional<ParsedRow> matchLogicalRow(
            NormalizedDocument document,
            LogicalLabRow logicalRow,
            DetectedReportType panelType,
            List<AliasEntry> aliases
    ) {
        String rowText = logicalRowText(logicalRow);
        if (rowText.isBlank()) {
            return Optional.empty();
        }
        NormalizedLine provisional = new NormalizedLine(logicalRow.pageNumber(), 1, rowText);
        Optional<ParsedRow> parsed = matchLine(provisional, panelType, aliases, ParsedRow.Source.STRUCTURED);
        if (parsed.isEmpty()) {
            return Optional.empty();
        }
        NormalizedLine anchor = anchorLine(document, logicalRow, parsed.get().definition());
        return matchLine(new NormalizedLine(logicalRow.pageNumber(), anchor.lineNumber(), rowText),
                panelType, aliases, ParsedRow.Source.STRUCTURED);
    }

    private String logicalRowText(LogicalLabRow row) {
        List<String> fields = new ArrayList<>();
        addIfPresent(fields, row.labelRegionText());
        if (row.interpretationText().matches("(?i)[HL]")) {
            addIfPresent(fields, row.interpretationText());
        }
        addIfPresent(fields, row.resultText());
        addIfPresent(fields, row.unitText());
        addIfPresent(fields, row.referenceText());
        return MedicalReportTextNormalizer.normalizeLine(String.join(" ", fields));
    }

    private void addIfPresent(List<String> fields, String value) {
        if (value != null && !value.isBlank()) {
            fields.add(value);
        }
    }

    private NormalizedLine anchorLine(
            NormalizedDocument document,
            LogicalLabRow logicalRow,
            BiomarkerDefinition definition
    ) {
        List<NormalizedLine> pageLines = document.lines().stream()
                .filter(line -> line.pageNumber() == logicalRow.pageNumber())
                .toList();
        if (pageLines.isEmpty()) {
            return new NormalizedLine(logicalRow.pageNumber(), Math.max(1, logicalRow.readingOrder()), "");
        }
        NormalizedLine best = pageLines.stream()
                .max(Comparator.comparingInt((NormalizedLine line) -> anchorScore(line, logicalRow, definition))
                        .thenComparingInt(line -> -line.lineNumber()))
                .orElseThrow();
        if (anchorScore(best, logicalRow, definition) > 0) {
            return best;
        }
        return pageLines.get(Math.min(logicalRow.readingOrder() - 1, pageLines.size() - 1));
    }

    private int anchorScore(NormalizedLine line, LogicalLabRow row, BiomarkerDefinition definition) {
        String text = normalizeForAlias(line.text());
        int score = 0;
        if (definition.aliases().stream().map(ReportRowExtractor::normalizeForAlias)
                .filter(alias -> !alias.isBlank()).anyMatch(alias -> aliasTokenMatch(text, alias).isPresent())) {
            score += 100;
        }
        score += containsField(text, row.resultText()) ? 25 : 0;
        score += containsField(text, row.unitText()) ? 10 : 0;
        score += containsField(text, row.referenceText()) ? 10 : 0;
        return score;
    }

    private boolean containsField(String normalizedLine, String field) {
        String normalizedField = normalizeForAlias(field);
        return !normalizedField.isBlank() && normalizedLine.contains(normalizedField);
    }

    private List<ParsedRow> mergeRows(List<ParsedRow> structuredRows, List<ParsedRow> legacyRows) {
        Set<Integer> unusableStructured = new HashSet<>();
        Set<Integer> duplicateLegacy = new HashSet<>();
        for (int structuredIndex = 0; structuredIndex < structuredRows.size(); structuredIndex++) {
            ParsedRow structured = structuredRows.get(structuredIndex);
            Set<Integer> suppressibleLegacy = new HashSet<>();
            boolean genuineConflict = false;
            for (int legacyIndex = 0; legacyIndex < legacyRows.size(); legacyIndex++) {
                ParsedRow legacy = legacyRows.get(legacyIndex);
                if (!sameAnchorAndBiomarker(structured, legacy)) {
                    continue;
                }
                if (measurementKey(structured).equals(measurementKey(legacy))) {
                    suppressibleLegacy.add(legacyIndex);
                } else if (supportedMeasurement(structured) && !supportedMeasurement(legacy)) {
                    suppressibleLegacy.add(legacyIndex);
                } else {
                    genuineConflict = true;
                }
            }
            if (genuineConflict) {
                unusableStructured.add(structuredIndex);
            } else {
                duplicateLegacy.addAll(suppressibleLegacy);
            }
        }
        List<OrderedRow> merged = new ArrayList<>();
        for (int index = 0; index < structuredRows.size(); index++) {
            if (!unusableStructured.contains(index)) {
                merged.add(new OrderedRow(structuredRows.get(index), 0, index));
            }
        }
        for (int index = 0; index < legacyRows.size(); index++) {
            if (!duplicateLegacy.contains(index)) {
                merged.add(new OrderedRow(legacyRows.get(index), 1, index));
            }
        }
        merged.sort(Comparator.comparingInt((OrderedRow row) -> row.row().line().pageNumber())
                .thenComparingInt(row -> row.row().line().lineNumber())
                .thenComparingInt(OrderedRow::sourceOrder)
                .thenComparingInt(OrderedRow::originalOrder));
        return merged.stream().map(OrderedRow::row).toList();
    }

    private boolean sameAnchorAndBiomarker(ParsedRow first, ParsedRow second) {
        return first.definition().code().equals(second.definition().code())
                && first.line().pageNumber() == second.line().pageNumber()
                && first.line().lineNumber() == second.line().lineNumber();
    }

    private MeasurementKey measurementKey(ParsedRow row) {
        RawBiomarkerCandidate candidate = row.candidate();
        return new MeasurementKey(
                row.definition().code(),
                candidate.valueComparator(),
                canonicalNumber(candidate.rawValueText()),
                normalizeForAlias(candidate.rawUnitText()));
    }

    private boolean supportedMeasurement(ParsedRow row) {
        RawBiomarkerCandidate candidate = row.candidate();
        return unitConversionService.normalize(row.definition(), new BiomarkerMeasurement(
                BigDecimal.ONE, candidate.valueComparator(), candidate.rawUnitText())).supported();
    }

    private String canonicalNumber(String value) {
        String normalized = value == null ? "" : value.replaceFirst("^(?:<=|>=|<|>)", "").replace(",", "");
        try {
            return new BigDecimal(normalized).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException exception) {
            return normalizeForAlias(value);
        }
    }

    private Optional<ParsedRow> matchLine(
            NormalizedLine line,
            DetectedReportType panelType,
            List<AliasEntry> aliases,
            ParsedRow.Source source
    ) {
        String normalizedLine = normalizeForAlias(line.text());
        for (AliasEntry alias : aliases) {
            Optional<RowMatch> rowMatch = matchKnownAlias(normalizedLine, line.text(), panelType, alias);
            if (rowMatch.isPresent()) {
                RowMatch match = rowMatch.get();
                if (isUnitQualifiedRdwAlias(alias) && (!"%".equals(match.unit())
                        || !normalizedLine.matches("^" + Pattern.quote(alias.normalizedAlias())
                                + "\\s*[:=]?\\s*" + NUMBER + "(?:\\s+.*)?$"))) continue;
                BiomarkerDefinition definition = definitionForUnit(panelType, alias, match.unit());
                String rawLabel = definition == alias.definition() && !isUnitQualifiedRdwAlias(alias)
                        ? match.rawLabel()
                        : definition.aliases().get(0);
                RawBiomarkerCandidate candidate = new RawBiomarkerCandidate(
                        panelType,
                        rawLabel,
                        match.rawValue(),
                        match.comparator(),
                        match.unit(),
                        match.reference(),
                        match.labFlag(),
                        line.pageNumber(),
                        line.lineNumber(),
                        line.text());
                return Optional.of(new ParsedRow(line, definition, candidate,
                        hasNegativeSpecimen(line.text()), source));
            }
        }
        return Optional.empty();
    }

    private Optional<RowMatch> matchKnownAlias(String normalizedLine, String lineText, DetectedReportType panelType, AliasEntry alias) {
        if (startsWithAlias(normalizedLine, alias.normalizedAlias())) {
            String remainder = normalizedLine.substring(alias.normalizedAlias().length()).trim();
            Optional<RowMatch> directMatch = matchRemainder(remainder, lineText, alias, null);
            if (directMatch.isPresent()) {
                return directMatch;
            }
            Optional<RowMatch> methodQualified = methodQualifiedRemainder(remainder, lineText, alias);
            if (methodQualified.isPresent()) {
                return methodQualified;
            }
        }
        Optional<RowMatch> commaSuffixMatch = commaSuffixRemainder(normalizedLine, alias)
                .flatMap(remainder -> matchRemainder(remainder, lineText, alias, alias.originalAlias()));
        if (commaSuffixMatch.isPresent()) {
            return commaSuffixMatch;
        }
        Optional<RowMatch> labelRegionMatch = labelRegionBeforeValue(normalizedLine, lineText, alias);
        if (labelRegionMatch.isPresent()) {
            return labelRegionMatch;
        }
        if (panelType == DetectedReportType.BLOOD_GLUCOSE) {
            return bloodGlucoseValueBeforeLabel(normalizedLine, alias);
        }
        return Optional.empty();
    }

    private Optional<RowMatch> methodQualifiedRemainder(String remainder, String lineText, AliasEntry alias) {
        Matcher matcher = METHOD_THEN_VALUE_PATTERN.matcher(remainder);
        if (!matcher.matches() || LABEL_REGION_PROSE_PATTERN.matcher(matcher.group("method")).find()) {
            return Optional.empty();
        }
        return matchRemainder(matcher.group("measurement"), lineText, alias, alias.originalAlias());
    }

    private BiomarkerDefinition definitionForUnit(
            DetectedReportType panelType,
            AliasEntry alias,
            String unit
    ) {
        BiomarkerDefinition percentageDefinition = alias.definition();
        if (panelType != DetectedReportType.CBC
                || !percentageDefinition.code().endsWith("_PCT")
                || alias.normalizedAlias().contains("%")
                || unit == null
                || unit.isBlank()) {
            return percentageDefinition;
        }
        String absoluteCode = percentageDefinition.code().substring(0,
                percentageDefinition.code().length() - "_PCT".length()) + "_ABS";
        return catalog.find(DetectedReportType.CBC, absoluteCode)
                .filter(definition -> unitConversionService.normalize(definition,
                        new BiomarkerMeasurement(BigDecimal.ONE, ValueComparator.EQ, unit)).supported())
                .orElse(percentageDefinition);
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
        RawTail rawTail = dimensionlessTail(splitTail(tail), alias.definition());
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
        Matcher attachedRawCountUnit = ATTACHED_RAW_COUNT_UNIT_PATTERN.matcher(remainder);
        if (attachedRawCountUnit.matches()) {
            remainder = attachedRawCountUnit.group("value") + " " + attachedRawCountUnit.group("tail");
        }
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

    private Optional<RowMatch> labelRegionBeforeValue(String normalizedLine, String lineText, AliasEntry alias) {
        Matcher firstValue = FIRST_VALUE_PATTERN.matcher(normalizedLine);
        if (!firstValue.find()) {
            return Optional.empty();
        }
        LabelPrefix prefix = stripTrailingFlag(normalizedLine.substring(0, firstValue.start())
                .replaceAll("[:=]+$", "").trim());
        if (!isSafeLabelRegion(prefix.label(), alias)) {
            return Optional.empty();
        }
        String remainder = (prefix.labFlag().isBlank() ? "" : prefix.labFlag().toLowerCase(Locale.ROOT) + " ")
                + normalizedLine.substring(firstValue.start()).trim();
        return matchRemainder(remainder, lineText, alias, alias.originalAlias());
    }

    private boolean isSafeLabelRegion(String labelRegion, AliasEntry alias) {
        String normalizedAlias = alias.normalizedAlias();
        Optional<Matcher> aliasMatch = aliasTokenMatch(labelRegion, normalizedAlias);
        if (aliasMatch.isEmpty()) {
            aliasMatch = parenthesizedPluralAcronymMatch(labelRegion, alias);
        }
        if (labelRegion.isBlank() || aliasMatch.isEmpty()) {
            return false;
        }
        boolean methodQualifiedRepeatedAlias = isMethodQualifiedRepeatedAlias(labelRegion, alias, aliasMatch.get());
        String leading = labelRegion.substring(0, aliasMatch.get().start()).trim();
        if (!leading.isBlank() && hasLatinLetter(leading)
                && !isParenthesizedCountIdentifier(labelRegion, alias)
                && !isAbsoluteCountWrapper(labelRegion, normalizedAlias)
                && !methodQualifiedRepeatedAlias) {
            return false;
        }
        if (FIRST_VALUE_PATTERN.matcher(labelRegion).find() || REFERENCE_PATTERN.matcher(labelRegion).find()) {
            return false;
        }
        if (LABEL_REGION_PROSE_PATTERN.matcher(labelRegion).find()) {
            return false;
        }
        if (methodQualifiedRepeatedAlias) {
            return true;
        }
        String extra = removeAliasToken(labelRegion, normalizedAlias)
                .replaceAll("[()\\[\\]{}:,_/\\\\+]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (extra.isBlank()) {
            return true;
        }
        if (extra.codePoints().noneMatch(Character::isLetter)) {
            return false;
        }
        return extra.split("\\s+").length <= 5;
    }


    private boolean isMethodQualifiedRepeatedAlias(String labelRegion, AliasEntry alias, Matcher aliasMatch) {
        if (!labelRegion.substring(aliasMatch.end()).trim().isBlank() || !labelRegion.contains(",")) {
            return false;
        }
        String current = alias.normalizedAlias();
        return alias.definition().aliases().stream()
                .map(ReportRowExtractor::normalizeForAlias)
                .filter(candidate -> !candidate.isBlank() && !candidate.equals(current))
                .anyMatch(candidate -> startsWithAlias(labelRegion, candidate));
    }

    private boolean isParenthesizedCountIdentifier(String labelRegion, AliasEntry alias) {
        String normalizedAlias = alias.normalizedAlias();
        String parenthesized = isShortAcronym(alias.originalAlias())
                ? "\\(\\s*" + Pattern.quote(normalizedAlias) + "s?\\s*\\)"
                : "\\(\\s*" + Pattern.quote(normalizedAlias) + "\\s*\\)";
        if (!labelRegion.matches(".*" + parenthesized + "(?:\\s+count)?$")) {
            return false;
        }
        String descriptiveLabel = labelRegion
                .replaceFirst(parenthesized, " ")
                .replaceAll("\\s+", " ")
                .trim();
        return !descriptiveLabel.isBlank()
                && descriptiveLabel.split("\\s+").length <= 4
                && !LABEL_REGION_PROSE_PATTERN.matcher(descriptiveLabel).find();
    }

    private Optional<Matcher> parenthesizedPluralAcronymMatch(String labelRegion, AliasEntry alias) {
        if (!isShortAcronym(alias.originalAlias())) {
            return Optional.empty();
        }
        Matcher matcher = Pattern.compile("\\(\\s*" + Pattern.quote(alias.normalizedAlias()) + "s\\s*\\)")
                .matcher(labelRegion);
        return matcher.find() ? Optional.of(matcher) : Optional.empty();
    }

    private boolean isShortAcronym(String alias) {
        return alias != null && alias.matches("[A-Z0-9#]{2,5}");
    }

    private boolean isAbsoluteCountWrapper(String labelRegion, String normalizedAlias) {
        return labelRegion.equals("absolute " + normalizedAlias + " count");
    }

    private Optional<Matcher> aliasTokenMatch(String labelRegion, String normalizedAlias) {
        Pattern aliasPattern = Pattern.compile("(?<![\\p{Alnum}])" + Pattern.quote(normalizedAlias) + "(?![\\p{Alnum}])");
        Matcher matcher = aliasPattern.matcher(labelRegion);
        return matcher.find() ? Optional.of(matcher) : Optional.empty();
    }

    private String removeAliasToken(String labelRegion, String normalizedAlias) {
        return Pattern.compile("(?<![\\p{Alnum}])" + Pattern.quote(normalizedAlias) + "(?![\\p{Alnum}])")
                .matcher(labelRegion)
                .replaceFirst(" ");
    }

    private boolean hasLatinLetter(String text) {
        return text != null && text.codePoints().anyMatch(codePoint ->
                (codePoint >= 'a' && codePoint <= 'z') || (codePoint >= 'A' && codePoint <= 'Z'));
    }

    private List<AliasEntry> aliases(DetectedReportType panelType) {
        List<AliasEntry> aliases = new ArrayList<>();
        if (panelType == DetectedReportType.CBC) {
            catalog.find(panelType, "RDW_CV").ifPresent(d -> {
                aliases.add(new AliasEntry("rdw", "RDW", d));
                aliases.add(new AliasEntry(normalizeForAlias("Red Cell Dist Width (RDW)"),
                        "Red Cell Dist Width (RDW)", d));
            });
        }
        for (BiomarkerDefinition definition : catalog.byPanel(panelType)) {
            for (String alias : definition.aliases()) {
                aliases.add(new AliasEntry(normalizeForAlias(alias), alias, definition));
            }
        }
        aliases.sort(Comparator.comparingInt((AliasEntry alias) -> alias.normalizedAlias().length()).reversed());
        return aliases;
    }

    private boolean isUnitQualifiedRdwAlias(AliasEntry alias) {
        return alias.normalizedAlias().equals("rdw")
                || alias.originalAlias().equals("Red Cell Dist Width (RDW)");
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
            labFlag = flag(flagMatcher.group("flag"));
            tail = (tail.substring(0, flagMatcher.start()) + " " + tail.substring(flagMatcher.end())).trim();
        }
        tail = INTERPRETATION_BEFORE_UNIT_PATTERN.matcher(tail).replaceFirst("");
        tail = UNKNOWN_MARKER_BEFORE_UNIT_PATTERN.matcher(tail).replaceFirst("");
        Matcher exactUnitPrefix = EXACT_UNIT_PREFIX_PATTERN.matcher(tail);
        if (exactUnitPrefix.matches()) {
            String remaining = exactUnitPrefix.group("remaining").trim();
            Matcher parenthesizedReference = PARENTHESIZED_REFERENCE_PATTERN.matcher(remaining);
            if (parenthesizedReference.matches()) {
                remaining = parenthesizedReference.group("reference");
            } else {
                remaining = remaining.replaceFirst("(?i)^(ref(?:erence)?|range|normal|expected)\\s*:\\s*", "$1 ");
            }
            return new RawTail(exactUnitPrefix.group("unit"), remaining, labFlag);
        }
        Matcher demographicReferenceMatcher = DEMOGRAPHIC_REFERENCE_START_PATTERN.matcher(tail);
        if (demographicReferenceMatcher.find()) {
            String unit = tail.substring(0, demographicReferenceMatcher.start()).trim();
            String reference = tail.substring(demographicReferenceMatcher.start()).trim();
            return new RawTail(unit, reference, labFlag);
        }
        Matcher numericReferenceThenUnit = NUMERIC_REFERENCE_THEN_UNIT_PATTERN.matcher(tail);
        if (numericReferenceThenUnit.matches()
                && (numericReferenceThenUnit.group("trailing") == null
                || !FIRST_VALUE_PATTERN.matcher(numericReferenceThenUnit.group("trailing")).find())) {
            return new RawTail(numericReferenceThenUnit.group("unit"),
                    numericReferenceThenUnit.group("reference"), labFlag);
        }
        Matcher unitThenNumericReference = LFT_UNIT_THEN_NUMERIC_REFERENCE_PATTERN.matcher(tail);
        if (unitThenNumericReference.matches()) {
            return new RawTail(unitThenNumericReference.group("unit"),
                    unitThenNumericReference.group("reference"), labFlag);
        }
        Matcher referenceMatcher = REFERENCE_PATTERN.matcher(tail);
        if (referenceMatcher.find()) {
            String unit = tail.substring(0, referenceMatcher.start()).trim();
            String reference = tail.substring(referenceMatcher.start()).trim();
            return new RawTail(unit, reference, labFlag);
        }
        return new RawTail(tail, "", labFlag);
    }

    private RawTail dimensionlessTail(RawTail tail, BiomarkerDefinition definition) {
        if (definition.canonicalUnit() != null) {
            return tail;
        }

        String unit = tail.unit() == null ? "" : tail.unit().trim();
        String reference = tail.reference() == null ? "" : tail.reference().trim();

        if (reference.isBlank() && unit.equalsIgnoreCase("ratio")) {
            return new RawTail("", "", tail.labFlag());
        }

        boolean physicalUnit = !unit.isBlank() && EXACT_UNIT_PREFIX_PATTERN.matcher(unit).matches();
        boolean supplementaryText = !unit.isBlank()
                && unit.codePoints().anyMatch(Character::isLetter)
                && !physicalUnit;

        if (reference.isBlank() && supplementaryText) {
            reference = unit;
            unit = "";
        }

        reference = reference.replaceFirst("(?i)\\s+ratio\\s*$", "").trim();
        return new RawTail(unit, reference, tail.labFlag());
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
                .replaceAll("\\(\\s+", "(")
                .replaceAll("\\s+\\)", ")")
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
        if (value == null) {
            return "";
        }
        String normalized = value.toUpperCase(Locale.ROOT);
        return normalized.equals("\u0397") || normalized.equals("\u03B7") ? "H" : normalized;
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

    private record MeasurementKey(
            String code,
            ValueComparator comparator,
            String value,
            String unit
    ) {
    }

    private record OrderedRow(ParsedRow row, int sourceOrder, int originalOrder) {
    }
}
