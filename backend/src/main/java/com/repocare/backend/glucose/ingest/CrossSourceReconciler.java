package com.repocare.backend.glucose.ingest;

import com.repocare.backend.glucose.model.CanonicalRecord;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.TreatmentEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Read-time reconciliation of records from DIFFERENT sources (for example Nightscout and a CareLink CSV covering the
 * same days). Stored data is never changed: each source keeps its own records and provenance. This only decides,
 * deterministically, which values analytics may count, so one real measurement or dose is counted once.
 *
 * <p>Matching works on FACTS: a glucose value, an insulin amount, or a carbohydrate amount. A treatment contributes
 * its insulin and its carbohydrates as separate facts, because sources split them differently (a Nightscout meal bolus
 * may carry both; a CSV export may list the bolus and the carbohydrate entry as two rows).
 *
 * <ul>
 *   <li>Only facts of the same kind (and, for glucose, the same measurement type: CGM with CGM, meter with meter),
 *       from different sources, both counted within their own source, and within the
 *       time tolerance are candidates. Facts of one source are never paired with each other.</li>
 *   <li>Pairing is one-to-one: each fact joins at most one pair. Equal amounts pair first, then the smallest time gap,
 *       so two distinct equal doses present in both sources stay two doses.</li>
 *   <li>{@link Match#SAME_ACROSS_SOURCES} (equal amounts): one fact, counted once, in the preferred source.</li>
 *   <li>{@link Match#AMBIGUOUS_ACROSS_SOURCES} (different amounts): it is unknown whether this is one dose reported
 *       twice or two doses. Neither is merged into the other and neither is counted in confirmed totals; both stay
 *       visible so analytics can report them as uncertain. Distinct events are therefore never collapsed.</li>
 * </ul>
 */
public final class CrossSourceReconciler {

    public enum Match {
        /** No counterpart in another source. */
        SINGLE_SOURCE,
        SAME_ACROSS_SOURCES,
        AMBIGUOUS_ACROSS_SOURCES
    }

    /** Outcome for one fact. {@code counted}: part of confirmed totals. {@code counterpart}: the paired record key. */
    public record Fact(Match match, boolean counted, String counterpart) {
    }

    public record ReconciledReading(GlucoseReading reading, Fact glucose) {
    }

    /** {@code insulin} / {@code carbs} are {@code null} when the event has no such amount. */
    public record ReconciledTreatment(TreatmentEvent event, Fact insulin, Fact carbs) {
    }

    /**
     * @param priority         providers in preference order (earlier wins a SAME pair)
     * @param glucoseTime      largest time difference for two readings to be one measurement
     * @param glucoseValueMgDl largest value difference for two readings to be equal
     * @param treatmentTime    largest time difference for two doses to be one dose
     * @param carbsGrams       largest carbohydrate difference for equal amounts
     * @param insulinUnits     largest insulin difference for equal amounts
     */
    public record Policy(List<GlucoseProvider> priority, Duration glucoseTime, double glucoseValueMgDl,
            Duration treatmentTime, double carbsGrams, double insulinUnits) {

        public static final Policy DEFAULT = new Policy(List.of(GlucoseProvider.NIGHTSCOUT,
                GlucoseProvider.CARELINK_CSV), Duration.ofSeconds(60), 1.0, Duration.ofSeconds(60), 0.5, 0.05);

        public Policy {
            priority = List.copyOf(priority);
        }
    }

    private final Policy policy;

    public CrossSourceReconciler(Policy policy) {
        this.policy = policy;
    }

    /** Chronological, one entry per reading. */
    public List<ReconciledReading> reconcileReadings(List<GlucoseReading> input) {
        List<GlucoseReading> readings = chronological(input);
        // A meter value is never paired with a CGM value: they are different measurements of different things.
        Map<Integer, Fact> facts = match(readings, reading -> true, GlucoseReading::valueMgDl, policy.glucoseTime(),
                policy.glucoseValueMgDl(), (a, b) -> a.measurementType() == b.measurementType());
        List<ReconciledReading> result = new ArrayList<>(readings.size());
        for (int i = 0; i < readings.size(); i++) {
            result.add(new ReconciledReading(readings.get(i), facts.get(i)));
        }
        return result;
    }

    /** Chronological, one entry per event, with insulin and carbohydrates reconciled independently. */
    public List<ReconciledTreatment> reconcileTreatments(List<TreatmentEvent> input) {
        List<TreatmentEvent> events = chronological(input);
        Map<Integer, Fact> insulin = match(events, event -> event.insulinUnits() != null, TreatmentEvent::insulinUnits,
                policy.treatmentTime(), policy.insulinUnits(), (a, b) -> true);
        Map<Integer, Fact> carbs = match(events, event -> event.carbsGrams() != null, TreatmentEvent::carbsGrams,
                policy.treatmentTime(), policy.carbsGrams(), (a, b) -> true);
        List<ReconciledTreatment> result = new ArrayList<>(events.size());
        for (int i = 0; i < events.size(); i++) {
            result.add(new ReconciledTreatment(events.get(i), insulin.get(i), carbs.get(i)));
        }
        return result;
    }

    private record Candidate(int a, int b, boolean equal, long gapMillis) {
    }

    /** One {@link Fact} per record that has the fact ({@code has}), keyed by position. */
    private <T extends CanonicalRecord<T>> Map<Integer, Fact> match(List<T> records, Predicate<T> has,
            Function<T, Double> amount, Duration tolerance, double amountTolerance, BiPredicate<T, T> comparable) {
        long toleranceMillis = tolerance.toMillis();
        List<Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            T a = records.get(i);
            if (!has.test(a) || !a.countable()) {
                continue;
            }
            for (int j = i + 1; j < records.size(); j++) {
                T b = records.get(j);
                long gap = Duration.between(a.time(), b.time()).toMillis();
                if (gap > toleranceMillis) {
                    break;
                }
                if (has.test(b) && b.countable() && !a.source().equals(b.source()) && comparable.test(a, b)) {
                    boolean equal = Math.abs(amount.apply(a) - amount.apply(b)) <= amountTolerance;
                    candidates.add(new Candidate(i, j, equal, gap));
                }
            }
        }
        // Strongest evidence first: equal amounts, then the smallest time gap, then position (deterministic).
        candidates.sort(Comparator.comparing((Candidate c) -> !c.equal())
                .thenComparingLong(Candidate::gapMillis)
                .thenComparingInt(Candidate::a)
                .thenComparingInt(Candidate::b));
        Map<Integer, Fact> facts = new HashMap<>();
        for (Candidate candidate : candidates) {
            if (facts.containsKey(candidate.a()) || facts.containsKey(candidate.b())) {
                continue;
            }
            T a = records.get(candidate.a());
            T b = records.get(candidate.b());
            if (candidate.equal()) {
                boolean aWins = preference().compare(a.source(), b.source()) <= 0;
                facts.put(candidate.a(), new Fact(Match.SAME_ACROSS_SOURCES, aWins, b.recordKey()));
                facts.put(candidate.b(), new Fact(Match.SAME_ACROSS_SOURCES, !aWins, a.recordKey()));
            } else {
                facts.put(candidate.a(), new Fact(Match.AMBIGUOUS_ACROSS_SOURCES, false, b.recordKey()));
                facts.put(candidate.b(), new Fact(Match.AMBIGUOUS_ACROSS_SOURCES, false, a.recordKey()));
            }
        }
        for (int i = 0; i < records.size(); i++) {
            if (has.test(records.get(i))) {
                facts.putIfAbsent(i, new Fact(Match.SINGLE_SOURCE, records.get(i).countable(), null));
            }
        }
        return facts;
    }

    private static <T extends CanonicalRecord<T>> List<T> chronological(List<T> input) {
        List<T> records = new ArrayList<>(input);
        records.sort(Comparator.<T, Instant>comparing(CanonicalRecord::time)
                .thenComparing(record -> record.source().key())
                .thenComparing(CanonicalRecord::recordKey));
        return records;
    }

    /** Preferred first: provider priority, then connection id, so ties are deterministic. */
    private Comparator<GlucoseSource> preference() {
        return Comparator.<GlucoseSource>comparingInt(source -> {
            int index = policy.priority().indexOf(source.provider());
            return index < 0 ? policy.priority().size() : index;
        }).thenComparing(GlucoseSource::connectionId);
    }
}
