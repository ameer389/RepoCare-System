package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.report.StoredReportFile;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DocumentExtractionServiceTests {

    private final NativePdfTextExtractor nativePdfTextExtractor = mock(NativePdfTextExtractor.class);
    private final NativeTextQualityGate nativeTextQualityGate = mock(NativeTextQualityGate.class);
    private final OcrProvider ocrProvider = mock(OcrProvider.class);

    @Test
    void usableNativePdfDoesNotCallOcr() {
        StoredReportFile file = file("cbc.pdf", "application/pdf", "pdf-bytes");
        ExtractedDocument nativeDocument = document("usable native text with enough characters", ExtractionSource.NATIVE_PDF);
        when(nativePdfTextExtractor.extract(file.content())).thenReturn(nativeDocument);
        when(nativeTextQualityGate.isUsable(nativeDocument.text())).thenReturn(true);

        ExtractedDocument extracted = service(ocrProvider).extract(file);

        assertThat(extracted).isSameAs(nativeDocument);
        verify(ocrProvider, never()).extract(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void blankOrLowQualityPdfCallsOcrOnceForWholeDocument() {
        StoredReportFile file = file("scan.pdf", "application/pdf", "complete-pdf-bytes");
        ExtractedDocument nativeDocument = document("", ExtractionSource.NATIVE_PDF);
        ExtractedDocument ocrDocument = document("ocr text", ExtractionSource.OCR);
        when(nativePdfTextExtractor.extract(file.content())).thenReturn(nativeDocument);
        when(nativeTextQualityGate.isUsable(nativeDocument.text())).thenReturn(false);
        when(ocrProvider.extract(org.mockito.ArgumentMatchers.any())).thenReturn(ocrDocument);

        ExtractedDocument extracted = service(ocrProvider).extract(file);

        assertThat(extracted).isSameAs(ocrDocument);
        ArgumentCaptor<OcrRequest> requestCaptor = ArgumentCaptor.forClass(OcrRequest.class);
        verify(ocrProvider).extract(requestCaptor.capture());
        assertThat(requestCaptor.getValue().content()).containsExactly(file.content());
        assertThat(requestCaptor.getValue().contentType()).isEqualTo("application/pdf");
    }

    @Test
    void nativePdfExtractionExceptionCallsOcrOnce() {
        StoredReportFile file = file("broken.pdf", "application/pdf", "complete-pdf-bytes");
        ExtractedDocument ocrDocument = document("ocr text", ExtractionSource.OCR);
        when(nativePdfTextExtractor.extract(file.content()))
                .thenThrow(new NativePdfExtractionException("bad pdf", new java.io.IOException()));
        when(ocrProvider.extract(org.mockito.ArgumentMatchers.any())).thenReturn(ocrDocument);

        assertThat(service(ocrProvider).extract(file)).isSameAs(ocrDocument);

        verify(ocrProvider).extract(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void imageSkipsNativeExtractionAndCallsOcrOnce() {
        StoredReportFile file = file("image.jpg", "image/jpeg", "image-bytes");
        ExtractedDocument ocrDocument = document("ocr image text", ExtractionSource.OCR);
        when(ocrProvider.extract(org.mockito.ArgumentMatchers.any())).thenReturn(ocrDocument);

        ExtractedDocument extracted = service(ocrProvider).extract(file);

        assertThat(extracted).isSameAs(ocrDocument);
        verify(nativePdfTextExtractor, never()).extract(org.mockito.ArgumentMatchers.any());
        verify(ocrProvider).extract(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void imageJpgContentTypeIsNormalizedBeforeOcr() {
        StoredReportFile file = file("image.jpg", "image/jpg", "image-bytes");
        ExtractedDocument ocrDocument = document("ocr image text", ExtractionSource.OCR);
        when(ocrProvider.extract(org.mockito.ArgumentMatchers.any())).thenReturn(ocrDocument);

        service(ocrProvider).extract(file);

        ArgumentCaptor<OcrRequest> requestCaptor = ArgumentCaptor.forClass(OcrRequest.class);
        verify(ocrProvider).extract(requestCaptor.capture());
        assertThat(requestCaptor.getValue().contentType()).isEqualTo("image/jpeg");
    }

    @Test
    void missingOcrProviderFailsOnlyWhenOcrIsRequired() {
        StoredReportFile usablePdf = file("native.pdf", "application/pdf", "pdf-bytes");
        ExtractedDocument nativeDocument = document("usable native text", ExtractionSource.NATIVE_PDF);
        when(nativePdfTextExtractor.extract(usablePdf.content())).thenReturn(nativeDocument);
        when(nativeTextQualityGate.isUsable(nativeDocument.text())).thenReturn(true);

        assertThat(service(null).extract(usablePdf)).isSameAs(nativeDocument);

        StoredReportFile image = file("image.png", "image/png", "image-bytes");
        assertThatThrownBy(() -> service(null).extract(image))
                .isInstanceOf(DocumentExtractionException.class)
                .hasMessageContaining("no OCR provider");
    }

    @Test
    void blankOcrOutputAndUnsupportedContentTypeFailTechnically() {
        StoredReportFile image = file("image.png", "image/png", "image-bytes");
        when(ocrProvider.extract(org.mockito.ArgumentMatchers.any()))
                .thenReturn(document("   ", ExtractionSource.OCR));

        assertThatThrownBy(() -> service(ocrProvider).extract(image))
                .isInstanceOf(DocumentExtractionException.class);

        assertThatThrownBy(() -> service(ocrProvider).extract(file("report.txt", "text/plain", "text")))
                .isInstanceOf(DocumentExtractionException.class)
                .hasMessageContaining("Unsupported");
    }

    @Test
    void ocrResultWithNativePdfSourceFailsAsInvalidProviderResult() {
        StoredReportFile image = file("image.png", "image/png", "image-bytes");
        when(ocrProvider.extract(org.mockito.ArgumentMatchers.any()))
                .thenReturn(document("ocr text", ExtractionSource.NATIVE_PDF));

        assertThatThrownBy(() -> service(ocrProvider).extract(image))
                .isInstanceOf(DocumentExtractionException.class)
                .hasMessageContaining("invalid extraction metadata");
    }

    @Test
    void panelKeywordsDoNotControlFallback() {
        StoredReportFile file = file("generic.pdf", "application/pdf", "pdf-bytes");
        ExtractedDocument nativeDocument = document("Readable appointment summary without laboratory panel terms 12345 67890.", ExtractionSource.NATIVE_PDF);
        when(nativePdfTextExtractor.extract(file.content())).thenReturn(nativeDocument);
        when(nativeTextQualityGate.isUsable(nativeDocument.text())).thenReturn(true);

        assertThat(service(ocrProvider).extract(file)).isSameAs(nativeDocument);

        verify(ocrProvider, never()).extract(org.mockito.ArgumentMatchers.any());
    }

    private DocumentExtractionService service(OcrProvider provider) {
        return new DocumentExtractionService(nativePdfTextExtractor, nativeTextQualityGate, provider);
    }

    private StoredReportFile file(String fileName, String contentType, String content) {
        return new StoredReportFile("path", fileName, contentType, content.getBytes());
    }

    private ExtractedDocument document(String text, ExtractionSource source) {
        return new ExtractedDocument(text, List.of(new ExtractedPage(1, text)), source, null, null);
    }
}
