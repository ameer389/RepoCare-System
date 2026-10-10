package com.repocare.backend.report.testkit;

import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.extraction.ExtractedDocument;
import com.repocare.backend.report.extraction.ExtractionSource;
import com.repocare.backend.report.extraction.MedicalReportExtractionProperties;
import com.repocare.backend.report.extraction.NativeTextQualityGate;
import com.repocare.backend.report.extraction.PdfBoxNativePdfTextExtractor;
import com.repocare.backend.report.parsing.MedicalReportTextNormalizer;
import com.repocare.backend.report.parsing.NormalizedDocument;
import com.repocare.backend.report.parsing.PanelDetectionResult;
import com.repocare.backend.report.parsing.PanelDetector;
import com.repocare.backend.report.parsing.PanelParserRegistry;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.structured.StructuredBiomarkerDocumentMapper;
import com.repocare.backend.report.structured.StructuredReportPipeline;
import com.repocare.backend.report.structured.StructuredReportResult;
import java.util.List;

/**
 * Runs a PDF through the same production steps as {@code MedicalReportProcessingJob}:
 * native PDFBox extraction, quality gate, normalization, panel detection, panel parsing,
 * structuring and biomarker document mapping. No Firestore, no OCR.
 */
final class SyntheticLabReportParsing {

    private final PdfBoxNativePdfTextExtractor extractor = new PdfBoxNativePdfTextExtractor();
    private final NativeTextQualityGate qualityGate =
            new NativeTextQualityGate(new MedicalReportExtractionProperties(null, null, null, null, null, null, null));
    private final MedicalReportTextNormalizer normalizer = new MedicalReportTextNormalizer();
    private final PanelDetector panelDetector = new PanelDetector();
    private final PanelParserRegistry parserRegistry = PanelParserRegistry.v1Default();
    private final StructuredReportPipeline pipeline = new StructuredReportPipeline();
    private final StructuredBiomarkerDocumentMapper mapper = new StructuredBiomarkerDocumentMapper();

    Result parse(byte[] pdfBytes, DemographicContext demographics) {
        ExtractedDocument extracted = extractor.extract(pdfBytes);
        boolean nativeTextUsable = qualityGate.isUsable(extracted.text());
        NormalizedDocument normalized = normalizer.normalize(extracted);
        PanelDetectionResult detection = panelDetector.detect(normalized);
        if (detection.detectedPanelTypes().isEmpty()) {
            return new Result(extracted.source(), nativeTextUsable, extracted.text(), List.of(), List.of());
        }
        StructuredReportResult structured = pipeline.structure(
                parserRegistry.parseDetectedPanels(normalized, detection),
                detection.detectedPanelTypes(),
                demographics);
        List<BiomarkerDocument> measured = mapper.toDocuments(structured).stream()
                .filter(biomarker -> biomarker.value() != null)
                .toList();
        return new Result(extracted.source(), nativeTextUsable, extracted.text(),
                structured.detectedReportTypes(), measured);
    }

    record Result(
            ExtractionSource source,
            boolean nativeTextUsable,
            String extractedText,
            List<DetectedReportType> detectedPanels,
            List<BiomarkerDocument> measuredBiomarkers
    ) {
    }
}
