package com.repocare.backend.report.extraction;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

final class PdfBoxVisualTextRenderer {

    private static final double STACKED_CELL_VERTICAL_GAP_FACTOR = 6.0;
    private static final double STACKED_CELL_VERTICAL_OVERLAP_FACTOR = 0.15;

    String renderPage(PDDocument document, int pageNumber, String fallbackText) throws IOException {
        return extractPage(document, pageNumber, fallbackText).text();
    }

    ExtractedPage extractPage(PDDocument document, int pageNumber, String fallbackText) throws IOException {
        PositionedTextCollector collector = new PositionedTextCollector(pageNumber);
        collector.getText(document);
        String text = render(collector.fragments(), fallbackText);
        return new ExtractedPage(pageNumber, text, collector.layoutCapture.layout());
    }

    String render(List<TextFragment> fragments, String fallbackText) {
        List<TextFragment> meaningful = fragments.stream()
                .filter(fragment -> fragment != null && !fragment.text().isBlank() && fragment.height() > 0)
                .toList();
        if (meaningful.isEmpty()) {
            return fallbackText;
        }
        String rendered = renderRows(meaningful);
        return rendered.isBlank() ? fallbackText : rendered;
    }

    private String renderRows(List<TextFragment> fragments) {
        List<VisualRow> rows = new ArrayList<>();
        fragments.stream()
                .sorted(Comparator.comparingDouble(TextFragment::centerY).thenComparingDouble(TextFragment::minX))
                .forEach(fragment -> {
                    VisualRow row = rows.stream()
                            .filter(candidate -> candidate.sameRow(fragment))
                            .min(Comparator.comparingDouble(candidate -> Math.abs(candidate.centerY() - fragment.centerY())))
                            .orElse(null);
                    if (row == null) {
                        rows.add(new VisualRow(fragment));
                    } else {
                        row.add(fragment);
                    }
                });

        rows.sort(Comparator.comparingDouble(VisualRow::centerY));
        mergeWrappedContinuationRows(rows);
        List<String> tableAwareRows = renderTableAwareRows(rows);
        if (!tableAwareRows.isEmpty()) {
            return String.join("\n", tableAwareRows);
        }
        List<String> headerlessTableRows = renderHeaderlessTableRows(rows);
        if (!headerlessTableRows.isEmpty()) {
            return String.join("\n", headerlessTableRows);
        }
        return String.join("\n", rows.stream()
                .map(VisualRow::text)
                .filter(text -> !text.isBlank())
                .toList());
    }

    private List<String> renderHeaderlessTableRows(List<VisualRow> rows) {
        List<String> rendered = new ArrayList<>();
        List<VisualRow> cluster = new ArrayList<>();
        for (int index = 0; index < rows.size(); index++) {
            VisualRow row = rows.get(index);
            if (isHeaderlessTableCandidate(row)) {
                cluster.add(row);
                continue;
            }
            if (cluster.isEmpty() && isHeaderlessLabelContinuationCandidate(row)
                    && index + 1 < rows.size() && isHeaderlessTableCandidate(rows.get(index + 1))) {
                cluster.add(row);
                continue;
            }
            if (!cluster.isEmpty() && isHeaderlessLabelContinuationCandidate(row)) {
                cluster.add(row);
                continue;
            }
            flushHeaderlessCluster(rendered, cluster);
            cluster = new ArrayList<>();
            rendered.add(row.text());
        }
        flushHeaderlessCluster(rendered, cluster);
        return rendered.stream().filter(text -> !text.isBlank()).toList();
    }

    private void flushHeaderlessCluster(List<String> rendered, List<VisualRow> cluster) {
        if (cluster.isEmpty()) {
            return;
        }
        Optional<HeaderlessColumns> columns = inferHeaderlessColumns(cluster);
        if (columns.isEmpty()) {
            cluster.stream().map(VisualRow::text).forEach(rendered::add);
            return;
        }
        HeaderlessColumns inferred = columns.get();
        rendered.addAll(inferred.render(cluster));
    }

    private boolean isHeaderlessTableCandidate(VisualRow row) {
        if (row.fragments().size() < 2) {
            return false;
        }
        boolean hasLabel = row.fragments().stream().anyMatch(fragment -> contentKind(fragment) == ContentKind.LABEL);
        boolean hasStructuredValue = row.fragments().stream().anyMatch(fragment -> {
            ContentKind kind = contentKind(fragment);
            return kind == ContentKind.RESULT || kind == ContentKind.UNIT
                    || kind == ContentKind.REFERENCE || kind == ContentKind.INTERPRETATION;
        });
        return hasLabel && hasStructuredValue;
    }

    private boolean isHeaderlessLabelContinuationCandidate(VisualRow row) {
        return row.fragments().stream().anyMatch(fragment -> contentKind(fragment) == ContentKind.LABEL)
                && row.fragments().stream().noneMatch(fragment -> {
            ContentKind kind = contentKind(fragment);
            return kind == ContentKind.RESULT || kind == ContentKind.UNIT
                    || kind == ContentKind.REFERENCE || kind == ContentKind.INTERPRETATION;
        });
    }

    private Optional<HeaderlessColumns> inferHeaderlessColumns(List<VisualRow> rows) {
        long structuralRows = rows.stream().filter(this::isHeaderlessTableCandidate).count();
        if (structuralRows < 3) {
            return Optional.empty();
        }
        List<ColumnBand> bands = columnBands(rows);
        if (bands.size() < 3) {
            return Optional.empty();
        }
        Map<ColumnRole, ColumnBand> roles = new EnumMap<>(ColumnRole.class);
        assignBestDistinctRole(roles, ColumnRole.REFERENCE, bands);
        assignBestDistinctRole(roles, ColumnRole.UNIT, bands);
        assignBestDistinctRole(roles, ColumnRole.RESULT, bands);
        assignBestDistinctRole(roles, ColumnRole.TEST_NAME, bands);
        assignBestDistinctRole(roles, ColumnRole.INTERPRETATION, bands);

        if (!hasRequiredHeaderlessRoles(roles, (int) structuralRows)) {
            return Optional.empty();
        }
        return Optional.of(new HeaderlessColumns(roles));
    }

    private List<ColumnBand> columnBands(List<VisualRow> rows) {
        double minX = rows.stream().flatMap(row -> row.fragments().stream()).mapToDouble(TextFragment::minX).min().orElse(0);
        double maxX = rows.stream().flatMap(row -> row.fragments().stream()).mapToDouble(TextFragment::maxX).max().orElse(0);
        double xTolerance = Math.max((maxX - minX) * 0.06, 0.02);
        List<ColumnBand> bands = new ArrayList<>();
        rows.stream()
                .flatMap(row -> row.fragments().stream())
                .sorted(Comparator.comparingDouble(TextFragment::centerX))
                .forEach(fragment -> {
                    ColumnBand band = bands.stream()
                            .filter(candidate -> candidate.accepts(fragment, xTolerance))
                            .min(Comparator.comparingDouble(candidate -> Math.abs(candidate.centerX() - fragment.centerX())))
                            .orElse(null);
                    if (band == null) {
                        bands.add(new ColumnBand(fragment));
                    } else {
                        band.add(fragment);
                    }
                });
        bands.sort(Comparator.comparingDouble(ColumnBand::centerX));
        return bands;
    }

