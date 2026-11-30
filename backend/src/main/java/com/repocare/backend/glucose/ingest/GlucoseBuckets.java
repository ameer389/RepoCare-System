package com.repocare.backend.glucose.ingest;

import com.repocare.backend.glucose.model.GlucoseSource;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Time buckets for canonical glucose storage: one Firestore document per user, source and 6-hour UTC window.
 *
 * <p>Six hours keeps a document small even for 1-minute CGMs (360 readings, roughly 150 KB) while a 30-day read is
 * only 120 documents. Bucket IDs are deterministic, so reads fetch exactly the documents of a range by ID.
 */
public final class GlucoseBuckets {

    public static final Duration SIZE = Duration.ofHours(6);
    public static final String SIZE_LABEL = "PT6H";
    /** Record-count cap per bucket document. */
    public static final int MAX_RECORDS = 1000;
    /**
     * Byte budget for the records of one bucket, measured with Firestore's size rules on exactly what is written.
     * New or growing records that would pass it are rejected ({@code BUCKET_CAPACITY}). The margin to
     * {@link #MAX_DOCUMENT_BYTES} covers bucket fields, recomputed flags and conflicts recorded on other buckets.
     */
    public static final long MAX_RECORD_BYTES = 850_000;
    /** Hard limit checked before every write; Firestore itself rejects documents over 1,048,576 bytes. */
    public static final long MAX_DOCUMENT_BYTES = 1_000_000;
    /** Longest range one read may cover: 368 bucket documents. */
    public static final Duration MAX_READ_RANGE = Duration.ofDays(92);

    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("yyyyMMddHH").withZone(ZoneOffset.UTC);

    private GlucoseBuckets() {
    }

    public static Instant start(Instant time) {
        long size = SIZE.getSeconds();
        return Instant.ofEpochSecond(Math.floorDiv(time.getEpochSecond(), size) * size);
    }

    public static boolean isBucketStart(Instant time) {
        return time != null && start(time).equals(time);
    }

    /** {@code {uid}_{PROVIDER}_{connectionId}_{yyyyMMddHH}} of the bucket start (UTC). */
    public static String documentId(String uid, GlucoseSource source, Instant bucketStart) {
        return uid + "_" + source.key() + "_" + ID_TIME.format(bucketStart);
    }

    /** Starts of every bucket overlapping {@code [from, to)}, oldest first. */
    public static List<Instant> startsOverlapping(Instant from, Instant to) {
        List<Instant> starts = new ArrayList<>();
        for (Instant start = start(from); start.isBefore(to); start = start.plus(SIZE)) {
            starts.add(start);
        }
        return starts;
    }

    /** Rejects inverted, empty or too-long ranges, so every read is bounded. */
    public static void checkReadRange(Instant from, Instant to) {
        if (from == null || to == null || !from.isBefore(to)) {
            throw new IllegalArgumentException("Range must be non-empty and ordered.");
        }
        if (Duration.between(from, to).compareTo(MAX_READ_RANGE) > 0) {
            throw new IllegalArgumentException("Range must be at most 92 days.");
        }
    }
}
