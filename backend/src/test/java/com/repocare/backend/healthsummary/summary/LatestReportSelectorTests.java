package com.repocare.backend.healthsummary.summary;

import static com.repocare.backend.healthsummary.HealthSummaryFixtures.biomarker;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.cbc;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.completed;
import static com.repocare.backend.healthsummary.HealthSummaryFixtures.report;
import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.healthsummary.evidence.EvidenceBiomarker;
import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class LatestReportSelectorTests {

    @Test
    void noCompletedReportIsEmpty() {
        assertThat(LatestReportSelector.select(List.of())).isEqualTo(LatestReport.NONE);
        assertThat(LatestReportSelector.select(null)).isEqualTo(LatestReport.NONE);
        assertThat(LatestReportSelector.select(List.of(
                report("rep-failed", "FAILED", "2026-09-01", cbc("HGB", 1, 14.0, "NORMAL")))))
                .isEqualTo(new LatestReport(null, null, List.of()));
    }

    @Test
    void latestCompletedReportIsSelectedAndNotWindowed() {
        LatestReport latest = LatestReportSelector.select(List.of(
                completed("rep-older", "2023-01-10", cbc("HGB", 1, 14.0, "NORMAL")),
                report("rep-processing", "PROCESSING", "2026-09-01"),
                completed("rep-latest", "2024-04-11", cbc("WBC", 7, 6.0, "NORMAL"))));

        assertThat(latest.reportId()).isEqualTo("rep-latest");
        assertThat(latest.reportDate()).isEqualTo(LocalDate.parse("2024-04-11"));
        assertThat(latest.biomarkers()).extracting(BiomarkerHighlight::code).containsExactly("WBC");
    }

    @Test
    void reportDateFallsBackToRiyadhDateOfUploadedAt() {
        EvidenceReport noReportDate = new EvidenceReport("rep-1", "COMPLETED", null,
                Instant.parse("2026-09-01T22:30:00Z"), Instant.parse("2026-09-01T22:35:00Z"),
                List.of(cbc("HGB", 1, 14.0, "NORMAL")));

        LatestReport latest = LatestReportSelector.select(List.of(noReportDate));

        assertThat(latest.reportDate()).isEqualTo(LocalDate.parse("2026-09-02"));
        assertThat(latest.biomarkers().get(0).reportDate()).isEqualTo(LocalDate.parse("2026-09-02"));
    }

    @Test
    void flaggedFirstThenReportOrderUpToFive() {
        LatestReport latest = LatestReportSelector.select(List.of(completed("rep-1", "2026-09-01",
                cbc("HGB", 1, 14.0, "NORMAL"),
                cbc("RBC", 2, 4.8, "NORMAL"),
                cbc("HCT", 3, null, null),
                cbc("MCV", 4, 105.0, "HIGH"),
                cbc("MCH", 5, 30.0, null),
                cbc("MCHC", 6, 30.0, "LOW"),
                cbc("WBC", 7, 6.0, "NORMAL"),
                cbc("PLT", 8, 250.0, "NORMAL"))));

        assertThat(latest.biomarkers()).extracting(BiomarkerHighlight::code)
                .containsExactly("MCV", "MCHC", "HGB", "RBC", "MCH");
    }

    @Test
    void reportOrderIsPanelOrderThenOrderInsidePanel() {
        LatestReport latest = LatestReportSelector.select(List.of(completed("rep-1", "2026-09-01",
                biomarker("ALT", "LFT", 1, 30.0, ValueComparator.EQ, "U/L", "NORMAL"),
                biomarker("OLD_CODE", null, null, 1.0, ValueComparator.EQ, "u", "NORMAL"),
                cbc("RBC", 2, 4.8, "NORMAL"),
                biomarker("HBA1C", "BLOOD_GLUCOSE", 1, 5.4, ValueComparator.EQ, "%", "NORMAL"),
                cbc("HGB", 1, 14.0, "NORMAL"))));

        assertThat(latest.biomarkers()).extracting(BiomarkerHighlight::code)
                .containsExactly("HGB", "RBC", "ALT", "HBA1C", "OLD_CODE");
    }

    @Test
    void highlightCarriesAllFieldsAndPreservesComparators() {
        EvidenceBiomarker egfr = new EvidenceBiomarker("EGFR", "Estimated Glomerular Filtration Rate", 60.0,
                ValueComparator.GT, "mL/min/1.73m²", "NORMAL", "KFT", 3);
        EvidenceBiomarker noComparator = new EvidenceBiomarker("CREATININE", "Creatinine", 0.9, null, "mg/dL",
                null, "KFT", 2);

        LatestReport latest = LatestReportSelector.select(List.of(completed("rep-kft", "2026-09-01",
                egfr, noComparator)));

        LocalDate date = LocalDate.parse("2026-09-01");
        assertThat(latest).isEqualTo(new LatestReport("rep-kft", date, List.of(
                new BiomarkerHighlight("CREATININE", "Creatinine", 0.9, null, "mg/dL", null, "rep-kft", date),
                new BiomarkerHighlight("EGFR", "Estimated Glomerular Filtration Rate", 60.0, ValueComparator.GT,
                        "mL/min/1.73m²", "NORMAL", "rep-kft", date))));
    }
}