    private void assignBestDistinctRole(Map<ColumnRole, ColumnBand> roles, ColumnRole role, List<ColumnBand> bands) {
        bands.stream()
                .filter(band -> !roles.containsValue(band))
                .filter(band -> band.score(role) > 0)
                .max(Comparator.comparingInt((ColumnBand band) -> band.score(role))
                        .thenComparingDouble(ColumnBand::centerX))
                .ifPresent(band -> roles.put(role, band));
    }

    private boolean hasRequiredHeaderlessRoles(Map<ColumnRole, ColumnBand> roles, int rowCount) {
        ColumnBand testName = roles.get(ColumnRole.TEST_NAME);
        ColumnBand result = roles.get(ColumnRole.RESULT);
        if (testName == null || result == null) {
            return false;
        }
        int requiredRows = Math.max(3, (int) Math.ceil(rowCount * 0.6));
        if (testName.count(ContentKind.LABEL) < requiredRows || result.count(ContentKind.RESULT) < requiredRows) {
            return false;
        }
        ColumnBand reference = roles.get(ColumnRole.REFERENCE);
        ColumnBand unit = roles.get(ColumnRole.UNIT);
        int supportingColumns = 0;
        if (reference != null && reference.count(ContentKind.REFERENCE) >= Math.max(2, rowCount / 2)) {
            supportingColumns++;
        }
        if (unit != null && unit.count(ContentKind.UNIT) >= Math.max(2, rowCount / 2)) {
            supportingColumns++;
        }
        return supportingColumns > 0
                && testName.score(ColumnRole.TEST_NAME) >= result.score(ColumnRole.TEST_NAME) + 2
                && result.score(ColumnRole.RESULT) >= testName.score(ColumnRole.RESULT) + 2;
    }

    private ContentKind contentKind(TextFragment fragment) {
        String text = normalizeCell(fragment.text());
        if (text.isBlank()) {
            return ContentKind.OTHER;
        }
        if (isReferenceLike(text)) {
            return ContentKind.REFERENCE;
        }
        if (isResultLike(text)) {
            return ContentKind.RESULT;
        }
        if (isInterpretationLike(text)) {
            return ContentKind.INTERPRETATION;
        }
        if (isUnitLike(text)) {
            return ContentKind.UNIT;
        }
        if (hasLetter(text)) {
            return ContentKind.LABEL;
        }
        return ContentKind.OTHER;
    }

    private static String normalizeCell(String text) {
        return text == null ? "" : text.trim().replaceAll("\\s+", " ");
    }

    private static String outputText(String text) {
        String normalized = normalizeCell(text);
        String number = "([<>]=?-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?)";
        normalized = normalized.replaceAll("(?i)(?<=[0-9])(?=(?:[A-Z\u00b5\u03bc]+(?:[*/^.-]?\\d+)?(?:/[A-Z\u00b5\u03bc]+(?:[*/^.-]?\\d+)?)+|%))", " ");
        normalized = normalized.replaceAll("(?i)^" + number + "([A-Z\u00b5\u03bc%]+(?:[*/^.-]?\\d+)?(?:/[A-Z\u00b5\u03bc]+(?:[*/^.-]?\\d+)?)*)$", "$1 $2");
        normalized = normalized.replaceAll("(?i)^(.*?\\d+\\.\\d{2})(\\d+(?:[*^.-]?\\d+)?/[\\p{L}\u00b5\u03bc]+(?:[*/^.-]?\\d+)?)$", "$1 $2");
        return normalized;
    }

    private boolean isReferenceLike(String text) {
        String normalized = text.replaceAll("\\s+", "");
        String number = "-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?";
        return normalized.matches("(?i)(?:ref(?:erence)?|range|normal)?<?" + number + "[-\u2013]" + number)
                || normalized.matches("(?i)(?:ref(?:erence)?|range|normal)?[<>]=?" + number);
    }

    private boolean isResultLike(String text) {
        String normalized = text.replaceAll("\\s+", "");
        String number = "-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?";
        return normalized.matches("[<>]=?" + number + "(?:[\\p{Alpha}%/][\\p{Alnum}%/^*.-]*)?")
                || normalized.matches(number + "(?:[\\p{Alpha}%/][\\p{Alnum}%/^*.-]*)?");
    }

    private boolean isUnitLike(String text) {
        String normalized = text.replaceAll("\\s+", "");
        if (normalized.length() > 18 || isReferenceLike(text) || isResultLike(text)) {
            return false;
        }
        return normalized.equals("%")
                || normalized.matches("(?i)[\\p{Alpha}\u00b5\u03bc]+(?:[*/^.-]?\\d+)?(?:/[\\p{Alpha}\u00b5\u03bc]+(?:[*/^.-]?\\d+)?)+")
                || normalized.matches("(?i)[\\p{Alpha}\u00b5\u03bc]{1,4}\\d+(?:[*/^.-]?\\d+)?");
    }

    private boolean isInterpretationLike(String text) {
        return text.matches("(?i)h|l|high|low|normal|abnormal|borderline");
    }

    private static boolean hasLetter(String text) {
        return text.codePoints().anyMatch(Character::isLetter);
    }

    private static boolean hasDigit(String text) {
        return text != null && text.codePoints().anyMatch(Character::isDigit);
    }

    private static boolean containsLatinText(String text) {
        return text != null && text.codePoints().anyMatch(codePoint ->
                (codePoint >= 'A' && codePoint <= 'Z') || (codePoint >= 'a' && codePoint <= 'z'));
    }

    private static String appendTestNameText(String existing, String continuation) {
        if (containsLatinText(continuation) && !containsLatinText(existing)) {
            return (continuation + " " + existing).trim();
        }
        return (existing + " " + continuation).trim();
    }

