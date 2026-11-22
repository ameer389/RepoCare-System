package com.repocare.backend.sensor;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.SensorReadingDocument;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class SensorDailyAggregatorTests {

    private static final LocalDate JULY_3 = LocalDate.of(2026, 7, 3);
    private static final LocalDate JULY_4 = LocalDate.of(2026, 7, 4);

    @Test
    void onlyValidReadingsCount() {
        List<SensorDailyPoint> points = SensorDailyAggregator.aggregate("heartRate", "bpm", List.of(
                reading("heartRate", 70.0, "bpm", "VALID", "2026-07-03T09:00:00Z"),
                reading("heartRate", 200.0, "bpm", "SUSPECT", "2026-07-03T09:05:00Z"),
                reading("heartRate", 10.0, "bpm", "INVALID", "2026-07-03T09:10:00Z"),
                reading("heartRate", 150.0, "bpm", "UNKNOWN", "2026-07-03T09:15:00Z"),
                reading("heartRate", 140.0, "bpm", null, "2026-07-03T09:20:00Z"),
                reading("heartRate", 74.0, "bpm", "VALID", "2026-07-03T09:25:00Z")), false);

        assertThat(points).containsExactly(new SensorDailyPoint("heartRate", JULY_3, 72.0, "bpm", 2));
    }

    @Test
    void dayWithOnlyNonValidReadingsProducesNoPoint() {
        List<SensorDailyPoint> points = SensorDailyAggregator.aggregate("spo2", "percent", List.of(
                reading("spo2", 85.0, "percent", "SUSPECT", "2026-07-03T09:00:00Z"),
                reading("spo2", 97.0, "percent", "VALID", "2026-07-04T09:00:00Z")), false);

        assertThat(points).extracting(SensorDailyPoint::date).containsExactly(JULY_4);
    }

    @Test
    void dailyValueIsTheArithmeticMeanRoundedHalfUpToOneDecimal() {
        List<SensorDailyPoint> thirds = SensorDailyAggregator.aggregate("heartRate", "bpm", List.of(
                reading("heartRate", 70.0, "bpm", "VALID", "2026-07-03T08:00:00Z"),
                reading("heartRate", 71.0, "bpm", "VALID", "2026-07-03T09:00:00Z"),
                reading("heartRate", 71.0, "bpm", "VALID", "2026-07-03T10:00:00Z")), false);
        // (70 + 71 + 71) / 3 = 70.666... -> 70.7
        assertThat(thirds.get(0).value()).isEqualTo(70.7);
        assertThat(thirds.get(0).readingCount()).isEqualTo(3);

        List<SensorDailyPoint> halfway = SensorDailyAggregator.aggregate("bodyTemperature", "celsius", List.of(
                reading("bodyTemperature", 33.2, "celsius", "VALID", "2026-07-03T08:00:00Z"),
                reading("bodyTemperature", 33.3, "celsius", "VALID", "2026-07-03T09:00:00Z")), false);
        // (33.2 + 33.3) / 2 = 33.25 exactly -> 33.3 (half-up, no binary floating-point drift)
        assertThat(halfway.get(0).value()).isEqualTo(33.3);
        assertThat(halfway.get(0).unit()).isEqualTo("celsius");
    }

    @Test
    void dayIsTheAsiaRiyadhCalendarDayOfRecordedAt() {
        List<SensorDailyPoint> points = SensorDailyAggregator.aggregate("heartRate", "bpm", List.of(
                // 23:59:59 on July 3 in Riyadh (UTC+3).
                reading("heartRate", 60.0, "bpm", "VALID", "2026-07-03T20:59:59Z"),
                // 00:00:00 on July 4 in Riyadh, although still July 3 in UTC.
                reading("heartRate", 80.0, "bpm", "VALID", "2026-07-03T21:00:00Z"),
                reading("heartRate", 90.0, "bpm", "VALID", "2026-07-04T05:00:00Z")), false);

        assertThat(points).containsExactly(
                new SensorDailyPoint("heartRate", JULY_3, 60.0, "bpm", 1),
                new SensorDailyPoint("heartRate", JULY_4, 85.0, "bpm", 2));
    }

    @Test
    void onlyTheRequestedTypeWithItsNormalizedUnitAndAFiniteValueCounts() {
        List<SensorDailyPoint> points = SensorDailyAggregator.aggregate("heartRate", "bpm", List.of(
                reading("heartRate", 70.0, "bpm", "VALID", "2026-07-03T08:00:00Z"),
                reading("spo2", 97.0, "percent", "VALID", "2026-07-03T08:00:00Z"),
                reading("stressLevel", 40.0, "score", "VALID", "2026-07-03T08:00:00Z"),
                reading("heartRate", 999.0, "bps", "VALID", "2026-07-03T08:00:00Z"),
                reading("heartRate", Double.NaN, "bpm", "VALID", "2026-07-03T08:00:00Z"),
                reading("heartRate", null, "bpm", "VALID", "2026-07-03T08:00:00Z")), false);

        assertThat(points).containsExactly(new SensorDailyPoint("heartRate", JULY_3, 70.0, "bpm", 1));
    }

    @Test
    void pointsAreReturnedInAscendingDateOrder() {
        // The repository returns readings newest first.
        List<SensorDailyPoint> points = SensorDailyAggregator.aggregate("spo2", "percent", List.of(
                reading("spo2", 98.0, "percent", "VALID", "2026-07-05T09:00:00Z"),
                reading("spo2", 97.0, "percent", "VALID", "2026-07-04T09:00:00Z"),
                reading("spo2", 96.0, "percent", "VALID", "2026-07-03T09:00:00Z")), false);

        assertThat(points).extracting(SensorDailyPoint::date)
                .containsExactly(JULY_3, JULY_4, LocalDate.of(2026, 7, 5));
    }

    @Test
    void readCapDropsTheOldestPossiblyPartialDay() {
        List<SensorReadingDocument> readings = List.of(
                reading("heartRate", 80.0, "bpm", "VALID", "2026-07-04T09:00:00Z"),
                reading("heartRate", 60.0, "bpm", "VALID", "2026-07-03T09:00:00Z"));

        assertThat(SensorDailyAggregator.aggregate("heartRate", "bpm", readings, true))
                .extracting(SensorDailyPoint::date).containsExactly(JULY_4);
        assertThat(SensorDailyAggregator.aggregate("heartRate", "bpm", readings, false))
                .extracting(SensorDailyPoint::date).containsExactly(JULY_3, JULY_4);
    }

    @Test
    void noReadingsGiveNoPoints() {
        assertThat(SensorDailyAggregator.aggregate("heartRate", "bpm", List.of(), false)).isEmpty();
        assertThat(SensorDailyAggregator.aggregate("heartRate", "bpm", List.of(), true)).isEmpty();
    }

    private static SensorReadingDocument reading(String readingType, Double value, String unit, String quality,
            String recordedAt) {
        Instant at = Instant.parse(recordedAt);
        return new SensorReadingDocument("reading-" + at.getEpochSecond(), "uid-123", "reading-" + at.getEpochSecond(),
                "dev-1", "RepoCare Band", readingType, value, unit, quality, "FLUTTER_BLE", at, at, null);
    }
}
