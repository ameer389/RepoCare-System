package com.repocare.backend.report.extraction;

import com.repocare.backend.report.extraction.LogicalLabRow.AssociationStatus;
import com.repocare.backend.report.extraction.LogicalLabRow.Role;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure, opt-in shadow analysis. Production extraction and parsing never call this class. */
public final class LogicalLabRowReconstructor {
    private static final String NUMBER = "-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?";
    private static final Pattern RANGE = Pattern.compile("(?:" + NUMBER + "[-–−]" + NUMBER + "|[<>]=?" + NUMBER + ")");
    private static final Pattern NUMBER_ONLY = Pattern.compile("[<>]=?" + NUMBER + "|" + NUMBER);
    private static final Pattern NUMBER_UNIT = Pattern.compile("^([<>]=?" + NUMBER + "|" + NUMBER + ")\\s+(.+)$");
    private static final Pattern STRUCTURED_RESULT = Pattern.compile(
            "^(?:[:=?]\\s*)*(?:([HL])\\s*)?(" + NUMBER + ")$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PARENTHESIZED_BOUNDS = Pattern.compile(
            "^[\\(\\[]\\s*(" + NUMBER + ")\\s+(" + NUMBER + ")\\s*[\\)\\]\\(]$");
    private static final Pattern CATEGORICAL = Pattern.compile("(?i)negative|positive|reactive|non[ -]?reactive|detected|not detected");
    private static final Pattern FLAG = Pattern.compile("(?i)h|l|high|low|normal|abnormal|borderline");
    private static final Pattern VALUE_GROUP_HEADER = Pattern.compile(
            "(?i)^(?:relative|percent|absolute)\\s+values?$");
    private static final Pattern METADATA = Pattern.compile(
            "(?i)^(?:page\\s*\\d|printed(?:\\s*date|\\s*on)?|version\\b|section\\b|report\\s*(?:date|id)|patient\\s*(?:name|id)|date\\s*:).*");
    private static final Comparator<PositionedText> SOURCE_ORDER = Comparator
            .comparingDouble((PositionedText e) -> e.boundingBox().top())
            .thenComparingDouble(e -> e.boundingBox().left()).thenComparing(PositionedText::id);

    public List<LogicalLabRow> reconstruct(ExtractedPage page) {
        if (page == null || page.layout() == null) {
            return List.of();
        }
        List<PositionedText> evidence = canonicalEvidence(page.layout());
        List<PhysicalRow> physical = joinWrappedUnits(physicalRows(evidence));
        List<LogicalLabRow> multiple = new ArrayList<>(
                new MeasurementGroupLayoutReconstructor().reconstruct(page.pageNumber(), evidence));
        multiple.addAll(reconstructPhysicalValueGroups(page.pageNumber(), physical, multiple));
        List<LogicalLabRow> parenthesized = reconstructHeaderlessParenthesized(page.pageNumber(), physical);
        List<LogicalLabRow> splitMeasurements = reconstructSplitMeasurements(page.pageNumber(), physical);
        List<List<PhysicalRow>> regions = regions(physical);
        List<LogicalLabRow> result = new ArrayList<>();
        int regionNumber = 0;
        for (List<PhysicalRow> region : regions) {
            Schema schema = schema(region);
            if (schema == null) {
                continue;
            }
            String regionId = "page-" + page.pageNumber() + "-region-" + ++regionNumber;
            for (Draft draft : reconstructRegion(region, schema)) {
                int order = result.size() + 1;
                result.add(draft.finish(page.pageNumber(), regionId, order));
            }
        }
        Set<String> owned = new HashSet<>();
        List<LogicalLabRow> structured = new ArrayList<>(multiple);
        structured.addAll(parenthesized);
        structured.addAll(splitMeasurements);
        for (LogicalLabRow row : structured) {
            row.sourceIdsByRole().values().forEach(owned::addAll);
            row.measurementGroups().forEach(g -> g.sourceIdsByRole().values().forEach(owned::addAll));
        }
        result.removeIf(row -> row.sourceIdsByRole().values().stream().flatMap(List::stream).anyMatch(owned::contains));
        result.addAll(structured);
        return List.copyOf(result);
    }

