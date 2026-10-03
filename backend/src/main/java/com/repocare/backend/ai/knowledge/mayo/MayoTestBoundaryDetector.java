package com.repocare.backend.ai.knowledge.mayo;

import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Bounded structural recognition, never an unbounded search for the next heading. */
@Component
public class MayoTestBoundaryDetector {
    private static final Pattern START = Pattern.compile("^([A-Z0-9][A-Z0-9_/-]{1,9})(?:\\s+(.+))?$");
    private static final Pattern CATALOG = Pattern.compile("^(\\d{2,8})(?:\\s+(.+))?$");
    private static final int MAX_RAW_LINES = 16;
    private static final int MAX_SEMANTIC_LINES = 8;
    private static final Set<String> LABELS = Set.of("additional information", "aliases", "acceptable",
            "collection container/tube", "collection instructions", "container/tube", "cpt code information",
            "current as of", "forms", "method name", "patient preparation", "preferred", "reference values",
            "reject due to", "report available", "reporting name", "setup files", "specimen minimum volume",
            "specimen requirements", "specimen stability information", "specimen type", "specimen type temperature time",
            "specimen volume", "submission container/tube", "supplies", "transport temperature", "useful for",
            "clinical information", "interpretation", "clinical references");
    private static final Map<MayoSourceDocument, List<String>> HEADINGS = Map.of(
            MayoSourceDocument.STANDARD, List.of("specimen requirements", "patient preparation", "transport temperature",
                    "collection instructions", "specimen stability information", "cpt code information"),
            MayoSourceDocument.INTERPRETIVE, List.of("clinical information", "useful for", "interpretation",
                    "reference values", "clinical references"));

    public record HeaderCandidate(String testId, String testName, String catalogNumber, int startLineIndex,
            int endLineIndex, List<Integer> pages, List<String> rawLines, String heading, String rejectionReason) {
        public HeaderCandidate { pages = List.copyOf(pages); rawLines = List.copyOf(rawLines); }
        public boolean accepted() { return rejectionReason == null; }
    }

    public List<MayoTestBlock> detectTests(List<MayoPage> pages, MayoSourceDocument source) {
        var lines = toLines(pages);
        var candidates = candidates(lines, source);
        List<MayoTestBlock> blocks = new ArrayList<>();
        List<HeaderCandidate> starts = candidates.stream().filter(HeaderCandidate::accepted).toList();
        for (int i = 0; i < starts.size(); i++) {
            var start = starts.get(i);
            int end = i + 1 < starts.size() ? starts.get(i + 1).startLineIndex() : lines.size();
            blocks.add(new MayoTestBlock(start.testId(), start.testName(),
                    lines.subList(start.startLineIndex(), end), List.of()));
        }
        return List.copyOf(blocks);
    }

    /** Rejected code-like starts are diagnostics, not evidence of corruption by themselves. */
    public List<HeaderCandidate> auditCandidates(List<MayoPage> pages, MayoSourceDocument source) {
        return candidates(toLines(pages), source);
    }

