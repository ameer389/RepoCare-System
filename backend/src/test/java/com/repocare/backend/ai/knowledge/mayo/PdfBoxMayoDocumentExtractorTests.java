package com.repocare.backend.ai.knowledge.mayo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfBoxMayoDocumentExtractorTests {

    @TempDir
    Path tempDir;

    private final PdfBoxMayoDocumentExtractor extractor = new PdfBoxMayoDocumentExtractor();
    private String originalUserHome;
    private String originalFontCache;

    @BeforeEach
    void configurePdfBoxCacheLocation() throws IOException {
        originalUserHome = System.getProperty("user.home");
        originalFontCache = System.getProperty("pdfbox.fontcache");
        Path fontCache = tempDir.resolve("pdfbox-font-cache");
        Files.createDirectories(fontCache);
        System.setProperty("user.home", tempDir.toString());
        System.setProperty("pdfbox.fontcache", fontCache.toString());
    }

    @AfterEach
    void restoreSystemProperties() {
        restoreProperty("user.home", originalUserHome);
        restoreProperty("pdfbox.fontcache", originalFontCache);
    }

    @Test
    void readsValidTinyPdfAsSeparateOneBasedPagesAndReleasesFileHandle() throws IOException {
        Path pdf = tempDir.resolve("mayo-sample.pdf");
        writePdf(pdf, List.of(
                List.of("Test Name: Alanine Aminotransferase, Serum", "Test ID: ALT", "Useful For"),
                List.of("Test Name: Creatinine, Serum", "Test ID: CRE", "Reference Values")));

        List<MayoPage> pages = extractor.extract(pdf);

        assertThat(pages).hasSize(2);
        assertThat(pages).extracting(MayoPage::pageNumber).containsExactly(1, 2);
        assertThat(pages.get(0).text()).contains("Alanine Aminotransferase");
        assertThat(pages.get(1).text()).contains("Creatinine");

        Files.delete(pdf);
        assertThat(Files.exists(pdf)).isFalse();
    }

    @Test
    void malformedPdfFailsClearly() throws IOException {
        Path pdf = tempDir.resolve("broken.pdf");
        Files.writeString(pdf, "not actually a pdf");

        assertThatThrownBy(() -> extractor.extract(pdf))
                .isInstanceOf(MayoKnowledgeIngestionException.class)
                .hasMessage("Mayo PDF could not be read or parsed.");
    }

    @Test
    void emptyPdfWithNoUsableTextFailsClearly() throws IOException {
        Path pdf = tempDir.resolve("empty.pdf");
        writePdf(pdf, List.of(List.of()));

        assertThatThrownBy(() -> extractor.extract(pdf))
                .isInstanceOf(MayoKnowledgeIngestionException.class)
                .hasMessage("Mayo PDF contains no usable extracted text.");
    }

    private void writePdf(Path path, List<List<String>> pages) throws IOException {
        List<String> objects = new ArrayList<>();
        objects.add("<< /Type /Catalog /Pages 2 0 R >>");

        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            int pageObjectNumber = 4 + (i * 2);
            kids.append(pageObjectNumber).append(" 0 R ");
        }
        objects.add("<< /Type /Pages /Kids [" + kids + "] /Count " + pages.size() + " >>");
        objects.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>");

        for (int i = 0; i < pages.size(); i++) {
            int contentObjectNumber = 5 + (i * 2);
            objects.add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
                    + "/Resources << /Font << /F1 3 0 R >> >> /Contents "
                    + contentObjectNumber + " 0 R >>");
            objects.add(streamObject(pageContent(pages.get(i))));
        }

        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        offsets.add(0);
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(pdf.length());
            pdf.append(i + 1).append(" 0 obj\n")
                    .append(objects.get(i)).append("\n")
                    .append("endobj\n");
        }
        int xrefOffset = pdf.length();
        pdf.append("xref\n")
                .append("0 ").append(objects.size() + 1).append("\n")
                .append("0000000000 65535 f \n");
        for (int i = 1; i < offsets.size(); i++) {
            pdf.append(String.format("%010d 00000 n \n", offsets.get(i)));
        }
        pdf.append("trailer\n")
                .append("<< /Size ").append(objects.size() + 1).append(" /Root 1 0 R >>\n")
                .append("startxref\n")
                .append(xrefOffset).append("\n")
                .append("%%EOF\n");

        Files.writeString(path, pdf.toString(), StandardCharsets.ISO_8859_1);
    }

    private String streamObject(String content) {
        return "<< /Length " + content.getBytes(StandardCharsets.ISO_8859_1).length + " >>\n"
                + "stream\n"
                + content
                + "endstream";
    }

    private String pageContent(List<String> lines) {
        StringBuilder content = new StringBuilder("BT\n/F1 12 Tf\n50 740 Td\n");
        for (String line : lines) {
            content.append("(").append(escapePdfText(line)).append(") Tj\n")
                    .append("0 -18 Td\n");
        }
        content.append("ET\n");
        return content.toString();
    }

    private String escapePdfText(String text) {
        return text.replace("\\", "\\\\")
                .replace("(", "\\(")
                .replace(")", "\\)");
    }

    private void restoreProperty(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }
}
