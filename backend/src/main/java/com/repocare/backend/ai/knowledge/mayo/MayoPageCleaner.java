package com.repocare.backend.ai.knowledge.mayo;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class MayoPageCleaner {

    public List<MayoPage> cleanPages(List<MayoPage> pages) {
        if (pages == null || pages.isEmpty()) {
            return List.of();
        }

        List<List<String>> normalizedPages = pages.stream()
                .map(page -> normalizeLines(page.text()))
                .toList();

        List<MayoPage> cleanedPages = new ArrayList<>();
        for (int i = 0; i < pages.size(); i++) {
            List<String> lines = new ArrayList<>(normalizedPages.get(i));
            removeMayoFooter(lines);
            removeExplicitPageLabel(lines);
            lines = reduceExcessiveBlankLines(lines);
            cleanedPages.add(new MayoPage(pages.get(i).pageNumber(), String.join("\n", lines).strip()));
        }
        return List.copyOf(cleanedPages);
    }

    private List<String> normalizeLines(String text) {
        String normalized = text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n');
        List<String> lines = new ArrayList<>();
        for (String line : normalized.split("\n", -1)) {
            String cleaned = line.replaceAll("[\\t\\x0B\\f ]{2,}", " ").strip();
            lines.add(cleaned);
        }
        return lines;
    }

    private void removeExplicitPageLabel(List<String> lines) {
        removeEdgeLineIf(lines, true, this::isExplicitPageLabel);
        removeEdgeLineIf(lines, false, this::isExplicitPageLabel);
    }

    private void removeMayoFooter(List<String> lines) {
        removeEdgeLineIf(lines, false, this::isMayoFooter);
    }

    private void removeEdgeLineIf(List<String> lines, boolean first, java.util.function.Predicate<String> predicate) {
        int start = first ? 0 : lines.size() - 1;
        int step = first ? 1 : -1;
        for (int i = start; i >= 0 && i < lines.size(); i += step) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            if (predicate.test(lines.get(i))) {
                lines.remove(i);
            }
            return;
        }
    }

    private boolean isExplicitPageLabel(String line) {
        return line.matches("(?i)^page\\s+\\d{1,5}(\\s+of\\s+\\d{1,5})?$");
    }

    private boolean isMayoFooter(String line) {
        String normalized = line.replaceAll("\\s+", " ").strip();
        return normalized.matches("(?i).*mayocliniclabs\\.com\\s+page\\s+\\d{1,5}.*")
                && normalized.matches("(?i).*(current|800-533-1710|507-266-5700).*");
    }

    private List<String> reduceExcessiveBlankLines(List<String> lines) {
        List<String> reduced = new ArrayList<>();
        boolean previousBlank = false;
        for (String line : lines) {
            boolean blank = line.isBlank();
            if (!blank || !previousBlank) {
                reduced.add(line);
            }
            previousBlank = blank;
        }
        while (!reduced.isEmpty() && reduced.get(0).isBlank()) {
            reduced.remove(0);
        }
        while (!reduced.isEmpty() && reduced.get(reduced.size() - 1).isBlank()) {
            reduced.remove(reduced.size() - 1);
        }
        return reduced;
    }
}
