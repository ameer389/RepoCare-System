package com.repocare.backend.healthsummary;

import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ValueComparator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Firestore-document fixtures for compute-on-read tests. The S-scenarios and their values follow
 * {@code backend/src/test/resources/health-summary-kit/README.md} and its specs.
 */
final class HealthSummaryDocumentFixtures {

    private HealthSummaryDocumentFixtures() {
    }

    /** Kit default profile: age 30, 175 cm, 70 kg (BMI 22.9). */
    static HealthProfileDocument profile(String uid) {
        return new HealthProfileDocument(uid, 30, "MALE", 175.0, 70.0, List.of(), List.of(), List.of(), List.of(),
                Instant.parse("2026-01-01T00:00:00Z"));
    }

    /** {@code processedAt} is {@code uploadedAt} plus 5 minutes; evidence order breaks same-day ties with it. */
    static MedicalReportDocument report(String uid, String reportId, String status, LocalDate reportDate,
            Instant uploadedAt, BiomarkerDocument... biomarkers) {
        return new MedicalReportDocument(
                reportId, uid, reportId, reportId + " name", null, List.of(), status, reportDate, uploadedAt,
                "COMPLETED".equals(status) ? uploadedAt.plusSeconds(300) : null,
                reportId + ".pdf", "reports/" + uid + "/" + reportId + ".pdf", "raw text", "NATIVE_PDF", null, null,
                1, uploadedAt, "v1", List.of(biomarkers), uploadedAt, uploadedAt);
    }

    static BiomarkerDocument biomarker(String code, DetectedReportType panel, int order, double value, String unit,
            String flag) {
        return new BiomarkerDocument(code, code + " name", panel, value, ValueComparator.EQ, unit, 1.0, 2.0,
                ReferenceRule.RANGE, ReferenceSource.REPORT, "1-2", flag, order);
    }

    /** LIPID_NORMAL.pdf: TC 180, HDL 55, LDL 100, TG 120, all NORMAL. Derived non-HDL 125. */
    static MedicalReportDocument lipidNormal(String uid, String reportId, LocalDate reportDate, Instant uploadedAt) {
        DetectedReportType panel = DetectedReportType.LIPID_PROFILE;
        return report(uid, reportId, "COMPLETED", reportDate, uploadedAt,
                biomarker("TOTAL_CHOLESTEROL", panel, 1, 180, "mg/dL", "NORMAL"),
                biomarker("HDL_C", panel, 2, 55, "mg/dL", "NORMAL"),
                biomarker("LDL_C", panel, 3, 100, "mg/dL", "NORMAL"),
                biomarker("TRIGLYCERIDES", panel, 4, 120, "mg/dL", "NORMAL"));
    }

    /** GLUCOSE_NORMAL.pdf: HbA1c 5.4 %, NORMAL. */
    static MedicalReportDocument glucoseNormal(String uid, String reportId, LocalDate reportDate,
            Instant uploadedAt) {
        return report(uid, reportId, "COMPLETED", reportDate, uploadedAt,
                biomarker("HBA1C", DetectedReportType.BLOOD_GLUCOSE, 1, 5.4, "%", "NORMAL"));
    }

    /** CBC_3_FLAGS.pdf: 15 CBC rows; HGB 11.0 LOW, WBC 13.5 HIGH, PLT 480 HIGH, others NORMAL. */
    static MedicalReportDocument cbcThreeFlags(String uid, String reportId, LocalDate reportDate,
            Instant uploadedAt) {
        String[][] rows = {
                {"HGB", "11.0", "LOW"}, {"RBC", "5.0", "NORMAL"}, {"HCT", "41", "NORMAL"}, {"MCV", "88", "NORMAL"},
                {"MCH", "29", "NORMAL"}, {"MCHC", "33", "NORMAL"}, {"RDW_CV", "13", "NORMAL"},
                {"WBC", "13.5", "HIGH"}, {"NEUT_PCT", "60", "NORMAL"}, {"LYMPH_PCT", "30", "NORMAL"},
                {"MONO_PCT", "6", "NORMAL"}, {"EOS_PCT", "3", "NORMAL"}, {"BASO_PCT", "1", "NORMAL"},
                {"PLT", "480", "HIGH"}, {"MPV", "9.5", "NORMAL"}};
        List<BiomarkerDocument> biomarkers = new ArrayList<>();
        for (int i = 0; i < rows.length; i++) {
            biomarkers.add(biomarker(rows[i][0], DetectedReportType.CBC, i + 1, Double.parseDouble(rows[i][1]), "u",
                    rows[i][2]));
        }
        return report(uid, reportId, "COMPLETED", reportDate, uploadedAt,
                biomarkers.toArray(BiomarkerDocument[]::new));
    }

    static HealthAlertDocument alert(String uid, String alertId, String status, String sourceId, Instant createdAt) {
        return new HealthAlertDocument(alertId, uid, alertId, "ABNORMAL_BIOMARKER", "Report results need attention",
                "Some results in your completed report are outside their provided reference ranges.", "MEDIUM",
                "MEDICAL_REPORT", sourceId, status, createdAt, "READ".equals(status) ? createdAt : null,
                "DISMISSED".equals(status) ? createdAt : null, createdAt);
    }
}
