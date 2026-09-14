package com.repocare.backend.report.parsing;

import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractedPage;
import com.repocare.backend.report.extraction.LogicalLabRow;
import com.repocare.backend.report.extraction.LogicalLabRowReconstructor;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

public final class MedicalReportTextNormalizer {

    private final LogicalLabRowReconstructor logicalLabRowReconstructor = new LogicalLabRowReconstructor();

    public NormalizedDocument normalize(ExtractedDocument document) {
        if (document == null || document.pages().isEmpty()) {
            return new NormalizedDocument(List.of(), List.of());
        }
        List<NormalizedPage> pages = new ArrayList<>();
        List<NormalizedLine> allLines = new ArrayList<>();
        List<LogicalLabRow> logicalLabRows = new ArrayList<>();
        for (ExtractedPage page : document.pages()) {
            List<NormalizedLine> lines = normalizePage(page);
            pages.add(new NormalizedPage(page.pageNumber(), lines));
            allLines.addAll(lines);
            logicalLabRows.addAll(logicalLabRowReconstructor.reconstruct(page));
        }
        return new NormalizedDocument(pages, allLines, logicalLabRows);
    }

    private List<NormalizedLine> normalizePage(ExtractedPage page) {
        String text = page.text() == null ? "" : page.text();
        String[] rawLines = text.split("\\R", -1);
        List<NormalizedLine> lines = new ArrayList<>();
        for (int index = 0; index < rawLines.length; index++) {
            String normalized = normalizeLine(rawLines[index]);
            if (!normalized.isBlank()) {
                lines.add(new NormalizedLine(page.pageNumber(), index + 1, normalized));
            }
        }
        return lines;
    }

    static String normalizeLine(String value) {
        if (value == null) {
            return "";
        }
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replace('\u00a0', ' ')
                .replace('\u2007', ' ')
                .replace('\u202f', ' ')
                .replace('\u2010', '-')
                .replace('\u2011', '-')
                .replace('\u2012', '-')
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replace('\u2212', '-')
                .replace("\u2264", "<=")
                .replace("\u2265", ">=");
        normalized = normalized.replaceAll("\\s*([<>]=?)\\s*", " $1 ");
        normalized = normalized.replaceAll("\\s+", " ");
        normalized = normalized.replaceFirst("^[■•]\\s*", "");
        return normalized.trim();
    }
}