    private List<LogicalLabRow> reconstructSplitMeasurements(int page, List<PhysicalRow> rows) {
        List<PhysicalRow> complete = rows.stream().filter(row -> {
            List<Cell> results = row.cells.stream().filter(cell -> resultLike(cell.text)).toList();
            List<Cell> units = row.cells.stream().filter(cell -> unitLike(cell.text)).toList();
            return results.size() == 1 && units.size() == 1
                    && row.cells.stream().anyMatch(cell -> cell.box.right() < results.get(0).box.left()
                            && cell.text.codePoints().anyMatch(Character::isLetter));
        }).toList();
        if (complete.size() < 3) return List.of();
        Band resultBand = repeatedBand(complete.stream().flatMap(row -> row.cells.stream())
                .filter(cell -> resultLike(cell.text)).toList(), 3);
        Band unitBand = repeatedBand(complete.stream().flatMap(row -> row.cells.stream())
                .filter(cell -> unitLike(cell.text)).toList(), 3);
        if (resultBand == null || unitBand == null) return List.of();

        List<LogicalLabRow> output = new ArrayList<>();
        for (int index = 0; index < rows.size(); index++) {
            PhysicalRow resultRow = rows.get(index);
            List<Cell> results = resultRow.cells.stream()
                    .filter(resultBand::accepts).filter(cell -> resultLike(cell.text)).toList();
            if (results.size() != 1 || resultRow.cells.stream().anyMatch(unitBand::accepts)) continue;
            Cell resultCell = results.get(0);
            List<Cell> labels = resultRow.cells.stream().filter(cell -> cell.box.right() < resultCell.box.left())
                    .filter(cell -> cell.text.codePoints().anyMatch(Character::isLetter)).toList();
            List<Cell> units = List.of();
            if (labels.size() == 1) {
                List<Cell> detachedUnits = new ArrayList<>();
                for (int candidateIndex = Math.max(0, index - 1);
                        candidateIndex <= Math.min(rows.size() - 1, index + 1); candidateIndex++) {
                    if (candidateIndex == index) continue;
                    int from = Math.min(candidateIndex, index) + 1;
                    int to = Math.max(candidateIndex, index);
                    if (rows.subList(from, to).stream().anyMatch(row -> boundary(row) || header(row) != null)) continue;
                    PhysicalRow candidate = rows.get(candidateIndex);
                    if (Math.abs(centerY(candidate.box) - centerY(resultRow.box))
                            > Math.max(height(candidate.box), height(resultRow.box)) * 1.8) continue;
                    if (candidate.cells.size() == 1 && unitBand.accepts(candidate.cells.get(0))
                            && extendedUnitLike(candidate.cells.get(0).text)) {
                        detachedUnits.add(candidate.cells.get(0));
                    }
                }
                if (detachedUnits.size() == 1) units = List.of(detachedUnits.get(0));
            } else {
                List<Integer> owners = new ArrayList<>();
                for (int candidateIndex = Math.max(0, index - 2); candidateIndex < index; candidateIndex++) {
                    PhysicalRow candidate = rows.get(candidateIndex);
                    if (rows.subList(candidateIndex + 1, index).stream()
                            .anyMatch(row -> boundary(row) || header(row) != null)) continue;
                    if (Math.abs(centerY(candidate.box) - centerY(resultRow.box))
                            > Math.max(height(candidate.box), height(resultRow.box)) * 1.8) continue;
                    boolean label = candidate.cells.stream().anyMatch(cell -> cell.box.right() < resultCell.box.left()
                            && cell.text.codePoints().anyMatch(Character::isLetter));
                    boolean unit = candidate.cells.stream().anyMatch(cell -> unitBand.accepts(cell)
                            && extendedUnitLike(cell.text));
                    boolean otherResult = candidate.cells.stream().anyMatch(cell -> resultLike(cell.text));
                    if (label && unit && !otherResult) owners.add(candidateIndex);
                }
                if (owners.size() != 1) continue;
                PhysicalRow owner = rows.get(owners.get(0));
                labels = owner.cells.stream().filter(cell -> cell.box.right() < resultCell.box.left())
                        .filter(cell -> cell.text.codePoints().anyMatch(Character::isLetter)).toList();
                units = owner.cells.stream().filter(unitBand::accepts)
                        .filter(cell -> extendedUnitLike(cell.text)).toList();
            }
            if (labels.size() != 1 || units.size() != 1) continue;
            Cell unit = units.get(0);
            String unitText = unit.text;
            List<String> unitIds = new ArrayList<>(unit.ids);
            if (compact(unitText).matches("(?i).*/1\\.73")) {
                List<Cell> suffixes = rows.subList(index + 1, Math.min(rows.size(), index + 4)).stream()
                        .flatMap(row -> row.cells.stream())
                        .filter(unitBand::accepts)
                        .filter(cell -> compact(cell.text).matches("(?i)m(?:2|²|\\uFFFD)"))
                        .filter(cell -> cell.box.top() - unit.box.bottom()
                                <= Math.max(height(cell.box), height(unit.box)) * 1.5)
                        .toList();
                if (suffixes.size() == 1) {
                    unitText += suffixes.get(0).text;
                    unitIds.addAll(suffixes.get(0).ids);
                }
            }
            Matcher result = STRUCTURED_RESULT.matcher(resultCell.text);
            if (!result.matches()) continue;
            EnumMap<Role, List<String>> sources = new EnumMap<>(Role.class);
            sources.put(Role.LABEL, labels.get(0).ids);
            sources.put(Role.RESULT, resultCell.ids);
            sources.put(Role.UNIT, List.copyOf(unitIds));
            String region = "page-" + page + "-split-measurement-" + index;
            output.add(new LogicalLabRow(region + "-row-1", page, region, output.size() + 1,
                    labels.get(0).text, result.group(2), unitText, "", "", sources,
                    AssociationStatus.RELIABLE, List.of()));
        }
        return List.copyOf(output);
    }

    private boolean extendedUnitLike(String text) {
        return unitLike(text) || compact(text).matches(
                "(?i)[\\p{L}µμ]+/[\\p{L}µμ]+/\\d+(?:\\.\\d+)?");
    }

    /**
     * Native PDFs can expose a table entirely as individual glyphs.  The ordinary
     * measurement-group path intentionally consumes provider elements, so a heading
     * such as "Percent Values" is not visible there as a token.  Reuse the already
     * geometry-coalesced physical rows for this header family, retaining the original
     * glyph IDs as provenance and requiring two complete, repeated column groups.
     */
    private List<LogicalLabRow> reconstructPhysicalValueGroups(
            int page, List<PhysicalRow> rows, List<LogicalLabRow> existing
    ) {
        Set<String> existingHeaderIds = existing.stream()
                .flatMap(row -> row.measurementGroups().stream())
                .flatMap(group -> group.headerSourceIds().stream())
                .collect(java.util.stream.Collectors.toSet());
        List<LogicalLabRow> output = new ArrayList<>();
        for (int headerIndex = 0; headerIndex < rows.size(); headerIndex++) {
            PhysicalRow headerRow = rows.get(headerIndex);
            List<Cell> headers = headerRow.cells.stream()
                    .filter(cell -> VALUE_GROUP_HEADER.matcher(cell.text).matches())
                    .sorted(Comparator.comparingDouble(cell -> cell.box.left())).toList();
            if (headers.size() < 2
                    || headers.stream().flatMap(cell -> cell.ids.stream()).anyMatch(existingHeaderIds::contains)) {
                continue;
            }
            boolean relative = headers.stream().anyMatch(cell -> cell.text.toLowerCase(Locale.ROOT)
                    .matches("(?:relative|percent)\\s+values?"));
            boolean absolute = headers.stream().anyMatch(cell -> cell.text.toLowerCase(Locale.ROOT)
                    .matches("absolute\\s+values?"));
            if (!relative || !absolute) {
                continue;
            }
            double[] boundaries = new double[headers.size() + 1];
            boundaries[0] = Math.max(0, headers.get(0).box.left() - width(headers.get(0).box));
            for (int index = 1; index < headers.size(); index++) {
                boundaries[index] = (headers.get(index - 1).box.right() + headers.get(index).box.left()) / 2;
            }
            boundaries[headers.size()] = 1;
            List<LogicalLabRow> table = new ArrayList<>();
            PhysicalRow previous = headerRow;
            for (int rowIndex = headerIndex + 1; rowIndex < rows.size(); rowIndex++) {
                PhysicalRow row = rows.get(rowIndex);
                if (row.box.top() - previous.box.bottom()
                        > Math.max(height(row.box), height(previous.box)) * 6) {
                    break;
                }
                if (boundary(row) || header(row) != null) {
                    break;
                }
                previous = row;
                List<Cell> labels = row.cells.stream()
                        .filter(cell -> cell.box.right() < boundaries[0]).toList();
                String label = joinCells(labels).replaceAll("^[â– â€¢]\\s*", "").trim();
                if (label.isBlank() || !label.codePoints().anyMatch(Character::isLetter)) {
                    if (!table.isEmpty()) break;
                    continue;
                }
                List<LogicalMeasurementGroup> groups = new ArrayList<>();
                for (int groupIndex = 0; groupIndex < headers.size(); groupIndex++) {
                    double left = boundaries[groupIndex];
                    double right = boundaries[groupIndex + 1];
                    List<Cell> owned = row.cells.stream()
                            .filter(cell -> centerX(cell.box) >= left && centerX(cell.box) < right)
                            .toList();
                    List<Cell> results = owned.stream().filter(cell -> kind(cell.text) == Role.RESULT).toList();
                    List<Cell> units = owned.stream().filter(cell -> kind(cell.text) == Role.UNIT).toList();
                    List<Cell> references = owned.stream().filter(cell -> kind(cell.text) == Role.REFERENCE).toList();
                    List<Cell> flags = owned.stream().filter(cell -> kind(cell.text) == Role.INTERPRETATION).toList();
                    if (results.size() != 1 || units.size() != 1 || references.size() != 1 || flags.size() > 1
                            || owned.size() != results.size() + units.size() + references.size() + flags.size()) {
                        groups.clear();
                        break;
                    }
                    Matcher result = STRUCTURED_RESULT.matcher(results.get(0).text);
                    if (!result.matches()) {
                        groups.clear();
                        break;
                    }
                    EnumMap<Role, List<String>> sources = new EnumMap<>(Role.class);
                    sources.put(Role.RESULT, results.get(0).ids);
                    sources.put(Role.UNIT, units.get(0).ids);
                    sources.put(Role.REFERENCE, references.get(0).ids);
                    if (!flags.isEmpty()) sources.put(Role.INTERPRETATION, flags.get(0).ids);
                    String flag = result.group(1) == null
                            ? flags.stream().map(cell -> cell.text).findFirst().orElse("")
                            : result.group(1).toUpperCase(Locale.ROOT);
                    Cell groupHeader = headers.get(groupIndex);
                    groups.add(new LogicalMeasurementGroup(result.group(2), units.get(0).text, flag,
                            references.get(0).text, groupHeader.text, groupHeader.ids,
                            new BoundingBox(left, row.box.top(), right, row.box.bottom()), sources));
                }
                if (groups.size() != headers.size()) {
                    if (!table.isEmpty()) break;
                    continue;
                }
                EnumMap<Role, List<String>> sources = new EnumMap<>(Role.class);
                sources.put(Role.LABEL, labels.stream().flatMap(cell -> cell.ids.stream()).toList());
                String region = "page-" + page + "-physical-value-groups-" + headerIndex;
                table.add(new LogicalLabRow(region + "-row-" + (table.size() + 1), page, region,
                        output.size() + table.size() + 1, label, "", "", "", "", sources,
                        AssociationStatus.RELIABLE, List.of(), groups));
            }
            if (table.size() >= 2) output.addAll(table);
        }
        return List.copyOf(output);
    }

