package com.repocare.backend.report.extraction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Header-driven repeated result/reference columns. No catalog or medical semantics. */
final class MeasurementGroupLayoutReconstructor {
    private static final String NUMBER = "(?:[<>]=?)?-?\\d+(?:\\.\\d+)?";
    private static final Pattern RESULT = Pattern.compile("^(?:[:=]\\s*)?(" + NUMBER + ")(?:\\s+([HL]))?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCE = Pattern.compile("(?:-?\\d+(?:\\.\\d+)?\\s*[-–]\\s*-?\\d+(?:\\.\\d+)?|[<>]=?\\s*\\d+(?:\\.\\d+)?)");
    private static final Pattern HEADER = Pattern.compile("(?i)r\\.?range|reference(?: range)?|ref\\.?|range|normal");
    private static final Pattern UNIT = Pattern.compile("(?i)%|/?[a-zµμ]+(?:/[a-zµμ]+)?|x?10\\^[369]/[a-zµμ]+");
    private static final Pattern INLINE_UNIT = Pattern.compile(
            "(?i)%|/?[a-zµμ]+/[a-zµμ]+|x?10\\^?[369]/[a-zµμ]+");
    private static final Pattern GROUP_TITLE = Pattern.compile("(?i)relative|absolute|percent");
    private static final Pattern INLINE_REFERENCE = Pattern.compile(
            "^\\(\\s*(" + NUMBER + ")\\s+(" + NUMBER + ")\\s*\\)$");
    private static final Pattern INLINE_VALUE_REFERENCE = Pattern.compile(
            "^(?:[:=]\\s*)*(?:(?:([HL])|[\\p{Po}\\p{So}])\\s*)?(" + NUMBER + ")(?:\\s+([HL]))?\\s*"
                    + "\\(\\s*(" + NUMBER + ")\\s+(" + NUMBER + ")\\s*\\)$", Pattern.CASE_INSENSITIVE);
    private static final Comparator<PositionedText> X = Comparator.comparingDouble(e -> e.boundingBox().left());

    List<LogicalLabRow> reconstruct(int page, List<PositionedText> evidence) {
        List<LogicalLabRow> output = new ArrayList<>(reconstructInlineReferences(page, evidence));
        List<String> usedHeaders = new ArrayList<>();
        for (PositionedText seed : evidence) {
            boolean valueHeader = seed.text().trim().equalsIgnoreCase("Values");
            if ((!HEADER.matcher(seed.text().trim()).matches() && !valueHeader) || usedHeaders.contains(seed.id())) continue;
            List<PositionedText> headerRow = evidence.stream().filter(e -> aligned(seed, e)).sorted(X).toList();
            List<PositionedText> refs = headerRow.stream().filter(e -> HEADER.matcher(e.text().trim()).matches()).toList();
            List<HeaderGroup> headers = valueHeader ? valueHeaders(headerRow) : headers(headerRow, refs, evidence);
            if (headers.size() < 2) continue;
            headers.forEach(h -> usedHeaders.addAll(h.ids));
            double top = headerRow.stream().mapToDouble(e -> e.boundingBox().bottom()).max().orElseThrow();
            List<LogicalLabRow> table = new ArrayList<>();
            double previousY = top;
            for (PositionedText anchor : evidence.stream().sorted(Comparator.comparingDouble(e -> cy(e))).toList()) {
                HeaderGroup first = headers.get(0);
                if (cy(anchor) <= top || !inside(anchor, first.left, first.right)
                        || !RESULT.matcher(anchor.text().trim()).matches()) continue;
                if (cy(anchor) - previousY > height(anchor) * 6) break;
                List<PositionedText> row = evidence.stream().filter(e -> aligned(anchor, e)).sorted(X).toList();
                previousY = cy(anchor); // Incomplete records still establish independent boundaries.
                List<PositionedText> label = row.stream().filter(e -> e.boundingBox().right() < first.left).toList();
                String labelText = join(label).replaceAll("^[■•]\\s*", "").replaceAll("\\s*:$", "").trim();
                if (labelText.isBlank() || !labelText.codePoints().anyMatch(Character::isLetter)) continue;
                // A heading/prose line between records ends the table; do not bridge sections.
                double lastBottom = table.isEmpty() ? top : table.get(table.size() - 1).measurementGroups().get(0).columnBounds().bottom();
                boolean boundary = evidence.stream().anyMatch(e -> cy(e) > lastBottom + height(e)
                        && cy(e) < cy(anchor) - height(e) && e.boundingBox().left() < first.left
                        && e.text().codePoints().anyMatch(Character::isLetter)
                        && evidence.stream().noneMatch(v -> aligned(e, v) && inside(v, first.left, first.right)
                                && RESULT.matcher(v.text().trim()).matches()));
                if (boundary) break;
                List<LogicalMeasurementGroup> groups = new ArrayList<>();
                for (HeaderGroup header : headers) {
                    List<PositionedText> values = row.stream().filter(e -> inside(e, header.left, header.split)).toList();
                    List<PositionedText> ranges = header.unit.isEmpty()
                            ? values.stream().filter(e -> REFERENCE.matcher(e.text().trim()).matches()).toList()
                            : row.stream().filter(e -> inside(e, header.split, header.right)).toList();
                    if (header.unit.isEmpty()) values = values.stream().filter(e -> !ranges.contains(e)).toList();
                    String unit = header.unit;
                    List<String> unitIds = header.unitIds;
                    if (unit.isEmpty() && !values.isEmpty()) {
                        // Result precedes an explicitly present unit within this owned band.
                        int start = RESULT.matcher(values.get(0).text().trim()).matches() ? 1 : -1;
                        if (start < 0 || start >= values.size()) break;
                        if (values.get(start).text().trim().matches("(?i)[HL]")) start++;
                        unit = join(values.subList(start, values.size())).replace(" ", "");
                        if (!UNIT.matcher(unit).matches()) break;
                        unitIds = values.subList(start, values.size()).stream().map(PositionedText::id).toList();
                        values = values.subList(0, start);
                    }
                    Matcher result = RESULT.matcher(join(values));
                    String reference = join(ranges);
                    if (!result.matches() || (!reference.isEmpty() && !REFERENCE.matcher(reference).matches())
                            || (!header.unit.isEmpty() && reference.isEmpty())) break;
                    EnumMap<LogicalLabRow.Role, List<String>> sources = new EnumMap<>(LogicalLabRow.Role.class);
                    sources.put(LogicalLabRow.Role.RESULT, values.stream().filter(e -> !e.text().trim().matches("(?i)[HL:=]")).map(PositionedText::id).toList());
                    sources.put(LogicalLabRow.Role.INTERPRETATION, values.stream().filter(e -> e.text().trim().matches("(?i)[HL]")).map(PositionedText::id).toList());
                    sources.put(LogicalLabRow.Role.REFERENCE, ranges.stream().map(PositionedText::id).toList());
                    sources.put(LogicalLabRow.Role.UNIT, unitIds);
                    groups.add(new LogicalMeasurementGroup(result.group(1), unit,
                            result.group(2) == null ? "" : result.group(2), reference,
                            header.text, header.ids,
                            new BoundingBox(header.left, anchor.boundingBox().top(), header.right,
                                    row.stream().mapToDouble(e -> e.boundingBox().bottom()).max().orElseThrow()), sources));
                }
                if (groups.size() != headers.size()) continue;
                // Reject evidence straddling inferred boundaries instead of dropping inconvenient tokens.
                if (row.stream().anyMatch(e -> e.boundingBox().right() >= first.left
                        && headers.stream().noneMatch(h -> inside(e, h.left, h.split) || inside(e, h.split, h.right)))) continue;
                String id = "page-" + page + "-groups-" + seed.id() + "-" + anchor.id();
                table.add(new LogicalLabRow(id, page, "page-" + page + "-groups-" + seed.id(),
                        output.size() + table.size() + 1, labelText, "", "", "", "",
                        Map.of(LogicalLabRow.Role.LABEL, label.stream().map(PositionedText::id).toList()),
                        LogicalLabRow.AssociationStatus.RELIABLE, List.of(), groups));
            }
            // Shared patient cells mean competing ownership, never nearest-row selection.
            Map<String, Integer> uses = new java.util.HashMap<>();
            for (LogicalLabRow row : table) patientSources(row).forEach(id -> uses.merge(id, 1, Integer::sum));
            table.removeIf(row -> patientSources(row).stream().anyMatch(id -> uses.get(id) > 1));
            if (table.size() >= 2) output.addAll(table); // Repeated alignment is mandatory.
        }
        return List.copyOf(output);
    }

    private List<LogicalLabRow> reconstructInlineReferences(int page, List<PositionedText> evidence) {
        List<LogicalLabRow> output = new ArrayList<>();
        java.util.Set<String> usedHeaders = new java.util.HashSet<>();
        for (PositionedText seed : evidence) {
            if (!GROUP_TITLE.matcher(seed.text().trim()).matches() || usedHeaders.contains(seed.id())) continue;
            List<PositionedText> headerRow = evidence.stream().filter(e -> aligned(seed, e)).sorted(X).toList();
            List<InlineHeader> headers = inlineHeaders(headerRow);
            if (headers.size() < 2) continue;
            headers.forEach(header -> usedHeaders.addAll(header.ids));
            double top = headerRow.stream().mapToDouble(e -> e.boundingBox().bottom()).max().orElseThrow();
            List<LogicalLabRow> table = new ArrayList<>();
            double previousY = top;
            java.util.Set<String> seenResults = new java.util.HashSet<>();
            for (PositionedText anchor : evidence.stream().sorted(Comparator.comparingDouble(MeasurementGroupLayoutReconstructor::cy)).toList()) {
                if (cy(anchor) <= top) continue;
                List<PositionedText> row = evidence.stream().filter(e -> aligned(anchor, e)).sorted(X).toList();
                boolean straddlingResult = row.stream().anyMatch(e -> RESULT.matcher(e.text().trim()).matches()
                        && headers.stream().noneMatch(header -> inside(e, header.left, header.right))
                        && headers.stream().anyMatch(header -> e.boundingBox().left() < header.right
                                && e.boundingBox().right() > header.left));
                if (straddlingResult) continue;
                InlineValue first = inlineValue(row, headers.get(0));
                if (first == null) continue;
                String resultKey = String.join("|", first.resultIds);
                if (seenResults.contains(resultKey)) continue;
                if (cy(anchor) - previousY > height(anchor) * 6) break;
                List<InlineValue> values = new ArrayList<>(List.of(first));
                for (int index = 1; index < headers.size(); index++) {
                    InlineValue value = inlineValue(row, headers.get(index));
                    if (value == null) break;
                    values.add(value);
                }
                if (values.size() != headers.size()) continue;
                double lastBottom = table.isEmpty() ? top
                        : table.get(table.size() - 1).measurementGroups().get(0).columnBounds().bottom();
                boolean boundary = evidence.stream().anyMatch(e -> cy(e) > lastBottom + height(e)
                        && cy(e) < cy(anchor) - height(e) && e.boundingBox().left() < headers.get(0).left
                        && e.text().codePoints().anyMatch(Character::isLetter)
                        && evidence.stream().noneMatch(value -> aligned(e, value)
                                && inside(value, headers.get(0).left, headers.get(0).right)
                                && RESULT.matcher(value.text().trim()).matches()));
                if (boundary) break;
                List<PositionedText> label = row.stream()
                        .filter(e -> e.boundingBox().right() < headers.get(0).left)
                        .filter(e -> !e.text().trim().matches("[:=?]|(?i)[HL]")).toList();
                String labelText = join(label).replaceAll("^[■•]\\s*", "").trim();
                if (labelText.isBlank() || !labelText.codePoints().anyMatch(Character::isLetter)) continue;
                List<LogicalMeasurementGroup> groups = new ArrayList<>();
                for (int index = 0; index < headers.size(); index++) {
                    InlineHeader header = headers.get(index);
                    InlineValue value = values.get(index);
                    EnumMap<LogicalLabRow.Role, List<String>> sources = new EnumMap<>(LogicalLabRow.Role.class);
                    sources.put(LogicalLabRow.Role.RESULT, value.resultIds);
                    sources.put(LogicalLabRow.Role.INTERPRETATION, value.flagIds);
                    sources.put(LogicalLabRow.Role.REFERENCE, value.referenceIds);
                    sources.put(LogicalLabRow.Role.UNIT, header.unitIds);
                    groups.add(new LogicalMeasurementGroup(value.result, header.unit, value.flag,
                            value.minimum + "-" + value.maximum, header.text, header.ids,
                            new BoundingBox(header.left, anchor.boundingBox().top(), header.right,
                                    row.stream().filter(e -> ownedBy(e, header))
                                            .mapToDouble(e -> e.boundingBox().bottom()).max().orElseThrow()), sources));
                }
                String id = "page-" + page + "-inline-groups-" + seed.id() + "-" + anchor.id();
                table.add(new LogicalLabRow(id, page, "page-" + page + "-inline-groups-" + seed.id(),
                        output.size() + table.size() + 1, labelText, "", "", "", "",
                        Map.of(LogicalLabRow.Role.LABEL, label.stream().map(PositionedText::id).toList()),
                        LogicalLabRow.AssociationStatus.RELIABLE, List.of(), groups));
                seenResults.add(resultKey);
                previousY = cy(anchor);
            }
            if (table.size() >= 2) output.addAll(table);
        }
        return List.copyOf(output);
    }

    private List<InlineHeader> inlineHeaders(List<PositionedText> row) {
        List<InlineHeaderSeed> seeds = new ArrayList<>();
        for (int index = 0; index < row.size(); index++) {
            if (!GROUP_TITLE.matcher(row.get(index).text().trim()).matches()) continue;
            int nextTitle = row.size();
            for (int candidate = index + 1; candidate < row.size(); candidate++) {
                if (GROUP_TITLE.matcher(row.get(candidate).text().trim()).matches()) { nextTitle = candidate; break; }
            }
            InlineHeaderSeed found = null;
            for (int unitStart = index + 1; unitStart < nextTitle; unitStart++) {
                for (int unitEnd = unitStart; unitEnd < nextTitle; unitEnd++) {
                    String unit = compact(row.subList(unitStart, unitEnd + 1));
                    if (found == null && INLINE_UNIT.matcher(unit).matches()) {
                        List<PositionedText> title = row.subList(index, unitStart);
                        if (title.stream().allMatch(e -> e.text().trim().matches("[\\p{L}]+"))) {
                            found = new InlineHeaderSeed(row.get(index).boundingBox().left(),
                                    row.get(unitEnd).boundingBox().right(), join(row.subList(index, unitEnd + 1)), unit,
                                    row.subList(index, unitEnd + 1).stream().map(PositionedText::id).toList(),
                                    row.subList(unitStart, unitEnd + 1).stream().map(PositionedText::id).toList(), index, unitEnd);
                        }
                    }
                }
            }
            if (found != null) seeds.add(found);
            index = nextTitle - 1;
        }
        if (seeds.size() < 2) return List.of();
        List<InlineHeader> result = new ArrayList<>();
        for (int index = 0; index < seeds.size(); index++) {
            InlineHeaderSeed seed = seeds.get(index);
            double left = index == 0
                    ? (row.get(Math.max(0, seed.startIndex - 1)).boundingBox().right() + seed.left) / 2
                    : (seeds.get(index - 1).right + seed.left) / 2;
            double right;
            if (index + 1 < seeds.size()) {
                right = (seed.right + seeds.get(index + 1).left) / 2;
            } else if (seed.endIndex + 1 < row.size()) {
                right = (seed.right + row.get(seed.endIndex + 1).boundingBox().left()) / 2;
            } else {
                right = Math.min(1, seed.right + (seed.right - seed.left) * .5);
            }
            if (left >= seed.left || right <= seed.right) return List.of();
            result.add(new InlineHeader(left, right, seed.unit, seed.text, seed.ids, seed.unitIds));
        }
        return result;
    }

    private InlineValue inlineValue(List<PositionedText> row, InlineHeader header) {
        List<PositionedText> owned = row.stream().filter(e -> ownedBy(e, header))
                .sorted(X).toList();
        Matcher combined = INLINE_VALUE_REFERENCE.matcher(join(owned));
        if (combined.matches()) {
            List<String> ids = owned.stream().map(PositionedText::id).toList();
            String flag = combined.group(1) != null ? combined.group(1) : combined.group(3);
            return new InlineValue(combined.group(2), flag == null ? "" : flag.toUpperCase(),
                    combined.group(4), combined.group(5), ids, flag == null ? List.of() : ids, ids);
        }
        for (int start = 1; start < owned.size(); start++) {
            for (int end = start; end < owned.size(); end++) {
                Matcher reference = INLINE_REFERENCE.matcher(join(owned.subList(start, end + 1)));
                if (!reference.matches()) continue;
                List<PositionedText> before = owned.subList(0, start);
                List<PositionedText> results = before.stream().filter(e -> RESULT.matcher(e.text().trim()).matches()).toList();
                if (results.size() != 1) continue;
                PositionedText result = results.get(0);
                List<PositionedText> flags = before.stream().filter(e -> e.text().trim().matches("(?i)[HL]")).toList();
                boolean unexpected = before.stream().anyMatch(e -> !e.id().equals(result.id()) && !flags.contains(e)
                        && !markerSlotToken(e.text()));
                if (unexpected || flags.size() > 1) continue;
                return new InlineValue(result.text().trim(), flags.isEmpty() ? "" : flags.get(0).text().trim().toUpperCase(),
                        reference.group(1), reference.group(2), List.of(result.id()),
                        flags.stream().map(PositionedText::id).toList(),
                        owned.subList(start, end + 1).stream().map(PositionedText::id).toList());
            }
        }
        return null;
    }

    private static boolean ownedBy(PositionedText element, InlineHeader header) {
        double center = (element.boundingBox().left() + element.boundingBox().right()) / 2;
        return inside(element, header.left, header.right)
                || (element.granularity() == TextGranularity.LINE && center >= header.left && center <= header.right);
    }

    private static boolean markerSlotToken(String text) {
        String value = text.trim();
        if (value.matches("[:=]") || value.isEmpty()) return true;
        return value.codePointCount(0, value.length()) == 1 && value.codePoints().allMatch(codePoint -> {
            int type = Character.getType(codePoint);
            return type == Character.OTHER_PUNCTUATION || type == Character.OTHER_SYMBOL;
        });
    }

    private List<HeaderGroup> headers(List<PositionedText> row, List<PositionedText> refs, List<PositionedText> evidence) {
        List<HeaderGroup> groups = new ArrayList<>();
        double previousRefRight = Double.NEGATIVE_INFINITY;
        for (PositionedText ref : refs) {
            double leftLimit = previousRefRight;
            List<PositionedText> before = row.stream().filter(e -> e.boundingBox().left() >= leftLimit
                    && e.boundingBox().right() < ref.boundingBox().left()).toList();
            previousRefRight = ref.boundingBox().right();
            int unitStart = -1;
            String unit = "";
            for (int i = before.size() - 1; i >= 1; i--) {
                String candidate = join(before.subList(i, before.size())).replace(" ", "");
                if (UNIT.matcher(candidate).matches()) { unitStart = i; unit = candidate; }
            }
            if (unitStart < 1) return List.of();
            PositionedText title = before.get(unitStart - 1);
            if (!title.text().trim().matches("[\\p{L}]+")) return List.of();
            double valueCenter = (title.boundingBox().left() + title.boundingBox().right()) / 2;
            double refCenter = (ref.boundingBox().left() + ref.boundingBox().right()) / 2;
            if (refCenter <= valueCenter) return List.of();
            List<PositionedText> header = new ArrayList<>(before.subList(unitStart - 1, before.size()));
            if (title.text().trim().equalsIgnoreCase("Result")) {
                List<PositionedText> parents = evidence.stream().filter(e -> e.boundingBox().bottom() < title.boundingBox().top()
                        && title.boundingBox().top() - e.boundingBox().bottom() <= height(title) * 4
                        && e.text().trim().matches("[\\p{L}]+")
                        && (e.boundingBox().left()+e.boundingBox().right())/2 >= title.boundingBox().left()
                        && (e.boundingBox().left()+e.boundingBox().right())/2 <= ref.boundingBox().right()).toList();
                if (parents.size() != 1) return List.of();
                header.add(0, parents.get(0));
            }
            header.add(ref);
            groups.add(new HeaderGroup(valueCenter, refCenter, 0, (valueCenter + refCenter) / 2, 0,
                    unit, join(header), header.stream().map(PositionedText::id).toList(),
                    before.subList(unitStart, before.size()).stream().map(PositionedText::id).toList()));
        }
        List<HeaderGroup> bounded = new ArrayList<>();
        for (int i = 0; i < groups.size(); i++) {
            HeaderGroup g = groups.get(i);
            double left = i == 0 ? g.valueCenter - (g.refCenter - g.valueCenter) / 2
                    : (groups.get(i - 1).refCenter + g.valueCenter) / 2;
            double right = i + 1 == groups.size() ? 1
                    : (g.refCenter + groups.get(i + 1).valueCenter) / 2;
            if (left >= g.split || right <= g.split) return List.of();
            bounded.add(new HeaderGroup(g.valueCenter, g.refCenter, left, g.split, right,
                    g.unit, g.text, g.ids, g.unitIds));
        }
        return bounded;
    }

    private List<HeaderGroup> valueHeaders(List<PositionedText> row) {
        List<List<PositionedText>> titles = new ArrayList<>();
        for (int i=1;i<row.size();i++) {
            if (row.get(i).text().trim().equalsIgnoreCase("Values") && row.get(i-1).text().trim().matches("[\\p{L}]+"))
                titles.add(List.of(row.get(i-1),row.get(i)));
        }
        if (titles.size()<2) return List.of();
        List<HeaderGroup> groups=new ArrayList<>();
        for(int i=0;i<titles.size();i++) {
            var title=titles.get(i);
            double center=(title.get(0).boundingBox().left()+title.get(1).boundingBox().right())/2;
            double left=i==0 ? title.get(0).boundingBox().left() : groups.get(i-1).right;
            double right=i+1==titles.size() ? 1 : (center+(titles.get(i+1).get(0).boundingBox().left()+titles.get(i+1).get(1).boundingBox().right())/2)/2;
            groups.add(new HeaderGroup(center,right,left,right,right,"",join(title),title.stream().map(PositionedText::id).toList(),List.of()));
        }
        return groups;
    }

    private static boolean inside(PositionedText e, double left, double right) {
        return e.boundingBox().left() >= left && e.boundingBox().right() <= right;
    }
    private static java.util.Set<String> patientSources(LogicalLabRow row) {
        java.util.Set<String> ids = new java.util.HashSet<>();
        row.sourceIdsByRole().values().forEach(ids::addAll);
        row.measurementGroups().forEach(g -> g.sourceIdsByRole().forEach((role, sources) -> {
            if (role != LogicalLabRow.Role.UNIT) ids.addAll(sources);
        }));
        return ids;
    }
    private static boolean aligned(PositionedText a, PositionedText b) {
        return Math.abs(cy(a) - cy(b)) <= Math.max(height(a), height(b)) * 0.55;
    }
    private static double cy(PositionedText e) { return (e.boundingBox().top() + e.boundingBox().bottom()) / 2; }
    private static double height(PositionedText e) { return e.boundingBox().bottom() - e.boundingBox().top(); }
    private static String join(List<PositionedText> elements) {
        return String.join(" ", elements.stream().map(e -> e.text().trim()).toList()).replaceAll("\\s+", " ").trim();
    }
    private static String compact(List<PositionedText> elements) { return join(elements).replace(" ", ""); }
    private record HeaderGroup(double valueCenter, double refCenter, double left, double split, double right,
            String unit, String text, List<String> ids, List<String> unitIds) { }
    private record InlineHeaderSeed(double left, double right, String text, String unit,
            List<String> ids, List<String> unitIds, int startIndex, int endIndex) { }
    private record InlineHeader(double left, double right, String unit, String text,
            List<String> ids, List<String> unitIds) { }
    private record InlineValue(String result, String flag, String minimum, String maximum,
            List<String> resultIds, List<String> flagIds, List<String> referenceIds) { }
}
