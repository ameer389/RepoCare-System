package com.repocare.backend.glucose.normalize;

import static com.repocare.backend.glucose.GlucoseFixtures.CSV;
import static com.repocare.backend.glucose.GlucoseFixtures.NIGHTSCOUT;
import static com.repocare.backend.glucose.GlucoseFixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseTrend;
import com.repocare.backend.glucose.model.IdentityBasis;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.QualityFlag;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class GlucoseNormalizerTests {

    private final GlucoseNormalizer normalizer = new GlucoseNormalizer(GlucoseValidationProperties.defaults());

    private Normalized<GlucoseReading> normalize(Double value, String unit, SourceTimestamp time) {
        return normalizer.normalize(NIGHTSCOUT,
                new RawGlucoseRecord("id-1", value, unit, time, null, null, MeasurementType.CGM, null), NOW);
    }

    private static SourceTimestamp at(String instant) {
        return SourceTimestamp.ofEpochMillis(Instant.parse(instant).toEpochMilli());
    }

    @Nested
    class ValidReadings {

        @Test
        void aNightscoutReadingKeepsItsValueTimeTrendAndProvenance() {
            Instant at = Instant.parse("2026-11-30T08:15:00.123Z");
            Instant modified = Instant.parse("2026-11-30T08:16:00Z");
            GlucoseReading reading = normalizer.normalize(NIGHTSCOUT,
                    GlucoseFixtures.reading("abc", at, 128, modified), NOW).value();

            assertThat(reading.valueMgDl()).isEqualTo(128.0);
            assertThat(reading.originalValue()).isEqualTo(128.0);
            assertThat(reading.originalUnit()).isEqualTo("mg/dL");
            assertThat(reading.observedAt()).isEqualTo(at);
            assertThat(reading.originalTimestamp()).isEqualTo(Long.toString(at.toEpochMilli()));
            assertThat(reading.trend()).isEqualTo(GlucoseTrend.FLAT);
            assertThat(reading.sourceTrend()).isEqualTo("Flat");
            assertThat(reading.sourceModifiedAt()).isEqualTo(modified);
            assertThat(reading.ingestedAt()).isEqualTo(NOW);
            assertThat(reading.provenance()).isEqualTo(GlucoseFixtures.CGM);
            assertThat(reading.sourceRecordId()).isEqualTo("abc");
            assertThat(reading.identityBasis()).isEqualTo(IdentityBasis.SOURCE_RECORD_ID);
            assertThat(reading.qualityFlags()).isEmpty();
            assertThat(reading.countable()).isTrue();
        }

        @Test
        void mmolPerLitreIsConvertedToMgDlAndTheOriginalIsKept() {
            GlucoseReading reading = normalize(6.7, "mmol/L", at("2026-11-30T08:00:00Z")).value();

            assertThat(reading.valueMgDl()).isEqualTo(120.7);
            assertThat(reading.originalValue()).isEqualTo(6.7);
            assertThat(reading.originalUnit()).isEqualTo("mmol/L");
            assertThat(reading.qualityFlags()).containsExactly(QualityFlag.CONVERTED_FROM_MMOL);
        }

        @Test
        void unitSpellingVariantsAreAccepted() {
            for (String unit : new String[] {"mg/dL", "mg/dl", "MGDL"}) {
                assertThat(normalize(100.0, unit, at("2026-11-30T08:00:00Z")).isAccepted()).as(unit).isTrue();
            }
            for (String unit : new String[] {"mmol/L", " mmol/l ", "mmol"}) {
                assertThat(normalize(5.5, unit, at("2026-11-30T08:00:00Z")).isAccepted()).as(unit).isTrue();
            }
        }

        @Test
        void clinicallyUnusualValuesAreKeptAndCountedNotDropped() {
            GlucoseReading low = normalize(32.0, "mg/dL", at("2026-11-30T08:00:00Z")).value();
            GlucoseReading high = normalize(480.0, "mg/dL", at("2026-11-30T08:05:00Z")).value();
            GlucoseReading veryLowButTypical = normalize(45.0, "mg/dL", at("2026-11-30T08:10:00Z")).value();

            assertThat(low.qualityFlags()).containsExactly(QualityFlag.OUTSIDE_TYPICAL_SENSOR_RANGE);
            assertThat(high.qualityFlags()).containsExactly(QualityFlag.OUTSIDE_TYPICAL_SENSOR_RANGE);
            assertThat(low.countable()).isTrue();
            assertThat(high.countable()).isTrue();
            assertThat(veryLowButTypical.qualityFlags()).isEmpty();
        }

        @Test
        void historicalReadingsFarBeyondSevenDaysAreAccepted() {
            assertThat(normalize(110.0, "mg/dL", at("2024-01-15T03:00:00Z")).isAccepted()).isTrue();
            assertThat(normalize(110.0, "mg/dL", SourceTimestamp.ofEpochMillis(
                    NOW.minus(Duration.ofDays(400)).toEpochMilli())).isAccepted()).isTrue();
        }
    }

    @Nested
    class Timestamps {

        @Test
        void offsetTextIsConvertedToUtcWithItsPrecision() {
            GlucoseReading reading = normalize(100.0, "mg/dL",
                    SourceTimestamp.ofText("2026-11-30T11:15:30.123456+03:00")).value();

            assertThat(reading.observedAt()).isEqualTo(Instant.parse("2026-11-30T08:15:30.123456Z"));
            assertThat(reading.originalTimestamp()).isEqualTo("2026-11-30T11:15:30.123456+03:00");
            assertThat(reading.originalTimeZone()).isNull();
        }

        @Test
        void precisionBeyondMicrosecondsIsTruncatedToWhatFirestoreStores() {
            GlucoseReading reading = normalize(100.0, "mg/dL",
                    SourceTimestamp.ofText("2026-11-30T08:15:30.123456789Z")).value();

            assertThat(reading.observedAt()).isEqualTo(Instant.parse("2026-11-30T08:15:30.123456Z"));
            assertThat(reading.originalTimestamp()).isEqualTo("2026-11-30T08:15:30.123456789Z");
        }

        @Test
        void localTextIsReadInTheGivenZone() {
            GlucoseReading reading = normalize(100.0, "mg/dL",
                    SourceTimestamp.ofLocalText("2026-11-30 11:15:00", "Asia/Riyadh")).value();

            assertThat(reading.observedAt()).isEqualTo(Instant.parse("2026-11-30T08:15:00Z"));
            assertThat(reading.originalTimeZone()).isEqualTo("Asia/Riyadh");
        }

        @Test
        void localTextWithoutAZoneIsRejectedNotGuessed() {
            assertThat(normalize(100.0, "mg/dL", SourceTimestamp.ofText("2026-11-30 11:15:00")).rejection())
                    .isEqualTo(RejectionReason.MISSING_TIMEZONE);
            assertThat(normalize(100.0, "mg/dL", SourceTimestamp.ofLocalText("2026-11-30 11:15", "Mars/Base"))
                    .rejection()).isEqualTo(RejectionReason.UNKNOWN_TIMEZONE);
        }

        @Test
        void daylightSavingGapIsRejectedAndOverlapIsFlagged() {
            // Europe/Berlin: 2026-03-29 02:30 does not exist; 2026-10-25 02:30 happens twice.
            assertThat(normalize(100.0, "mg/dL", SourceTimestamp.ofLocalText("2026-03-29T02:30:00",
                    "Europe/Berlin")).rejection()).isEqualTo(RejectionReason.NONEXISTENT_LOCAL_TIME);
            GlucoseReading overlap = normalize(100.0, "mg/dL",
                    SourceTimestamp.ofLocalText("2026-10-25T02:30:00", "Europe/Berlin")).value();
            assertThat(overlap.observedAt()).isEqualTo(Instant.parse("2026-10-25T00:30:00Z"));
            assertThat(overlap.qualityFlags()).contains(QualityFlag.AMBIGUOUS_LOCAL_TIME);
        }

        @Test
        void disagreeingEpochAndTextUseTheEpochAndAreFlagged() {
            Instant epoch = Instant.parse("2026-11-30T08:00:00Z");
            GlucoseReading reading = normalize(100.0, "mg/dL",
                    new SourceTimestamp(epoch.toEpochMilli(), "2026-11-30T09:00:00Z", null)).value();
            GlucoseReading agreeing = normalize(100.0, "mg/dL",
                    new SourceTimestamp(epoch.toEpochMilli(), "2026-11-30T08:00:00.400Z", null)).value();

            assertThat(reading.observedAt()).isEqualTo(epoch);
            assertThat(reading.qualityFlags()).contains(QualityFlag.TIMESTAMP_DISAGREEMENT);
            assertThat(agreeing.qualityFlags()).doesNotContain(QualityFlag.TIMESTAMP_DISAGREEMENT);
        }

        @Test
        void missingMalformedAncientAndFutureTimesAreRejected() {
            assertThat(normalize(100.0, "mg/dL", null).rejection()).isEqualTo(RejectionReason.MISSING_TIMESTAMP);
            assertThat(normalize(100.0, "mg/dL", new SourceTimestamp(null, " ", null)).rejection())
                    .isEqualTo(RejectionReason.MISSING_TIMESTAMP);
            assertThat(normalize(100.0, "mg/dL", SourceTimestamp.ofText("yesterday")).rejection())
                    .isEqualTo(RejectionReason.MALFORMED_TIMESTAMP);
            assertThat(normalize(100.0, "mg/dL", at("1999-12-31T23:59:59Z")).rejection())
                    .isEqualTo(RejectionReason.TIMESTAMP_TOO_OLD);
            assertThat(normalize(100.0, "mg/dL", SourceTimestamp.ofEpochMillis(
                    NOW.plus(Duration.ofMinutes(61)).toEpochMilli())).rejection())
                    .isEqualTo(RejectionReason.TIMESTAMP_IN_FUTURE);
            // A pump clock a little fast is fine.
            assertThat(normalize(100.0, "mg/dL", SourceTimestamp.ofEpochMillis(
                    NOW.plus(Duration.ofMinutes(5)).toEpochMilli())).isAccepted()).isTrue();
        }
    }

    @Nested
    class InvalidValues {

        @Test
        void missingNonFiniteAndNegativeValuesAreRejected() {
            SourceTimestamp time = at("2026-11-30T08:00:00Z");
            assertThat(normalize(null, "mg/dL", time).rejection()).isEqualTo(RejectionReason.MISSING_VALUE);
            assertThat(normalize(Double.NaN, "mg/dL", time).rejection()).isEqualTo(RejectionReason.NON_FINITE_VALUE);
            assertThat(normalize(Double.POSITIVE_INFINITY, "mg/dL", time).rejection())
                    .isEqualTo(RejectionReason.NON_FINITE_VALUE);
            assertThat(normalize(-5.0, "mg/dL", time).rejection()).isEqualTo(RejectionReason.NEGATIVE_VALUE);
        }

        @Test
        void deviceErrorCodesAreNotMeasurements() {
            SourceTimestamp time = at("2026-11-30T08:00:00Z");
            for (double code : new double[] {0, 1, 5, 9, 10, 12}) {
                assertThat(normalize(code, "mg/dL", time).rejection()).as("code %s", code)
                        .isEqualTo(RejectionReason.DEVICE_ERROR_CODE);
            }
            assertThat(normalize(12.5, "mg/dL", time).rejection()).isEqualTo(RejectionReason.BELOW_MEASURABLE_RANGE);
            assertThat(normalize(13.0, "mg/dL", time).rejection()).isEqualTo(RejectionReason.BELOW_MEASURABLE_RANGE);
            assertThat(normalize(0.5, "mmol/L", time).rejection()).isEqualTo(RejectionReason.BELOW_MEASURABLE_RANGE);
            assertThat(normalize(20.0, "mg/dL", time).isAccepted()).isTrue();
        }

        @Test
        void unmeasurableHighValuesAndUnknownUnitsAreRejected() {
            SourceTimestamp time = at("2026-11-30T08:00:00Z");
            assertThat(normalize(601.0, "mg/dL", time).rejection()).isEqualTo(RejectionReason.ABOVE_MEASURABLE_RANGE);
            assertThat(normalize(600.0, "mg/dL", time).isAccepted()).isTrue();
            assertThat(normalize(100.0, null, time).rejection()).isEqualTo(RejectionReason.MISSING_UNIT);
            assertThat(normalize(100.0, "g/L", time).rejection()).isEqualTo(RejectionReason.UNSUPPORTED_UNIT);
            assertThat(normalizer.normalize(NIGHTSCOUT, null, NOW).rejection())
                    .isEqualTo(RejectionReason.MISSING_RECORD);
        }

        @Test
        void limitsAreConfigurable() {
            GlucoseNormalizer strict = new GlucoseNormalizer(new GlucoseValidationProperties(40.0, null, null, 400.0,
                    40.0, 400.0, null, null, null, null, null, null, null));
            // Raising the minimum never turns a real low reading into a "device error code".
            assertThat(strict.normalize(NIGHTSCOUT, GlucoseFixtures.reading("x", NOW, 30), NOW).rejection())
                    .isEqualTo(RejectionReason.BELOW_MEASURABLE_RANGE);
            assertThat(strict.normalize(NIGHTSCOUT, GlucoseFixtures.reading("x", NOW, 9), NOW).rejection())
                    .isEqualTo(RejectionReason.DEVICE_ERROR_CODE);
            assertThat(strict.normalize(NIGHTSCOUT, GlucoseFixtures.reading("x", NOW, 30), NOW).rejection())
                    .isEqualTo(RejectionReason.BELOW_MEASURABLE_RANGE);
        }
    }

    @Nested
    class SourceAwareErrorCodes {

        private final SourceTimestamp time = SourceTimestamp.ofEpochMillis(
                Instant.parse("2026-11-30T08:00:00Z").toEpochMilli());

        private RejectionReason rejection(com.repocare.backend.glucose.model.GlucoseSource source, double value,
                MeasurementType type) {
            return normalizer.normalize(source, new RawGlucoseRecord("id", value, "mg/dL", time, null, null, type,
                    null), NOW).rejection();
        }

        @Test
        void onlyNightscoutCgmEntriesUseDeviceStatusCodes() {
            assertThat(rejection(NIGHTSCOUT, 9, MeasurementType.CGM)).isEqualTo(RejectionReason.DEVICE_ERROR_CODE);
            // The same small value from a meter, an unknown type, or another provider is not called a device code.
            assertThat(rejection(NIGHTSCOUT, 9, MeasurementType.METER))
                    .isEqualTo(RejectionReason.BELOW_MEASURABLE_RANGE);
            assertThat(rejection(NIGHTSCOUT, 9, MeasurementType.UNKNOWN))
                    .isEqualTo(RejectionReason.BELOW_MEASURABLE_RANGE);
            assertThat(rejection(CSV, 9, MeasurementType.CGM)).isEqualTo(RejectionReason.BELOW_MEASURABLE_RANGE);
        }

        @Test
        void validLowMeasurementsFromEveryProviderAreAccepted() {
            for (var source : new com.repocare.backend.glucose.model.GlucoseSource[] {NIGHTSCOUT, CSV}) {
                for (MeasurementType type : MeasurementType.values()) {
                    for (double value : new double[] {20, 25, 39, 40}) {
                        assertThat(rejection(source, value, type)).as("%s %s %s", source, type, value).isNull();
                    }
                }
            }
        }

        @Test
        void theCodeProvidersAreConfigurable() {
            GlucoseNormalizer none = new GlucoseNormalizer(new GlucoseValidationProperties(null, null, List.of(),
                    null, null, null, null, null, null, null, null, null, null));
            assertThat(none.normalize(NIGHTSCOUT, new RawGlucoseRecord("id", 9.0, "mg/dL", time, null, null,
                    MeasurementType.CGM, null), NOW).rejection()).isEqualTo(RejectionReason.BELOW_MEASURABLE_RANGE);
        }
    }

    @Nested
    class FieldLimits {

        @Test
        void overLongSourceTextRejectsTheRecordInsteadOfTruncatingIt() {
            SourceTimestamp time = SourceTimestamp.ofEpochMillis(Instant.parse("2026-11-30T08:00:00Z").toEpochMilli());
            String longId = "x".repeat(129);
            assertThat(normalizer.normalize(NIGHTSCOUT, new RawGlucoseRecord(longId, 100.0, "mg/dL", time, null,
                    null, MeasurementType.CGM, null), NOW).rejection()).isEqualTo(RejectionReason.FIELD_TOO_LONG);
            assertThat(normalizer.normalize(NIGHTSCOUT, new RawGlucoseRecord("x".repeat(128), 100.0, "mg/dL", time,
                    null, null, MeasurementType.CGM, null), NOW).isAccepted()).isTrue();
            assertThat(normalizer.normalize(NIGHTSCOUT, new RawGlucoseRecord("id", 100.0, "mg/dL", time, null,
                    "d".repeat(65), MeasurementType.CGM, null), NOW).rejection())
                    .isEqualTo(RejectionReason.FIELD_TOO_LONG);
            assertThat(normalizer.normalize(NIGHTSCOUT, new RawGlucoseRecord("id", 100.0, "mg/dL", time, null, null,
                    MeasurementType.CGM, new com.repocare.backend.firebase.document.DataProvenance("p".repeat(129),
                            null, null)), NOW).rejection()).isEqualTo(RejectionReason.FIELD_TOO_LONG);
        }
    }

    @Nested
    class IdentityAndTrend {

        @Test
        void theSameSourceIdAlwaysGivesTheSameKeyAndSourcesNeverShareKeys() {
            Instant at = Instant.parse("2026-11-30T08:00:00Z");
            String first = normalizer.normalize(NIGHTSCOUT, GlucoseFixtures.reading("abc", at, 100), NOW).value()
                    .recordKey();
            String again = normalizer.normalize(NIGHTSCOUT, GlucoseFixtures.reading("abc", at.plusSeconds(60), 140),
                    NOW.plusSeconds(3600)).value().recordKey();
            String otherSource = normalizer.normalize(CSV, GlucoseFixtures.reading("abc", at, 100), NOW).value()
                    .recordKey();

            assertThat(first).hasSize(32).isEqualTo(again).isNotEqualTo(otherSource);
        }

        @Test
        void aMissingOrBlankIdFallsBackToATimeFingerprintThatIgnoresTheValue() {
            GlucoseReading a = normalizer.normalize(CSV, GlucoseFixtures.csvReading("2026-11-30 11:00:00",
                    "Asia/Riyadh", 100), NOW).value();
            GlucoseReading b = normalizer.normalize(CSV, GlucoseFixtures.csvReading("2026-11-30 11:00:00",
                    "Asia/Riyadh", 140), NOW).value();
            GlucoseReading blank = normalizer.normalize(CSV, new RawGlucoseRecord("  ", 100.0, "mg/dL",
                    SourceTimestamp.ofLocalText("2026-11-30 11:00:00", "Asia/Riyadh"), null, null,
                    MeasurementType.CGM, null), NOW).value();

            assertThat(a.identityBasis()).isEqualTo(IdentityBasis.FINGERPRINT);
            assertThat(a.sourceRecordId()).isNull();
            assertThat(a.qualityFlags()).contains(QualityFlag.IDENTITY_FROM_FINGERPRINT);
            // Same moment, different value: same identity, so a later merge sees a conflict, not two readings.
            assertThat(b.recordKey()).isEqualTo(a.recordKey());
            assertThat(blank.recordKey()).isEqualTo(a.recordKey());
        }

        @Test
        void trendsAreParsedNeverInferredAndUnknownLabelsAreKept() {
            assertThat(GlucoseTrend.parse("DoubleUp").trend()).isEqualTo(GlucoseTrend.DOUBLE_UP);
            assertThat(GlucoseTrend.parse("FORTY_FIVE_DOWN").trend()).isEqualTo(GlucoseTrend.FORTY_FIVE_DOWN);
            assertThat(GlucoseTrend.parse("NOT COMPUTABLE")).isEqualTo(new GlucoseTrend.Parsed(null, true));
            assertThat(GlucoseTrend.parse(null)).isEqualTo(new GlucoseTrend.Parsed(null, true));

            GlucoseReading unknown = normalizer.normalize(NIGHTSCOUT, new RawGlucoseRecord("id", 100.0, "mg/dL",
                    at("2026-11-30T08:00:00Z"), null, "Sideways", MeasurementType.CGM, null), NOW).value();
            assertThat(unknown.trend()).isNull();
            assertThat(unknown.sourceTrend()).isEqualTo("Sideways");
            assertThat(unknown.qualityFlags()).contains(QualityFlag.UNRECOGNIZED_TREND);
        }
    }
}