    private List<LogicalLabRow> reconstructHeaderlessParenthesized(int page, List<PhysicalRow> rows) {
        List<ParenthesizedRecord> candidates = new ArrayList<>();
        for (int index = 0; index < rows.size(); index++) {
            ParenthesizedRecord record = parenthesizedRecord(rows.get(index), index);
            if (record != null) candidates.add(record);
        }
        List<LogicalLabRow> result = new ArrayList<>();
        Set<Integer> emittedRows = new HashSet<>();
        for (int start = 0; start < candidates.size();) {
            int end = start;
            while (end + 1 < candidates.size()
                    && tableSequenceContinues(rows, candidates.get(end), candidates.get(end + 1))
                    && adjacentColumns(candidates.get(start), candidates.get(end + 1))) {
                end++;
            }
            if (end - start + 1 >= 3) {
                ParenthesizedRecord schema = candidates.get(start);
                int sectionEnd = sectionEnd(rows, candidates.get(end).rowIndex + 1, schema);
                String region = "page-" + page + "-parenthesized-" + schema.rowIndex;
                for (ParenthesizedRecord record : candidates) {
                    if (record.rowIndex < schema.rowIndex || record.rowIndex > sectionEnd
                            || emittedRows.contains(record.rowIndex) || !adjacentColumns(schema, record)) {
                        continue;
                    }
                    result.add(logicalRow(page, region, result.size() + 1, record));
                    emittedRows.add(record.rowIndex);
                }
            }
            start = end + 1;
        }
        return List.copyOf(result);
    }

    private boolean tableSequenceContinues(List<PhysicalRow> rows, ParenthesizedRecord previous,
            ParenthesizedRecord next) {
        if (next.rowIndex == previous.rowIndex + 1) {
            return true;
        }
        double labelLeft = union(previous.label.stream().map(c -> c.box).toList()).left();
        double measurementRight = union(previous.reference.stream().map(c -> c.box).toList()).right()
                + height(previous.result.box) * 2;
        return rows.subList(previous.rowIndex + 1, next.rowIndex).stream().allMatch(row ->
                row.cells.stream().allMatch(cell -> cell.box.left() > measurementRight)
                        && row.box.left() > labelLeft);
    }

    private LogicalLabRow logicalRow(int page, String region, int order, ParenthesizedRecord record) {
        EnumMap<Role, List<String>> sources = new EnumMap<>(Role.class);
        sources.put(Role.LABEL, record.label.stream().flatMap(c -> c.ids.stream()).toList());
        sources.put(Role.RESULT, record.result.ids);
        sources.put(Role.UNIT, record.unit.stream().flatMap(c -> c.ids.stream()).toList());
        sources.put(Role.REFERENCE, record.reference.stream().flatMap(c -> c.ids.stream()).toList());
        if (!record.flag.isEmpty()) {
            sources.put(Role.INTERPRETATION, record.markerIds);
        }
        return new LogicalLabRow(region + "-row-" + order, page, region, order,
                joinCells(record.label), record.value, joinCells(record.unit), record.flag,
                record.minimum + "-" + record.maximum, sources, AssociationStatus.RELIABLE, List.of());
    }

    private int sectionEnd(List<PhysicalRow> rows, int start, ParenthesizedRecord schema) {
        double labelBoundary = (union(schema.label.stream().map(c -> c.box).toList()).right()
                + schema.result.box.left()) / 2;
        double measurementRight = union(schema.reference.stream().map(c -> c.box).toList()).right()
                + height(schema.result.box) * 2;
        for (int index = start; index < rows.size(); index++) {
            PhysicalRow row = rows.get(index);
            boolean leftText = row.cells.stream()
                    .filter(cell -> cell.box.right() < labelBoundary)
                    .map(Cell::text).anyMatch(text -> text.codePoints().anyMatch(Character::isLetter));
            boolean measurementEvidence = row.cells.stream().anyMatch(cell -> centerX(cell.box) >= labelBoundary
                    && centerX(cell.box) <= measurementRight
                    && (resultLike(cell.text) || STRUCTURED_RESULT.matcher(cell.text).matches()));
            if (leftText && !measurementEvidence) {
                return index - 1;
            }
        }
        return rows.size() - 1;
    }

