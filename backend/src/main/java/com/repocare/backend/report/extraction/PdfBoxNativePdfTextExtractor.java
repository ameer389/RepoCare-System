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

    @Override
    public ExtractedDocument extract(byte[] pdfBytes) {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            List<ExtractedPage> pages = new ArrayList<>();
            int pageCount = document.getNumberOfPages();
            for (int pageNumber = 1; pageNumber <= pageCount; pageNumber++) {
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setStartPage(pageNumber);
                stripper.setEndPage(pageNumber);
                pages.add(new ExtractedPage(pageNumber, stripper.getText(document)));
            }
            return new ExtractedDocument(joinPages(pages), pages, ExtractionSource.NATIVE_PDF, PROVIDER_NAME, PROVIDER_VERSION);
        } catch (IOException exception) {
            throw new NativePdfExtractionException("Failed to extract native text from PDF.", exception);
        }
    }

    private String joinPages(List<ExtractedPage> pages) {
        return pages.stream()
                .map(ExtractedPage::text)
                .reduce((left, right) -> left + "\n" + right)
                .orElse("");
    }
}
