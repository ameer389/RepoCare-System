package com.repocare.backend.healthsummary.evidence;

import com.repocare.backend.firebase.document.ValueComparator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

final class EvidenceFixtures {

    static final LocalDate TODAY = LocalDate.parse("2026-10-11");

    private EvidenceFixtures() {
    }

    static EvidenceReport completed(String reportId, String reportDate, EvidenceBiomarker... biomarkers) {
        return new EvidenceReport(reportId, "COMPLETED", LocalDate.parse(reportDate),
                Instant.parse(reportDate + "T08:00:00Z"), Instant.parse(reportDate + "T08:05:00Z"), List.of(biomarkers));
    }

    static EvidenceBiomarker lipid(String code, Double value, ValueComparator comparator) {
        return new EvidenceBiomarker(code, null, value, comparator, "mg/dL", "NORMAL", "LIPID_PROFILE", null);
    }

    static EvidenceBiomarker lipid(String code, double value) {
        return lipid(code, value, ValueComparator.EQ);
    }

    static EvidenceBiomarker hba1c(Double value, ValueComparator comparator) {
        return new EvidenceBiomarker("HBA1C", null, value, comparator, "%", "NORMAL", "BLOOD_GLUCOSE", null);
    }

    static EvidenceBiomarker hba1c(double value) {
        return hba1c(value, ValueComparator.EQ);
    }

    static EvidenceBiomarker fasting(double value) {
        return new EvidenceBiomarker("GLUCOSE_FASTING", null, value, ValueComparator.EQ, "mg/dL", "NORMAL",
                "BLOOD_GLUCOSE", null);
    }

    static ComponentEvidence.Selected selected(ComponentEvidence evidence) {
        if (evidence instanceof ComponentEvidence.Selected selected) {
            return selected;
        }
        throw new AssertionError("Expected Selected but was " + evidence);
    }

    static ComponentEvidence.Unavailable unavailable(ComponentEvidence evidence) {
        if (evidence instanceof ComponentEvidence.Unavailable unavailable) {
            return unavailable;
        }
        throw new AssertionError("Expected Unavailable but was " + evidence);
    }
}