    private ParenthesizedRecord parenthesizedRecord(PhysicalRow row, int rowIndex) {
        List<Cell> cells = row.cells;
        for (int referenceStart = 1; referenceStart < cells.size(); referenceStart++) {
            for (int referenceEnd = referenceStart; referenceEnd < Math.min(cells.size(), referenceStart + 4); referenceEnd++) {
                Matcher reference = PARENTHESIZED_BOUNDS.matcher(joinCells(cells.subList(referenceStart, referenceEnd + 1)));
                if (!reference.matches()) continue;
                for (int unitStart = referenceStart - 1; unitStart >= 1; unitStart--) {
                    List<Cell> unit = cells.subList(unitStart, referenceStart);
                    if (!unitLike(joinCells(unit))) continue;
                    if (cells.subList(0, unitStart).stream()
                            .filter(cell -> STRUCTURED_RESULT.matcher(cell.text).matches()).count() != 1) continue;
                    for (int resultIndex = unitStart - 1; resultIndex >= 0; resultIndex--) {
                        Matcher result = STRUCTURED_RESULT.matcher(cells.get(resultIndex).text);
                        if (!result.matches()) {
                            if (!cells.get(resultIndex).text.matches("[:=?]|(?i)[HL]")) break;
                            continue;
                        }
                        List<Cell> label = cells.subList(0, resultIndex).stream()
                                .filter(cell -> !cell.text.matches("[:=?]") && !FLAG.matcher(cell.text).matches()).toList();
                        if (label.isEmpty() || !joinCells(label).codePoints().anyMatch(Character::isLetter)) continue;
                        List<String> markerIds = cells.subList(0, resultIndex).stream()
                                .filter(cell -> FLAG.matcher(cell.text).matches()).flatMap(cell -> cell.ids.stream()).toList();
                        String flag = result.group(1) == null ? cells.subList(0, resultIndex).stream()
                                .map(cell -> cell.text).filter(text -> FLAG.matcher(text).matches()).findFirst().orElse("")
                                : result.group(1).toUpperCase(Locale.ROOT);
                        return new ParenthesizedRecord(rowIndex, List.copyOf(label), cells.get(resultIndex),
                                List.copyOf(unit), List.copyOf(cells.subList(referenceStart, referenceEnd + 1)),
                                result.group(2), flag, markerIds, reference.group(1), reference.group(2));
                    }
                }
            }
        }
        return null;
    }

    private boolean adjacentColumns(ParenthesizedRecord first, ParenthesizedRecord candidate) {
        double tolerance = Math.max(height(first.result.box), height(candidate.result.box)) * 3;
        return sameColumn(first.result.box, candidate.result.box, tolerance)
                && sameColumn(union(first.unit.stream().map(c -> c.box).toList()),
                        union(candidate.unit.stream().map(c -> c.box).toList()), tolerance)
                && sameColumn(union(first.reference.stream().map(c -> c.box).toList()),
                        union(candidate.reference.stream().map(c -> c.box).toList()), tolerance);
    }

    private static boolean sameColumn(BoundingBox first, BoundingBox second, double tolerance) {
        return Math.abs(centerX(first) - centerX(second)) <= tolerance
                || Math.abs(first.left() - second.left()) <= tolerance
                || Math.abs(first.right() - second.right()) <= tolerance;
    }

    private static String joinCells(List<Cell> cells) {
        return cells.stream().map(Cell::text).reduce((left, right) -> left + " " + right).orElse("")
                .replaceAll("\\s+", " ").trim();
    }

    private List<PhysicalRow> joinWrappedUnits(List<PhysicalRow> rows) {
        List<PhysicalRow> joined = new ArrayList<>(rows);
        for (int i=0;i+1<joined.size();i++) {
            PhysicalRow current=joined.get(i), next=joined.get(i+1);
            if (!adjacent(current.box,next.box) || next.cells.stream().anyMatch(c -> resultLike(c.text))) continue;
            List<Cell> cells=new ArrayList<>(current.cells), remainder=new ArrayList<>(next.cells);
            for(int j=0;j<cells.size();j++) {
                Cell prefix=cells.get(j);
                if (!compact(prefix.text).matches("[\\p{L}0-9^*]+/")) continue;
                List<Cell> suffixes=remainder.stream().filter(c -> c.text.matches("[\\p{L}µμ]+")
                        && c.box.left() >= prefix.box.left()-height(prefix.box)*.5
                        && c.box.right() <= prefix.box.right()+height(prefix.box)*.5).toList();
                if(suffixes.size()!=1) continue;
                Cell suffix=suffixes.get(0);
                String text=prefix.text+suffix.text;
                if(!unitLike(text)) continue;
                List<String> ids=new ArrayList<>(prefix.ids); ids.addAll(suffix.ids);
                cells.set(j,new Cell(text,union(List.of(prefix.box,suffix.box)),List.copyOf(ids)));
                remainder.remove(suffix);
            }
            joined.set(i,new PhysicalRow(List.copyOf(cells),current.box));
            joined.set(i+1,new PhysicalRow(List.copyOf(remainder),next.box));
        }
        return joined.stream().filter(r -> !r.cells.isEmpty()).toList();
    }

    private List<PositionedText> canonicalEvidence(PageLayout layout) {
        List<PositionedText> elements = layout.elements();
        Set<String> suppressed = new HashSet<>();
        for (PositionedText line : elements) {
            if (line.granularity() != TextGranularity.LINE) {
                continue;
            }
            List<PositionedText> tokens = elements.stream()
                    .filter(e -> e.granularity() == TextGranularity.TOKEN)
                    .filter(e -> line.id().equals(e.sourceGroupId())
                            || (e.sourceGroupId() == null && contains(line.boundingBox(), e.boundingBox())))
                    .sorted(SOURCE_ORDER).toList();
            if (tokens.isEmpty()) {
                continue;
            }
            String tokenText = tokens.stream().map(PositionedText::text).reduce("", String::concat);
            if (compact(line.text()).equals(compact(tokenText))) {
                suppressed.add(line.id());
            } else {
                // A partial group is represented by its real, unsplit line box, never invented token boxes.
                tokens.forEach(token -> suppressed.add(token.id()));
            }
        }
        return elements.stream().filter(e -> !suppressed.contains(e.id()))
                .filter(e -> !e.text().isBlank() && height(e.boundingBox()) > 0)
                .sorted(SOURCE_ORDER).toList();
    }

