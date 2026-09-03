package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;

public final class LftReportParser extends AbstractPanelParser {

    public LftReportParser() {
        super(DetectedReportType.LFT);
    }

    @Override
    protected boolean include(ParsedRow row, NormalizedDocument document) {
        if (row.definition().code().equals("AST_ALT_RATIO")) {
            String normalized = ReportRowExtractor.normalizeForAlias(row.candidate().rawLabel());
            return normalized.startsWith("ast/alt") || normalized.startsWith("ast:alt")
                    || normalized.startsWith("sgot/sgpt") || normalized.startsWith("got/gpt");
        }
        return true;
    }
}
