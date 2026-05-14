package com.repocare.backend.ocr.parsers;

import com.repocare.backend.ocr.models.BiomarkerExtractionResult;
import com.repocare.backend.ocr.models.ReportType;
import org.springframework.stereotype.Component;

@Component
public class CompositeReportParser implements ReportParser {
    private final CBCParser cbcParser;
    private final LipidProfileParser lipidProfileParser;
    private final GlucoseParser glucoseParser;

    public CompositeReportParser(CBCParser cbcParser, LipidProfileParser lipidProfileParser, GlucoseParser glucoseParser) {
        this.cbcParser = cbcParser;
        this.lipidProfileParser = lipidProfileParser;
        this.glucoseParser = glucoseParser;
    }

    @Override
    public BiomarkerExtractionResult parse(String cleanedText, ReportType reportType) {
        if (reportType == ReportType.CBC) {
            return cbcParser.parse(cleanedText);
        }
        if (reportType == ReportType.LIPID_PROFILE) {
            return lipidProfileParser.parse(cleanedText);
        }
        if (reportType == ReportType.GLUCOSE) {
            return glucoseParser.parse(cleanedText);
        }
        return new BiomarkerExtractionResult(reportType);
    }
}
