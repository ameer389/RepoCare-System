package com.repocare.backend.report.extraction;

import com.repocare.backend.report.StoredReportFile;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DocumentExtractionService {

    private static final String APPLICATION_PDF = "application/pdf";
    private static final String IMAGE_JPEG = "image/jpeg";
    private static final String IMAGE_PNG = "image/png";

    private final NativePdfTextExtractor nativePdfTextExtractor;
    private final NativeTextQualityGate nativeTextQualityGate;
    private final OcrProvider ocrProvider;

    @Autowired
    public DocumentExtractionService(
            NativePdfTextExtractor nativePdfTextExtractor,
            NativeTextQualityGate nativeTextQualityGate,
            ObjectProvider<OcrProvider> ocrProvider
    ) {
        this(nativePdfTextExtractor, nativeTextQualityGate, ocrProvider.getIfAvailable());
    }

    DocumentExtractionService(
            NativePdfTextExtractor nativePdfTextExtractor,
            NativeTextQualityGate nativeTextQualityGate,
            OcrProvider ocrProvider
    ) {
        this.nativePdfTextExtractor = nativePdfTextExtractor;
        this.nativeTextQualityGate = nativeTextQualityGate;
        this.ocrProvider = ocrProvider;
    }

    public ExtractedDocument extract(StoredReportFile file) {
        String contentType = normalizedContentType(file.contentType());
        if (APPLICATION_PDF.equals(contentType)) {
            return extractPdf(file);
        }
        if (IMAGE_JPEG.equals(contentType) || IMAGE_PNG.equals(contentType)) {
            return extractWithOcr(file);
        }
        throw new DocumentExtractionException("Unsupported medical report file content type for extraction.");
    }

    private ExtractedDocument extractPdf(StoredReportFile file) {
        try {
            ExtractedDocument nativeDocument = nativePdfTextExtractor.extract(file.content());
            if (nativeTextQualityGate.isUsable(nativeDocument.text())) {
                return nativeDocument;
            }
        } catch (NativePdfExtractionException exception) {
            // Expected PDF decode/extraction failures fall through to whole-document OCR.
        }
        return extractWithOcr(file);
    }

    private ExtractedDocument extractWithOcr(StoredReportFile file) {
        if (ocrProvider == null) {
            throw new DocumentExtractionException("OCR is required for this medical report, but no OCR provider is configured.");
        }
        ExtractedDocument document;
        try {
            document = ocrProvider.extract(new OcrRequest(file.content(), normalizedContentType(file.contentType()), file.fileName()));
        } catch (RuntimeException exception) {
            throw new DocumentExtractionException("OCR failed while extracting medical report text.", exception);
        }
        if (document == null || document.text() == null || document.text().isBlank()) {
            throw new DocumentExtractionException("OCR did not return usable text for the medical report.");
        }
        if (document.source() != ExtractionSource.OCR) {
            throw new DocumentExtractionException("OCR returned invalid extraction metadata for the medical report.");
        }
        return document;
    }

    private String normalizedContentType(String contentType) {
        String normalized = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT).trim();
        if ("image/jpg".equals(normalized)) {
            return IMAGE_JPEG;
        }
        return normalized;
    }
}
