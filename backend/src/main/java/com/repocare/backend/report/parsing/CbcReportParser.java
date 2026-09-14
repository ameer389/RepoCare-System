package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;

public final class CbcReportParser extends AbstractPanelParser {

    public CbcReportParser() {
        super(DetectedReportType.CBC);
    }

    @Override
    protected boolean include(ParsedRow row, NormalizedDocument document) {
        String code = row.definition().code();
        String text = ReportRowExtractor.normalizeForAlias(row.line().text());
        if (text.contains("morphology") || text.contains("remark") || text.contains("comment")) {
            return false;
        }
        if (code.equals("PCT")) {
            return text.contains("plateletcrit") || text.matches("^pct(?:\\s|:|=).*");
        }
        return true;
    }
}
