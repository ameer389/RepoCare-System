package com.repocare.backend.glucose.ingest;

import com.repocare.backend.glucose.model.CanonicalRecord;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.IdentityBasis;
import com.repocare.backend.glucose.model.QualityFlag;
import com.repocare.backend.glucose.model.TreatmentEvent;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * The idempotent merge of incoming canonical records into ONE target bucket, as a pure function (no Firestore). The
 * repository runs it inside one transaction that also holds every other bucket where an incoming record currently
 * has its active copy (a record whose time a source revision moved).
 *
 * <p>Per incoming record, against its ACTIVE copy wherever it lives:
 * <ul>
 *   <li>no active copy: added ({@link RecordOutcome#ACCEPTED}), unless the bucket is full;</li>
 *   <li>same content: {@link RecordOutcome#DUPLICATE} (a later source modification time is still remembered);</li>
 *   <li>different content with a strictly later source modification time: {@link RecordOutcome#UPDATED}. If the
 *       active copy is in another bucket, the revision becomes the active copy here and the old copy stays in its
 *       bucket, unchanged, marked {@link QualityFlag#SUPERSEDED_BY_REVISION} (revision history, never counted);</li>
 *   <li>an earlier modification time: {@link RecordOutcome#STALE}, ignored (out-of-order arrival);</li>
 *   <li>otherwise (equal or missing modification times): {@link RecordOutcome#CONFLICTING}. The active content is
 *       kept, the alternative is recorded beside it, and the record stops counting. Nothing is silently overwritten.</li>
 * </ul>
 * Afterwards bucket-derived flags are recomputed from all records of every changed bucket, so the result never
 * depends on arrival order.
 */
public final class BucketMerger {

    private static final Comparator<CanonicalRecord<?>> CHRONOLOGICAL =
            Comparator.<CanonicalRecord<?>, Instant>comparing(CanonicalRecord::time)
                    .thenComparing(CanonicalRecord::recordKey);

    private BucketMerger() {
    }

    /**
     * Size limits of one bucket document.
     *
     * @param maxRecords  record-count cap
     * @param maxBytes    storage-size budget for all records together
     * @param recordBytes storage size of one record as written
     */
    public record Limits<T>(int maxRecords, long maxBytes, ToLongFunction<T> recordBytes) {

        public static <T> Limits<T> count(int maxRecords) {
            return new Limits<>(maxRecords, Long.MAX_VALUE, record -> 0L);
        }
    }

    /**
     * @param records       the target bucket after the merge, chronological
     * @param outcomes      one per incoming record, in input order (REJECTED only for a full bucket)
     * @param changed       whether the target bucket must be rewritten
     * @param changedOthers other buckets (by start) that must be rewritten, with their full new contents
     */
    public record Plan<T>(List<T> records, List<RecordOutcome> outcomes, boolean changed,
            Map<Instant, List<T>> changedOthers) {
    }

    public static Plan<GlucoseReading> mergeReadings(List<GlucoseReading> stored, List<GlucoseReading> incoming,
            Instant now, int capacity) {
        return mergeReadings(stored, Map.of(), incoming, now, Limits.count(capacity));
    }

    public static Plan<GlucoseReading> mergeReadings(List<GlucoseReading> stored,
            Map<Instant, List<GlucoseReading>> others, List<GlucoseReading> incoming, Instant now,
            Limits<GlucoseReading> limits) {
        return merge(stored, others, incoming, now, limits, BucketMerger::deriveReadingFlags);
    }

    public static Plan<TreatmentEvent> mergeTreatments(List<TreatmentEvent> stored, List<TreatmentEvent> incoming,
            Instant now, int capacity) {
        return mergeTreatments(stored, Map.of(), incoming, now, Limits.count(capacity));
    }

    public static Plan<TreatmentEvent> mergeTreatments(List<TreatmentEvent> stored,
            Map<Instant, List<TreatmentEvent>> others, List<TreatmentEvent> incoming, Instant now,
            Limits<TreatmentEvent> limits) {
        return merge(stored, others, incoming, now, limits, BucketMerger::deriveTreatmentFlags);
    }

    /** Keys of incoming source-id records with no active copy in the target: where else might they live? */
    public static <T extends CanonicalRecord<T>> List<String> keysToLocate(List<T> stored, List<T> incoming) {
        Set<String> active = new java.util.HashSet<>();
        for (T record : stored) {
            if (!record.isSuperseded()) {
                active.add(record.recordKey());
            }
        }
        List<String> keys = new ArrayList<>();
        for (T record : incoming) {
            if (record.identityBasis() == IdentityBasis.SOURCE_RECORD_ID && !active.contains(record.recordKey())
                    && !keys.contains(record.recordKey())) {
                keys.add(record.recordKey());
            }
        }
        return keys;
    }

    static <T extends CanonicalRecord<T>> Plan<T> merge(List<T> stored, Map<Instant, List<T>> others, List<T> incoming,
            Instant now, Limits<T> limits, Function<Collection<T>, List<T>> derive) {
        Map<String, T> target = new LinkedHashMap<>();
        for (T record : stored) {
            target.merge(record.recordKey(), record, BucketMerger::latest);
        }
        Map<Instant, Map<String, T>> otherBuckets = new TreeMap<>();
        Map<String, Instant> activeElsewhere = new LinkedHashMap<>();
        others.forEach((start, records) -> {
            Map<String, T> bucket = new LinkedHashMap<>();
            for (T record : records) {
                bucket.merge(record.recordKey(), record, BucketMerger::latest);
            }
            otherBuckets.put(start, bucket);
            bucket.values().forEach(record -> {
                T here = target.get(record.recordKey());
                if (!record.isSuperseded() && (here == null || here.isSuperseded())) {
                    activeElsewhere.put(record.recordKey(), start);
                }
            });
        });
        Budget<T> budget = new Budget<>(limits, target.values());
        List<RecordOutcome> outcomes = new ArrayList<>(incoming.size());
        Set<Instant> touched = new java.util.HashSet<>();
        for (T record : incoming) {
            String key = record.recordKey();
            T here = target.get(key);
            if (here != null && !here.isSuperseded()) {
                outcomes.add(mergeInPlace(target, here, record, now, budget));
                continue;
            }
            Instant elsewhere = activeElsewhere.get(key);
            if (elsewhere == null) {
                // New, or only history (a superseded copy) is left here: this record becomes the active copy.
                if (!budget.fits(here, record)) {
                    outcomes.add(RecordOutcome.REJECTED);
                    continue;
                }
                budget.replace(here, record);
                target.put(key, record);
                outcomes.add(RecordOutcome.ACCEPTED);
                continue;
            }
            Map<String, T> bucket = otherBuckets.get(elsewhere);
            T active = bucket.get(key);
            if (isLater(record.sourceModifiedAt(), active.sourceModifiedAt())) {
                T moved = active.revisedBy(record, now);
                if (!budget.fits(here, moved)) {
                    outcomes.add(RecordOutcome.REJECTED);
                    continue;
                }
                budget.replace(here, moved);
                target.put(key, moved);
                bucket.put(key, active.superseded());
                activeElsewhere.remove(key);
                touched.add(elsewhere);
                outcomes.add(RecordOutcome.UPDATED);
            } else if (isLater(active.sourceModifiedAt(), record.sourceModifiedAt())) {
                outcomes.add(RecordOutcome.STALE);
            } else {
                if (!active.alreadyRecordsConflict(record)) {
                    bucket.put(key, active.withConflict(record, now));
                    touched.add(elsewhere);
                }
                outcomes.add(RecordOutcome.CONFLICTING);
            }
        }
        List<T> merged = derive.apply(target.values());
        Map<Instant, List<T>> changedOthers = new TreeMap<>();
        for (Instant start : touched) {
            List<T> after = derive.apply(otherBuckets.get(start).values());
            if (!after.equals(sorted(others.get(start)))) {
                changedOthers.put(start, after);
            }
        }
        return new Plan<>(merged, outcomes, !merged.equals(sorted(stored)), changedOthers);
    }

    private static <T extends CanonicalRecord<T>> RecordOutcome mergeInPlace(Map<String, T> target, T current,
            T record, Instant now, Budget<T> budget) {
        T replacement;
        RecordOutcome outcome;
        if (current.sameContent(record)) {
            if (!isLater(record.sourceModifiedAt(), current.sourceModifiedAt())) {
                return RecordOutcome.DUPLICATE;
            }
            replacement = current.withSourceModifiedAt(record.sourceModifiedAt());
            outcome = RecordOutcome.DUPLICATE;
        } else if (isLater(record.sourceModifiedAt(), current.sourceModifiedAt())) {
            replacement = current.revisedBy(record, now);
            outcome = RecordOutcome.UPDATED;
        } else if (isLater(current.sourceModifiedAt(), record.sourceModifiedAt())) {
            return RecordOutcome.STALE;
        } else {
            if (current.alreadyRecordsConflict(record)) {
                return RecordOutcome.CONFLICTING;
            }
            replacement = current.withConflict(record, now);
            outcome = RecordOutcome.CONFLICTING;
        }
        if (!budget.fits(current, replacement)) {
            return RecordOutcome.REJECTED;
        }
        budget.replace(current, replacement);
        target.put(record.recordKey(), replacement);
        return outcome;
    }

    /** Running record count and size of the target bucket. */
    private static final class Budget<T> {

        private final Limits<T> limits;
        private int count;
        private long bytes;

        Budget(Limits<T> limits, Collection<T> records) {
            this.limits = limits;
            this.count = records.size();
            for (T record : records) {
                bytes += limits.recordBytes().applyAsLong(record);
            }
        }

        /** Whether replacing {@code previous} (or adding, when {@code null}) with {@code next} stays within limits. */
        boolean fits(T previous, T next) {
            int newCount = previous == null ? count + 1 : count;
            long newBytes = bytes - size(previous) + size(next);
            return newCount <= limits.maxRecords() && newBytes <= limits.maxBytes();
        }

        void replace(T previous, T next) {
            if (previous == null) {
                count++;
            }
            bytes = bytes - size(previous) + size(next);
        }

        private long size(T record) {
            return record == null ? 0 : limits.recordBytes().applyAsLong(record);
        }
    }

    /**
     * Glucose: records of one measurement type at the same second (excluding conflicts and superseded history)
     * describe one moment of one sensor. Equal values: only the lowest key counts
     * ({@link QualityFlag#POSSIBLE_DUPLICATE}). Different values: none counts
     * ({@link QualityFlag#CONFLICTING_VALUES_AT_SAME_TIME}).
     */
    public static List<GlucoseReading> deriveReadingFlags(Collection<GlucoseReading> records) {
        Map<String, List<GlucoseReading>> groups = new TreeMap<>();
        for (GlucoseReading reading : records) {
            if (inSameTimeGrouping(reading)) {
                groups.computeIfAbsent(second(reading.observedAt()) + "|" + reading.measurementType(),
                        key -> new ArrayList<>()).add(reading);
            }
        }
        Map<String, QualityFlag> derived = new LinkedHashMap<>();
        for (List<GlucoseReading> group : groups.values()) {
            if (group.size() < 2) {
                continue;
            }
            group.sort(Comparator.comparing(GlucoseReading::recordKey));
            boolean sameValue = group.stream().map(GlucoseReading::valueMgDl).distinct().count() == 1;
            for (int i = 0; i < group.size(); i++) {
                if (!sameValue) {
                    derived.put(group.get(i).recordKey(), QualityFlag.CONFLICTING_VALUES_AT_SAME_TIME);
                } else if (i > 0) {
                    derived.put(group.get(i).recordKey(), QualityFlag.POSSIBLE_DUPLICATE);
                }
            }
        }
        return applyDerived(records, derived);
    }

    /**
     * Treatments of one type at the same second (excluding conflicts and superseded history):
     * <ul>
     *   <li>records with their own source ids are distinct events and all count
     *       ({@link QualityFlag#SAME_TIME_DISTINCT_EVENT}): two equal boluses can both be real;</li>
     *   <li>fingerprinted records with identical content: only the lowest key counts
     *       ({@link QualityFlag#POSSIBLE_DUPLICATE}), so a repeated CSV row is never counted twice;</li>
     *   <li>fingerprinted records with different content: identity is unknown and none counts
     *       ({@link QualityFlag#AMBIGUOUS_IDENTITY}).</li>
     * </ul>
     */
    public static List<TreatmentEvent> deriveTreatmentFlags(Collection<TreatmentEvent> records) {
        Map<String, List<TreatmentEvent>> groups = new TreeMap<>();
        for (TreatmentEvent event : records) {
            if (inSameTimeGrouping(event)) {
                groups.computeIfAbsent(second(event.occurredAt()) + "|" + event.type(), key -> new ArrayList<>())
                        .add(event);
            }
        }
        Map<String, QualityFlag> derived = new LinkedHashMap<>();
        for (List<TreatmentEvent> group : groups.values()) {
            if (group.size() < 2) {
                continue;
            }
            group.sort(Comparator.comparing(TreatmentEvent::recordKey));
            List<TreatmentEvent> fingerprinted = new ArrayList<>();
            for (TreatmentEvent event : group) {
                if (event.identityBasis() == IdentityBasis.SOURCE_RECORD_ID) {
                    derived.put(event.recordKey(), QualityFlag.SAME_TIME_DISTINCT_EVENT);
                } else {
                    fingerprinted.add(event);
                }
            }
            if (fingerprinted.size() < 2) {
                continue;
            }
            boolean identical = fingerprinted.stream().allMatch(event -> event.sameContent(fingerprinted.get(0)));
            for (int i = 0; i < fingerprinted.size(); i++) {
                if (!identical) {
                    derived.put(fingerprinted.get(i).recordKey(), QualityFlag.AMBIGUOUS_IDENTITY);
                } else if (i > 0) {
                    derived.put(fingerprinted.get(i).recordKey(), QualityFlag.POSSIBLE_DUPLICATE);
                }
            }
        }
        return applyDerived(records, derived);
    }

    /**
     * One record per key across buckets: the active copy over superseded history, then the latest revision;
     * chronological. Used when reading a range.
     */
    public static <T extends CanonicalRecord<T>> List<T> latestPerKey(Collection<T> records) {
        Map<String, T> byKey = new LinkedHashMap<>();
        for (T record : records) {
            byKey.merge(record.recordKey(), record, BucketMerger::latest);
        }
        List<T> result = new ArrayList<>(byKey.values());
        result.sort(CHRONOLOGICAL);
        return result;
    }

    /** Conflicts, superseded history and records deleted at the source never make other records duplicates. */
    private static boolean inSameTimeGrouping(CanonicalRecord<?> record) {
        return record.qualityFlags().stream().noneMatch(QualityFlag.MERGE_STATE::contains)
                && !record.qualityFlags().contains(QualityFlag.DELETED_AT_SOURCE);
    }

    private static <T extends CanonicalRecord<T>> List<T> applyDerived(Collection<T> records,
            Map<String, QualityFlag> derived) {
        List<T> result = new ArrayList<>(records.size());
        for (T record : records) {
            Set<QualityFlag> flags = EnumSet.noneOf(QualityFlag.class);
            flags.addAll(record.qualityFlags());
            flags.removeAll(QualityFlag.DERIVED);
            QualityFlag flag = derived.get(record.recordKey());
            if (flag != null) {
                flags.add(flag);
            }
            result.add(flags.equals(record.qualityFlags()) ? record : record.withQualityFlags(flags));
        }
        result.sort(CHRONOLOGICAL);
        return result;
    }

    private static <T extends CanonicalRecord<T>> List<T> sorted(Collection<T> records) {
        List<T> copy = new ArrayList<>(records == null ? List.of() : records);
        copy.sort(CHRONOLOGICAL);
        return copy;
    }

    private static <T extends CanonicalRecord<T>> T latest(T a, T b) {
        if (a.isSuperseded() != b.isSuperseded()) {
            return a.isSuperseded() ? b : a;
        }
        if (isLater(b.sourceModifiedAt(), a.sourceModifiedAt())) {
            return b;
        }
        if (isLater(a.sourceModifiedAt(), b.sourceModifiedAt())) {
            return a;
        }
        return Objects.equals(a, b) || a.recordKey().compareTo(b.recordKey()) <= 0 ? a : b;
    }

    private static boolean isLater(Instant candidate, Instant reference) {
        return candidate != null && reference != null && candidate.isAfter(reference);
    }

    private static long second(Instant time) {
        return time.truncatedTo(ChronoUnit.SECONDS).getEpochSecond();
    }
}
