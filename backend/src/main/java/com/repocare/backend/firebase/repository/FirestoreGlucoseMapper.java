package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toDouble;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toMapList;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;
import static com.repocare.backend.firebase.repository.FirestoreValues.timestamp;
import static com.repocare.backend.firebase.repository.FirestoreValues.toLong;
import static com.repocare.backend.firebase.repository.FirestoreValues.toMap;
import static com.repocare.backend.firebase.repository.FirestoreValues.toStringList;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.firebase.document.GlucoseSourceDocument.CollectionState;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.IngestionStatus;
import com.repocare.backend.glucose.ingest.RunSummary;
import com.repocare.backend.glucose.model.BolusInitiation;
import com.repocare.backend.glucose.model.CanonicalRecord;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.GlucoseTrend;
import com.repocare.backend.glucose.model.IdentityBasis;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.QualityFlag;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.model.TreatmentType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Firestore maps for the canonical glucose collections. Absent amounts are omitted, never written as 0, so missing
 * and zero stay distinct after a round trip. Stored entries that cannot be read back (unknown enum values, missing
 * required fields) are skipped rather than guessed.
 */
final class FirestoreGlucoseMapper {

    /** Array field of {@code {uid}_{recordKey}} tokens; queried with {@code array-contains-any}. */
    static final String RECORD_KEY_TOKENS = "recordKeyTokens";

    private FirestoreGlucoseMapper() {
    }

    /** The uid prefix keeps lookups inside one user's documents, without a composite index. */
    static String token(String uid, String recordKey) {
        return uid + "_" + recordKey;
    }

    /** Bytes one record adds to a bucket document: its map in {@code records} plus its lookup token. */
    static <T extends CanonicalRecord<T>> long recordBytes(String uid, T record,
            java.util.function.Function<T, Map<String, Object>> map) {
        return FirestoreDocumentSizes.value(map.apply(record)) + FirestoreDocumentSizes.value(token(uid,
                record.recordKey()));
    }

    // ---- buckets ----------------------------------------------------------------------------------------------

