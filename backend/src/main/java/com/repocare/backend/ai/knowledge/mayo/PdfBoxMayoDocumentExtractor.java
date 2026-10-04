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
            stripper.setSuppressDuplicateOverlappingText(false);
            PDFTextStripper contentOrder = new PDFTextStripper();
            contentOrder.setSortByPosition(false);
            contentOrder.setSuppressDuplicateOverlappingText(false);
            List<MayoPage> pages = new ArrayList<>();

            for (int pageNumber = 1; pageNumber <= document.getNumberOfPages(); pageNumber++) {
                stripper.setStartPage(pageNumber);
                stripper.setEndPage(pageNumber);
                String text = normalizeExtractedText(stripper.getText(document));
                contentOrder.setStartPage(pageNumber);
                contentOrder.setEndPage(pageNumber);
                text = repairOverlappingHeaders(text, normalizeExtractedText(contentOrder.getText(document)));
                pages.add(new MayoPage(pageNumber, text));
            }

            if (pages.stream().noneMatch(page -> hasUsableText(page.text()))) {
                throw new MayoKnowledgeIngestionException("Mayo PDF contains no usable extracted text.");
            }

            return List.copyOf(pages);
        } catch (IOException exception) {
            throw new MayoKnowledgeIngestionException("Mayo PDF could not be read or parsed.", exception);
        }
    }

    /** Overlapping glyphs can interleave an ID with its title when sorted by x position.
     * Recover from the PDF's own content order only with an exact catalog anchor and identical
     * character multiset. All other lines retain the existing positional extraction order. */
    static String repairOverlappingHeaders(String positional, String contentOrder) {
        String[] sorted = positional.split("\n");
        var raw = contentOrder.lines().map(String::strip).filter(s -> !s.isBlank()).toList();
        for (int i = 0; i + 3 < raw.size(); i++) {
            String id = raw.get(i), catalog = raw.get(i + 1), name = raw.get(i + 2);
            if (!id.matches("[A-Z0-9][A-Z0-9_/-]{1,9}") || !id.matches(".*[A-Z].*")
                    || !catalog.matches("\\d{2,8}") || name.endsWith(":") || !name.matches(".*[a-z].*")) continue;
            boolean heading = raw.subList(i + 3, Math.min(raw.size(), i + 7)).stream().anyMatch(s ->
                    s.matches("(?i)(Specimen Requirements|Clinical Information|Reference Values|Transport Temperature|Useful For):.*"));
            if (!heading) continue;
            int anchor = -1;
            for (int j = 1; j < sorted.length; j++) if (sorted[j].strip().equals(catalog)) {
                if (anchor >= 0) { anchor = -1; break; }
                anchor = j;
            }
            if (anchor < 1) continue;
            String identity = id + " " + name;
            if (characterSignature(sorted[anchor - 1]).equals(characterSignature(identity))) sorted[anchor - 1] = identity;
            else if (i >= 3 && anchor >= 2 && raw.get(i - 2).matches("\\d{2,8}")
                    && sorted[anchor - 2].strip().equals(raw.get(i - 3) + " " + raw.get(i - 1))
                    && characterSignature(sorted[anchor - 1]).equals(characterSignature(raw.get(i - 2) + identity))) {
                // An empty preceding entry can put its catalog on top of the next ID.
                sorted[anchor - 1] = raw.get(i - 2) + "\n" + identity;
            }
        }
        return String.join("\n", sorted);
    }

    private static String characterSignature(String text) {
        return text.replaceAll("\\s", "").codePoints().sorted()
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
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
