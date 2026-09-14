package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;
import static org.assertj.core.api.Assertions.within;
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
    void extractsVisualRowOrderFromPositionedNativePdfText() throws Exception {
        byte[] pdfBytes = positionedPdf();

        ExtractedDocument document = extractor.extract(pdfBytes);

        assertThat(document.source()).isEqualTo(ExtractionSource.NATIVE_PDF);
        assertThat(document.providerName()).isEqualTo("PDFBox");
        assertThat(document.pages()).extracting(ExtractedPage::pageNumber).containsExactly(1);
        assertThat(document.pages().get(0).text()).contains("Haematocrit 44.00 % 39.00-49.80");
        assertThat(document.text()).isEqualTo(document.pages().get(0).text());
    }

    @Test
    void selectsCleanNativeFallbackWhenVisualRenderingLosesRepeatedMeasurementRows() {
        String fallback = """
                Renal Function Test with Electrolytes
                Urea 48 mg/dL 10-40
                Creatinine 1.6 mg/dL 0.5-1.5
                Uric Acid 6.2 mg/dL 2.6-7.0
                Sodium 138 mmol/L 135-155
                Potassium 5.6 mmol/L 3.5-5.5
                Chloride 101 mmol/L 96-108
                """;

        assertThat(PdfBoxNativePdfTextExtractor.selectText(fallback, "Verified Report"))
                .isEqualTo(fallback);
    }

    @Test
    void doesNotPreferFallbackWithoutRepeatedMeasurementStructure() {
        String fallback = "Patient details\nVerified Report\nPage 1";
        String visual = "Hemoglobin 14 g/dL 13-17";

        assertThat(PdfBoxNativePdfTextExtractor.selectText(fallback, visual)).isEqualTo(visual);
    }

    @Test
    void restoresGeometrySupportedWordSpacesInsideNativePdfLabels() throws Exception {
        byte[] pdfBytes = geometrySpacedLabelPdf();

        ExtractedDocument document = extractor.extract(pdfBytes);

        assertThat(document.text()).contains("Platelet Count 190.00 10*3/uL 171.00-357.00");
        assertThat(document.text()).contains("Mean Platelet Volume 9.10 fL 6.50-12.00");
        assertThat(document.text()).contains("Alkaline Phosphatase 76.00 U/L 40.00-150.00");
    }

    @Test
    void tightWordsAndStructuredIdentifiersAreNotSplitByGeometrySpacing() throws Exception {
        byte[] pdfBytes = tightAndStructuredTextPdf();

        ExtractedDocument document = extractor.extract(pdfBytes);

        assertThat(document.text()).contains("VitaminD");
        assertThat(document.text()).contains("Page4of5");
        assertThat(document.text()).contains("2026-09-04");
        assertThat(document.text()).contains("ACC12345");
    }

    @Test
    void preservesFivePageOrder() throws Exception {
        byte[] pdfBytes = pdf("Page one 1", "Page two 2", "Page three 3", "Page four 4", "Page five 5");

        ExtractedDocument document = extractor.extract(pdfBytes);

        assertThat(document.pages()).extracting(ExtractedPage::pageNumber).containsExactly(1, 2, 3, 4, 5);
        assertThat(document.text().indexOf("Page one 1")).isLessThan(document.text().indexOf("Page five 5"));
    }

    @Test
    void malformedPdfThrowsNativeExtractionException() {
        assertThatThrownBy(() -> extractor.extract("not a pdf".getBytes()))
                .isInstanceOf(NativePdfExtractionException.class);
    }

    @Test
    void capturesStableFineGeometryWithoutChangingExistingPageText() throws Exception {
        byte[] bytes = positionedPdf();
        ExtractedDocument first = extractor.extract(bytes);
        ExtractedDocument second = extractor.extract(bytes);
        assertThat(first).isEqualTo(second);
        assertThat(first.text()).isEqualTo("Haematocrit 44.00 % 39.00-49.80");
        List<PositionedText> elements = first.pages().get(0).layout().elements();
        assertThat(elements).hasSizeGreaterThan(3);
        assertThat(elements).extracting(PositionedText::id).doesNotHaveDuplicates();
        assertThat(elements).allSatisfy(element -> {
            assertThat(element.confidence()).isNull();
            assertThat(element.sourceGroupId()).isNull();
            assertThat(element.granularity()).isEqualTo(TextGranularity.FRAGMENT);
            assertThat(element.boundingBox().left()).isBetween(0.0, 1.0);
            assertThat(element.boundingBox().right()).isBetween(0.0, 1.0);
            assertThat(element.boundingBox().top()).isBetween(0.0, 1.0);
            assertThat(element.boundingBox().bottom()).isBetween(0.0, 1.0);
        });
        assertThat(elements.stream().mapToDouble(element -> element.boundingBox().left()).min().orElseThrow())
                .isCloseTo(72.0 / 612, within(0.00001));
        assertThat(elements.stream().mapToDouble(element -> element.boundingBox().left()).max().orElseThrow())
                .isGreaterThan(420.0 / 612);
    }

    @Test
    void cleanFallbackSurvivesSevereVisualLineCollapseWhileGeometryRemainsAvailable() throws Exception {
        byte[] bytes = tightlySpacedReadableRowsPdf();
        String fallback;
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            fallback = new PDFTextStripper().getText(pdf);
        }
        assertThat(fallback.lines().filter(line -> !line.isBlank())).hasSize(12);

        ExtractedPage page = extractor.extract(bytes).pages().get(0);

        assertThat(page.text()).isEqualTo(fallback);
        assertThat(page.text().lines().filter(line -> !line.isBlank())).hasSize(12);
        assertThat(page.text()).contains("Readable row 0 value 100", "Readable row 11 value 111");
        assertThat(page.layout()).isNotNull();
        assertThat(page.layout().elements()).isNotEmpty()
                .allMatch(element -> element.granularity() == TextGranularity.FRAGMENT);
    }

    @Test
    void wrappedAndOverlappingPositionsStaySeparateBeforeRendererMerging() throws Exception {
        try (PDDocument pdf = new PDDocument()) {
            PDPage page = new PDPage();
            pdf.addPage(page);
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            try (PDPageContentStream stream = new PDPageContentStream(pdf, page)) {
                showText(stream, font, "Alpha", 72, 720);
                showText(stream, font, "14", 260, 720);
                showText(stream, font, "Beta", 72, 709);
                showText(stream, font, "Gamma", 72, 690);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            pdf.save(output);
            ExtractedPage extracted = extractor.extract(output.toByteArray()).pages().get(0);
            assertThat(extracted.text()).isEqualTo(legacyRenderedText(output.toByteArray()));
            PositionedText a = glyph(extracted, "A");
            PositionedText b = glyph(extracted, "B");
            PositionedText g = glyph(extracted, "G");
            assertThat(b.boundingBox().top()).isGreaterThan(a.boundingBox().top());
            assertThat(b.boundingBox().top()).isLessThan(a.boundingBox().bottom());
            assertThat(g.boundingBox().top()).isGreaterThan(b.boundingBox().bottom());
        }
    }

    @Test
    void normalizesNonZeroCropOriginAndEveryPageRotation() throws Exception {
        for (int rotation : new int[] {0, 90, 180, 270}) {
            try (PDDocument pdf = new PDDocument()) {
                PDPage page = new PDPage(new PDRectangle(600, 800));
                page.setCropBox(new PDRectangle(40, 50, 400, 700));
                page.setRotation(rotation);
                pdf.addPage(page);
                PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                double glyphWidth = font.getStringWidth("A") / 1000.0 * 12;
                try (PDPageContentStream stream = new PDPageContentStream(pdf, page)) {
                    showText(stream, font, "A", 90, 620);
                }
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                pdf.save(output);
                ExtractedPage extracted = extractor.extract(output.toByteArray()).pages().get(0);
                assertThat(extracted.text()).isEqualTo(legacyRenderedText(output.toByteArray()));
                BoundingBox actual = glyph(extracted, "A").boundingBox();
                BoundingBox expected = switch (rotation) {
                    case 90 -> new BoundingBox(570.0 / 700, 50.0 / 400, 582.0 / 700, (50 + glyphWidth) / 400);
                    case 180 -> new BoundingBox(1 - (50 + glyphWidth) / 400, 570.0 / 700, 1 - 50.0 / 400, 582.0 / 700);
                    case 270 -> new BoundingBox(118.0 / 700, 1 - (50 + glyphWidth) / 400, 130.0 / 700, 1 - 50.0 / 400);
                    default -> new BoundingBox(50.0 / 400, 118.0 / 700, (50 + glyphWidth) / 400, 130.0 / 700);
                };
                assertThat(actual.left()).isCloseTo(expected.left(), within(0.00001));
                assertThat(actual.top()).isCloseTo(expected.top(), within(0.00001));
                assertThat(actual.right()).isCloseTo(expected.right(), within(0.00001));
                assertThat(actual.bottom()).isCloseTo(expected.bottom(), within(0.00001));
            }
        }
    }

    @Test
    void sourceCapturePreservesDecodedBilingualRunsAndSkipsOnlyInvalidGeometry() {
        PdfBoxPageLayoutCapture capture = new PdfBoxPageLayoutCapture();
        String decoded = "  English \u0627\u0644\u062f\u0645\n";
        capture.accept(position(decoded, 612, 792));
        capture.accept(position("unpositioned", Float.NaN, 792));
        capture.accept(position("next", 612, 792));
        assertThat(capture.layout().elements()).extracting(PositionedText::text).containsExactly(decoded, "next");
        assertThat(capture.layout().elements()).extracting(PositionedText::id).containsExactly("glyph-1", "glyph-3");
        assertThat(capture.layout().elements()).allSatisfy(element -> assertThat(element.confidence()).isNull());
    }

    @Test
    void emptyNativePageHasMissingGeometryWithoutChangingText() throws Exception {
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            pdf.save(output);
            ExtractedPage page = extractor.extract(output.toByteArray()).pages().get(0);
            assertThat(page.layout()).isNull();
            assertThat(page.text()).isEqualTo(legacyRenderedText(output.toByteArray()));
        }
    }

    private PositionedText glyph(ExtractedPage page, String text) {
        return page.layout().elements().stream().filter(element -> element.text().equals(text)).findFirst().orElseThrow();
    }

    private TextPosition position(String text, float width, float height) {
        return new TextPosition(0, width, height, new Matrix(12, 0, 0, 12, 72, 720),
                84, 720, 12, 12, 3, text, new int[] {1},
                new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12, 12);
    }

    private String legacyRenderedText(byte[] bytes) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            return new PdfBoxVisualTextRenderer().renderPage(pdf, 1, new PDFTextStripper().getText(pdf));
        }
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

    private byte[] geometrySpacedLabelPdf() throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                showSpacedText(contentStream, font, new Object[] {"Platelet", -222f, "Count"}, 72, 720);
                showText(contentStream, font, "190.00 10*3/uL", 260, 720);
                showText(contentStream, font, "171.00-357.00", 420, 720);
                showSpacedText(contentStream, font, new Object[] {"Mean", -222f, "Platelet", -222f, "Volume"}, 72, 700);
                showText(contentStream, font, "9.10 fL", 260, 700);
                showText(contentStream, font, "6.50-12.00", 420, 700);
                showSpacedText(contentStream, font, new Object[] {"Alkaline", -222f, "Phosphatase"}, 72, 680);
                showText(contentStream, font, "76.00 U/L", 260, 680);
                showText(contentStream, font, "40.00-150.00", 420, 680);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }

    private byte[] tightAndStructuredTextPdf() throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                showText(contentStream, font, "VitaminD", 72, 720);
                showText(contentStream, font, "Page4of5", 72, 700);
                showText(contentStream, font, "2026-09-04", 72, 680);
                showText(contentStream, font, "ACC12345", 72, 660);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }

    private byte[] positionedPdf() throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                showText(contentStream, font, "39.00-49.80", 420, 720);
                showText(contentStream, font, "44.00 %", 260, 720);
                showText(contentStream, font, "Haematocrit", 72, 720);
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }

    private byte[] tightlySpacedReadableRowsPdf() throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
                for (int line = 0; line < 12; line++) {
                    showText(contentStream, font, "Readable row " + line + " value " + (100 + line),
                            72, 720 - line * 7);
                }
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }

    private void showText(PDPageContentStream contentStream, PDType1Font font, String text, float x, float y) throws IOException {
        contentStream.beginText();
        contentStream.setFont(font, 12);
        contentStream.newLineAtOffset(x, y);
        contentStream.showText(text);
        contentStream.endText();
    }

    private void showSpacedText(PDPageContentStream contentStream, PDType1Font font, Object[] text, float x, float y) throws IOException {
        contentStream.beginText();
        contentStream.setFont(font, 12);
        contentStream.newLineAtOffset(x, y);
        contentStream.showTextWithPositioning(text);
        contentStream.endText();
    }
}
