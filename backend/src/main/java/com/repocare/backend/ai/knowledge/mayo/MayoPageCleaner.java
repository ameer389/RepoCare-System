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
        // Extraction can place the next catalog number below the footer. It is not
        // necessarily the final nonblank line, even on a correctly ordered PDF page.
        for (int i = lines.size() - 1; i >= 0; i--) {
            if (!isMayoFooter(lines.get(i))) continue;
            String retained = footerRemainder(lines.get(i));
            if (retained.isBlank()) lines.remove(i); else lines.set(i, retained);
        }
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

    /** Recover only an unambiguous uppercase ID/catalog interleaved with a known footer prefix.
     * Date/time/phone/page digits are outside the recovery window. No page or test IDs are special-cased. */
    static String footerRemainder(String line) {
        var date = java.util.regex.Pattern.compile("^(.+?)\\s+\\d{1,2},\\s+\\d{4}\\b").matcher(line);
        if (date.find()) {
            String prefix = date.group(1).replaceAll("\\s", "");
            if (prefix.length() <= 60) {
                var recovered = new java.util.HashSet<String>();
                for (var month : java.time.Month.values()) {
                    String monthName = month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH);
                    recover(prefix, "Currentasof" + monthName, 0, 0, "", recovered);
                }
                if (recovered.size() == 1) {
                    String suffix = line.replaceFirst("^.*mayocliniclabs\\.com\\s+Page\\s+\\d{1,5}", "").strip();
                    return (recovered.iterator().next() + " " + suffix).strip();
                }
            }
        }
        // Ordinary inline footer: preserve source text on either side, never the footer itself.
        var footer = java.util.regex.Pattern.compile("Current as of (?:January|February|March|April|May|June|July|August|September|October|November|December) \\d{1,2}, \\d{4}.*?mayocliniclabs\\.com\\s+Page\\s+\\d{1,5}").matcher(line);
        return footer.find() ? (line.substring(0, footer.start()) + " " + line.substring(footer.end())).strip() : "";
    }

    private static void recover(String input, String footer, int i, int j, String extra, java.util.Set<String> found) {
        if (extra.length() > 10 || found.size() > 1) return;
        if (i == input.length()) {
            if (j == footer.length() && (extra.isEmpty() || extra.matches("[A-Z0-9][A-Z0-9_/-]{1,9}"))) found.add(extra);
            return;
        }
        char c = input.charAt(i);
        if (j < footer.length() && c == footer.charAt(j)) recover(input, footer, i + 1, j + 1, extra, found);
        if ((c >= 'A' && c <= 'Z') || Character.isDigit(c) || c == '_' || c == '/' || c == '-') {
            recover(input, footer, i + 1, j, extra + c, found);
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
