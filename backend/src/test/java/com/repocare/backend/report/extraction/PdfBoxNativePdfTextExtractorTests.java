package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

class PdfBoxNativePdfTextExtractorTests {

    private final PdfBoxNativePdfTextExtractor extractor = new PdfBoxNativePdfTextExtractor();

    @Test
    void extractsPageAwareTextInOrder() throws Exception {
        byte[] pdfBytes = pdf("First page text 123", "Second page text 456");

        ExtractedDocument document = extractor.extract(pdfBytes);

        assertThat(document.source()).isEqualTo(ExtractionSource.NATIVE_PDF);
        assertThat(document.providerName()).isEqualTo("PDFBox");
        assertThat(document.providerVersion()).isEqualTo("3.0.8");
        assertThat(document.pages()).extracting(ExtractedPage::pageNumber).containsExactly(1, 2);
        assertThat(document.pages().get(0).text()).contains("First page text 123");
        assertThat(document.pages().get(1).text()).contains("Second page text 456");
        assertThat(document.text()).contains("First page text 123");
        assertThat(document.text()).contains("Second page text 456");
        assertThat(document.text().indexOf("First page text 123")).isLessThan(document.text().indexOf("Second page text 456"));
    }

    @Test
    void malformedPdfThrowsNativeExtractionException() {
        assertThatThrownBy(() -> extractor.extract("not a pdf".getBytes()))
                .isInstanceOf(NativePdfExtractionException.class);
    }

    private byte[] pdf(String... pageTexts) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String pageText : pageTexts) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                    contentStream.beginText();
                    contentStream.setFont(font, 12);
                    contentStream.newLineAtOffset(72, 720);
                    contentStream.showText(pageText);
                    contentStream.endText();
                }
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }
}
