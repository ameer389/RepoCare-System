package com.repocare.backend.ocr;

import com.repocare.backend.ocr.aggregation.ExtractionAggregator;
import com.repocare.backend.ocr.classification.ReportTypeDetector;
import com.repocare.backend.ocr.models.BiomarkerExtractionResult;
import com.repocare.backend.ocr.models.ReportType;
import com.repocare.backend.ocr.normalization.BiomarkerNormalizer;
import com.repocare.backend.ocr.parsers.ReportParser;
import com.repocare.backend.ocr.preprocessing.TextCleaner;
import com.repocare.backend.ocr.providers.OcrProvider;
import com.repocare.backend.ocr.validation.ExtractionValidator;
import org.springframework.stereotype.Service;

@Service
public class OcrPipelineService {
    private final OcrProvider ocrProvider;
    private final TextCleaner textCleaner;
    private final ReportTypeDetector reportTypeDetector;
    private final ReportParser reportParser;
    private final BiomarkerNormalizer biomarkerNormalizer;
    private final ExtractionValidator extractionValidator;
    private final ExtractionAggregator extractionAggregator;

    public OcrPipelineService(
            OcrProvider ocrProvider,
            TextCleaner textCleaner,
            ReportTypeDetector reportTypeDetector,
            ReportParser reportParser,
            BiomarkerNormalizer biomarkerNormalizer,
            ExtractionValidator extractionValidator,
            ExtractionAggregator extractionAggregator
    ) {
        this.ocrProvider = ocrProvider;
        this.textCleaner = textCleaner;
        this.reportTypeDetector = reportTypeDetector;
        this.reportParser = reportParser;
        this.biomarkerNormalizer = biomarkerNormalizer;
        this.extractionValidator = extractionValidator;
        this.extractionAggregator = extractionAggregator;
    }

    public BiomarkerExtractionResult process(byte[] reportFile) {
        String rawText = ocrProvider.extractText(reportFile);
        String cleanedText = textCleaner.clean(rawText);
        ReportType reportType = reportTypeDetector.detect(cleanedText);
        BiomarkerExtractionResult result = reportParser.parse(cleanedText, reportType);
        biomarkerNormalizer.normalize(result);
        extractionValidator.validate(result);
        return extractionAggregator.aggregate(result);
    }
}
