package com.repocare.backend.sensor.googlehealth;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument;
import com.repocare.backend.sensor.googlehealth.GoogleHealthMetricCatalog.Metric;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GoogleHealthDataPointMapperTests {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Instant SYNCED = Instant.parse("2026-11-12T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-11-12");

    private static Metric metric(String key) {
        return GoogleHealthMetricCatalog.byKey(key).orElseThrow();
    }

    @Test
    void heartRateSamplesKeepExactTimesValuesOffsetsAndProvenance() {
        List<JsonNode> points = json("""
                [{"dataSource":{"recordingMethod":"PASSIVELY_MEASURED","platform":"FITBIT",
                   "device":{"formFactor":"FITNESS_BAND","displayName":"Charge 6"}},
                  "heartRate":{"sampleTime":{"physicalTime":"2026-11-12T08:15:30Z","utcOffset":"10800s"},
                               "beatsPerMinute":"72"}},
                 {"heartRate":{"sampleTime":{"physicalTime":"2026-11-12T08:00:05Z","utcOffset":"10800s"},
                               "beatsPerMinute":"64"}}]
                """);

        var samples = GoogleHealthDataPointMapper.samples(metric("heart_rate_samples"), points, true);
        var buckets = GoogleHealthDataPointMapper.buckets("uid-1", metric("heart_rate_samples"), samples, SYNCED);

        assertThat(buckets).singleElement().satisfies(bucket -> {
            assertThat(bucket.documentId()).isEqualTo("uid-1_GOOGLE_HEALTH_heart-rate_2026111208");
            assertThat(bucket.bucketStart()).isEqualTo(Instant.parse("2026-11-12T08:00:00Z"));
            assertThat(bucket.bucketSize()).isEqualTo("PT1H");
            assertThat(bucket.offsetsSeconds()).containsExactly(5L, 930L);
            assertThat(bucket.values()).containsExactly(64.0, 72.0);
            assertThat(bucket.unit()).isEqualTo("bpm");
            assertThat(bucket.utcOffset()).isEqualTo("+03:00");
            assertThat(bucket.min()).isEqualTo(64.0);
            assertThat(bucket.max()).isEqualTo(72.0);
            assertThat(bucket.avg()).isEqualTo(68.0);
            assertThat(bucket.sum()).isNull();
            assertThat(bucket.origin()).isEqualTo("WEARABLE");
            assertThat(bucket.origins()).isNull();
            assertThat(bucket.provenance()).singleElement()
                    .satisfies(provenance -> assertThat(provenance.deviceDisplayName()).isEqualTo("Charge 6"));
        });
    }

    @Test
    void stepsIntervalsKeepDurationsAndAdditiveSum() {
        List<JsonNode> points = json("""
                [{"steps":{"interval":{"startTime":"2026-11-12T07:00:00Z","endTime":"2026-11-12T07:01:00Z",
                   "startUtcOffset":"10800s"},"count":"120"}},
                 {"steps":{"interval":{"startTime":"2026-11-12T07:01:00Z","endTime":"2026-11-12T07:02:00Z"},
                   "count":"0"}}]
                """);

        var buckets = GoogleHealthDataPointMapper.buckets("uid-1", metric("steps_samples"),
                GoogleHealthDataPointMapper.samples(metric("steps_samples"), points, true), SYNCED);

        assertThat(buckets).singleElement().satisfies(bucket -> {
            assertThat(bucket.bucketSize()).isEqualTo("P1D");
            assertThat(bucket.durationsSeconds()).containsExactly(60L, 60L);
            // A real zero from the API is kept; missing data is never invented.
            assertThat(bucket.values()).containsExactly(120.0, 0.0);
            assertThat(bucket.sum()).isEqualTo(120.0);
        });
    }

    @Test
    void manualAndPhoneDataAreNeverLabelledWearable() {
        List<JsonNode> points = json("""
                [{"dataSource":{"recordingMethod":"MANUAL"},
                  "bloodGlucose":{"sampleTime":{"physicalTime":"2026-11-12T06:00:00Z"},"bloodGlucoseMilligramsPerDeciliter":95}},
                 {"dataSource":{"recordingMethod":"PASSIVELY_MEASURED","device":{"formFactor":"PHONE"}},
                  "bloodGlucose":{"sampleTime":{"physicalTime":"2026-11-12T07:00:00Z"},"bloodGlucoseMilligramsPerDeciliter":101}}]
                """);

        var buckets = GoogleHealthDataPointMapper.buckets("uid-1", metric("glucose_samples"),
                GoogleHealthDataPointMapper.samples(metric("glucose_samples"), points, false), SYNCED);

        assertThat(buckets).singleElement().satisfies(bucket -> {
            assertThat(bucket.origin()).isEqualTo(HealthSampleBucketDocument.ORIGIN_MIXED);
            assertThat(bucket.origins()).containsExactly("MANUAL", "PHONE");
        });
    }

    @Test
    void overlappingDuplicatesAreCollapsedPreferringWearableAndPointsWithoutValuesSkipped() {
        List<JsonNode> points = json("""
                [{"dataSource":{"device":{"formFactor":"PHONE"}},
                  "heartRate":{"sampleTime":{"physicalTime":"2026-11-12T08:00:00Z"},"beatsPerMinute":"70"}},
                 {"dataSource":{"device":{"formFactor":"WATCH"}},
                  "heartRate":{"sampleTime":{"physicalTime":"2026-11-12T08:00:00Z"},"beatsPerMinute":"71"}},
                 {"heartRate":{"sampleTime":{"physicalTime":"2026-11-12T08:00:01Z"}}}]
                """);

        var samples = GoogleHealthDataPointMapper.samples(metric("heart_rate_samples"), points, false);

        assertThat(samples).singleElement().satisfies(sample -> {
            assertThat(sample.value()).isEqualTo(71.0);
            assertThat(sample.origin()).isEqualTo("WEARABLE");
        });
    }

    @Test
    void denseBucketsSplitIntoPartsUnderTheDocumentLimit() {
        List<JsonNode> points = new ArrayList<>();
        Instant start = Instant.parse("2026-11-12T08:00:00Z");
        for (int second = 0; second < 3600; second++) {
            points.add(JSON.createObjectNode().set("heartRate", JSON.createObjectNode()
                    .put("beatsPerMinute", "70")
                    .set("sampleTime", JSON.createObjectNode().put("physicalTime", start.plusSeconds(second).toString()))));
            points.add(JSON.createObjectNode().set("heartRate", JSON.createObjectNode()
                    .put("beatsPerMinute", "71")
                    .set("sampleTime", JSON.createObjectNode()
                            .put("physicalTime", start.plusSeconds(second).plusMillis(500).toString()))));
        }

        var buckets = GoogleHealthDataPointMapper.buckets("uid-1", metric("heart_rate_samples"),
                GoogleHealthDataPointMapper.samples(metric("heart_rate_samples"), points, true), SYNCED);

        // Same-second samples collapse (second resolution), leaving 3600 points in one part.
        assertThat(buckets).hasSize(1);
        assertThat(buckets.get(0).pointCount()).isEqualTo(3600);

        List<JsonNode> sparse = new ArrayList<>();
        Instant day = Instant.parse("2026-11-12T00:00:00Z");
        for (int i = 0; i < 4500; i++) {
            sparse.add(JSON.createObjectNode().set("heartRateVariability", JSON.createObjectNode()
                    .put("rootMeanSquareOfSuccessiveDifferencesMilliseconds", 40.5)
                    .set("sampleTime", JSON.createObjectNode().put("physicalTime", day.plusSeconds(i * 19L).toString()))));
        }
        var parts = GoogleHealthDataPointMapper.buckets("uid-1", metric("hrv_samples"),
                GoogleHealthDataPointMapper.samples(metric("hrv_samples"), sparse, true), SYNCED);
        assertThat(parts).hasSize(2);
        assertThat(parts.get(0).pointCount()).isEqualTo(HealthSampleBucketDocument.MAX_POINTS);
        assertThat(parts.get(1).documentId()).endsWith("_p2");
    }

    @Test
    void dailyRecordsUseCivilDateAndKeepExtraValues() {
        List<JsonNode> points = json("""
                [{"dailyOxygenSaturation":{"date":{"year":2026,"month":11,"day":11},
                   "averagePercentage":96.5,"lowerBoundPercentage":94,"upperBoundPercentage":98}}]
                """);

        var documents = GoogleHealthDataPointMapper.dailyRecords("uid-1", metric("spo2"), points, true, TODAY, SYNCED);

        assertThat(documents).singleElement().satisfies(document -> {
            assertThat(document.documentId()).isEqualTo("uid-1_GOOGLE_HEALTH_spo2_2026-11-11");
            assertThat(document.date()).isEqualTo(LocalDate.parse("2026-11-11"));
            assertThat(document.value()).isEqualTo(96.5);
            assertThat(document.values()).containsEntry("lower", 94.0).containsEntry("upper", 98.0);
            assertThat(document.isFinal()).isFalse();
        });
    }

    @Test
    void rollupsSkipUnsetDaysInsteadOfStoringZero() {
        List<JsonNode> points = json("""
                [{"civilStartTime":{"date":{"year":2026,"month":11,"day":10}},"steps":{"countSum":"8421"}},
                 {"civilStartTime":{"date":{"year":2026,"month":11,"day":11}}},
                 {"civilStartTime":{"date":{"year":2026,"month":11,"day":1}},"distance":{"millimetersSum":"5230000"}}]
                """);

        var steps = GoogleHealthDataPointMapper.dailyRollups("uid-1", metric("steps"), points, true, TODAY, SYNCED);
        var distance = GoogleHealthDataPointMapper.dailyRollups("uid-1", metric("distance"), points, true, TODAY, SYNCED);

        assertThat(steps).singleElement().satisfies(document -> {
            assertThat(document.value()).isEqualTo(8421.0);
            assertThat(document.origin()).isEqualTo("WEARABLE");
        });
        assertThat(distance).singleElement().satisfies(document -> {
            assertThat(document.value()).isEqualTo(5230.0);
            assertThat(document.unit()).isEqualTo("m");
            assertThat(document.isFinal()).isTrue();
        });
    }

    @Test
    void weightKeepsLatestMeasurementPerDayInKilograms() {
        List<JsonNode> points = json("""
                [{"dataSource":{"recordingMethod":"MANUAL"},
                  "weight":{"sampleTime":{"physicalTime":"2026-11-11T05:00:00Z","civilTime":{"date":{"year":2026,"month":11,"day":11}}},
                   "weightGrams":81200}},
                 {"weight":{"sampleTime":{"physicalTime":"2026-11-11T20:00:00Z","civilTime":{"date":{"year":2026,"month":11,"day":11}}},
                   "weightGrams":80900}}]
                """);

        var documents = GoogleHealthDataPointMapper.dailyLatest("uid-1", metric("weight"), points, TODAY, SYNCED);

        assertThat(documents).singleElement().satisfies(document -> {
            assertThat(document.value()).isEqualTo(80.9);
            assertThat(document.unit()).isEqualTo("kg");
        });
    }

    @Test
    void sleepSessionsKeepStagesSummaryAndStableId() {
        List<JsonNode> points = json("""
                [{"dataPointName":"users/me/dataTypes/sleep/dataPoints/abc123",
                  "dataSource":{"platform":"FITBIT","device":{"formFactor":"WATCH"}},
                  "sleep":{"interval":{"startTime":"2026-11-11T21:00:00Z","endTime":"2026-11-12T05:00:00Z","startUtcOffset":"10800s"},
                   "type":"STAGES","metadata":{"mainSleep":true,"nap":false},
                   "summary":{"minutesAsleep":"430","minutesAwake":"50",
                     "stagesSummary":[{"type":"DEEP","minutes":"80"},{"type":"REM","minutes":"95"}]},
                   "stages":[{"type":"LIGHT","startTime":"2026-11-11T21:10:00Z","endTime":"2026-11-11T22:00:00Z"}]}}]
                """);

        var sessions = GoogleHealthDataPointMapper.sleepSessions("uid-1", points, SYNCED);

        assertThat(sessions).singleElement().satisfies(session -> {
            assertThat(session.documentId()).isEqualTo("uid-1_GOOGLE_HEALTH_SLEEP_abc123");
            assertThat(session.durationMinutes()).isEqualTo(480.0);
            assertThat(session.summary()).containsEntry("minutesAsleep", 430.0)
                    .containsEntry("stage_deep_minutes", 80.0)
                    .containsEntry("stage_rem_minutes", 95.0);
            assertThat(session.labels()).containsEntry("mainSleep", "true").containsEntry("sleepType", "STAGES");
            assertThat(session.stages()).singleElement().satisfies(stage -> {
                assertThat(stage.startOffsetSeconds()).isEqualTo(600);
                assertThat(stage.durationSeconds()).isEqualTo(3000);
            });
            assertThat(session.origin()).isEqualTo("WEARABLE");
        });
    }

    @Test
    void exerciseSummaryConvertsUnits() {
        List<JsonNode> points = json("""
                [{"exercise":{"interval":{"startTime":"2026-11-12T06:00:00Z","endTime":"2026-11-12T06:45:00Z"},
                   "exerciseType":"RUNNING","activeDuration":"2400s",
                   "metricsSummary":{"caloriesKcal":410.5,"distanceMillimeters":6200000,"steps":"6900",
                     "averageHeartRateBeatsPerMinute":"148"}}}]
                """);

        var sessions = GoogleHealthDataPointMapper.exerciseSessions("uid-1", points, SYNCED);

        assertThat(sessions).singleElement().satisfies(session -> {
            assertThat(session.documentId()).isEqualTo("uid-1_GOOGLE_HEALTH_EXERCISE_" + Instant.parse(
                    "2026-11-12T06:00:00Z").getEpochSecond());
            assertThat(session.summary()).containsEntry("distanceMeters", 6200.0)
                    .containsEntry("avgHeartRate", 148.0)
                    .containsEntry("activeMinutes", 40.0);
            assertThat(session.labels()).containsEntry("exerciseType", "RUNNING");
        });
    }

    private static List<JsonNode> json(String array) {
        try {
            List<JsonNode> nodes = new ArrayList<>();
            JSON.readTree(array).forEach(nodes::add);
            return nodes;
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