    private List<String> renderTableAwareRows(List<VisualRow> rows) {
        if (rows.stream().noneMatch(row -> tableHeader(row).isPresent())) {
            return List.of();
        }

        List<String> rendered = new ArrayList<>();
        TableColumns columns = null;
        TableRecord pendingRecord = null;
        VisualRow pendingRow = null;
        for (int index = 0; index < rows.size(); index++) {
            VisualRow row = rows.get(index);
            Optional<TableColumns> header = tableHeader(row);
            if (header.isPresent()) {
                if (pendingRecord != null) {
                    rendered.add(pendingRecord.text());
                    pendingRecord = null;
                    pendingRow = null;
                }
                columns = header.get();
                rendered.add(row.text());
                continue;
            }
            if (columns == null) {
                rendered.add(row.text());
                continue;
            }

            TableRecord record = tableRecord(row, columns);
            if (record.isEmpty()) {
                if (pendingRecord != null) {
                    rendered.add(pendingRecord.text());
                    pendingRecord = null;
                    pendingRow = null;
                }
                rendered.add(row.text());
                continue;
            }
            List<VisualRow> followingLabels = followingStackedLabelRows(columns, rows, index, row);
            if (!followingLabels.isEmpty()
                    && (record.hasStructuredMeasurement() || isMeasurementOrientedRow(row))) {
                if (pendingRecord != null) {
                    rendered.add(pendingRecord.text());
                    pendingRecord = null;
                    pendingRow = null;
                }
                followingLabels.forEach(labelRow -> record.appendTestName(labelRow.text(), labelRow));
                rendered.add(record.hasStructuredMeasurement()
                        ? record.text()
                        : stackedTextFromRows(row, followingLabels));
                index += followingLabels.size();
                continue;
            }
            if (isLooseLabelContinuationRow(row) && pendingRecord != null
                    && pendingRecord.canAcceptLooseContinuation(row)) {
                if (canAttachLooseLabelToNextTableRecord(columns, rows, index, row)) {
                    rendered.add(pendingRecord.text());
                    rendered.add(row.text());
                    pendingRecord = null;
                    pendingRow = null;
                    continue;
                }
                pendingRecord.appendTestName(row.text(), row);
                continue;
            }
            if (record.isTestNameOnlyContinuation() && pendingRecord != null
                    && columns.isUnambiguousTestNameOnlyRow(row)
                    && pendingRecord.canAcceptContinuation(record, row)
            ) {
                if (canAttachToNextTableRecord(columns, rows, index, record, row)) {
                    rendered.add(pendingRecord.text());
                    rendered.add(record.text());
                    pendingRecord = null;
                    pendingRow = null;
                    continue;
                }
                pendingRecord.appendTestName(record.testName(), row);
                continue;
            }
            if (pendingRecord != null && pendingRecord.isTestNameOnlyContinuation()
                    && pendingRow != null
                    && columns.isUnambiguousTestNameOnlyRow(pendingRow)
                    && record.canAcceptLeadingContinuation(pendingRecord, row)) {
                record.prependTestName(pendingRecord.testName());
                pendingRecord = record;
                pendingRow = row;
                continue;
            }
            if (pendingRecord != null && pendingRow != null
                    && !pendingRecord.hasStructuredMeasurement()
                    && isLooseLabelContinuationRow(pendingRow)
                    && record.canAcceptLooseLeadingContinuation(pendingRow)) {
                record.prependTestName(pendingRow.text());
                pendingRecord = record;
                pendingRow = row;
                continue;
            }
            if (pendingRecord != null) {
                rendered.add(pendingRecord.text());
            }
            pendingRecord = record;
            pendingRow = row;
        }
        if (pendingRecord != null) {
            rendered.add(pendingRecord.text());
        }
        return rendered.stream().filter(text -> !text.isBlank()).toList();
    }

    private boolean canAttachToNextTableRecord(
            TableColumns columns,
            List<VisualRow> rows,
            int currentIndex,
            TableRecord continuation,
            VisualRow continuationRow
    ) {
        if (currentIndex + 1 >= rows.size() || tableHeader(rows.get(currentIndex + 1)).isPresent()) {
            return false;
        }
        VisualRow nextRow = rows.get(currentIndex + 1);
        TableRecord nextRecord = tableRecord(nextRow, columns);
        return nextRecord.canAcceptLeadingContinuation(continuation, nextRow)
                && columns.isUnambiguousTestNameOnlyRow(continuationRow)
                && !containsLatinText(nextRecord.testName());
    }

    private boolean canAttachLooseLabelToNextTableRecord(
            TableColumns columns,
            List<VisualRow> rows,
            int currentIndex,
            VisualRow continuationRow
    ) {
        if (currentIndex + 1 >= rows.size() || tableHeader(rows.get(currentIndex + 1)).isPresent()) {
            return false;
        }
        VisualRow nextRow = rows.get(currentIndex + 1);
        TableRecord nextRecord = tableRecord(nextRow, columns);
        return nextRecord.canAcceptLooseLeadingContinuation(continuationRow)
                && !containsLatinText(nextRecord.testName());
    }

    private boolean isLooseLabelContinuationRow(VisualRow row) {
        return !row.fragments().isEmpty()
                && row.fragments().stream().allMatch(fragment -> !fragment.text().isBlank() && !hasDigit(fragment.text()))
                && row.text().codePoints().anyMatch(Character::isLetter);
    }

    private List<VisualRow> followingStackedLabelRows(
            TableColumns columns,
            List<VisualRow> rows,
            int currentIndex,
            VisualRow measurementRow
    ) {
        List<VisualRow> labels = new ArrayList<>();
        VisualRow previous = measurementRow;
        for (int index = currentIndex + 1; index < rows.size(); index++) {
            VisualRow candidate = rows.get(index);
            if (!isLooseLabelContinuationRow(candidate) || !isVerticallyAdjacent(previous, candidate)) {
                break;
            }
            if (labels.isEmpty() && canAttachLooseLabelToNextTableRecord(columns, rows, index, candidate)) {
                return List.of();
            }
            labels.add(candidate);
            previous = candidate;
        }
        return labels;
    }

    private boolean isVerticallyAdjacent(VisualRow previous, VisualRow current) {
        double gap = current.bounds().minY() - previous.bounds().maxY();
        double maxGap = Math.max(previous.height(), current.height()) * STACKED_CELL_VERTICAL_GAP_FACTOR;
        return isStackedVerticalGap(gap, previous.height(), current.height(), maxGap);
    }

    private static boolean isStackedVerticalGap(double gap, double firstHeight, double secondHeight, double maxGap) {
        double allowedOverlap = Math.min(firstHeight, secondHeight) * STACKED_CELL_VERTICAL_OVERLAP_FACTOR;
        return gap >= -allowedOverlap && gap <= maxGap;
    }

    private boolean isMeasurementOrientedRow(VisualRow row) {
        String text = outputText(row.text());
        String number = "-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?";
        return text.matches("(?i).*" + number + "\\s*[-\\u2013]\\s*" + number + ".*")
                && text.matches("(?i).*" + number + "\\s*[\\p{Alpha}\u00b5\u03bc%]+(?:[*/^.-]?\\d+)?(?:/[\\p{Alpha}\u00b5\u03bc]+(?:[*/^.-]?\\d+)?)?.*");
    }