    private List<PhysicalRow> physicalRows(List<PositionedText> elements) {
        List<List<PositionedText>> rows = new ArrayList<>();
        for (PositionedText element : elements) {
            // Compare with a fixed first element, not an expanding box: avoid transitive row merging.
            List<List<PositionedText>> matches = rows.stream().filter(row -> {
                BoundingBox first = row.get(0).boundingBox();
                return Math.abs(centerY(first) - centerY(element.boundingBox()))
                        <= Math.min(height(first), height(element.boundingBox())) * 0.35;
            }).toList();
            if (matches.size() == 1) {
                matches.get(0).add(element);
            } else {
                rows.add(new ArrayList<>(List.of(element)));
            }
        }
        return rows.stream().map(this::cells).sorted(Comparator.comparingDouble(row -> row.box.top())).toList();
    }

    private PhysicalRow cells(List<PositionedText> row) {
        List<PositionedText> ordered = row.stream().sorted(Comparator.comparingDouble(e -> e.boundingBox().left())).toList();
        List<Cell> cells = new ArrayList<>();
        List<PositionedText> current = new ArrayList<>();
        PositionedText previous = null;
        for (PositionedText element : ordered) {
            if (previous != null && element.boundingBox().left() - previous.boundingBox().right()
                    > Math.min(height(previous.boundingBox()), height(element.boundingBox())) * 1.2) {
                cells.add(cell(current));
                current = new ArrayList<>();
            }
            current.add(element);
            previous = element;
        }
        if (!current.isEmpty()) {
            cells.add(cell(current));
        }
        return new PhysicalRow(cells, union(cells.stream().map(c -> c.box).toList()));
    }

    private Cell cell(List<PositionedText> sources) {
        List<PositionedText> reading = new ArrayList<>(sources);
        // Reverse only consecutive RTL glyph runs; already-decoded words remain untouched.
        for (int start = 0; start < reading.size();) {
            if (!rtlGlyph(reading.get(start))) { start++; continue; }
            int end = start + 1;
            while (end < reading.size() && rtlGlyph(reading.get(end))) { end++; }
            java.util.Collections.reverse(reading.subList(start, end));
            start = end;
        }
        StringBuilder text = new StringBuilder();
        PositionedText previous = null;
        for (PositionedText source : reading) {
            if (previous != null) {
                double gap = Math.max(source.boundingBox().left() - previous.boundingBox().right(),
                        previous.boundingBox().left() - source.boundingBox().right());
                boolean fineGlyphs = glyph(previous) && glyph(source);
                if (!fineGlyphs || gap > Math.min(height(previous.boundingBox()), height(source.boundingBox())) * 0.18) {
                    text.append(' ');
                }
            }
            text.append(source.text());
            previous = source;
        }
        return new Cell(normalize(text.toString()), union(sources.stream().map(PositionedText::boundingBox).toList()),
                sources.stream().map(PositionedText::id).toList());
    }

    private static boolean glyph(PositionedText source) {
        return source.granularity() == TextGranularity.FRAGMENT && source.text().codePointCount(0, source.text().length()) == 1;
    }

    private static boolean rtlGlyph(PositionedText source) {
        if (!glyph(source)) { return false; }
        byte direction = Character.getDirectionality(source.text().codePointAt(0));
        return direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT || direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC;
    }

    private List<List<PhysicalRow>> regions(List<PhysicalRow> rows) {
        List<List<PhysicalRow>> result = new ArrayList<>();
        List<PhysicalRow> current = new ArrayList<>();
        PhysicalRow previous = null;
        for (PhysicalRow row : rows) {
            boolean gap = previous != null && row.box.top() - previous.box.bottom()
                    > Math.max(height(row.box), height(previous.box)) * 4;
            if (gap || boundary(row) || header(row) != null) {
                if (!current.isEmpty()) { result.add(List.copyOf(current)); }
                current.clear();
            }
            if (!boundary(row)) { current.add(row); }
            previous = row;
        }
        if (!current.isEmpty()) { result.add(List.copyOf(current)); }
        return result;
    }

    private boolean boundary(PhysicalRow row) {
        String text = row.cells.stream().map(c -> c.text).reduce((a, b) -> a + " " + b).orElse("");
        return METADATA.matcher(text).matches()
                || Pattern.compile("(?i)\\bvalues\\b.*\\bvalues\\b").matcher(text).find()
                || (row.cells.size() == 1 && (text.endsWith(".") || text.split("\\s+").length > 12));
    }

    private Schema header(PhysicalRow row) {
        EnumMap<Role, Band> bands = new EnumMap<>(Role.class);
        for (Cell cell : row.cells) {
            Role role = headerRole(cell.text);
            if (role != null && bands.put(role, new Band(cell)) != null) { return null; }
        }
        return bands.containsKey(Role.LABEL) && bands.containsKey(Role.RESULT) ? new Schema(bands) : null;
    }

    private Role headerRole(String value) {
        return switch (compact(value).toLowerCase(Locale.ROOT)) {
            case "test", "testname", "parameter", "analyte", "investigation" -> Role.LABEL;
            case "result", "value" -> Role.RESULT;
            case "unit", "units" -> Role.UNIT;
            case "reference", "referencerange", "range" -> Role.REFERENCE;
            case "interpretation", "flag", "status" -> Role.INTERPRETATION;
            default -> null;
        };
    }

    private Schema schema(List<PhysicalRow> rows) {
        for (PhysicalRow row : rows) {
            Schema headed = header(row);
            if (headed != null) {
                if (!headed.bands.containsKey(Role.UNIT)) {
                    List<Cell> units=rows.stream().flatMap(r -> r.cells.stream()).filter(c -> kind(c.text) == Role.UNIT).toList();
                    if (units.size() >= 3) {
                        Band unitBand=new Band(units.get(0));
                        if (units.stream().allMatch(unitBand::accepts)) {
                            EnumMap<Role,Band> bands=new EnumMap<>(Role.class); bands.putAll(headed.bands);
                            bands.put(Role.UNIT,unitBand);
                            return new Schema(bands);
                        }
                    }
                }
                return headed;
            }
        }
        Schema fragmentedHeader = fragmentedHeaderSchema(rows);
        if (fragmentedHeader != null) {
            return fragmentedHeader;
        }
        List<PhysicalRow> anchors = rows.stream().filter(this::measurementShape).toList();
        if (anchors.isEmpty()) { return null; }
        // A solitary complete horizontal record needs no cross-line inference.
        boolean single = anchors.size() == 1 && rows.size() == 1
                && anchors.get(0).cells.stream().anyMatch(c -> kind(c.text) == Role.LABEL)
                && anchors.get(0).cells.stream().anyMatch(c -> kind(c.text) == Role.UNIT || kind(c.text) == Role.REFERENCE);
        if (anchors.size() < 3 && !single) { return null; }
        List<Band> bands = new ArrayList<>();
        for (PhysicalRow row : anchors) {
            for (Cell cell : row.cells) {
                List<Band> matches = bands.stream().filter(b -> b.accepts(cell)).toList();
                if (matches.size() == 1) { matches.get(0).cells.add(cell); }
                else if (matches.isEmpty()) { bands.add(new Band(cell)); }
                else { return null; }
            }
        }
        EnumMap<Role, Band> assigned = new EnumMap<>(Role.class);
        for (Role role : Role.values()) {
            int best = bands.stream().mapToInt(b -> b.votes(role)).max().orElse(0);
            if (best == 0) { continue; }
            List<Band> winners = bands.stream().filter(b -> b.votes(role) == best).toList();
            if (winners.size() != 1 || assigned.containsValue(winners.get(0))) { return null; }
            if (!single && (role == Role.LABEL || role == Role.RESULT) && best < 3) { return null; }
            assigned.put(role, winners.get(0));
        }
        if (!assigned.containsKey(Role.LABEL) || !assigned.containsKey(Role.RESULT)) {
            return null;
        }
        return new Schema(assigned);
    }

