package com.repocare.backend.report;

import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import java.util.Comparator;

/**
 * Report detail order, shared by Medical Reports and Report Insights: panel (DetectedReportType declaration order:
 * CBC, LFT, KFT, LIPID_PROFILE, BLOOD_GLUCOSE; unknown last), then {@code order} inside the panel, which restarts at 1
 * in every panel. Ties keep stored order.
 */
public final class BiomarkerDisplayOrder {

    public static final Comparator<BiomarkerDocument> COMPARATOR = Comparator
            .comparing(BiomarkerDocument::panelType, Comparator.nullsLast(Comparator.<DetectedReportType>naturalOrder()))
            .thenComparing(BiomarkerDocument::order, Comparator.nullsLast(Comparator.<Integer>naturalOrder()));

    private BiomarkerDisplayOrder() {
    }
}
