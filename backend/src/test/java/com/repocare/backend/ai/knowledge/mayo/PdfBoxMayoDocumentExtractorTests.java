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

    @Test
    void preservesSamePositionIdentityAndFooterGlyphInActualPdf() throws IOException {
        Path pdf = tempDir.resolve("shared-footer-glyph.pdf");
        try (var document = new org.apache.pdfbox.pdmodel.PDDocument()) {
            var first = new org.apache.pdfbox.pdmodel.PDPage();
            var second = new org.apache.pdfbox.pdmodel.PDPage();
            document.addPage(first); document.addPage(second);
            var font = new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA);
            try (var content = new org.apache.pdfbox.pdmodel.PDPageContentStream(document, first)) {
                content.beginText(); content.setFont(font, 8); content.newLineAtOffset(150, 100);
                content.showText("ASD"); content.newLineAtOffset(0, -15); content.showText("123456"); content.endText();
                float footerX = 150 + font.getStringWidth("A") * 8 / 1000 - font.getStringWidth("Current as of ") * 8 / 1000;
                content.beginText(); content.setFont(font, 8); content.newLineAtOffset(footerX, 100);
                content.showText("Current as of September 4, 2026 800-533-1710 mayocliniclabs.com Page 1"); content.endText();
            }
            try (var content = new org.apache.pdfbox.pdmodel.PDPageContentStream(document, second)) {
                content.beginText(); content.setFont(font, 12); content.newLineAtOffset(150, 700);
                content.showText("Example Test, Serum"); content.newLineAtOffset(0, -18);
                content.showText("Reference Values:"); content.endText();
            }
            document.save(pdf.toFile());
        }
        var cleaned = new MayoPageCleaner().cleanPages(extractor.extract(pdf));
        var blocks = new MayoTestBoundaryDetector().detectTests(cleaned, MayoSourceDocument.INTERPRETIVE);
        assertThat(blocks).extracting(MayoTestBlock::testId).containsExactly("ASD");
        assertThat(blocks.get(0).testName()).isEqualTo("Example Test, Serum");
    }

    @Test
    void separatesPreviousCatalogOverlappingNextIdentityWithoutGuessingCharacters() {
        String positional = "MADON Microbiology Add-On\n6M22L52C3 PC Microdissection, Laser Capture (Bill Only)\n113370\nSpecimen Requirements:";
        String raw = "MADON\n622523\nMicrobiology Add-On\nMLCPC\n113370\nMicrodissection, Laser Capture (Bill Only)\nSpecimen Requirements:";
        assertThat(PdfBoxMayoDocumentExtractor.repairOverlappingHeaders(positional, raw))
                .isEqualTo("MADON Microbiology Add-On\n622523\nMLCPC Microdissection, Laser Capture (Bill Only)\n113370\nSpecimen Requirements:");
    }

    @Test
    void recoversOverlappingIdentityFromActualPdfContentOrder() throws IOException {
        Path pdf = tempDir.resolve("overlapping-header.pdf");
        try (var document = new org.apache.pdfbox.pdmodel.PDDocument()) {
            var page = new org.apache.pdfbox.pdmodel.PDPage();
            document.addPage(page);
            try (var content = new org.apache.pdfbox.pdmodel.PDPageContentStream(document, page)) {
                var font = new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA_BOLD);
                content.beginText(); content.setFont(font, 18); content.newLineAtOffset(50, 700);
                content.showText("LONGCODE9"); content.newLineAtOffset(0, -14); content.setFont(font, 12);
                content.showText("123456"); content.endText();
                content.beginText(); content.setFont(font, 18); content.newLineAtOffset(130, 700);
                content.showText("Medical Stain"); content.newLineAtOffset(0, -30); content.setFont(font, 12);
                content.showText("Specimen Requirements:"); content.endText();
            }
            document.save(pdf.toFile());
        }
        var pages = extractor.extract(pdf);
        assertThat(pages.get(0).text()).contains("LONGCODE9 Medical Stain\n123456");
        assertThat(new MayoTestBoundaryDetector().detectTests(pages, MayoSourceDocument.STANDARD))
                .extracting(MayoTestBlock::testId).containsExactly("LONGCODE9");
    }

    @Test
    void contentOrderCannotRewriteDifferentCharactersOrAmbiguousCatalogAnchors() {
        String raw = "LONGCODE9\n123456\nMedical Stain\nSpecimen Requirements:";
        String different = "Unrelated medical content\n123456\nSpecimen Requirements:";
        assertThat(PdfBoxMayoDocumentExtractor.repairOverlappingHeaders(different, raw)).isEqualTo(different);
        String duplicate = "LONGCODE9 Medical Stain\n123456\nSpecimen Requirements:\n123456";
        assertThat(PdfBoxMayoDocumentExtractor.repairOverlappingHeaders(duplicate, raw)).isEqualTo(duplicate);
    }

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