    private List<HeaderCandidate> candidates(List<MayoTextLine> lines, MayoSourceDocument source) {
        if (source == null) throw new MayoKnowledgeIngestionException("Mayo source document is required for test detection.");
        List<HeaderCandidate> found = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            var match = START.matcher(lines.get(i).text());
            if (!match.matches() || !match.group(1).matches(".*[A-Z].*")) continue;
            var candidate = recognize(lines, i, match.group(1), match.group(2), source);
            found.add(candidate);
            if (candidate.accepted()) i = candidate.endLineIndex();
        }
        return List.copyOf(found);
    }

    private HeaderCandidate recognize(List<MayoTextLine> lines, int start, String id, String firstName,
            MayoSourceDocument source) {
        return recognize(lines, start, id, firstName, source, true);
    }

    private HeaderCandidate recognize(List<MayoTextLine> lines, int start, String id, String firstName,
            MayoSourceDocument source, boolean checkNestedHeader) {
        String name = firstName == null ? "" : firstName;
        String catalog = null;
        int end = start;
        int nameLines = name.isEmpty() ? 0 : 1;
        boolean catalogContinuation = false;
        boolean identityComplete = false;
        if (structural(lines.get(start).text())) return candidate(lines, start, end, id, name, null, null, "STRUCTURAL_OR_PROSE");
        if (!name.isEmpty() && !title(name)) return candidate(lines, start, end, id, name, null, null, "STRUCTURAL_OR_PROSE");
        for (int i = start + 1, semantic = 0; i < lines.size() && i - start < MAX_RAW_LINES; i++) {
            String line = lines.get(i).text();
            if (noise(line)) continue;
            if (++semantic > MAX_SEMANTIC_LINES) break;
            String heading = heading(line, source);
            if (heading != null) {
                return candidate(lines, start, end, id, name, catalog, heading,
                        catalog == null ? "MISSING_CATALOG" : name.isBlank() ? "MISSING_TITLE" : null);
            }
            if (structural(line)) {
                if (catalog != null && !name.isBlank()) { identityComplete = true; continue; }
                break;
            }
            var nested = START.matcher(line);
            if (checkNestedHeader && !(catalog == null && name.matches("(?i).*(?:[-,]|\\b(?:and|or|with|of|for|by|via))$")) && nested.matches() && nested.group(1).matches(".*[A-Z].*")
                    && recognize(lines, i, nested.group(1), nested.group(2), source, false).accepted()) {
                if (firstName != null && catalog != null && end == i - 1 && end == start + 1
                        && nameLines == 1 && lines.get(end).text().matches("\\d{2,8}") && !identityComplete
                        && followsTerminalBillingSection(lines, start, source)) {
                    return candidate(lines, start, end, id, name, catalog, "EMPTY_ENTRY_BEFORE_CONFIRMED_HEADER", null);
                }
                return candidate(lines, start, end, id, name, catalog, null, "NEXT_CONFIRMED_HEADER");
            }
            var number = CATALOG.matcher(line);
            if (number.matches()) {
                if (catalog != null) break;
                catalog = number.group(1);
                if (number.group(2) != null) {
                    String inlineHeading = heading(number.group(2), source);
                    if (inlineHeading != null) return candidate(lines, start, i, id, name, catalog, inlineHeading,
                            name.isBlank() ? "MISSING_TITLE" : null);
                    if (!title(number.group(2))) break;
                    name = join(name, number.group(2));
                    nameLines++;
                    catalogContinuation = true;
                }
                end = i;
            } else if (catalog == null || name.isEmpty()) {
                if (!title(line) || ++nameLines > 4 || name.length() + line.length() > 400) break;
                name = join(name, line);
                end = i;
                if (catalog != null) catalogContinuation = true;
            } else {
                boolean continuation = catalogContinuation || line.startsWith("(") || name.endsWith("-") || name.endsWith(",")
                        || name.chars().filter(c -> c == '(').count() > name.chars().filter(c -> c == ')').count()
                        || lines.get(i).pageNumber() > lines.get(end).pageNumber();
                if (!identityComplete && continuation && title(line) && nameLines < 4 && name.length() + line.length() <= 400) {
                    name = join(name, line);
                    nameLines++;
                    end = i;
                    catalogContinuation = true;
                }
            }
        }
        return candidate(lines, start, end, id, name, catalog, null,
                catalog == null ? "MISSING_CATALOG_OR_LOOKAHEAD_LIMIT" : "NO_CONFIRMATION_WITHIN_LIMIT");
    }

    private boolean followsTerminalBillingSection(List<MayoTextLine> lines, int start, MayoSourceDocument source) {
        if (source != MayoSourceDocument.STANDARD) return false;
        for (int i = start - 1; i >= Math.max(0, start - MAX_SEMANTIC_LINES); i--) {
            if (structural(lines.get(i).text())) return "cpt code information".equals(heading(lines.get(i).text(), source));
        }
        return false;
    }

    private HeaderCandidate candidate(List<MayoTextLine> lines, int start, int end, String id, String name,
            String catalog, String heading, String rejection) {
        var window = lines.subList(start, Math.min(lines.size(), Math.max(end + 1, start + 5)));
        return new HeaderCandidate(id, name, catalog, start, end,
                window.stream().map(MayoTextLine::pageNumber).distinct().toList(),
                window.stream().map(l -> l.text().substring(0, Math.min(240, l.text().length()))).toList(), heading, rejection);
    }

    private String join(String first, String next) {
        return first.isEmpty() ? next : first + (first.endsWith("-") ? "" : " ") + next;
    }
    private boolean title(String text) {
        return !text.isBlank() && !text.endsWith(":") && !structural(text)
                && text.matches(".*[A-Za-z].*")
                && !text.matches("(?i).*\\b(is|are|was|were|has|have|should|must|may|will|can)\\b.*")
                && !text.matches("(?i)^units\\b.*")
                && !text.matches("^\\((?i:if|when|appropriate)\\b.*")
                && !text.matches("^(if|when|appropriate)\\b.*")
                && !text.matches("^[<>=].*")
                && !text.matches("(?i).*\\b[0-9]+(?:\\.[0-9]+)?\\s*(?:U/L|IU/L|mg/dL|ng/mL|nmol/L|mmol/L)\\b.*")
                && !text.matches(".*\\b[A-Za-z]{5,}\\.\\s+.*")
                && (!text.endsWith(".") || text.matches(".*\\b[A-Za-z]{1,4}\\.$"))
                && !text.matches("(?i).*(code information|container/tube|temperature time)$");
    }
    private boolean structural(String line) {
        String normalized = normalize(line);
        return LABELS.stream().anyMatch(label -> normalized.equals(label) || normalized.startsWith(label + ":"));
    }
    private String heading(String line, MayoSourceDocument source) {
        String normalized = normalize(line);
        return HEADINGS.get(source).stream().filter(h -> normalized.equals(h) || normalized.startsWith(h + ":"))
                .findFirst().orElse(null);
    }
    private boolean noise(String line) {
        String normalized = normalize(line);
        return (normalized.contains("mayocliniclabs.com") && normalized.contains("page"))
                || normalized.matches("page \\d{1,5}( of \\d{1,5})?");
    }
    private String normalize(String text) { return text.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").replaceAll(":$", "").strip(); }
    static List<MayoTextLine> toLines(List<MayoPage> pages) {
        if (pages == null) return List.of();
        List<MayoTextLine> lines = new ArrayList<>();
        for (var page : pages) for (String line : page.text().split("\n")) {
            if (!line.isBlank()) lines.add(new MayoTextLine(line.strip(), page.pageNumber()));
        }
        return List.copyOf(lines);
    }
}
