package com.repocare.backend.ai.knowledge.mayo;

import java.util.Comparator;
import java.util.List;

public record MayoTestBlock(
        String testId,
        String testName,
        List<MayoTextLine> lines,
        List<MayoSection> sections
) {

    public MayoTestBlock {
        if (testName == null || testName.isBlank()) {
            throw new IllegalArgumentException("Mayo test name is required.");
        }
        testId = testId == null || testId.isBlank() ? null : testId.trim();
        testName = testName.trim();
        lines = lines == null ? List.of() : List.copyOf(lines);
        sections = sections == null ? List.of() : List.copyOf(sections);
    }

    MayoTestBlock withSections(List<MayoSection> detectedSections) {
        return new MayoTestBlock(testId, testName, lines, detectedSections);
    }

    public int pageStart() {
        return lines.stream()
                .map(MayoTextLine::pageNumber)
                .min(Comparator.naturalOrder())
                .orElseThrow(() -> new IllegalStateException("Mayo test block has no page provenance."));
    }

    public int pageEnd() {
        return lines.stream()
                .map(MayoTextLine::pageNumber)
                .max(Comparator.naturalOrder())
                .orElseThrow(() -> new IllegalStateException("Mayo test block has no page provenance."));
    }
}