    private String stackedTextFromRows(VisualRow measurementRow, List<VisualRow> labelRows) {
        List<String> parts = new ArrayList<>();
        labelRows.stream().map(VisualRow::text).map(PdfBoxVisualTextRenderer::outputText).forEach(parts::add);
        parts.add(outputText(measurementRow.text()));
        return String.join(" ", parts).trim();
    }

    private Optional<TableColumns> tableHeader(VisualRow row) {
        EnumMap<ColumnRole, TextFragment> columns = new EnumMap<>(ColumnRole.class);
        for (TextFragment fragment : row.fragments()) {
            ColumnRole role = headerRole(fragment.text());
            if (role != null) {
                columns.merge(role, fragment, TextFragment::appendRight);
            }
        }
        boolean hasValueColumn = columns.containsKey(ColumnRole.RESULT) || columns.containsKey(ColumnRole.VALUE);
        if (columns.containsKey(ColumnRole.TEST_NAME) && hasValueColumn
                && (columns.containsKey(ColumnRole.REFERENCE) || columns.containsKey(ColumnRole.INTERPRETATION)
                || columns.containsKey(ColumnRole.UNIT))) {
            return Optional.of(new TableColumns(columns));
        }
        return Optional.empty();
    }

    private ColumnRole headerRole(String text) {
        String normalized = normalizeHeader(text);
        String compact = normalized.replace(" ", "");
        if (normalized.equals("test name") || compact.equals("testname")
                || normalized.equals("test") || normalized.equals("tests")
                || normalized.equals("parameter") || normalized.equals("parameters")
                || normalized.equals("analyte") || normalized.equals("investigation")) {
            return ColumnRole.TEST_NAME;
        }
        if (normalized.equals("result") || normalized.equals("results")) {
            return ColumnRole.RESULT;
        }
        if (normalized.equals("value") || normalized.equals("values")) {
            return ColumnRole.VALUE;
        }
        if (normalized.equals("unit") || normalized.equals("units")) {
            return ColumnRole.UNIT;
        }
        if (normalized.equals("reference") || normalized.equals("reference range")
                || compact.equals("referencerange") || compact.equals("referenceranges")
                || normalized.equals("reference ranges") || normalized.equals("range")
                || normalized.equals("normal range") || normalized.equals("normal ranges")) {
            return ColumnRole.REFERENCE;
        }
        if (normalized.equals("interpretation") || normalized.equals("flag")
                || normalized.equals("status")) {
            return ColumnRole.INTERPRETATION;
        }
        return null;
    }