    static <T extends CanonicalRecord<T>> Map<String, Object> bucketData(String uid, GlucoseSource source,
            Instant bucketStart, List<T> records, Instant now, java.util.function.Function<T, Map<String, Object>> map) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", uid);
        data.put("provider", source.provider().name());
        data.put("connectionId", source.connectionId());
        data.put("bucketStart", timestamp(bucketStart));
        data.put("bucketEnd", timestamp(bucketStart.plus(GlucoseBuckets.SIZE)));
        data.put("bucketSize", GlucoseBuckets.SIZE_LABEL);
        data.put("recordCount", (long) records.size());
        data.put("countableCount", records.stream().filter(CanonicalRecord::countable).count());
        data.put("records", records.stream().map(map).toList());
        // Indexed lookup of where a source-id record is ACTIVE, so a revision that moves it to another bucket can
        // find and supersede the old copy. History (superseded) and fingerprinted records are not listed.
        data.put(RECORD_KEY_TOKENS, records.stream()
                .filter(record -> record.identityBasis() == IdentityBasis.SOURCE_RECORD_ID && !record.isSuperseded())
                .map(record -> token(uid, record.recordKey()))
                .toList());
        data.put("updatedAt", timestamp(now));
        data.put("schemaVersion", (long) com.repocare.backend.firebase.document.CanonicalBucketDocument.SCHEMA_VERSION);
        return data;
    }

    /** True when the stored bucket belongs to exactly this user and source. */
    static boolean ownedBy(Map<String, Object> data, String uid, GlucoseSource source) {
        return uid.equals(data.get("uid"))
                && source.provider().name().equals(data.get("provider"))
                && source.connectionId().equals(data.get("connectionId"));
    }

    // ---- readings ---------------------------------------------------------------------------------------------

    static Map<String, Object> readingData(GlucoseReading reading) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("key", reading.recordKey());
        putIfPresent(data, "sourceRecordId", reading.sourceRecordId());
        data.put("identity", reading.identityBasis().name());
        data.put("valueMgDl", reading.valueMgDl());
        data.put("originalValue", reading.originalValue());
        putIfPresent(data, "originalUnit", reading.originalUnit());
        data.put("measurementType", reading.measurementType().name());
        data.put("observedAt", timestamp(reading.observedAt()));
        putIfPresent(data, "originalTimestamp", reading.originalTimestamp());
        putIfPresent(data, "originalTimeZone", reading.originalTimeZone());
        putIfPresent(data, "trend", reading.trend() == null ? null : reading.trend().name());
        putIfPresent(data, "sourceTrend", reading.sourceTrend());
        putIfPresent(data, "sourceModifiedAt", timestamp(reading.sourceModifiedAt()));
        data.put("ingestedAt", timestamp(reading.ingestedAt()));
        putIfPresent(data, "revisedAt", timestamp(reading.revisedAt()));
        putIfPresent(data, "provenance", provenanceData(reading.provenance()));
        data.put("qualityFlags", flagNames(reading.qualityFlags()));
        data.put("countable", reading.countable());
        if (reading.conflict() != null) {
            Map<String, Object> conflict = new LinkedHashMap<>();
            conflict.put("detectedAt", timestamp(reading.conflict().detectedAt()));
            conflict.put("valueMgDl", reading.conflict().valueMgDl());
            conflict.put("observedAt", timestamp(reading.conflict().observedAt()));
            putIfPresent(conflict, "sourceModifiedAt", timestamp(reading.conflict().sourceModifiedAt()));
            data.put("conflict", conflict);
        }
        return data;
    }

    static List<GlucoseReading> readings(Map<String, Object> bucket, GlucoseSource source) {
        List<GlucoseReading> readings = new ArrayList<>();
        for (Map<String, Object> data : toMapList(bucket.get("records"))) {
            String key = toStringValue(data.get("key"));
            IdentityBasis identity = enumValue(IdentityBasis.class, data.get("identity"));
            MeasurementType type = enumValue(MeasurementType.class, data.get("measurementType"));
            Double value = toDouble(data.get("valueMgDl"));
            Double original = toDouble(data.get("originalValue"));
            Instant observedAt = toInstant(data.get("observedAt"));
            Instant ingestedAt = toInstant(data.get("ingestedAt"));
            if (key == null || identity == null || type == null || value == null || original == null
                    || observedAt == null || ingestedAt == null) {
                continue;
            }
            Map<String, Object> rawConflict = toMap(data.get("conflict"));
            GlucoseReading.Conflict conflict = null;
            if (!rawConflict.isEmpty() && toDouble(rawConflict.get("valueMgDl")) != null) {
                conflict = new GlucoseReading.Conflict(toInstant(rawConflict.get("detectedAt")),
                        toDouble(rawConflict.get("valueMgDl")), toInstant(rawConflict.get("observedAt")),
                        toInstant(rawConflict.get("sourceModifiedAt")));
            }
            readings.add(new GlucoseReading(key, source, toStringValue(data.get("sourceRecordId")), identity, value,
                    original, toStringValue(data.get("originalUnit")), type, observedAt,
                    toStringValue(data.get("originalTimestamp")), toStringValue(data.get("originalTimeZone")),
                    enumValue(GlucoseTrend.class, data.get("trend")), toStringValue(data.get("sourceTrend")),
                    toInstant(data.get("sourceModifiedAt")), ingestedAt, toInstant(data.get("revisedAt")),
                    provenance(data.get("provenance")), flags(data.get("qualityFlags")), conflict));
        }
        return readings;
    }

    // ---- treatments -------------------------------------------------------------------------------------------

    static Map<String, Object> treatmentData(TreatmentEvent event) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("key", event.recordKey());
        putIfPresent(data, "sourceRecordId", event.sourceRecordId());
        data.put("identity", event.identityBasis().name());
        data.put("type", event.type().name());
        putIfPresent(data, "sourceEventType", event.sourceEventType());
        data.put("occurredAt", timestamp(event.occurredAt()));
        putIfPresent(data, "originalTimestamp", event.originalTimestamp());
        putIfPresent(data, "originalTimeZone", event.originalTimeZone());
        putIfPresent(data, "carbsGrams", event.carbsGrams());
        putIfPresent(data, "insulinUnits", event.insulinUnits());
        putIfPresent(data, "insulinMeasure", event.insulinMeasure() == null ? null : event.insulinMeasure().name());
        putIfPresent(data, "programmedInsulinUnits", event.programmedInsulinUnits());
        putIfPresent(data, "bolusInitiation", event.bolusInitiation() == null ? null : event.bolusInitiation().name());
        List<Map<String, Object>> evidence = new ArrayList<>();
        for (ClassificationEvidence item : event.classificationEvidence()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("field", item.field());
            entry.put("value", item.value());
            evidence.add(entry);
        }
        data.put("classificationEvidence", evidence);
        putIfPresent(data, "sourceModifiedAt", timestamp(event.sourceModifiedAt()));
        data.put("ingestedAt", timestamp(event.ingestedAt()));
        putIfPresent(data, "revisedAt", timestamp(event.revisedAt()));
        putIfPresent(data, "provenance", provenanceData(event.provenance()));
        data.put("qualityFlags", flagNames(event.qualityFlags()));
        data.put("countable", event.countable());
        if (event.conflict() != null) {
            Map<String, Object> conflict = new LinkedHashMap<>();
            conflict.put("detectedAt", timestamp(event.conflict().detectedAt()));
            conflict.put("type", event.conflict().type().name());
            conflict.put("occurredAt", timestamp(event.conflict().occurredAt()));
            putIfPresent(conflict, "carbsGrams", event.conflict().carbsGrams());
            putIfPresent(conflict, "insulinUnits", event.conflict().insulinUnits());
            putIfPresent(conflict, "sourceModifiedAt", timestamp(event.conflict().sourceModifiedAt()));
            data.put("conflict", conflict);
        }
        return data;
    }

    static List<TreatmentEvent> treatments(Map<String, Object> bucket, GlucoseSource source) {
        List<TreatmentEvent> events = new ArrayList<>();
        for (Map<String, Object> data : toMapList(bucket.get("records"))) {
            String key = toStringValue(data.get("key"));
            IdentityBasis identity = enumValue(IdentityBasis.class, data.get("identity"));
            TreatmentType type = enumValue(TreatmentType.class, data.get("type"));
            Instant occurredAt = toInstant(data.get("occurredAt"));
            Instant ingestedAt = toInstant(data.get("ingestedAt"));
            if (key == null || identity == null || type == null || occurredAt == null || ingestedAt == null) {
                continue;
            }
            List<ClassificationEvidence> evidence = new ArrayList<>();
            for (Map<String, Object> entry : toMapList(data.get("classificationEvidence"))) {
                String field = toStringValue(entry.get("field"));
                String value = toStringValue(entry.get("value"));
                if (field != null && value != null) {
                    evidence.add(new ClassificationEvidence(field, value));
                }
            }
            Map<String, Object> rawConflict = toMap(data.get("conflict"));
            TreatmentEvent.Conflict conflict = null;
            TreatmentType conflictType = enumValue(TreatmentType.class, rawConflict.get("type"));
            if (conflictType != null) {
                conflict = new TreatmentEvent.Conflict(toInstant(rawConflict.get("detectedAt")), conflictType,
                        toInstant(rawConflict.get("occurredAt")), toDouble(rawConflict.get("carbsGrams")),
                        toDouble(rawConflict.get("insulinUnits")), toInstant(rawConflict.get("sourceModifiedAt")));
            }
            events.add(new TreatmentEvent(key, source, toStringValue(data.get("sourceRecordId")), identity, type,
                    toStringValue(data.get("sourceEventType")), occurredAt,
                    toStringValue(data.get("originalTimestamp")), toStringValue(data.get("originalTimeZone")),
                    toDouble(data.get("carbsGrams")), toDouble(data.get("insulinUnits")),
                    enumValue(InsulinMeasure.class, data.get("insulinMeasure")),
                    toDouble(data.get("programmedInsulinUnits")),
                    enumValue(BolusInitiation.class, data.get("bolusInitiation")), evidence,
                    toInstant(data.get("sourceModifiedAt")), ingestedAt, toInstant(data.get("revisedAt")),
                    provenance(data.get("provenance")), flags(data.get("qualityFlags")), conflict));
        }
        return events;
    }

    // ---- sources ----------------------------------------------------------------------------------------------

    static Map<String, Object> sourceData(GlucoseSourceDocument document) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", document.uid());
        data.put("provider", document.source().provider().name());
        data.put("connectionId", document.source().connectionId());
        for (GlucoseCollection collection : GlucoseCollection.values()) {
            CollectionState state = document.collections().get(collection);
            if (state != null) {
                data.put(collection.field(), stateData(state));
            }
        }
        data.put("createdAt", timestamp(document.createdAt()));
        data.put("updatedAt", timestamp(document.updatedAt()));
        return data;
    }

    static GlucoseSourceDocument source(Map<String, Object> data) {
        GlucoseProvider provider = enumValue(GlucoseProvider.class, data.get("provider"));
        String connectionId = toStringValue(data.get("connectionId"));
        String uid = toStringValue(data.get("uid"));
        if (provider == null || connectionId == null || uid == null) {
            return null;
        }
        GlucoseSource source;
        try {
            source = new GlucoseSource(provider, connectionId);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        Map<GlucoseCollection, CollectionState> collections = new EnumMap<>(GlucoseCollection.class);
        for (GlucoseCollection collection : GlucoseCollection.values()) {
            Map<String, Object> state = toMap(data.get(collection.field()));
            if (!state.isEmpty()) {
                collections.put(collection, state(state));
            }
        }
        return new GlucoseSourceDocument(uid, source, collections, toInstant(data.get("createdAt")),
                toInstant(data.get("updatedAt")));
    }

    private static Map<String, Object> stateData(CollectionState state) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("watermark", timestamp(state.watermark()));
        data.put("checkpointVersion", state.checkpointVersion());
        data.put("checkpointUpdatedAt", timestamp(state.checkpointUpdatedAt()));
        data.put("coverageFrom", timestamp(state.coverageFrom()));
        data.put("coverageTo", timestamp(state.coverageTo()));
        data.put("lastSuccessAt", timestamp(state.lastSuccessAt()));
        RunSummary run = state.lastRun();
        if (run != null) {
            Map<String, Object> last = new LinkedHashMap<>();
            last.put("at", timestamp(run.at()));
            last.put("status", run.status().name());
            last.put("received", (long) run.received());
            last.put("accepted", (long) run.accepted());
            last.put("updated", (long) run.updated());
            last.put("duplicate", (long) run.duplicate());
            last.put("stale", (long) run.stale());
            last.put("conflicting", (long) run.conflicting());
            last.put("rejected", (long) run.rejected());
            last.put("failed", (long) run.failed());
            last.put("failedBuckets", (long) run.failedBuckets());
            Map<String, Object> reasons = new LinkedHashMap<>();
            run.rejectionReasons().forEach((reason, count) -> reasons.put(reason, (long) count));
            last.put("rejectionReasons", reasons);
            last.put("coverageFrom", timestamp(run.coverageFrom()));
            last.put("coverageTo", timestamp(run.coverageTo()));
            last.put("error", run.error());
            data.put("lastRun", last);
        }
        return data;
    }

    private static CollectionState state(Map<String, Object> data) {
        Map<String, Object> last = toMap(data.get("lastRun"));
        RunSummary run = null;
        IngestionStatus status = enumValue(IngestionStatus.class, last.get("status"));
        if (status != null) {
            Map<String, Integer> reasons = new LinkedHashMap<>();
            toMap(last.get("rejectionReasons")).forEach((reason, count) -> {
                if (count instanceof Number number) {
                    reasons.put(reason, number.intValue());
                }
            });
            run = new RunSummary(toInstant(last.get("at")), status, count(last, "received"), count(last, "accepted"),
                    count(last, "updated"), count(last, "duplicate"), count(last, "stale"),
                    count(last, "conflicting"), count(last, "rejected"), count(last, "failed"),
                    count(last, "failedBuckets"), reasons, toInstant(last.get("coverageFrom")),
                    toInstant(last.get("coverageTo")), toStringValue(last.get("error")));
        }
        Long version = toLong(data.get("checkpointVersion"));
        return new CollectionState(toInstant(data.get("watermark")), version == null ? 0 : version,
                toInstant(data.get("checkpointUpdatedAt")), toInstant(data.get("coverageFrom")),
                toInstant(data.get("coverageTo")), toInstant(data.get("lastSuccessAt")), run);
    }

    // ---- shared -----------------------------------------------------------------------------------------------

    private static int count(Map<String, Object> data, String field) {
        Long value = toLong(data.get(field));
        return value == null ? 0 : value.intValue();
    }

    private static Map<String, Object> provenanceData(DataProvenance provenance) {
        if (provenance == null) {
            return null;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        putIfPresent(data, "platform", provenance.platform());
        putIfPresent(data, "deviceDisplayName", provenance.deviceDisplayName());
        putIfPresent(data, "recordingMethod", provenance.recordingMethod());
        return data;
    }

    private static DataProvenance provenance(Object value) {
        Map<String, Object> data = toMap(value);
        if (data.isEmpty()) {
            return null;
        }
        return new DataProvenance(toStringValue(data.get("platform")), toStringValue(data.get("deviceDisplayName")),
                toStringValue(data.get("recordingMethod")));
    }

    private static List<String> flagNames(Set<QualityFlag> flags) {
        return flags.stream().sorted().map(Enum::name).toList();
    }

    private static Set<QualityFlag> flags(Object value) {
        Set<QualityFlag> flags = EnumSet.noneOf(QualityFlag.class);
        for (String name : toStringList(value)) {
            QualityFlag flag = enumValue(QualityFlag.class, name);
            if (flag != null) {
                flags.add(flag);
            }
        }
        return flags;
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, Object value) {
        if (!(value instanceof String name)) {
            return null;
        }
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    private static void putIfPresent(Map<String, Object> data, String field, Object value) {
        if (value != null) {
            data.put(field, value);
        }
    }
}
