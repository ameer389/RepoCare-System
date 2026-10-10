package com.repocare.backend.healthsummary.evidence;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.ValueComparator;
import org.junit.jupiter.api.Test;

class ScoreBandsTests {

    @Test
    void nonHdlBoundedValuesUseABandOnlyWhenTheWholeIntervalFits() {
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 130, ValueComparator.LT))
                .get().extracting(ScoreBand::points).isEqualTo(100);
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 130, ValueComparator.LTE)).isEmpty();
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 160, ValueComparator.LT)).isEmpty();
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 220, ValueComparator.GT))
                .get().extracting(ScoreBand::points).isEqualTo(0);
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 220, ValueComparator.GTE))
                .get().extracting(ScoreBand::points).isEqualTo(0);
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 219, ValueComparator.GT)).isEmpty();
    }

    @Test
    void nonHdlExactValuesUseHalfOpenBands() {
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 129.9, ValueComparator.EQ).get().points()).isEqualTo(100);
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 130, ValueComparator.EQ).get().points()).isEqualTo(60);
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 159.5, ValueComparator.EQ).get().points()).isEqualTo(60);
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 160, ValueComparator.EQ).get().points()).isEqualTo(40);
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 190, ValueComparator.EQ).get().points()).isEqualTo(20);
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 220, ValueComparator.EQ).get().points()).isEqualTo(0);
    }

    @Test
    void glucoseDiagnosticRangeIsNeverScorable() {
        assertThat(ScoreBands.singleBand(ScoreBands.HBA1C_WITHOUT_KNOWN_DIABETES, 6.4, ValueComparator.EQ)).isPresent();
        assertThat(ScoreBands.singleBand(ScoreBands.HBA1C_WITHOUT_KNOWN_DIABETES, 6.5, ValueComparator.EQ)).isEmpty();
        assertThat(ScoreBands.singleBand(ScoreBands.HBA1C_WITHOUT_KNOWN_DIABETES, 6.5, ValueComparator.GT)).isEmpty();
        assertThat(ScoreBands.singleBand(ScoreBands.HBA1C_WITHOUT_KNOWN_DIABETES, 5.7, ValueComparator.LT)
                .get().points()).isEqualTo(100);
        assertThat(ScoreBands.singleBand(ScoreBands.GLUCOSE_FASTING_WITHOUT_KNOWN_DIABETES, 125, ValueComparator.EQ))
                .isPresent();
        assertThat(ScoreBands.singleBand(ScoreBands.GLUCOSE_FASTING_WITHOUT_KNOWN_DIABETES, 126, ValueComparator.EQ))
                .isEmpty();
    }

    @Test
    void knownDiabetesTableCoversAllValues() {
        assertThat(ScoreBands.singleBand(ScoreBands.HBA1C_WITH_KNOWN_DIABETES, 6.9, ValueComparator.EQ).get().points())
                .isEqualTo(40);
        assertThat(ScoreBands.singleBand(ScoreBands.HBA1C_WITH_KNOWN_DIABETES, 7.5, ValueComparator.EQ).get().points())
                .isEqualTo(30);
        assertThat(ScoreBands.singleBand(ScoreBands.HBA1C_WITH_KNOWN_DIABETES, 10, ValueComparator.EQ).get().points())
                .isEqualTo(0);
        assertThat(ScoreBands.singleBand(ScoreBands.HBA1C_WITH_KNOWN_DIABETES, 14, ValueComparator.GT).get().points())
                .isEqualTo(0);
    }

    @Test
    void missingComparatorOrNonFiniteValueIsNeverScorable() {
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, 100, null)).isEmpty();
        assertThat(ScoreBands.singleBand(ScoreBands.NON_HDL_C, Double.NaN, ValueComparator.EQ)).isEmpty();
    }
}
