package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.gax.retrying.RetrySettings;
import com.repocare.backend.report.GoogleDocumentAiOcrProperties;
import com.repocare.backend.report.StoredReportFile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** Review finding MR-4 (docs/FEATURE_REVIEW_2026-11.md): page limit and extraction time limits. */
class PdfExtractionLimitsTests {

    @Test
    void defaultsAreTwentyPagesSixtySecondsNativeAndTwoMinutesPerOcrRequest() {
        MedicalReportExtractionProperties properties =
                new MedicalReportExtractionProperties(null, null, null, null, null, null, null);

        assertThat(properties.maxPdfPages()).isEqualTo(20);
        assertThat(properties.nativeExtractionTimeout()).isEqualTo(Duration.ofSeconds(60));
        assertThat(properties.ocrRequestTimeout()).isEqualTo(Duration.ofSeconds(120));
    }

    @Test
    void pdfAtThePageLimitIsExtractedAndOneMorePageIsRejected() throws IOException {
        PdfBoxNativePdfTextExtractor extractor = new PdfBoxNativePdfTextExtractor(
                3, Duration.ofSeconds(60), System::nanoTime);

        assertThat(extractor.extract(pdf(3)).pages()).hasSize(3);
        assertThatThrownBy(() -> extractor.extract(pdf(4)))
                .isInstanceOf(ExtractionLimitExceededException.class)
                .hasMessage("PDF exceeds the medical report page limit.");
    }

    @Test
    void defaultExtractorRejectsTwentyOnePages() throws IOException {
        assertThatThrownBy(() -> new PdfBoxNativePdfTextExtractor().extract(pdf(21)))
                .isInstanceOf(ExtractionLimitExceededException.class);
    }

    @Test
    void extractionStopsWhenTheTimeLimitHasPassedBeforeTheNextPage() throws IOException {
        AtomicLong clock = new AtomicLong();
        // Every clock read advances 40 s: the first page starts at 40 s (within 60 s), the second at 80 s.
        PdfBoxNativePdfTextExtractor extractor = new PdfBoxNativePdfTextExtractor(
                20, Duration.ofSeconds(60), () -> clock.getAndAdd(Duration.ofSeconds(40).toNanos()));

        assertThatThrownBy(() -> extractor.extract(pdf(3)))
                .isInstanceOf(ExtractionLimitExceededException.class)
                .hasMessage("Native PDF extraction exceeded its time limit.");
    }

    @Test
    void overLimitPdfFailsWithoutOcrFallback() throws IOException {
        OcrProvider ocrProvider = mock(OcrProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<OcrProvider> ocrProviders = mock(ObjectProvider.class);
        when(ocrProviders.getIfAvailable()).thenReturn(ocrProvider);
        DocumentExtractionService service = new DocumentExtractionService(
                new PdfBoxNativePdfTextExtractor(2, Duration.ofSeconds(60), System::nanoTime),
                new NativeTextQualityGate(new MedicalReportExtractionProperties(null, null, null, null, null, null, null)),
                ocrProviders);

        assertThatThrownBy(() -> service.extract(new StoredReportFile(
                "users/uid/reports/rep-1/original", "long.pdf", "application/pdf", pdf(3))))
                .isInstanceOf(DocumentExtractionException.class);
        verify(ocrProvider, never()).extract(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void ocrRequestTimeoutBoundsTheWholeCallIncludingClientRetries() throws Exception {
        GoogleDocumentAiOcrProperties properties = new GoogleDocumentAiOcrProperties(
                true, "repocare-dev", "eu", "c67336aa0d48cff5", "pretrained-ocr-v2.1-2024-08-07");

        RetrySettings retrySettings = new GoogleDocumentAiOcrConfig()
                .documentProcessorServiceSettings(properties, "", Duration.ofSeconds(45))
                .processDocumentSettings()
                .getRetrySettings();

        assertThat(retrySettings.getTotalTimeoutDuration()).isEqualTo(Duration.ofSeconds(45));
        assertThat(retrySettings.getInitialRpcTimeoutDuration()).isLessThanOrEqualTo(Duration.ofSeconds(45));
        assertThat(retrySettings.getMaxRpcTimeoutDuration()).isLessThanOrEqualTo(Duration.ofSeconds(45));
    }

    private static byte[] pdf(int pages) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (int index = 1; index <= pages; index++) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(font, 12);
                    content.newLineAtOffset(72, 720);
                    content.showText("Complete Blood Count page " + index + " Hemoglobin 14.2 g/dL 13.0-17.0");
                    content.endText();
                }
            }
            document.save(output);
            return output.toByteArray();
        }
    }
}
