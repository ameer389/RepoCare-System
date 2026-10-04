package com.repocare.backend.ai.knowledge.mayo;

import java.util.Comparator;
import java.util.List;

public record MayoSection(
        String section,
        List<MayoTextLine> lines
) {

    public MayoSection {
        if (section == null || section.isBlank()) {
            throw new IllegalArgumentException("Mayo section is required.");
        }
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    public String text() {
        return lines.stream()
                .map(MayoTextLine::text)
                .filter(line -> !line.isBlank())
                .reduce((first, second) -> first + "\n" + second)
                .orElse("");
    }

    public int pageStart() {
        return lines.stream()
                .map(MayoTextLine::pageNumber)
                .min(Comparator.naturalOrder())
                .orElseThrow(() -> new IllegalStateException("Mayo section has no page provenance."));
    }

    public int pageEnd() {
        return lines.stream()
                .map(MayoTextLine::pageNumber)
                .max(Comparator.naturalOrder())
                .orElseThrow(() -> new IllegalStateException("Mayo section has no page provenance."));
    }
}
