package com.repocare.backend.ai.knowledge.mayo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

@Component
public class PdfBoxMayoDocumentExtractor implements MayoDocumentExtractor {

    @Override
    public List<MayoPage> extract(Path pdfPath) {
        validatePath(pdfPath);

        try (PDDocument document = Loader.loadPDF(pdfPath.toFile())) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            List<MayoPage> pages = new ArrayList<>();

            for (int pageNumber = 1; pageNumber <= document.getNumberOfPages(); pageNumber++) {
                stripper.setStartPage(pageNumber);
                stripper.setEndPage(pageNumber);
                pages.add(new MayoPage(pageNumber, normalizeExtractedText(stripper.getText(document))));
            }

            if (pages.stream().noneMatch(page -> hasUsableText(page.text()))) {
                throw new MayoKnowledgeIngestionException("Mayo PDF contains no usable extracted text.");
            }

            return List.copyOf(pages);
        } catch (IOException exception) {
            throw new MayoKnowledgeIngestionException("Mayo PDF could not be read or parsed.", exception);
        }
    }

    private void validatePath(Path pdfPath) {
        if (pdfPath == null) {
            throw new MayoKnowledgeIngestionException("Mayo PDF path is required.");
        }
        if (!Files.exists(pdfPath)) {
            throw new MayoKnowledgeIngestionException("Mayo PDF file does not exist.");
        }
        if (!Files.isRegularFile(pdfPath) || !Files.isReadable(pdfPath)) {
            throw new MayoKnowledgeIngestionException("Mayo PDF file is not readable.");
        }
        String fileName = pdfPath.getFileName() == null ? "" : pdfPath.getFileName().toString().toLowerCase();
        if (!fileName.endsWith(".pdf")) {
            throw new MayoKnowledgeIngestionException("Mayo source file must be a PDF.");
        }
    }

    private String normalizeExtractedText(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace("\u0000", "")
                .strip();
    }

    private boolean hasUsableText(String text) {
        return text != null && !text.isBlank();
    }
}
