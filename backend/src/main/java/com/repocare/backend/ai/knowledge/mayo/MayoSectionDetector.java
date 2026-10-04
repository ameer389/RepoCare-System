package com.repocare.backend.ai.knowledge.mayo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class MayoSectionDetector {

    static final String GENERAL_SECTION = "GENERAL";

    private static final Map<String, String> SUPPORTED_HEADINGS = new LinkedHashMap<>();

    static {
        SUPPORTED_HEADINGS.put("useful for", "USEFUL_FOR");
        SUPPORTED_HEADINGS.put("clinical information", "CLINICAL_INFORMATION");
        SUPPORTED_HEADINGS.put("interpretation", "INTERPRETATION");
        SUPPORTED_HEADINGS.put("reference values", "REFERENCE_VALUES");
        SUPPORTED_HEADINGS.put("patient preparation", "PATIENT_PREPARATION");
        SUPPORTED_HEADINGS.put("clinical references", "CLINICAL_REFERENCES");
        SUPPORTED_HEADINGS.put("specimen requirements", "SPECIMEN_REQUIREMENTS");
        SUPPORTED_HEADINGS.put("transport temperature", "TRANSPORT_TEMPERATURE");
        SUPPORTED_HEADINGS.put("collection instructions", "COLLECTION_INSTRUCTIONS");
        SUPPORTED_HEADINGS.put("specimen stability information", "SPECIMEN_STABILITY_INFORMATION");
        SUPPORTED_HEADINGS.put("cpt code information", "CPT_CODE_INFORMATION");
    }

    public List<MayoTestBlock> detectSections(List<MayoTestBlock> testBlocks, MayoSourceDocument sourceDocument) {
        if (sourceDocument == null) {
            throw new MayoKnowledgeIngestionException("Mayo source document is required for section detection.");
        }
        if (testBlocks == null) {
            return List.of();
        }
        return testBlocks.stream()
                .map(block -> block.withSections(detectSections(block, sourceDocument)))
                .toList();
    }

    private List<MayoSection> detectSections(MayoTestBlock testBlock, MayoSourceDocument sourceDocument) {
        List<MayoSection> sections = new ArrayList<>();
        String currentSection = GENERAL_SECTION;
        List<MayoTextLine> currentLines = new ArrayList<>();

        for (MayoTextLine line : testBlock.lines()) {
            String heading = sectionFor(line.text(), sourceDocument);
            // PDF extraction can put the catalog and first heading on one physical line.
            // Keep that line exactly once, with its original page, under the correct section.
            if (heading == null && GENERAL_SECTION.equals(currentSection) && currentLines.size() <= 8) {
                heading = sectionFor(line.text().replaceFirst("^\\d{2,8}\\s+", ""), sourceDocument);
            }
            if (heading != null) {
                flush(sections, currentSection, currentLines);
                currentSection = heading;
                currentLines = new ArrayList<>();
            }
            currentLines.add(line);
        }

        flush(sections, currentSection, currentLines);
        return List.copyOf(sections);
    }

    private String sectionFor(String line, MayoSourceDocument sourceDocument) {
        for (String heading : headingsFor(sourceDocument)) {
            if (isHeadingLine(line, heading)) {
                return SUPPORTED_HEADINGS.get(heading);
            }
        }
        return null;
    }

    private List<String> headingsFor(MayoSourceDocument sourceDocument) {
        return switch (sourceDocument) {
            case STANDARD -> List.of(
                    "specimen requirements",
                    "patient preparation",
                    "transport temperature",
                    "collection instructions",
                    "specimen stability information",
                    "cpt code information"
            );
            case INTERPRETIVE -> List.of(
                    "useful for",
                    "clinical information",
                    "interpretation",
                    "reference values",
                    "clinical references"
            );
        };
    }

    private boolean isHeadingLine(String line, String heading) {
        String normalized = line.toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .trim();
        return normalized.equals(heading)
                || normalized.equals(heading + ":")
                || normalized.startsWith(heading + ": ");
    }

    private void flush(List<MayoSection> sections, String section, List<MayoTextLine> lines) {
        List<MayoTextLine> usefulLines = lines.stream()
                .filter(line -> !line.text().isBlank())
                .toList();
        if (!usefulLines.isEmpty()) {
            sections.add(new MayoSection(section, usefulLines));
        }
    }
}