    /**
     * Some OCR providers emit each visual table heading as a separate line because the
     * baselines are slightly staggered.  Recover the column bands only when the label
     * and result headings form one tight visual cluster.  Other headings are optional;
     * the unit band may be inferred from repeated, aligned unit cells below it.
     */
    private Schema fragmentedHeaderSchema(List<PhysicalRow> rows) {
        for (int start = 0; start < rows.size(); start++) {
            PhysicalRow first = rows.get(start);
            if (first.cells.size() != 1 || headerRole(first.cells.get(0).text) != Role.LABEL) {
                continue;
            }
            EnumMap<Role, Band> bands = new EnumMap<>(Role.class);
            bands.put(Role.LABEL, new Band(first.cells.get(0)));
            BoundingBox cluster = first.box;
            int end = start;
            for (int index = start + 1; index < Math.min(rows.size(), start + 5); index++) {
                PhysicalRow candidate = rows.get(index);
                double gap = candidate.box.top() - cluster.bottom();
                if (gap > Math.max(height(cluster), height(candidate.box)) * 1.5) {
                    break;
                }
                cluster = union(List.of(cluster, candidate.box));
                end = index;
                for (Cell cell : candidate.cells) {
                    Role role = headerRole(cell.text);
                    if (role != null && !bands.containsKey(role)) {
                        bands.put(role, new Band(cell));
                    }
                }
            }
            if (!bands.containsKey(Role.RESULT) || end == start) {
                continue;
            }
            List<Cell> results = rows.subList(end + 1, rows.size()).stream()
                    .flatMap(row -> row.cells.stream())
                    .filter(cell -> kind(cell.text) == Role.RESULT)
                    .toList();
            Band measuredResultBand = repeatedBand(results, 3);
            if (measuredResultBand != null) {
                // Column headings are frequently centered while their numeric cells
                // are right-aligned.  Re-anchor only from a repeated data column;
                // a lone nearby number is not sufficient evidence.
                bands.put(Role.RESULT, measuredResultBand);
            }
            if (!bands.containsKey(Role.UNIT)) {
                List<Cell> units = rows.subList(end + 1, rows.size()).stream()
                        .flatMap(row -> row.cells.stream())
                        .filter(cell -> kind(cell.text) == Role.UNIT)
                        .toList();
                Band measuredUnitBand = repeatedBand(units, 3);
                if (measuredUnitBand != null) {
                    bands.put(Role.UNIT, measuredUnitBand);
                }
            }
            return new Schema(bands, true);
        }
        return null;
    }

    private Band repeatedBand(List<Cell> cells, int minimumAligned) {
        for (Cell cell : cells) {
            Band band = new Band(cell);
            if (cells.stream().filter(band::accepts).count() >= minimumAligned) {
                return band;
            }
        }
        return null;
    }

    private boolean measurementShape(PhysicalRow row) {
        return row.cells.stream().anyMatch(c -> kind(c.text) == Role.RESULT)
                && row.cells.size() >= 2;
    }

