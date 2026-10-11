package com.repocare.backend.healthsummary.evidence;

import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.TODAY;
import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.completed;
import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.lipid;
import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.selected;
import static com.repocare.backend.healthsummary.evidence.EvidenceFixtures.unavailable;
import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.ValueComparator;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class LipidEvidenceSelectorTests {

    @Test
    void directBoundedValueInsideOneBandIsSelected() {
        ComponentEvidence.Selected evidence = selected(select(
                completed("rep-1", "2026-09-01", lipid("NON_HDL_C", 130.0, ValueComparator.LT))));

        assertThat(evidence.reportId()).isEqualTo("rep-1");
        assertThat(evidence.effectiveDate()).isEqualTo(LocalDate.parse("2026-09-01"));
        assertThat(evidence.code()).isEqualTo("NON_HDL_C");
        assertThat(evidence.value()).isEqualTo(130.0);
        assertThat(evidence.valueComparator()).isEqualTo(ValueComparator.LT);
        assertThat(evidence.lipidSource()).isEqualTo(LipidSource.DIRECT);
    }

    @Test
    void directAmbiguousBoundedValueStopsWithoutDerivedFallback() {
        ComponentEvidence.Unavailable evidence = unavailable(select(
                completed("rep-new", "2026-09-01",
                        lipid("NON_HDL_C", 160.0, ValueComparator.LT),
                        lipid("TOTAL_CHOLESTEROL", 190),
                        lipid("HDL_C", 50)),
                completed("rep-old", "2026-03-01", lipid("NON_HDL_C", 120))));

        assertThat(evidence.reason()).isEqualTo(UnavailableReason.RESULT_NOT_SCORABLE);
        assertThat(evidence.blockingReportId()).isEqualTo("rep-new");
        assertThat(evidence.blockingEffectiveDate()).isEqualTo(LocalDate.parse("2026-09-01"));
    }

    @Test
    void directGreaterThanTopBoundaryIsSelected() {
        ComponentEvidence.Selected evidence = selected(select(
                completed("rep-1", "2026-09-01", lipid("NON_HDL_C", 220.0, ValueComparator.GT))));

        assertThat(evidence.valueComparator()).isEqualTo(ValueComparator.GT);
        assertThat(evidence.lipidSource()).isEqualTo(LipidSource.DIRECT);
    }

    @Test
    void derivedValueFromExactTotalAndHdlIsSelected() {
        ComponentEvidence.Selected evidence = selected(select(
                completed("rep-1", "2026-09-01", lipid("TOTAL_CHOLESTEROL", 200), lipid("HDL_C", 50))));

        assertThat(evidence.value()).isEqualTo(150.0);
        assertThat(evidence.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(evidence.lipidSource()).isEqualTo(LipidSource.DERIVED);
        assertThat(evidence.code()).isEqualTo("NON_HDL_C");
    }

    @Test
    void derivedWithBoundedHdlIsNotComputableAndOlderReportIsUsed() {
        ComponentEvidence.Selected evidence = selected(select(
                completed("rep-new", "2026-09-01",
                        lipid("TOTAL_CHOLESTEROL", 200), lipid("HDL_C", 60.0, ValueComparator.GT)),
                completed("rep-old", "2026-03-01", lipid("TOTAL_CHOLESTEROL", 180), lipid("HDL_C", 55))));

        assertThat(evidence.reportId()).isEqualTo("rep-old");
        assertThat(evidence.value()).isEqualTo(125.0);
    }

    @Test
    void totalAndHdlInDifferentReportsAreNotCombined() {
        ComponentEvidence.Unavailable evidence = unavailable(select(
                completed("rep-total", "2026-09-01", lipid("TOTAL_CHOLESTEROL", 200)),
                completed("rep-hdl", "2026-08-01", lipid("HDL_C", 50))));

        assertThat(evidence.reason()).isEqualTo(UnavailableReason.NO_RECENT_RESULT);
        assertThat(evidence.blockingReportId()).isNull();
        assertThat(evidence.blockingEffectiveDate()).isNull();
    }

    @Test
    void unsupportedUnitIsSkipped() {
        EvidenceBiomarker mmol = new EvidenceBiomarker("NON_HDL_C", null, 3.2, ValueComparator.EQ, "mmol/L", "NORMAL",
                "LIPID_PROFILE", null);

        ComponentEvidence.Selected evidence = selected(select(
                completed("rep-mmol", "2026-09-01", mmol),
                completed("rep-old", "2026-03-01", lipid("NON_HDL_C", 140))));

        assertThat(evidence.reportId()).isEqualTo("rep-old");
    }

    @Test
    void directValueWithUnsupportedUnitFallsBackToDerivedInSameReport() {
        EvidenceBiomarker mmol = new EvidenceBiomarker("NON_HDL_C", null, 3.2, ValueComparator.EQ, "mmol/L", "NORMAL",
                "LIPID_PROFILE", null);

        ComponentEvidence.Selected evidence = selected(select(
                completed("rep-1", "2026-09-01", mmol, lipid("TOTAL_CHOLESTEROL", 200), lipid("HDL_C", 50))));

        assertThat(evidence.reportId()).isEqualTo("rep-1");
        assertThat(evidence.lipidSource()).isEqualTo(LipidSource.DERIVED);
    }

    @Test
    void newerReportWithoutValueIsSkippedButNewerUnscorableValueStops() {
        ComponentEvidence.Selected skipped = selected(select(
                completed("rep-new", "2026-09-01", lipid("NON_HDL_C", null, null)),
                completed("rep-old", "2026-03-01", lipid("NON_HDL_C", 120))));
        ComponentEvidence.Unavailable stopped = unavailable(select(
                completed("rep-new", "2026-09-01", lipid("NON_HDL_C", 190.0, ValueComparator.LT)),
                completed("rep-old", "2026-03-01", lipid("NON_HDL_C", 120))));

        assertThat(skipped.reportId()).isEqualTo("rep-old");
        assertThat(stopped.reason()).isEqualTo(UnavailableReason.RESULT_NOT_SCORABLE);
        assertThat(stopped.blockingReportId()).isEqualTo("rep-new");
    }

    @Test
    void onlyReportsOlderThanTwentyFourMonthsGiveNoRecentResult() {
        HealthSummaryEvidence evidence = EvidenceSelection.select(
                List.of(completed("rep-old", "2024-04-11", lipid("NON_HDL_C", 120))), List.of(), TODAY);

        assertThat(unavailable(evidence.lipids()).reason()).isEqualTo(UnavailableReason.NO_RECENT_RESULT);
    }

    private ComponentEvidence select(EvidenceReport... reports) {
        return LipidEvidenceSelector.select(EvidenceReports.windowed(List.of(reports), TODAY));
    }
}
