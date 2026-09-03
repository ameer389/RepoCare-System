package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;

public final class LipidProfileParser extends AbstractPanelParser {

    public LipidProfileParser() {
        super(DetectedReportType.LIPID_PROFILE);
    }
}
