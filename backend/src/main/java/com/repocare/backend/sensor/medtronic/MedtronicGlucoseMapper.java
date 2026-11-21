package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.document.HealthSampleBucketDocument.LatestTrend;
import com.repocare.backend.firebase.repository.HealthSampleMerge;
import com.repocare.backend.sensor.medtronic.bridge.CareLinkReading;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Validates bridge readings and groups them into {@code healthSamples} merges.
 *
 * <p>Values are stored exactly as CareLink reported them (whole mg/dL): never clamped, rounded, interpolated or
 * filled. A reading that fails validation is dropped and counted, never "repaired". Buckets follow the Google Health
 * convention for {@code blood-glucose} (UTC day buckets, same document-id format, {@code source} in the id), so the
 * two providers' glucose can never share or overwrite a document.
 */
final class MedtronicGlucoseMapper {

    static final String SOURCE = MedtronicSessionCodec.PROVIDER;
    static final String DATA_TYPE = "blood-glucose";
    static final String UNIT = "mg/dL";
    /** A CGM worn on the body; one of HealthDataReadService.ORIGINS. */
    static final String ORIGIN = "WEARABLE";
    static final String BUCKET_SIZE = "P1D";
    static final Duration BUCKET = Duration.ofDays(1);
    static final String BRIDGE_SOURCE = "medtronic_carelink";
    /** Medtronic sensors report 40–400 mg/dL; anything outside this wider band is not a real reading. */
    static final double MIN_MG_DL = 20;
    static final double MAX_MG_DL = 600;
    static final Duration MAX_FUTURE_SKEW = Duration.ofMinutes(10);
    /** CareLink serves ~24 h; a much older timestamp means a corrupted or misparsed time. */
    static final Duration MAX_AGE = Duration.ofDays(30);
    static final Set<String> DIRECTIONS = Set.of("TripleUp", "DoubleUp", "SingleUp", "FortyFiveUp", "Flat",
            "FortyFiveDown", "SingleDown", "DoubleDown", "TripleDown");
    static final String PROVENANCE_PLATFORM = "MEDTRONIC_CARELINK";
    static final String PROVENANCE_METHOD = "CGM";
    private static final Pattern DEVICE_FAMILY = Pattern.compile("[A-Za-z0-9_ .-]{1,40}");
    private static final DateTimeFormatter BUCKET_ID =
            DateTimeFormatter.ofPattern("yyyyMMddHH").withZone(ZoneOffset.UTC);

    private MedtronicGlucoseMapper() {
    }

    /** Validated readings grouped per bucket, plus what was dropped. */
    record Mapped(List<HealthSampleMerge> merges, int received, int accepted, int rejected, Instant newest) {
    }

    static Mapped map(String uid, List<CareLinkReading> readings, String deviceFamily, Instant now, Instant syncedAt) {
        int received = readings == null ? 0 : readings.size();
        int rejected = 0;
        // One reading per second; the first occurrence wins (the bridge sends newest first and never duplicates).
        Map<Long, CareLinkReading> unique = new LinkedHashMap<>();
        if (readings != null) {
            for (CareLinkReading reading : readings) {
                if (!isValid(reading, now)) {
                    rejected++;
                    continue;
                }
                unique.putIfAbsent(reading.recordedAt().getEpochSecond(), reading);
            }
        }
        if (unique.isEmpty()) {
            return new Mapped(List.of(), received, 0, rejected, null);
        }

        long newestSecond = unique.keySet().stream().mapToLong(Long::longValue).max().orElseThrow();
        Instant newest = Instant.ofEpochSecond(newestSecond);
        String newestDirection = direction(unique.get(newestSecond).direction());
        LatestTrend trend = newestDirection == null ? null : new LatestTrend(newest, newestDirection);
        DataProvenance provenance = new DataProvenance(PROVENANCE_PLATFORM, deviceFamily(deviceFamily),
                PROVENANCE_METHOD);

        TreeMap<Instant, List<HealthSampleMerge.Point>> byBucket = new TreeMap<>();
        unique.forEach((second, reading) -> {
            Instant time = Instant.ofEpochSecond(second);
            byBucket.computeIfAbsent(floor(time), ignored -> new ArrayList<>())
                    .add(new HealthSampleMerge.Point(time, reading.sgv()));
        });
        List<HealthSampleMerge> merges = new ArrayList<>();
        byBucket.forEach((bucketStart, points) -> merges.add(new HealthSampleMerge(
                bucketDocumentId(uid, bucketStart),
                uid,
                SOURCE,
                DATA_TYPE,
                UNIT,
                ORIGIN,
                bucketStart,
                bucketStart.plus(BUCKET),
                BUCKET_SIZE,
                points,
                false,
                provenance,
                bucketStart.equals(floor(newest)) ? trend : null,
                syncedAt)));
        return new Mapped(merges, received, unique.size(), rejected, newest);
    }

    static boolean isValid(CareLinkReading reading, Instant now) {
        if (reading == null || !BRIDGE_SOURCE.equals(reading.source()) || reading.recordedAt() == null) {
            return false;
        }
        double value = reading.sgv();
        if (!Double.isFinite(value) || value < MIN_MG_DL || value > MAX_MG_DL) {
            return false;
        }
        Instant time = reading.recordedAt();
        return !time.isAfter(now.plus(MAX_FUTURE_SKEW)) && !time.isBefore(now.minus(MAX_AGE));
    }

    /** Only directions CareLink actually uses; anything else is dropped, never guessed. */
    static String direction(String direction) {
        return direction != null && DIRECTIONS.contains(direction) ? direction : null;
    }

    private static String deviceFamily(String deviceFamily) {
        return deviceFamily != null && DEVICE_FAMILY.matcher(deviceFamily).matches() ? deviceFamily : null;
    }

    static Instant floor(Instant time) {
        long seconds = BUCKET.getSeconds();
        return Instant.ofEpochSecond(Math.floorDiv(time.getEpochSecond(), seconds) * seconds);
    }

    /** Same format as Google Health's bucket ids; the source segment keeps providers apart. */
    static String bucketDocumentId(String uid, Instant bucketStart) {
        return uid + "_" + SOURCE + "_" + DATA_TYPE + "_" + BUCKET_ID.format(bucketStart);
    }
}
