package com.repocare.backend.sensor.medtronic;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.HealthSampleBucketDocument.LatestTrend;
import com.repocare.backend.firebase.repository.HealthSampleMerge;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkReading;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MedtronicGlucoseMapperTests {

    private static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");

    private static CareLinkReading reading(Instant at, int sgv, String direction) {
        return new CareLinkReading("medtronic_carelink", sgv, direction, at, "sg-" + at.toEpochMilli());
    }

    private static MedtronicGlucoseMapper.Mapped map(List<CareLinkReading> readings) {
        return MedtronicGlucoseMapper.map("uid-1", readings, "NGP_BLE", NOW, NOW);
    }

    @Test
    void validReadingsBecomeOneMergePerUtcDay() {
        MedtronicGlucoseMapper.Mapped mapped = map(List.of(
                reading(NOW.minusSeconds(300), 120, "Flat"),
                reading(NOW.minusSeconds(600), 118, null)));

        assertThat(mapped.accepted()).isEqualTo(2);
        assertThat(mapped.rejected()).isZero();
        assertThat(mapped.newest()).isEqualTo(NOW.minusSeconds(300));
        HealthSampleMerge merge = mapped.merges().get(0);
        assertThat(merge.documentId()).isEqualTo("uid-1_MEDTRONIC_blood-glucose_2026112100");
        assertThat(merge.source()).isEqualTo("MEDTRONIC");
        assertThat(merge.dataType()).isEqualTo("blood-glucose");
        assertThat(merge.unit()).isEqualTo("mg/dL");
        assertThat(merge.origin()).isEqualTo("WEARABLE");
        assertThat(merge.bucketStart()).isEqualTo(Instant.parse("2026-11-21T00:00:00Z"));
        assertThat(merge.bucketEnd()).isEqualTo(Instant.parse("2026-11-22T00:00:00Z"));
        assertThat(merge.additive()).isFalse();
        assertThat(merge.provenance().platform()).isEqualTo("MEDTRONIC_CARELINK");
        assertThat(merge.provenance().deviceDisplayName()).isEqualTo("NGP_BLE");
        assertThat(merge.provenance().recordingMethod()).isEqualTo("CGM");
        assertThat(merge.points()).extracting(HealthSampleMerge.Point::value).containsExactlyInAnyOrder(120.0, 118.0);
    }

    @Test
    void aWindowAcrossUtcMidnightSplitsIntoTwoBuckets() {
        Instant justAfterMidnight = Instant.parse("2026-11-21T00:02:00Z");
        MedtronicGlucoseMapper.Mapped mapped = MedtronicGlucoseMapper.map("uid-1", List.of(
                reading(justAfterMidnight, 110, "SingleUp"),
                reading(Instant.parse("2026-11-20T23:57:00Z"), 105, null)), null, Instant.parse("2026-11-21T00:05:00Z"),
                NOW);

        assertThat(mapped.merges()).extracting(HealthSampleMerge::documentId).containsExactly(
                "uid-1_MEDTRONIC_blood-glucose_2026112000", "uid-1_MEDTRONIC_blood-glucose_2026112100");
        assertThat(mapped.merges().get(0).latestTrend()).isNull();
        assertThat(mapped.merges().get(1).latestTrend()).isEqualTo(new LatestTrend(justAfterMidnight, "SingleUp"));
    }

    @Test
    void onlyTheNewestReadingCarriesTheTrendAndUnknownDirectionsAreDropped() {
        MedtronicGlucoseMapper.Mapped mapped = map(List.of(
                reading(NOW.minusSeconds(300), 120, "ForwardSlash"),
                reading(NOW.minusSeconds(600), 118, "Flat")));

        assertThat(mapped.merges().get(0).latestTrend()).as("newest direction is unknown -> no trend").isNull();
    }

    @Test
    void invalidReadingsAreRejectedNeverRepaired() {
        List<CareLinkReading> readings = new ArrayList<>(List.of(
                reading(NOW.minusSeconds(300), 19, null),                                 // below plausible range
                reading(NOW.minusSeconds(360), 601, null),                                // above plausible range
                reading(NOW.plus(Duration.ofMinutes(11)), 120, null),                     // future
                reading(NOW.minus(Duration.ofDays(31)), 120, null),                       // implausibly old
                new CareLinkReading("other_source", 120, null, NOW.minusSeconds(420), "x"),// wrong source
                new CareLinkReading("medtronic_carelink", 120, null, null, "x"),          // no timestamp
                reading(NOW.minusSeconds(480), 140, null)));                              // valid
        readings.add(null);

        MedtronicGlucoseMapper.Mapped mapped = map(readings);

        assertThat(mapped.received()).isEqualTo(8);
        assertThat(mapped.rejected()).isEqualTo(7);
        assertThat(mapped.accepted()).isEqualTo(1);
        assertThat(mapped.merges().get(0).points()).singleElement()
                .satisfies(point -> assertThat(point.value()).isEqualTo(140.0));
    }

    @Test
    void boundaryValuesAreKeptAsReported() {
        MedtronicGlucoseMapper.Mapped mapped = map(List.of(
                reading(NOW.minusSeconds(300), 20, null), reading(NOW.minusSeconds(600), 600, null),
                reading(NOW.plus(Duration.ofMinutes(10)), 100, null)));

        assertThat(mapped.accepted()).isEqualTo(3);
    }

    @Test
    void duplicateTimestampsCollapseToOneReadingAndSubSecondsAreTruncated() {
        Instant at = Instant.parse("2026-11-21T09:55:00.400Z");
        MedtronicGlucoseMapper.Mapped mapped = map(List.of(reading(at, 120, null), reading(at.plusMillis(300), 121, null)));

        assertThat(mapped.accepted()).isEqualTo(1);
        assertThat(mapped.merges().get(0).points()).singleElement().satisfies(point -> {
            assertThat(point.time()).isEqualTo(Instant.parse("2026-11-21T09:55:00Z"));
            assertThat(point.value()).isEqualTo(120.0);
        });
    }

    @Test
    void anEmptyOrNullResponseProducesNoMerge() {
        assertThat(map(List.of()).merges()).isEmpty();
        assertThat(MedtronicGlucoseMapper.map("uid-1", null, null, NOW, NOW).merges()).isEmpty();
    }

    @Test
    void anUnsafeDeviceFamilyIsNotStoredAsProvenance() {
        MedtronicGlucoseMapper.Mapped mapped = MedtronicGlucoseMapper.map("uid-1",
                List.of(reading(NOW.minusSeconds(300), 120, null)), "<script>alert(1)</script>", NOW, NOW);

        assertThat(mapped.merges().get(0).provenance().deviceDisplayName()).isNull();
    }
}
