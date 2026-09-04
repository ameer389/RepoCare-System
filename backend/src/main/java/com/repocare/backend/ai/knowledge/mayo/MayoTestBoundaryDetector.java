package com.repocare.backend.ai.knowledge.mayo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class MayoTestBoundaryDetector {

    private static final Pattern TEST_TITLE_PATTERN = Pattern.compile("^([A-Z0-9][A-Z0-9_/-]{1,9})\\s+(.+)$");
    private static final Pattern CATALOG_NUMBER_PATTERN = Pattern.compile("^\\d{2,6}$");
    private static final int HEADING_LOOKAHEAD_LINES = 8;

    private static final Map<MayoSourceDocument, List<String>> CONFIRMATION_HEADINGS = new LinkedHashMap<>();
    private static final List<String> STRUCTURAL_LABELS = List.of(
            "additional information",
            "aliases",
            "acceptable",
            "collection container/tube",
            "collection instructions",
            "container/tube",
            "cpt code information",
            "current as of",
            "forms",
            "method name",
            "patient preparation",
            "preferred",
            "reference values",
            "reject due to",
            "report available",
            "reporting name",
            "setup files",
            "specimen minimum volume",
            "specimen requirements",
            "specimen stability information",
            "specimen type",
            "specimen type temperature time",
            "specimen volume",
            "submission container/tube",
            "supplies",
            "transport temperature",
            "useful for"
    );

    static {
        CONFIRMATION_HEADINGS.put(MayoSourceDocument.STANDARD, List.of(
                "specimen requirements",
                "patient preparation",
                "transport temperature",
                "collection instructions",
                "specimen stability information",
                "cpt code information"
        ));
        CONFIRMATION_HEADINGS.put(MayoSourceDocument.INTERPRETIVE, List.of(
                "clinical information",
                "useful for",
                "interpretation",
                "reference values",
                "clinical references"
        ));
    }

    public List<MayoTestBlock> detectTests(List<MayoPage> pages, MayoSourceDocument sourceDocument) {
        if (sourceDocument == null) {
            throw new MayoKnowledgeIngestionException("Mayo source document is required for test detection.");
        }
        List<MayoTextLine> lines = toLines(pages);
        List<MayoTestBlock> blocks = new ArrayList<>();
        List<MayoTextLine> currentLines = new ArrayList<>();
        String currentTestName = null;
        String currentTestId = null;

        for (int i = 0; i < lines.size(); i++) {
            MayoTextLine line = lines.get(i);
            TestStart testStart = detectTestStart(lines, i, sourceDocument);
            if (testStart != null) {
                flush(blocks, currentTestId, currentTestName, currentLines);
                currentLines = new ArrayList<>();
                currentTestName = testStart.testName();
                currentTestId = testStart.testId();
            }

            if (currentTestName != null) {
                currentLines.add(line);
            }
        }

        flush(blocks, currentTestId, currentTestName, currentLines);
        return List.copyOf(blocks);
    }

    private List<MayoTextLine> toLines(List<MayoPage> pages) {
        if (pages == null) {
            return List.of();
        }
        List<MayoTextLine> lines = new ArrayList<>();
        for (MayoPage page : pages) {
            for (String line : page.text().split("\n")) {
                String cleaned = line.strip();
                if (!cleaned.isBlank()) {
                    lines.add(new MayoTextLine(cleaned, page.pageNumber()));
                }
            }
        }
        return lines;
    }

    private TestStart detectTestStart(List<MayoTextLine> lines, int index, MayoSourceDocument sourceDocument) {
        if (index + 1 >= lines.size()) {
            return null;
        }
        String titleLine = lines.get(index).text();
        java.util.regex.Matcher matcher = TEST_TITLE_PATTERN.matcher(titleLine);
        if (!matcher.matches()) {
            return null;
        }
        String testId = matcher.group(1).trim();
        String testName = matcher.group(2).trim();
        if (!isAcceptableTitleLine(titleLine, testId, testName)) {
            return null;
        }
        if (!CATALOG_NUMBER_PATTERN.matcher(lines.get(index + 1).text()).matches()) {
            return null;
        }
        if (!hasNearbyConfirmationHeading(lines, index + 2, sourceDocument)) {
            return null;
        }
        return new TestStart(testId, testName);
    }

    private boolean isAcceptableTitleLine(String titleLine, String testId, String testName) {
        if (titleLine.endsWith(":") || testName.isBlank()) {
            return false;
        }
        String normalized = normalizeHeading(titleLine);
        String normalizedName = normalizeHeading(testName);
        if (STRUCTURAL_LABELS.contains(normalized) || STRUCTURAL_LABELS.contains(normalizedName)) {
            return false;
        }
        if (testName.matches("(?i).*(code information|container/tube|temperature time)$")) {
            return false;
        }
        return testId.matches(".*[A-Z0-9].*");
    }

    private boolean hasNearbyConfirmationHeading(
            List<MayoTextLine> lines,
            int startIndex,
            MayoSourceDocument sourceDocument
    ) {
        List<String> headings = CONFIRMATION_HEADINGS.getOrDefault(sourceDocument, List.of());
        int inspected = 0;
        for (int i = startIndex; i < lines.size() && inspected < HEADING_LOOKAHEAD_LINES; i++) {
            String line = lines.get(i).text();
            if (isFooterLike(line)) {
                continue;
            }
            inspected++;
            String normalized = normalizeHeading(line);
            if (headings.contains(normalized)) {
                return true;
            }
            for (String heading : headings) {
                if (normalized.startsWith(heading + ":")) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isFooterLike(String line) {
        String normalized = line.toLowerCase(Locale.ROOT);
        return normalized.contains("mayocliniclabs.com") && normalized.contains("page");
    }

    private String normalizeHeading(String line) {
        return line.toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .replaceAll(":$", "")
                .trim();
    }

    private void flush(
            List<MayoTestBlock> blocks,
            String testId,
            String testName,
            List<MayoTextLine> lines
    ) {
        if (testName != null && lines != null && !lines.isEmpty()) {
            blocks.add(new MayoTestBlock(testId, testName, lines, List.of()));
        }
    }

    private record TestStart(String testId, String testName) {
    }
}
