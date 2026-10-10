package com.repocare.backend.healthsummary.evidence;

import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.TODAY;
import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.completed;
import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.fasting;
import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.hba1c;
import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.selected;
import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.unavailable;
import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.ValueComparator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GlucoseEvidenceSelectorTests {

    @Test
    void newerDiagnosticHba1cStopsAndOlderNormalResultIsNotUsed() {
        ComponentEvidence.Unavailable evidence = unavailable(select(false,
                completed("rep-2026-09", "2026-09-10", hba1c(7.2)),
                completed("rep-2025-03", "2025-03-10", hba1c(5.4))));

        assertThat(evidence.reason()).isEqualTo(UnavailableReason.RESULT_NOT_SCORABLE);
        assertThat(evidence.blockingReportId()).isEqualTo("rep-2026-09");
        assertThat(evidence.blockingEffectiveDate()).isEqualTo(LocalDate.parse("2026-09-10"));
    }

    @Test
    void newerHba1cWithoutValueIsSkipped() {
        ComponentEvidence.Selected evidence = selected(select(false,
                completed("rep-new", "2026-09-10", hba1c(null, null)),
                completed("rep-old", "2026-03-10", hba1c(5.4))));

        assertThat(evidence.reportId()).isEqualTo("rep-old");
        assertThat(evidence.code()).isEqualTo("HBA1C");
        assertThat(evidence.value()).isEqualTo(5.4);
        assertThat(evidence.lipidSource()).isNull();
    }

    @Test
    void newerFastingGlucoseWinsOverOlderHba1c() {
        ComponentEvidence.Selected evidence = selected(select(false,
                completed("rep-fasting", "2026-09-10", fasting(95)),
                completed("rep-hba1c", "2026-06-10", hba1c(6.0))));

        assertThat(evidence.reportId()).isEqualTo("rep-fasting");
        assertThat(evidence.code()).isEqualTo("GLUCOSE_FASTING");
        assertThat(evidence.value()).isEqualTo(95.0);
    }

    @Test
    void sameDateHba1cIsPreferredOverFastingGlucose() {
        ComponentEvidence.Selected evidence = selected(select(false,
                completed("rep-1", "2026-09-10", fasting(90), hba1c(5.9))));

        assertThat(evidence.code()).isEqualTo("HBA1C");
        assertThat(evidence.value()).isEqualTo(5.9);
    }

    @Test
    void sameDateHba1cIsPreferredEvenWhenFastingIsInANewerProcessedReport() {
        ComponentEvidence.Selected evidence = selected(select(false,
                new EvidenceReport("rep-fasting", "COMPLETED", LocalDate.parse("2026-09-10"),
                        Instant.parse("2026-09-10T10:00:00Z"), Instant.parse("2026-09-10T11:00:00Z"),
                        List.of(fasting(90))),
                completed("rep-hba1c", "2026-09-10", hba1c(5.9))));

        assertThat(evidence.reportId()).isEqualTo("rep-hba1c");
    }

    @Test
    void sameDateDiagnosticHba1cStopsEvenWithNormalFastingGlucose() {
        ComponentEvidence.Unavailable evidence = unavailable(select(false,
                completed("rep-1", "2026-09-10", hba1c(6.6), fasting(90))));

        assertThat(evidence.reason()).isEqualTo(UnavailableReason.RESULT_NOT_SCORABLE);
        assertThat(evidence.blockingReportId()).isEqualTo("rep-1");
    }

    @ParameterizedTest
    @CsvSource({"GLUCOSE_FASTING, 126, false", "GLUCOSE_FASTING, 125, true", "HBA1C, 6.5, false", "HBA1C, 6.4, true"})
    void diagnosticBoundariesStopAndValuesBelowAreSelected(String code, double value, boolean expectSelected) {
        EvidenceBiomarker biomarker = code.equals("HBA1C") ? hba1c(value) : fasting(value);

        ComponentEvidence evidence = select(false, completed("rep-1", "2026-09-10", biomarker));

        if (expectSelected) {
            assertThat(selected(evidence).value()).isEqualTo(value);
        } else {
            assertThat(unavailable(evidence).reason()).isEqualTo(UnavailableReason.RESULT_NOT_SCORABLE);
        }
    }

    @Test
    void knownDiabetesIgnoresNewerFastingOnlyReportAndUsesOlderHba1c() {
        ComponentEvidence.Selected evidence = selected(select(true,
                completed("rep-fasting", "2026-09-10", fasting(140)),
                completed("rep-hba1c", "2026-04-10", hba1c(7.5))));

        assertThat(evidence.reportId()).isEqualTo("rep-hba1c");
        assertThat(evidence.code()).isEqualTo("HBA1C");
        assertThat(evidence.value()).isEqualTo(7.5);
    }

    @Test
    void knownDiabetesWithOnlyFastingGlucoseHasNoRecentResult() {
        ComponentEvidence.Unavailable evidence = unavailable(select(true,
                completed("rep-fasting", "2026-09-10", fasting(110))));

        assertThat(evidence.reason()).isEqualTo(UnavailableReason.NO_RECENT_RESULT);
    }

    @Test
    void knownDiabetesHba1cAboveDiagnosticThresholdIsSelected() {
        ComponentEvidence.Selected evidence = selected(select(true,
                completed("rep-1", "2026-09-10", hba1c(7.2))));

        assertThat(evidence.value()).isEqualTo(7.2);
    }

    @Test
    void boundedHba1cStraddlingBandsStops() {
        ComponentEvidence.Unavailable evidence = unavailable(select(false,
                completed("rep-1", "2026-09-10", hba1c(6.0, ValueComparator.LT))));

        assertThat(evidence.reason()).isEqualTo(UnavailableReason.RESULT_NOT_SCORABLE);
    }

    @Test
    void entryPointUsesChronicConditionsForKnownDiabetes() {
        List<EvidenceReport> reports = List.of(completed("rep-1", "2026-09-10", hba1c(7.5)));

        HealthSummaryEvidence diabetes = EvidenceSelection.select(reports, List.of("Type 2 Diabetes"), TODAY);
        HealthSummaryEvidence prediabetes = EvidenceSelection.select(reports, List.of("Prediabetes"), TODAY);

        assertThat(diabetes.knownDiabetes()).isTrue();
        assertThat(selected(diabetes.glucose()).value()).isEqualTo(7.5);
        assertThat(prediabetes.knownDiabetes()).isFalse();
        assertThat(unavailable(prediabetes.glucose()).reason()).isEqualTo(UnavailableReason.RESULT_NOT_SCORABLE);
    }

    private ComponentEvidence select(boolean knownDiabetes, EvidenceReport... reports) {
        return GlucoseEvidenceSelector.select(EvidenceReports.windowed(List.of(reports), TODAY), knownDiabetes);
    }
}