    private List<Draft> reconstructRegion(List<PhysicalRow> rows, Schema schema) {
        List<Draft> drafts = new ArrayList<>();
        Map<Integer, Draft> anchors = new java.util.LinkedHashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            PhysicalRow row = rows.get(i);
            if (header(row) != null) { continue; }
            boolean resultOccupied = row.cells.stream().anyMatch(c -> schema.role(c) == Role.RESULT && resultLike(c.text));
            if (resultOccupied) {
                Draft draft = new Draft();
                for (Cell cell : row.cells) {
                    Role role = schema.role(cell);
                    if (role != null) { draft.add(role, cell); }
                    else { draft.reasons.add("UNASSIGNED_ANCHOR_CELL"); }
                }
                drafts.add(draft);
                anchors.put(i, draft);
            }
        }
        if (schema.staggered) {
            associateStaggeredCells(rows, schema, anchors);
            return drafts;
        }
        for (int i = 0; i < rows.size();) {
            if (anchors.containsKey(i) || !continuation(rows.get(i), schema)) { i++; continue; }
            int start = i;
            int end = i;
            boolean relaxedContinuationOverlap = false;
            while (end + 1 < rows.size() && !anchors.containsKey(end + 1)
                    && continuation(rows.get(end + 1), schema)) {
                if (adjacent(rows.get(end).box, rows.get(end + 1).box)) {
                    end++;
                } else if (adjacentWithOverlap(rows.get(end).box, rows.get(end + 1).box, 0.5)) {
                    relaxedContinuationOverlap = true;
                    end++;
                } else {
                    break;
                }
            }
            List<Draft> owners = new ArrayList<>();
            // Only immediately neighboring records are eligible; any other physical record is a barrier.
            if (start > 0 && anchors.containsKey(start - 1)
                    && adjacentToOwner(rows.get(start - 1).box, rows.get(start).box,
                            anchors.get(start - 1), relaxedContinuationOverlap)) {
                owners.add(anchors.get(start - 1));
            }
            if (end + 1 < rows.size() && anchors.containsKey(end + 1)
                    && adjacentToOwner(rows.get(end).box, rows.get(end + 1).box,
                            anchors.get(end + 1), relaxedContinuationOverlap)) {
                owners.add(anchors.get(end + 1));
            }
            if (owners.size() == 1) {
                for (int index = start; index <= end; index++) {
                    rows.get(index).cells.forEach(cell -> owners.get(0).add(Role.LABEL, cell));
                }
            } else if (owners.size() > 1) {
                Draft preceding = anchors.get(start - 1);
                if (preceding != null && completesOpenDelimiter(preceding.text(Role.LABEL), rows, start, end)) {
                    for (int index = start; index <= end; index++) {
                        rows.get(index).cells.forEach(cell -> preceding.add(Role.LABEL, cell));
                    }
                } else {
                    owners.forEach(owner -> owner.reasons.add("COMPETING_LABEL_OWNERSHIP"));
                }
            }
            i = end + 1;
        }
        return drafts;
    }

    private void associateStaggeredCells(
            List<PhysicalRow> rows, Schema schema, Map<Integer, Draft> anchors
    ) {
        Set<String> owned = new HashSet<>();
        anchors.values().forEach(draft -> draft.fields.values().stream()
                .flatMap(List::stream).flatMap(cell -> cell.ids.stream()).forEach(owned::add));
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            if (anchors.containsKey(rowIndex) || header(rows.get(rowIndex)) != null || boundary(rows.get(rowIndex))) {
                continue;
            }
            int candidateRowIndex = rowIndex;
            for (Cell cell : rows.get(rowIndex).cells) {
                if (cell.ids.stream().anyMatch(owned::contains)) {
                    continue;
                }
                Role role = schema.role(cell);
                if (role == null || role == Role.RESULT) {
                    continue;
                }
                List<Map.Entry<Integer, Draft>> eligible = anchors.entrySet().stream()
                        .filter(entry -> staggeredAssociationAllowed(
                                rows.get(entry.getKey()), rows.get(candidateRowIndex), cell, role))
                        .sorted(Comparator.comparingDouble(entry -> Math.abs(
                                centerY(rows.get(entry.getKey()).box) - centerY(cell.box))))
                        .toList();
                if (eligible.isEmpty()) {
                    continue;
                }
                if (eligible.size() > 1) {
                    double firstDistance = Math.abs(centerY(rows.get(eligible.get(0).getKey()).box) - centerY(cell.box));
                    double secondDistance = Math.abs(centerY(rows.get(eligible.get(1).getKey()).box) - centerY(cell.box));
                    if (Math.abs(firstDistance - secondDistance) <= height(cell.box) * 0.15) {
                        continue;
                    }
                }
                Draft owner = eligible.get(0).getValue();
                if (role == Role.LABEL && owner.fields.containsKey(Role.LABEL)) {
                    int anchorRowIndex = eligible.get(0).getKey();
                    Cell current = owner.fields.get(Role.LABEL).get(0);
                    double currentDistance = Math.abs(centerY(rows.get(anchorRowIndex).box) - centerY(current.box));
                    double candidateDistance = Math.abs(centerY(rows.get(anchorRowIndex).box) - centerY(cell.box));
                    if (candidateDistance < currentDistance) {
                        current.ids.forEach(owned::remove);
                        owner.fields.put(Role.LABEL, new ArrayList<>(List.of(cell)));
                        owned.addAll(cell.ids);
                    }
                } else if (!owner.fields.containsKey(role)) {
                    owner.add(role, cell);
                    owned.addAll(cell.ids);
                }
            }
        }
    }

    private boolean staggeredAssociationAllowed(
            PhysicalRow anchor, PhysicalRow candidateRow, Cell cell, Role role
    ) {
        double anchorCenter = centerY(anchor.box);
        double cellCenter = centerY(cell.box);
        double tolerance = Math.max(height(anchor.box), height(candidateRow.box)) * 1.8;
        if (Math.abs(anchorCenter - cellCenter) > tolerance) {
            return false;
        }
        if (role == Role.LABEL) {
            // A fragmented analyte label leads its result.  Text following the result
            // in the label column is commonly the assay method and is not consumed.
            return cellCenter <= anchorCenter;
        }
        // Unit/reference/flag fragments may share the baseline or trail it slightly,
        // but must not be borrowed from a visibly preceding record.
        return cellCenter >= anchorCenter - Math.min(height(anchor.box), height(cell.box)) * 0.5;
    }

    private boolean completesOpenDelimiter(String ownerLabel, List<PhysicalRow> rows, int start, int end) {
        String continuation = rows.subList(start, end + 1).stream()
                .flatMap(row -> row.cells.stream())
                .map(Cell::text)
                .reduce((left, right) -> left + " " + right)
                .orElse("");
        return closes(ownerLabel, continuation, '(', ')')
                || closes(ownerLabel, continuation, '[', ']')
                || closes(ownerLabel, continuation, '{', '}');
    }

    private boolean closes(String ownerLabel, String continuation, char opening, char closing) {
        long ownerBalance = ownerLabel.chars().filter(character -> character == opening).count()
                - ownerLabel.chars().filter(character -> character == closing).count();
        long continuationBalance = continuation.chars().filter(character -> character == closing).count()
                - continuation.chars().filter(character -> character == opening).count();
        return ownerBalance > 0 && continuationBalance >= ownerBalance;
    }

    private boolean continuation(PhysicalRow row, Schema schema) {
        return header(row) == null && !boundary(row) && row.cells.stream().allMatch(cell ->
                kind(cell.text) == Role.LABEL && schema.role(cell) == Role.LABEL);
    }

    private boolean adjacent(BoundingBox first, BoundingBox second) {
        return adjacentWithOverlap(first, second, 0.15);
    }

    private boolean adjacentToOwner(
            BoundingBox first, BoundingBox second, Draft owner, boolean relaxedContinuationOverlap
    ) {
        if (relaxedContinuationOverlap && !owner.text(Role.LABEL).isBlank()) { return false; }
        double allowedOverlap = owner.text(Role.LABEL).isBlank() ? 0.5 : 0.15;
        return adjacentWithOverlap(first, second, allowedOverlap);
    }

    private boolean adjacentWithOverlap(BoundingBox first, BoundingBox second, double allowedOverlap) {
        double gap = second.top() - first.bottom();
        return gap >= -Math.min(height(first), height(second)) * allowedOverlap
                && gap <= Math.max(height(first), height(second)) * 1.5;
    }

    private static Role kind(String text) {
        String compact = compact(text);
        if (RANGE.matcher(compact).matches()) { return Role.REFERENCE; }
        if (resultLike(text)) { return Role.RESULT; }
        if (FLAG.matcher(text).matches()) { return Role.INTERPRETATION; }
        if (unitLike(text)) { return Role.UNIT; }
        return Role.LABEL;
    }

    private static boolean resultLike(String text) {
        if (NUMBER_ONLY.matcher(compact(text)).matches()
                || STRUCTURED_RESULT.matcher(normalize(text)).matches()
                || CATEGORICAL.matcher(normalize(text)).matches()) { return true; }
        Matcher combined = NUMBER_UNIT.matcher(text);
        return combined.matches() && unitLike(combined.group(2));
    }

    private static boolean unitLike(String text) {
        String value = compact(text);
        return value.equals("%") || value.matches("[\\p{L}µμ0-9][\\p{L}µμ0-9*^.-]*/[\\p{L}µμ][\\p{L}µμ0-9*^.-]*")
                || value.matches("[fpnumkµμ]?[gL]|[fpnumkµμ]l");
    }

    private static String normalize(String value) { return value.trim().replaceAll("\\s+", " "); }
    private static String compact(String value) { return value.replaceAll("\\s+", ""); }
    private static double height(BoundingBox b) { return b.bottom() - b.top(); }
    private static double width(BoundingBox b) { return b.right() - b.left(); }
    private static double centerY(BoundingBox b) { return (b.top() + b.bottom()) / 2; }
    private static double centerX(BoundingBox b) { return (b.left() + b.right()) / 2; }
    private static boolean contains(BoundingBox outer, BoundingBox inner) {
        return outer.left() <= inner.left() && outer.right() >= inner.right()
                && outer.top() <= inner.top() && outer.bottom() >= inner.bottom();
    }
    private static BoundingBox union(List<BoundingBox> boxes) {
        return new BoundingBox(boxes.stream().mapToDouble(BoundingBox::left).min().orElseThrow(),
                boxes.stream().mapToDouble(BoundingBox::top).min().orElseThrow(),
                boxes.stream().mapToDouble(BoundingBox::right).max().orElseThrow(),
                boxes.stream().mapToDouble(BoundingBox::bottom).max().orElseThrow());
    }

    private record Cell(String text, BoundingBox box, List<String> ids) { }
    private record PhysicalRow(List<Cell> cells, BoundingBox box) { }
    private record ParenthesizedRecord(
            int rowIndex, List<Cell> label, Cell result, List<Cell> unit, List<Cell> reference,
            String value, String flag, List<String> markerIds, String minimum, String maximum) { }

    private static final class Band {
        private final List<Cell> cells = new ArrayList<>();
        private Band(Cell cell) { cells.add(cell); }
        private boolean accepts(Cell cell) {
            // A band is fixed by its original observation; it cannot expand transitively across columns.
            BoundingBox b = cells.get(0).box;
            double tolerance = Math.min(height(b), height(cell.box)) * 0.9;
            return Math.abs(b.left() - cell.box.left()) <= tolerance
                    || Math.abs(b.right() - cell.box.right()) <= tolerance
                    || Math.abs(centerX(b) - centerX(cell.box)) <= tolerance;
        }
        private int votes(Role role) { return (int) cells.stream().filter(c -> kind(c.text) == role).count(); }
    }

    private record Schema(Map<Role, Band> bands, boolean staggered) {
        private Schema(Map<Role, Band> bands) {
            this(bands, false);
        }
        private Role role(Cell cell) {
            List<Role> matches = bands.entrySet().stream().filter(e -> e.getValue().accepts(cell)).map(Map.Entry::getKey).toList();
            if (matches.isEmpty() && (kind(cell.text) == Role.LABEL || kind(cell.text) == Role.UNIT)
                    && bands.containsKey(kind(cell.text)) && insideBandTerritory(kind(cell.text), cell)) {
                matches = List.of(kind(cell.text));
            }
            if (matches.size() != 1) { return null; }
            Role role = matches.get(0);
            // Matching one edge does not license consuming a line that spans another column.
            boolean crossesAnotherBand = bands.entrySet().stream().filter(e -> e.getKey() != role).anyMatch(e -> {
                double center = centerX(e.getValue().cells.get(0).box);
                return center > cell.box.left() && center < cell.box.right();
            });
            return crossesAnotherBand ? null : role;
        }

        private boolean insideBandTerritory(Role role, Cell cell) {
            Band band = bands.get(role);
            if (band == null) { return false; }
            double bandCenter = centerX(band.cells.get(0).box);
            double leftBoundary = bands.values().stream()
                    .mapToDouble(candidate -> centerX(candidate.cells.get(0).box))
                    .filter(center -> center < bandCenter)
                    .max().stream().map(center -> (center + bandCenter) / 2).findFirst().orElse(0);
            double rightBoundary = bands.values().stream()
                    .mapToDouble(candidate -> centerX(candidate.cells.get(0).box))
                    .filter(center -> center > bandCenter)
                    .min().stream().map(center -> (center + bandCenter) / 2).findFirst().orElse(1);
            double cellCenter = centerX(cell.box);
            return cellCenter >= leftBoundary && cellCenter <= rightBoundary;
        }
    }

    private static final class Draft {
        private final EnumMap<Role, List<Cell>> fields = new EnumMap<>(Role.class);
        private final Set<String> reasons = new LinkedHashSet<>();
        private void add(Role role, Cell cell) {
            if (role != Role.LABEL && fields.containsKey(role)) { reasons.add("MULTIPLE_" + role + "_CELLS"); }
            fields.computeIfAbsent(role, ignored -> new ArrayList<>()).add(cell);
        }
        private String text(Role role) {
            return fields.getOrDefault(role, List.of()).stream()
                    .sorted(Comparator.comparingDouble((Cell cell) -> cell.box.top()).thenComparingDouble(cell -> cell.box.left()))
                    .map(cell -> cell.text).reduce((a, b) -> a + " " + b).orElse("");
        }
        private LogicalLabRow finish(int page, String region, int order) {
            if (text(Role.LABEL).isBlank()) { reasons.add("MISSING_LABEL"); }
            EnumMap<Role, List<String>> evidence = new EnumMap<>(Role.class);
            fields.forEach((role, cells) -> evidence.put(role, cells.stream()
                    .sorted(Comparator.comparingDouble((Cell cell) -> cell.box.top()).thenComparingDouble(cell -> cell.box.left()))
                    .flatMap(c -> c.ids.stream()).distinct().toList()));
            String result = text(Role.RESULT);
            String unit = text(Role.UNIT);
            String interpretation = text(Role.INTERPRETATION);
            Matcher structured = STRUCTURED_RESULT.matcher(result);
            if (structured.matches()) {
                result = structured.group(2);
                if (structured.group(1) != null && interpretation.isBlank()) {
                    interpretation = structured.group(1).toUpperCase(Locale.ROOT);
                    evidence.put(Role.INTERPRETATION, evidence.get(Role.RESULT));
                }
            }
            Matcher combined = NUMBER_UNIT.matcher(result);
            if (combined.matches() && unitLike(combined.group(2)) && unit.isEmpty()) {
                result = combined.group(1);
                unit = combined.group(2);
                evidence.put(Role.UNIT, evidence.get(Role.RESULT));
            }
            return new LogicalLabRow(region + "-row-" + order, page, region, order,
                    text(Role.LABEL), result, unit, interpretation, text(Role.REFERENCE), evidence,
                    reasons.isEmpty() ? AssociationStatus.RELIABLE : AssociationStatus.AMBIGUOUS, List.copyOf(reasons));
        }
    }
}
