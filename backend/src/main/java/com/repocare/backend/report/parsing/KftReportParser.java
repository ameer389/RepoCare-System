package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;

public final class KftReportParser extends AbstractPanelParser {

    public KftReportParser() {
        super(DetectedReportType.KFT);
    }
}
