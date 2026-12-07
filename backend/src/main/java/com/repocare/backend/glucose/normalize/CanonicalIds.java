package com.repocare.backend.glucose.normalize;

import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentType;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;

/**
 * Deterministic canonical keys: the first 128 bits of SHA-256 over a versioned, labelled identity string, in hex.
 * The same source record always gets the same key, so re-ingestion is idempotent. Keys never include the user id
 * (documents are already owned by one user) or values that a source revision may change.
 *
 * <ul>
 *   <li>With a source id: {@code v1|kind|provider|connectionId|id|<sourceRecordId>}.</li>
 *   <li>Glucose without one: {@code v1|glucose|...|fp|<observedAt micros>|<measurementType>}. The value is NOT part of
 *       the key, so a changed value at the same time is detected as a conflict instead of a second reading.</li>
 *   <li>Treatment without one: {@code v1|treatment|...|fp|<occurredAt micros>|type|label|carbs|insulin|measure|n},
 *       where {@code n} numbers identical events at the same time in one batch (0, 1, ...). Two equal amounts at the
 *       same time can be distinct events; re-importing the same rows reproduces the same numbers.</li>
 * </ul>
 */
public final class CanonicalIds {

    private static final String VERSION = "v1";

    private CanonicalIds() {
    }

    public static String glucoseFromSourceId(GlucoseSource source, String sourceRecordId) {
        return hash(VERSION, "glucose", source.provider().name(), source.connectionId(), "id", sourceRecordId);
    }

    public static String glucoseFingerprint(GlucoseSource source, Instant observedAt, MeasurementType type) {
        return hash(VERSION, "glucose", source.provider().name(), source.connectionId(), "fp", micros(observedAt),
                type.name());
    }

    public static String treatmentFromSourceId(GlucoseSource source, String sourceRecordId) {
        return hash(VERSION, "treatment", source.provider().name(), source.connectionId(), "id", sourceRecordId);
    }

    /** The fingerprint without its ordinal: identical events at the same time share it. */
    static String treatmentFingerprintBase(GlucoseSource source, Instant occurredAt, TreatmentType type,
            String sourceEventType, Double carbsGrams, Double insulinUnits, InsulinMeasure measure) {
        return String.join("|", VERSION, "treatment", source.provider().name(), source.connectionId(), "fp",
                micros(occurredAt), type.name(), sourceEventType == null ? "" : sourceEventType, number(carbsGrams),
                number(insulinUnits), measure == null ? "" : measure.name());
    }

    static String treatmentFingerprint(String base, int ordinal) {
        return hash(base, Integer.toString(ordinal));
    }

    private static String micros(Instant instant) {
        return Long.toString(ChronoUnit.MICROS.between(Instant.EPOCH, instant));
    }

    private static String number(Double value) {
        return value == null ? "null" : BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static String hash(String... parts) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(String.join("|", parts).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by every JVM.", impossible);
        }
    }
}
