package com.repocare.backend.glucose.normalize;

import static com.repocare.backend.glucose.GlucoseFixtures.AUTOCORRECTION;
import static com.repocare.backend.glucose.GlucoseFixtures.CSV;
import static com.repocare.backend.glucose.GlucoseFixtures.NIGHTSCOUT;
import static com.repocare.backend.glucose.GlucoseFixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.glucose.model.BolusInitiation;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import com.repocare.backend.glucose.model.IdentityBasis;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.QualityFlag;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.model.TreatmentType;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class TreatmentNormalizerTests {

    private static final Instant AT = Instant.parse("2026-11-30T07:30:00Z");
    private static final SourceTimestamp TIME = SourceTimestamp.ofEpochMillis(AT.toEpochMilli());

    private final TreatmentNormalizer normalizer = new TreatmentNormalizer(GlucoseValidationProperties.defaults());

    private static RawTreatmentRecord raw(String id, TreatmentType type, Double carbs, Double insulin,
            InsulinMeasure measure, Double programmed, List<ClassificationEvidence> evidence) {
        return new RawTreatmentRecord(id, type, "label", TIME, null, carbs, insulin, measure, programmed, evidence,
                null);
    }

    private Normalized<TreatmentEvent> one(RawTreatmentRecord raw) {
        return normalizer.normalize(NIGHTSCOUT, List.of(raw), NOW).get(0);
    }

    @Test
    void aMealBolusCanCarryBothCarbohydratesAndInsulin() {
        TreatmentEvent event = one(new RawTreatmentRecord("t-1", TreatmentType.MEAL_BOLUS, "Meal Bolus", TIME,
                Instant.parse("2026-11-30T07:31:00Z"), 45.0, 4.5, InsulinMeasure.DELIVERED, 5.0, List.of(), null))
                .value();

        assertThat(event.type()).isEqualTo(TreatmentType.MEAL_BOLUS);
        assertThat(event.sourceEventType()).isEqualTo("Meal Bolus");
        assertThat(event.occurredAt()).isEqualTo(AT);
        assertThat(event.carbsGrams()).isEqualTo(45.0);
        assertThat(event.insulinUnits()).isEqualTo(4.5);
        assertThat(event.insulinMeasure()).isEqualTo(InsulinMeasure.DELIVERED);
        assertThat(event.programmedInsulinUnits()).isEqualTo(5.0);
        assertThat(event.sourceModifiedAt()).isEqualTo(Instant.parse("2026-11-30T07:31:00Z"));
        assertThat(event.identityBasis()).isEqualTo(IdentityBasis.SOURCE_RECORD_ID);
    }

    @Test
    void missingAmountsStayMissingAndZeroStaysZero() {
        TreatmentEvent carbsOnly = one(raw("a", TreatmentType.CARBOHYDRATE, 30.0, null, null, null, List.of())).value();
        TreatmentEvent zeroCarbs = one(raw("b", TreatmentType.CARBOHYDRATE, 0.0, null, null, null, List.of())).value();
        TreatmentEvent zeroBolus = one(raw("c", TreatmentType.BOLUS, null, 0.0, null, null, List.of())).value();

        assertThat(carbsOnly.insulinUnits()).isNull();
        assertThat(carbsOnly.insulinMeasure()).isNull();
        assertThat(carbsOnly.bolusInitiation()).isNull();
        assertThat(zeroCarbs.carbsGrams()).isZero();
        assertThat(zeroBolus.insulinUnits()).isZero();
        assertThat(zeroBolus.carbsGrams()).isNull();
        assertThat(zeroBolus.insulinMeasure()).isEqualTo(InsulinMeasure.UNSPECIFIED);
    }

    @Test
    void requiredAmountsAndPlausibleRangesAreEnforced() {
        assertThat(one(raw("a", null, 10.0, null, null, null, List.of())).rejection())
                .isEqualTo(RejectionReason.MISSING_TREATMENT_TYPE);
        assertThat(one(raw("a", TreatmentType.CARBOHYDRATE, null, null, null, null, List.of())).rejection())
                .isEqualTo(RejectionReason.MISSING_CARBS);
        assertThat(one(raw("a", TreatmentType.MEAL_BOLUS, 40.0, null, null, null, List.of())).rejection())
                .isEqualTo(RejectionReason.MISSING_INSULIN);
        assertThat(one(raw("a", TreatmentType.BOLUS, null, -1.0, null, null, List.of())).rejection())
                .isEqualTo(RejectionReason.NEGATIVE_VALUE);
        assertThat(one(raw("a", TreatmentType.BOLUS, null, Double.NaN, null, null, List.of())).rejection())
                .isEqualTo(RejectionReason.NON_FINITE_VALUE);
        assertThat(one(raw("a", TreatmentType.BOLUS, null, 150.0, null, null, List.of())).rejection())
                .isEqualTo(RejectionReason.AMOUNT_OUT_OF_RANGE);
        assertThat(one(raw("a", TreatmentType.CARBOHYDRATE, 900.0, null, null, null, List.of())).rejection())
                .isEqualTo(RejectionReason.AMOUNT_OUT_OF_RANGE);
        // A programmed amount needs a delivered amount beside it.
        assertThat(one(raw("a", TreatmentType.BOLUS, null, 2.0, InsulinMeasure.UNSPECIFIED, 3.0, List.of()))
                .rejection()).isEqualTo(RejectionReason.INVALID_PROGRAMMED_INSULIN);
        assertThat(one(raw("a", TreatmentType.OTHER, null, null, null, null, List.of())).isAccepted()).isTrue();
        assertThat(normalizer.normalize(NIGHTSCOUT, java.util.Arrays.asList((RawTreatmentRecord) null), NOW).get(0)
                .rejection()).isEqualTo(RejectionReason.MISSING_RECORD);
    }

    @Test
    void automaticInitiationNeedsTheVerifiedMarkerAndManualIsNeverInferred() {
        TreatmentEvent automatic = one(raw("a", TreatmentType.CORRECTION_BOLUS, null, 0.4, null, null,
                List.of(AUTOCORRECTION, new ClassificationEvidence("carelink.type", "INSULIN")))).value();
        TreatmentEvent noMarker = one(raw("b", TreatmentType.CORRECTION_BOLUS, null, 0.4, null, null,
                List.of(new ClassificationEvidence("carelink.bolusType", "FAST")))).value();
        TreatmentEvent otherValue = one(raw("c", TreatmentType.CORRECTION_BOLUS, null, 0.4, null, null,
                List.of(new ClassificationEvidence("carelink.activationType", "RECOMMENDED")))).value();
        TreatmentEvent lowerCase = one(raw("d", TreatmentType.CORRECTION_BOLUS, null, 0.4, null, null,
                List.of(new ClassificationEvidence("carelink.activationType", "autocorrection")))).value();

        assertThat(automatic.bolusInitiation()).isEqualTo(BolusInitiation.AUTOMATIC);
        assertThat(automatic.classificationEvidence()).hasSize(2);
        assertThat(noMarker.bolusInitiation()).isEqualTo(BolusInitiation.UNKNOWN);
        assertThat(otherValue.bolusInitiation()).isEqualTo(BolusInitiation.UNKNOWN);
        assertThat(lowerCase.bolusInitiation()).isEqualTo(BolusInitiation.AUTOMATIC);
    }

    @Test
    void aConfiguredManualMarkerGivesManualAndContradictoryEvidenceGivesUnknown() {
        TreatmentNormalizer configured = new TreatmentNormalizer(new GlucoseValidationProperties(null, null, null,
                null, null, null, null, null, null, null, null, null, List.of("carelink.activationType=MANUAL")));
        ClassificationEvidence manual = new ClassificationEvidence("carelink.activationType", "MANUAL");

        TreatmentEvent manualEvent = configured.normalize(NIGHTSCOUT, List.of(raw("a", TreatmentType.BOLUS, null,
                1.0, null, null, List.of(manual))), NOW).get(0).value();
        TreatmentEvent both = configured.normalize(NIGHTSCOUT, List.of(raw("b", TreatmentType.BOLUS, null, 1.0, null,
                null, List.of(manual, AUTOCORRECTION))), NOW).get(0).value();

        assertThat(manualEvent.bolusInitiation()).isEqualTo(BolusInitiation.MANUAL);
        assertThat(both.bolusInitiation()).isEqualTo(BolusInitiation.UNKNOWN);
        assertThat(both.qualityFlags()).contains(QualityFlag.CONFLICTING_INITIATION_EVIDENCE);
    }

    @Test
    void overLongLabelsOrTooMuchEvidenceRejectTheRecord() {
        assertThat(one(new RawTreatmentRecord("t", TreatmentType.BOLUS, "b".repeat(65), TIME, null, null, 1.0, null,
                null, List.of(), null)).rejection()).isEqualTo(RejectionReason.FIELD_TOO_LONG);
        List<ClassificationEvidence> many = java.util.stream.IntStream.range(0, 17)
                .mapToObj(i -> new ClassificationEvidence("field" + i, "v")).toList();
        assertThat(one(raw("t", TreatmentType.BOLUS, null, 1.0, null, null, many)).rejection())
                .isEqualTo(RejectionReason.FIELD_TOO_LONG);
        assertThat(one(raw("t", TreatmentType.BOLUS, null, 1.0, null, null,
                List.of(new ClassificationEvidence("f", "v".repeat(129))))).rejection())
                .isEqualTo(RejectionReason.FIELD_TOO_LONG);
        assertThat(one(raw("t", TreatmentType.BOLUS, null, 1.0, null, null, many.subList(0, 16))).isAccepted())
                .isTrue();
    }

    @Test
    void identicalEventsWithoutIdsAtTheSameTimeGetDistinctStableKeys() {
        RawTreatmentRecord row = raw(null, TreatmentType.CARBOHYDRATE, 20.0, null, null, null, List.of());
        RawTreatmentRecord other = raw(null, TreatmentType.CARBOHYDRATE, 25.0, null, null, null, List.of());

        List<String> first = normalizer.normalize(CSV, List.of(row, other, row), NOW).stream()
                .map(result -> result.value().recordKey()).toList();
        List<String> reimport = normalizer.normalize(CSV, List.of(row, other, row), NOW.plusSeconds(86_400)).stream()
                .map(result -> result.value().recordKey()).toList();

        assertThat(first).doesNotHaveDuplicates();
        assertThat(reimport).isEqualTo(first);
        assertThat(normalizer.normalize(CSV, List.of(row), NOW).get(0).value().qualityFlags())
                .contains(QualityFlag.IDENTITY_FROM_FINGERPRINT);
    }
}