    private String normalizeHeader(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{Alnum}]+", " ")
                .trim()
                .replaceAll("\\s+", " ");
    }

    private TableRecord tableRecord(VisualRow row, TableColumns columns) {
        EnumMap<ColumnRole, List<TextFragment>> values = new EnumMap<>(ColumnRole.class);
        for (TextFragment fragment : row.fragments()) {
            ColumnRole role = columns.nearestRole(fragment);
            if (role != null) {
                values.computeIfAbsent(role, ignored -> new ArrayList<>()).add(fragment);
            }
        }
        return new TableRecord(values, row.centerY(), row.height());
    }

    private void mergeWrappedContinuationRows(List<VisualRow> rows) {
        for (int index = 1; index < rows.size(); ) {
            VisualRow previous = rows.get(index - 1);
            VisualRow current = rows.get(index);
            if (tableHeader(previous).isEmpty() && current.isSingleFragmentContinuationOf(previous)) {
                previous.appendContinuation(current.onlyFragment());
                rows.remove(index);
            } else {
                index++;
            }
        }
    }

    static TextFragment fragment(String text, double minX, double maxX, double minY, double maxY) {
        return new TextFragment(text, minX, maxX, minY, maxY);
    }

    record TextFragment(String text, double minX, double maxX, double minY, double maxY) {
        TextFragment {
            text = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        }

        double centerY() {
            return (minY + maxY) / 2.0;
        }

        double height() {
            return maxY - minY;
        }

        double verticalOverlap(TextFragment other) {
            return Math.max(0, Math.min(maxY, other.maxY) - Math.max(minY, other.minY));
        }

        double horizontalOverlap(TextFragment other) {
            return Math.max(0, Math.min(maxX, other.maxX) - Math.max(minX, other.minX));
        }

        TextFragment appendBelow(TextFragment continuation) {
            return new TextFragment(
                    text + " " + continuation.text,
                    Math.min(minX, continuation.minX),
                    Math.max(maxX, continuation.maxX),
                    Math.min(minY, continuation.minY),
                    Math.max(maxY, continuation.maxY));
        }

        TextFragment appendRight(TextFragment right) {
            return new TextFragment(
                    text + " " + right.text,
                    Math.min(minX, right.minX),
                    Math.max(maxX, right.maxX),
                    Math.min(minY, right.minY),
                    Math.max(maxY, right.maxY));
        }

        double centerX() {
            return (minX + maxX) / 2.0;
        }
    }

    private static final class VisualRow {
        private final List<TextFragment> fragments = new ArrayList<>();

        private VisualRow(TextFragment fragment) {
            fragments.add(fragment);
        }

        private void add(TextFragment fragment) {
            fragments.add(fragment);
        }

        private boolean sameRow(TextFragment fragment) {
            double rowHeight = height();
            double centerTolerance = Math.max(rowHeight, fragment.height()) * 0.55;
            double minHeight = Math.min(rowHeight, fragment.height());
            double overlap = bounds().verticalOverlap(fragment);
            return Math.abs(centerY() - fragment.centerY()) <= centerTolerance
                    || (minHeight > 0 && overlap / minHeight >= 0.35);
        }

        private boolean isSingleFragmentContinuationOf(VisualRow previous) {
            if (fragments.size() != 1 || previous.fragments.size() < 2) {
                return false;
            }
            TextFragment continuation = fragments.get(0);
            TextFragment target = previous.fragments.stream()
                    .min(Comparator.comparingDouble(fragment -> Math.abs(fragment.minX() - continuation.minX())))
                    .orElse(null);
            if (target == null) {
                return false;
            }
            double horizontalOverlap = target.horizontalOverlap(continuation);
            double minWidth = Math.min(target.maxX() - target.minX(), continuation.maxX() - continuation.minX());
            double verticalGap = continuation.minY() - previous.bounds().maxY();
            double gapTolerance = Math.max(previous.height(), continuation.height()) * 1.35;
            return minWidth > 0
                    && horizontalOverlap / minWidth >= 0.35
                    && verticalGap >= 0
                    && verticalGap <= gapTolerance;
        }

        private TextFragment onlyFragment() {
            return fragments.get(0);
        }

        private void appendContinuation(TextFragment continuation) {
            TextFragment target = fragments.stream()
                    .min(Comparator.comparingDouble(fragment -> Math.abs(fragment.minX() - continuation.minX())))
                    .orElseThrow();
            int targetIndex = fragments.indexOf(target);
            fragments.set(targetIndex, target.appendBelow(continuation));
        }

        private double centerY() {
            return bounds().centerY();
        }

        private double height() {
            return bounds().height();
        }

        private TextFragment bounds() {
            double minX = fragments.stream().mapToDouble(TextFragment::minX).min().orElse(0);
            double maxX = fragments.stream().mapToDouble(TextFragment::maxX).max().orElse(0);
            double minY = fragments.stream().mapToDouble(TextFragment::minY).min().orElse(0);
            double maxY = fragments.stream().mapToDouble(TextFragment::maxY).max().orElse(0);
            return new TextFragment("", minX, maxX, minY, maxY);
        }

        private List<TextFragment> fragments() {
            return List.copyOf(fragments);
        }

        private String text() {
            return String.join(" ", fragments.stream()
                    .sorted(Comparator.comparingDouble(TextFragment::minX))
                    .map(fragment -> outputText(fragment.text()))
                    .toList());
        }
    }

    private enum ColumnRole {
        TEST_NAME,
        RESULT,
        VALUE,
        UNIT,
        INTERPRETATION,
        REFERENCE
    }

    private enum ContentKind {
        LABEL,
        RESULT,
        UNIT,
        INTERPRETATION,
        REFERENCE,
        OTHER
    }

    private final class HeaderlessColumns {
        private static final List<ColumnRole> OUTPUT_ORDER = List.of(
                ColumnRole.TEST_NAME,
                ColumnRole.RESULT,
                ColumnRole.VALUE,
                ColumnRole.UNIT,
                ColumnRole.INTERPRETATION,
                ColumnRole.REFERENCE);

        private final Map<ColumnRole, ColumnBand> roles;

        private HeaderlessColumns(Map<ColumnRole, ColumnBand> roles) {
            this.roles = Map.copyOf(roles);
        }

        private List<String> render(List<VisualRow> rows) {
            List<String> rendered = new ArrayList<>();
            HeaderlessRenderedRow pending = null;
            VisualRow pendingRow = null;
            for (int index = 0; index < rows.size(); index++) {
                VisualRow row = rows.get(index);
                HeaderlessRenderedRow current = renderedRow(row);
                HeaderlessRenderedRow next = index + 1 < rows.size() ? renderedRow(rows.get(index + 1)) : null;
                if (current.testNameOnly() && pending != null
                        && isUnambiguousTestNameOnlyRow(row)
                        && pending.canAcceptContinuation(current, row)) {
                    if (canAttachToNextStructuredRow(current, row, next, index + 1 < rows.size() ? rows.get(index + 1) : null)) {
                        rendered.add(pending.text());
                        rendered.add(current.text());
                        pending = null;
                        pendingRow = null;
                        continue;
                    }
                    pending = pending.appendTestName(current.testName(), row);
                    continue;
                }
                if (pending != null && pending.isContinuationOnly()
                        && pendingRow != null
                        && isUnambiguousTestNameOnlyRow(pendingRow)
                        && current.canAcceptLeadingContinuation(pending, pendingRow, row)) {
                    pending = current.prependTestName(pending.testName());
                    pendingRow = row;
                    continue;
                }
                if (pending != null) {
                    rendered.add(pending.text());
                }
                pending = current;
                pendingRow = row;
            }
            if (pending != null) {
                rendered.add(pending.text());
            }
            return rendered;
        }

        private boolean canAttachToNextStructuredRow(
                HeaderlessRenderedRow continuation,
                VisualRow continuationRow,
                HeaderlessRenderedRow next,
                VisualRow nextRow
        ) {
            return next != null && nextRow != null
                    && next.canAcceptLeadingContinuation(continuation, continuationRow, nextRow)
                    && !containsLatinText(next.testName());
        }

        private HeaderlessRenderedRow renderedRow(VisualRow row) {
            Map<ColumnRole, String> values = new EnumMap<>(ColumnRole.class);
            List<String> parts = new ArrayList<>();
            for (ColumnRole role : OUTPUT_ORDER) {
                ColumnBand band = roles.get(role);
                if (band == null) {
                    continue;
                }
                String text = text(row, band, role);
                if (!text.isBlank()) {
                    values.put(role, text);
                    parts.add(text);
                }
            }
            return new HeaderlessRenderedRow(values, row.centerY(), row.height(), row.bounds().maxY(), String.join(" ", parts));
        }

        private String text(VisualRow row, ColumnBand band, ColumnRole role) {
            return String.join(" ", row.fragments().stream()
                    .filter(fragment -> band.contains(fragment) || isUnclaimedTestNameFragment(row, fragment, role))
                    .sorted(columnComparator(role))
                    .map(fragment -> outputText(fragment.text()))
                    .filter(text -> !text.isBlank())
                    .toList());
        }

        private boolean isUnclaimedTestNameFragment(VisualRow row, TextFragment fragment, ColumnRole role) {
            if (role != ColumnRole.TEST_NAME || contentKind(fragment) != ContentKind.LABEL || bandFor(fragment) != null) {
                return false;
            }
            ColumnBand testName = roles.get(ColumnRole.TEST_NAME);
            return testName != null;
        }

        private boolean isUnambiguousTestNameOnlyRow(VisualRow row) {
            ColumnBand testName = roles.get(ColumnRole.TEST_NAME);
            return testName != null
                    && !row.fragments().isEmpty()
                    && row.fragments().stream().allMatch(fragment ->
                    testName.contains(fragment)
                            && contentKind(fragment) == ContentKind.LABEL
                            && !hasDigit(fragment.text()));
        }

        private ColumnBand bandFor(TextFragment fragment) {
            return roles.values().stream()
                    .filter(band -> band.contains(fragment))
                    .findFirst()
                    .orElse(null);
        }

        private Comparator<TextFragment> columnComparator(ColumnRole role) {
            Comparator<TextFragment> yThenX = Comparator.comparingDouble(TextFragment::centerY)
                    .thenComparingDouble(TextFragment::minX);
            if (role != ColumnRole.TEST_NAME) {
                return yThenX;
            }
            return Comparator.comparingInt((TextFragment fragment) -> containsLatin(fragment.text()) ? 0 : 1)
                    .thenComparing(yThenX);
        }

        private boolean containsLatin(String text) {
            return text != null && text.codePoints().anyMatch(codePoint ->
                    (codePoint >= 'A' && codePoint <= 'Z') || (codePoint >= 'a' && codePoint <= 'z'));
        }
    }

    private record HeaderlessRenderedRow(
            Map<ColumnRole, String> values,
            double centerY,
            double height,
            double bottomY,
            String fallbackText
    ) {
        private boolean testNameOnly() {
            return values.size() == 1 && values.containsKey(ColumnRole.TEST_NAME);
        }

        private boolean isContinuationOnly() {
            return testNameOnly();
        }

        private String testName() {
            return values.getOrDefault(ColumnRole.TEST_NAME, "");
        }

        private boolean hasStructuredMeasurement() {
            return (values.containsKey(ColumnRole.RESULT) || values.containsKey(ColumnRole.VALUE))
                    && (values.containsKey(ColumnRole.UNIT)
                    || values.containsKey(ColumnRole.REFERENCE)
                    || values.containsKey(ColumnRole.INTERPRETATION));
        }

        private boolean canAcceptContinuation(HeaderlessRenderedRow continuation, VisualRow continuationRow) {
            if (!hasStructuredMeasurement() || !continuation.testNameOnly() || continuation.testName().isBlank()) {
                return false;
            }
            double gap = continuationRow.bounds().minY() - (centerY + height / 2.0);
            double maxGap = Math.max(height, continuationRow.height()) * STACKED_CELL_VERTICAL_GAP_FACTOR;
            return isStackedVerticalGap(gap, height, continuationRow.height(), maxGap);
        }

        private boolean canAcceptLeadingContinuation(
                HeaderlessRenderedRow continuation,
                VisualRow continuationRow,
                VisualRow measurementRow
        ) {
            if (!hasStructuredMeasurement() || !continuation.testNameOnly() || continuation.testName().isBlank()) {
                return false;
            }
            double gap = measurementRow.bounds().minY() - (continuation.centerY + continuation.height / 2.0);
            double maxGap = Math.max(measurementRow.height(), continuationRow.height()) * STACKED_CELL_VERTICAL_GAP_FACTOR;
            return isStackedVerticalGap(gap, measurementRow.height(), continuationRow.height(), maxGap);
        }

        private HeaderlessRenderedRow appendTestName(String continuation, VisualRow continuationRow) {
            Map<ColumnRole, String> updated = new EnumMap<>(ColumnRole.class);
            updated.putAll(values);
            updated.put(ColumnRole.TEST_NAME, appendTestNameText(testName(), continuation));
            double bottom = Math.max(bottomY, continuationRow.bounds().maxY());
            return new HeaderlessRenderedRow(updated, centerY, bottom - (centerY - height / 2.0), bottom, fallbackText);
        }

        private HeaderlessRenderedRow prependTestName(String continuation) {
            Map<ColumnRole, String> updated = new EnumMap<>(ColumnRole.class);
            updated.putAll(values);
            updated.put(ColumnRole.TEST_NAME, appendTestNameText(continuation, testName()));
            return new HeaderlessRenderedRow(updated, centerY, height, bottomY, fallbackText);
        }

        private String text() {
            List<String> parts = new ArrayList<>();
            for (ColumnRole role : HeaderlessColumns.OUTPUT_ORDER) {
                String text = values.get(role);
                if (text != null && !text.isBlank()) {
                    parts.add(text);
                }
            }
            return parts.isEmpty() ? fallbackText : String.join(" ", parts);
        }
    }

    private final class ColumnBand {
        private final List<TextFragment> fragments = new ArrayList<>();
        private double minX;
        private double maxX;

        private ColumnBand(TextFragment fragment) {
            this.minX = fragment.minX();
            this.maxX = fragment.maxX();
            fragments.add(fragment);
        }

        private void add(TextFragment fragment) {
            minX = Math.min(minX, fragment.minX());
            maxX = Math.max(maxX, fragment.maxX());
            fragments.add(fragment);
        }

        private boolean accepts(TextFragment fragment, double xTolerance) {
            return contains(fragment)
                    || Math.abs(centerX() - fragment.centerX()) <= xTolerance
                    || horizontalOverlap(fragment) >= Math.min(width(), fragment.maxX() - fragment.minX()) * 0.35;
        }

        private boolean contains(TextFragment fragment) {
            double overlap = horizontalOverlap(fragment);
            double minWidth = Math.min(width(), fragment.maxX() - fragment.minX());
            return minWidth > 0 && overlap / minWidth >= 0.35;
        }

        private int score(ColumnRole role) {
            return switch (role) {
                case TEST_NAME -> count(ContentKind.LABEL) * 4
                        + averageTextLength(ContentKind.LABEL) / 8
                        - count(ContentKind.RESULT) * 3
                        - count(ContentKind.REFERENCE) * 4
                        - count(ContentKind.UNIT) * 2;
                case RESULT, VALUE -> count(ContentKind.RESULT) * 5
                        - count(ContentKind.REFERENCE) * 5
                        - count(ContentKind.LABEL) * 3;
                case UNIT -> count(ContentKind.UNIT) * 5
                        - count(ContentKind.LABEL) * 2
                        - count(ContentKind.REFERENCE) * 4;
                case INTERPRETATION -> count(ContentKind.INTERPRETATION) * 4
                        - count(ContentKind.LABEL) * 2;
                case REFERENCE -> count(ContentKind.REFERENCE) * 6
                        - count(ContentKind.RESULT) * 3
                        - count(ContentKind.LABEL) * 3;
            };
        }

        private int count(ContentKind kind) {
            return (int) fragments.stream().filter(fragment -> contentKind(fragment) == kind).count();
        }

        private int averageTextLength(ContentKind kind) {
            List<String> matching = fragments.stream()
                    .filter(fragment -> contentKind(fragment) == kind)
                    .map(TextFragment::text)
                    .toList();
            if (matching.isEmpty()) {
                return 0;
            }
            return (int) matching.stream().mapToInt(String::length).average().orElse(0);
        }

        private double centerX() {
            return (minX + maxX) / 2.0;
        }

        private double width() {
            return maxX - minX;
        }

        private double horizontalOverlap(TextFragment fragment) {
            return Math.max(0, Math.min(maxX, fragment.maxX()) - Math.max(minX, fragment.minX()));
        }
    }

    private record TableColumns(EnumMap<ColumnRole, TextFragment> columns) {
        private static final List<ColumnRole> ROLE_ORDER = List.of(
                ColumnRole.TEST_NAME,
                ColumnRole.RESULT,
                ColumnRole.VALUE,
                ColumnRole.UNIT,
                ColumnRole.INTERPRETATION,
                ColumnRole.REFERENCE);

        ColumnRole nearestRole(TextFragment fragment) {
            return columns.entrySet().stream()
                    .min(Comparator.comparingDouble(entry -> distance(entry.getValue(), fragment)))
                    .map(Map.Entry::getKey)
                    .orElse(null);
        }

        boolean isUnambiguousTestNameOnlyRow(VisualRow row) {
            return !row.fragments().isEmpty()
                    && row.fragments().stream().allMatch(fragment ->
                    nearestRole(fragment) == ColumnRole.TEST_NAME
                            && hasLetter(fragment.text())
                            && !hasDigit(fragment.text()));
        }

        private double distance(TextFragment column, TextFragment fragment) {
            double overlap = column.horizontalOverlap(fragment);
            if (overlap > 0) {
                return -overlap;
            }
            return Math.abs(column.centerX() - fragment.centerX());
        }
    }

    private static final class TableRecord {
        private static final List<ColumnRole> OUTPUT_ORDER = List.of(
                ColumnRole.TEST_NAME,
                ColumnRole.RESULT,
                ColumnRole.VALUE,
                ColumnRole.UNIT,
                ColumnRole.INTERPRETATION,
                ColumnRole.REFERENCE);

        private final EnumMap<ColumnRole, List<TextFragment>> values;
        private final double centerY;
        private final double height;
        private double bottomY;

        private TableRecord(EnumMap<ColumnRole, List<TextFragment>> values, double centerY, double height) {
            this.values = values;
            this.centerY = centerY;
            this.height = height;
            this.bottomY = centerY + height / 2.0;
        }

        private boolean isEmpty() {
            return values.values().stream().flatMap(List::stream).noneMatch(fragment -> !fragment.text().isBlank());
        }

        private boolean isTestNameOnlyContinuation() {
            return values.keySet().stream().allMatch(ColumnRole.TEST_NAME::equals)
                    && values.containsKey(ColumnRole.TEST_NAME);
        }

        private boolean hasStructuredMeasurement() {
            return (values.containsKey(ColumnRole.RESULT) || values.containsKey(ColumnRole.VALUE))
                    && (values.containsKey(ColumnRole.UNIT)
                    || values.containsKey(ColumnRole.REFERENCE)
                    || values.containsKey(ColumnRole.INTERPRETATION));
        }

        private boolean canAcceptContinuation(TableRecord continuation, VisualRow continuationRow) {
            if (!hasStructuredMeasurement() || !continuation.isTestNameOnlyContinuation()
                    || continuation.testName().isBlank()) {
                return false;
            }
            double gap = continuationRow.bounds().minY() - bottomY;
            double maxGap = Math.max(height, continuationRow.height()) * STACKED_CELL_VERTICAL_GAP_FACTOR;
            return isStackedVerticalGap(gap, height, continuationRow.height(), maxGap);
        }

        private boolean canAcceptLooseContinuation(VisualRow continuationRow) {
            if (!hasStructuredMeasurement()) {
                return false;
            }
            double gap = continuationRow.bounds().minY() - bottomY;
            double maxGap = Math.max(height, continuationRow.height()) * STACKED_CELL_VERTICAL_GAP_FACTOR;
            return isStackedVerticalGap(gap, height, continuationRow.height(), maxGap);
        }

        private boolean canAcceptLeadingContinuation(TableRecord continuation, VisualRow measurementRow) {
            if (!hasStructuredMeasurement() || !continuation.isTestNameOnlyContinuation()
                    || continuation.testName().isBlank()) {
                return false;
            }
            double gap = measurementRow.bounds().minY() - (continuation.centerY + continuation.height / 2.0);
            double maxGap = Math.max(measurementRow.height(), continuation.height) * STACKED_CELL_VERTICAL_GAP_FACTOR;
            return isStackedVerticalGap(gap, measurementRow.height(), continuation.height, maxGap);
        }

        private boolean canAcceptLooseLeadingContinuation(VisualRow continuationRow) {
            if (!hasStructuredMeasurement()) {
                return false;
            }
            double gap = centerY - height / 2.0 - continuationRow.bounds().maxY();
            double maxGap = Math.max(height, continuationRow.height()) * STACKED_CELL_VERTICAL_GAP_FACTOR;
            return isStackedVerticalGap(gap, height, continuationRow.height(), maxGap);
        }

        private void appendTestName(String continuation, VisualRow continuationRow) {
            values.computeIfAbsent(ColumnRole.TEST_NAME, ignored -> new ArrayList<>())
                    .add(new TextFragment(continuation, 0, 1, continuationRow.bounds().minY(), continuationRow.bounds().maxY()));
            bottomY = Math.max(bottomY, continuationRow.bounds().maxY());
        }

        private void prependTestName(String continuation) {
            values.computeIfAbsent(ColumnRole.TEST_NAME, ignored -> new ArrayList<>())
                    .add(new TextFragment(continuation, -1, 0, centerY, centerY + height));
        }

        private String testName() {
            return columnText(ColumnRole.TEST_NAME);
        }

        private String text() {
            List<String> parts = new ArrayList<>();
            for (ColumnRole role : OUTPUT_ORDER) {
                String text = columnText(role);
                if (!text.isBlank()) {
                    parts.add(text);
                }
            }
            return String.join(" ", parts);
        }

        private String columnText(ColumnRole role) {
            List<TextFragment> fragments = values.get(role);
            if (fragments == null || fragments.isEmpty()) {
                return "";
            }
            return String.join(" ", fragments.stream()
                    .sorted(columnComparator(role))
                    .map(fragment -> outputText(fragment.text()))
                    .toList());
        }

        private Comparator<TextFragment> columnComparator(ColumnRole role) {
            Comparator<TextFragment> yThenX = Comparator.comparingDouble(TextFragment::centerY)
                    .thenComparingDouble(TextFragment::minX);
            if (role != ColumnRole.TEST_NAME) {
                return yThenX;
            }
            return Comparator.comparingInt((TextFragment fragment) -> containsLatin(fragment.text()) ? 0 : 1)
                    .thenComparing(yThenX);
        }

        private boolean containsLatin(String text) {
            return text != null && text.codePoints().anyMatch(codePoint ->
                    (codePoint >= 'A' && codePoint <= 'Z') || (codePoint >= 'a' && codePoint <= 'z'));
        }
    }

    private static final class PositionedTextCollector extends PDFTextStripper {
        private final PdfBoxPageLayoutCapture layoutCapture = new PdfBoxPageLayoutCapture();
        private final List<TextFragment> fragments = new ArrayList<>();
        private final List<Glyph> glyphs = new ArrayList<>();

        private PositionedTextCollector(int pageNumber) throws IOException {
            setStartPage(pageNumber);
            setEndPage(pageNumber);
        }

        private List<TextFragment> fragments() {
            List<TextFragment> glyphFragments = glyphFragments();
            if (!glyphFragments.isEmpty()) {
                return glyphFragments;
            }
            return List.copyOf(fragments);
        }

        @Override
        protected void writeString(String text, List<TextPosition> textPositions) {
            TextFragment fragment = fragment(text, textPositions);
            if (fragment != null) {
                fragments.add(fragment);
            }
        }

        @Override
        protected void processTextPosition(TextPosition text) {
            layoutCapture.accept(text);
            Glyph glyph = glyph(text);
            if (glyph != null) {
                glyphs.add(glyph);
            }
            super.processTextPosition(text);
        }

        private List<TextFragment> glyphFragments() {
            List<VisualGlyphRow> rows = new ArrayList<>();
            glyphs.stream()
                    .sorted(Comparator.comparingDouble(Glyph::centerY).thenComparingDouble(Glyph::minX))
                    .forEach(glyph -> {
                        VisualGlyphRow row = rows.stream()
                                .filter(candidate -> candidate.sameRow(glyph))
                                .min(Comparator.comparingDouble(candidate -> Math.abs(candidate.centerY() - glyph.centerY())))
                                .orElse(null);
                        if (row == null) {
                            rows.add(new VisualGlyphRow(glyph));
                        } else {
                            row.add(glyph);
                        }
                    });
            return rows.stream()
                    .sorted(Comparator.comparingDouble(VisualGlyphRow::centerY))
                    .flatMap(row -> row.fragments().stream())
                    .toList();
        }

        private TextFragment fragment(String text, List<TextPosition> positions) {
            if (text == null || text.isBlank() || positions == null || positions.isEmpty()) {
                return null;
            }
            double minX = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            for (TextPosition position : positions) {
                String unicode = position.getUnicode();
                if (unicode == null || unicode.isBlank()) {
                    continue;
                }
                double x = position.getXDirAdj();
                double y = position.getYDirAdj();
                double width = Math.max(position.getWidthDirAdj(), 0);
                double height = Math.max(position.getHeightDir(), position.getFontSizeInPt());
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x + width);
                minY = Math.min(minY, y - height);
                maxY = Math.max(maxY, y);
            }
            if (!Double.isFinite(minX) || maxX <= minX || maxY <= minY) {
                return null;
            }
            return new TextFragment(text, minX, maxX, minY, maxY);
        }

        private Glyph glyph(TextPosition position) {
            if (position == null || position.getUnicode() == null || position.getUnicode().isBlank()) {
                return null;
            }
            double x = position.getXDirAdj();
            double y = position.getYDirAdj();
            double width = Math.max(position.getWidthDirAdj(), 0);
            double height = Math.max(position.getHeightDir(), position.getFontSizeInPt());
            if (width <= 0 || height <= 0) {
                return null;
            }
            return new Glyph(position.getUnicode(), x, x + width, y - height, y, position.getWidthOfSpace());
        }
    }

    private record Glyph(String text, double minX, double maxX, double minY, double maxY, double widthOfSpace) {
        double centerY() {
            return (minY + maxY) / 2.0;
        }

        double height() {
            return maxY - minY;
        }

        double verticalOverlap(Glyph other) {
            return Math.max(0, Math.min(maxY, other.maxY) - Math.max(minY, other.minY));
        }
    }

    private static final class VisualGlyphRow {
        private final List<Glyph> glyphs = new ArrayList<>();

        private VisualGlyphRow(Glyph glyph) {
            glyphs.add(glyph);
        }

        private void add(Glyph glyph) {
            glyphs.add(glyph);
        }

        private boolean sameRow(Glyph glyph) {
            double rowHeight = height();
            double centerTolerance = Math.max(rowHeight, glyph.height()) * 0.55;
            double minHeight = Math.min(rowHeight, glyph.height());
            double overlap = bounds().verticalOverlap(glyph);
            return Math.abs(centerY() - glyph.centerY()) <= centerTolerance
                    || (minHeight > 0 && overlap / minHeight >= 0.35);
        }

        private List<TextFragment> fragments() {
            List<Glyph> ordered = glyphs.stream()
                    .sorted(Comparator.comparingDouble(Glyph::minX))
                    .toList();
            List<TextFragment> fragments = new ArrayList<>();
            List<Glyph> current = new ArrayList<>();
            Glyph previous = null;
            for (Glyph glyph : ordered) {
                if (previous != null && startsNewFragment(previous, glyph)) {
                    fragments.add(fragment(current));
                    current = new ArrayList<>();
                }
                current.add(glyph);
                previous = glyph;
            }
            if (!current.isEmpty()) {
                fragments.add(fragment(current));
            }
            return fragments;
        }

        private boolean startsNewFragment(Glyph previous, Glyph current) {
            double gap = current.minX() - previous.maxX();
            if (gap <= 0) {
                return false;
            }
            double spaceWidth = Math.max(previous.widthOfSpace(), current.widthOfSpace());
            double height = Math.max(previous.height(), current.height());
            return gap > Math.max(spaceWidth * 0.5, height * 0.25);
        }

        private TextFragment fragment(List<Glyph> glyphs) {
            StringBuilder text = new StringBuilder();
            Glyph previous = null;
            for (Glyph glyph : glyphs) {
                if (previous != null && hasGeometrySupportedWordGap(previous, glyph)) {
                    text.append(' ');
                }
                text.append(glyph.text());
                previous = glyph;
            }
            double minX = glyphs.stream().mapToDouble(Glyph::minX).min().orElse(0);
            double maxX = glyphs.stream().mapToDouble(Glyph::maxX).max().orElse(0);
            double minY = glyphs.stream().mapToDouble(Glyph::minY).min().orElse(0);
            double maxY = glyphs.stream().mapToDouble(Glyph::maxY).max().orElse(0);
            return new TextFragment(text.toString(), minX, maxX, minY, maxY);
        }

        private boolean hasGeometrySupportedWordGap(Glyph previous, Glyph current) {
            if (!isSingleLetter(previous.text()) || !isSingleLetter(current.text())) {
                return false;
            }
            double gap = current.minX() - previous.maxX();
            if (gap <= 0) {
                return false;
            }
            double spaceWidth = Math.max(previous.widthOfSpace(), current.widthOfSpace());
            if (spaceWidth <= 0 || !Double.isFinite(spaceWidth)) {
                return false;
            }
            return gap >= spaceWidth * 0.75 && gap <= spaceWidth * 1.5;
        }

        private boolean isSingleLetter(String text) {
            return text != null && text.codePointCount(0, text.length()) == 1
                    && text.codePoints().allMatch(Character::isLetter);
        }

        private double centerY() {
            return bounds().centerY();
        }

        private double height() {
            return bounds().height();
        }

        private Glyph bounds() {
            double minX = glyphs.stream().mapToDouble(Glyph::minX).min().orElse(0);
            double maxX = glyphs.stream().mapToDouble(Glyph::maxX).max().orElse(0);
            double minY = glyphs.stream().mapToDouble(Glyph::minY).min().orElse(0);
            double maxY = glyphs.stream().mapToDouble(Glyph::maxY).max().orElse(0);
            return new Glyph("", minX, maxX, minY, maxY, 0);
        }
    }
}
