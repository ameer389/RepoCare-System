package com.repocare.backend.healthsummary;

import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.healthsummary.evidence.EvidenceBiomarker;
import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Medical Report fixtures for Health Summary status, summary and end-to-end logic tests. */
public final class HealthSummaryFixtures {

    public static final LocalDate TODAY = LocalDate.parse("2026-10-11");

    private HealthSummaryFixtures() {
    }

    public static EvidenceReport completed(String reportId, String reportDate, EvidenceBiomarker... biomarkers) {
        return report(reportId, "COMPLETED", reportDate, biomarkers);
    }

    public static EvidenceReport report(String reportId, String status, String reportDate,
            EvidenceBiomarker... biomarkers) {
        return new EvidenceReport(reportId, status, LocalDate.parse(reportDate),
                Instant.parse(reportDate + "T08:00:00Z"), Instant.parse(reportDate + "T08:05:00Z"), List.of(biomarkers));
    }

    public static EvidenceBiomarker biomarker(String code, String panelType, Integer order, Double value,
            ValueComparator comparator, String unit, String flag) {
        return new EvidenceBiomarker(code, code + " name", value, comparator, unit, flag, panelType, order);
    }

    public static EvidenceBiomarker cbc(String code, int order, Double value, String flag) {
        return biomarker(code, "CBC", order, value, value == null ? null : ValueComparator.EQ, "u", flag);
    }

    public static EvidenceBiomarker lipid(String code, int order, double value, String flag) {
        return biomarker(code, "LIPID_PROFILE", order, value, ValueComparator.EQ, "mg/dL", flag);
    }

    public static EvidenceBiomarker hba1c(double value, String flag) {
        return biomarker("HBA1C", "BLOOD_GLUCOSE", 1, value, ValueComparator.EQ, "%", flag);
    }

    public static EvidenceBiomarker fasting(double value, String flag) {
        return biomarker("GLUCOSE_FASTING", "BLOOD_GLUCOSE", 2, value, ValueComparator.EQ, "mg/dL", flag);
    }
}
