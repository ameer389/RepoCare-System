package com.repocare.backend.report.extraction;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

@Component
public class PdfBoxNativePdfTextExtractor implements NativePdfTextExtractor {

    private static final String PROVIDER_NAME = "PDFBox";
    private static final String PROVIDER_VERSION = "3.0.8";
    private final PdfBoxVisualTextRenderer visualTextRenderer = new PdfBoxVisualTextRenderer();

    @Override
    public ExtractedDocument extract(byte[] pdfBytes) {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            List<ExtractedPage> pages = new ArrayList<>();
            int pageCount = document.getNumberOfPages();
            for (int pageNumber = 1; pageNumber <= pageCount; pageNumber++) {
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setStartPage(pageNumber);
                stripper.setEndPage(pageNumber);
                String fallbackText = stripper.getText(document);
                ExtractedPage visualPage = visualTextRenderer.extractPage(document, pageNumber, fallbackText);
                pages.add(new ExtractedPage(pageNumber,
                        selectText(fallbackText, visualPage.text()), visualPage.layout()));
            }
            return new ExtractedDocument(joinPages(pages), pages, ExtractionSource.NATIVE_PDF, PROVIDER_NAME, PROVIDER_VERSION);
        } catch (IOException exception) {
            throw new NativePdfExtractionException("Failed to extract native text from PDF.", exception);
        }
    }

    static String selectText(String fallbackText, String visualText) {
        if (visualText == null || visualText.isBlank()) {
            return fallbackText;
        }
        if (fallbackText == null || fallbackText.isBlank()) {
            return visualText;
        }
        long fallbackLines = nonBlankLineCount(fallbackText);
        long visualLines = nonBlankLineCount(visualText);
        int fallbackMaxLine = maximumLineLength(fallbackText);
        int visualMaxLine = maximumLineLength(visualText);
        boolean severeLineCollapse = fallbackLines >= 6 && visualLines * 2 <= fallbackLines;
        boolean extremeLineInflation = fallbackMaxLine > 0 && visualMaxLine >= fallbackMaxLine * 4L;
        long fallbackMeasurements = measurementLikeLineCount(fallbackText);
        long visualMeasurements = measurementLikeLineCount(visualText);
        boolean lostRepeatedMeasurements = fallbackMeasurements >= 3
                && visualMeasurements * 2 < fallbackMeasurements;
        long fallbackContaminatedMeasurements = contaminatedMeasurementLineCount(fallbackText);
        long visualContaminatedMeasurements = contaminatedMeasurementLineCount(visualText);
        boolean introducedNarrativeContamination = fallbackMeasurements >= visualMeasurements
                && visualContaminatedMeasurements > fallbackContaminatedMeasurements;
        return (severeLineCollapse && extremeLineInflation)
                || lostRepeatedMeasurements
                || introducedNarrativeContamination
                ? fallbackText
                : visualText;
    }

    private static long contaminatedMeasurementLineCount(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return text.lines()
                .filter(PdfBoxNativePdfTextExtractor::measurementLikeLine)
                .map(String::toLowerCase)
                .filter(line -> line.matches(".*\\b(?:note|remarks?)\\s*:.*"))
                .count();
    }

    private static long nonBlankLineCount(String text) {
        return text.lines().filter(line -> !line.isBlank()).count();
    }

    private static int maximumLineLength(String text) {
        return text.lines().filter(line -> !line.isBlank()).mapToInt(String::length).max().orElse(0);
    }

    private static long measurementLikeLineCount(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return text.lines().filter(PdfBoxNativePdfTextExtractor::measurementLikeLine).count();
    }

    private static boolean measurementLikeLine(String line) {
        String normalized = line == null ? "" : line.toLowerCase()
                .replace('\u00b5', 'u').replace('\u03bc', 'u').replaceAll("\\s+", " ").trim();
        if (!normalized.matches(".*[a-z].*") || !normalized.matches(".*\\d.*")) {
            return false;
        }
        boolean supportedUnit = normalized.matches(".*(?:mg/dl|g/dl|gm/dl|iu/l|u/l|mmol/l|meq/l|fl|pg|%|10\\^?\\d+/ul).*?");
        boolean numericRange = normalized.matches(".*\\d(?:\\.\\d+)?\\s*[-\\u2013]\\s*\\d(?:\\.\\d+)?.*");
        return supportedUnit && numericRange;
    }

    private String joinPages(List<ExtractedPage> pages) {
        return pages.stream()
                .map(ExtractedPage::text)
                .reduce((left, right) -> left + "\n" + right)
                .orElse("");
    }
}
