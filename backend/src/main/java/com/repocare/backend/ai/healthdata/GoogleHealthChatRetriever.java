package com.repocare.backend.ai.healthdata;

import com.repocare.backend.ai.healthdata.HealthChatPeriod.Range;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.HealthDataReadService;
import com.repocare.backend.sensor.dto.HealthDataResponses.DailyMetricResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.HealthSampleResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.HealthSampleSummaryResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.HealthSessionResponse;
import com.repocare.backend.sensor.dto.HealthDataResponses.SessionStageResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Reads already-synchronized Google Health data for chat through {@link HealthDataReadService} only (every query is
 * scoped by the caller's UID and bounded), and computes the numbers deterministically. It never calls Google, never
 * synchronizes and never writes. A missing reading stays missing: it is never counted as zero.
 */
public class GoogleHealthChatRetriever {

    static final String SOURCE = "GOOGLE_HEALTH";
    static final String HEART_RATE_DATA_TYPE = "heart-rate";
    /** Heart-rate samples are stored in hourly buckets (GoogleHealthMetricCatalog heart_rate_samples). */
    static final Duration HEART_RATE_BUCKET = Duration.ofHours(1);
    private static final Duration MAX_RAW_RANGE = Duration.ofHours(24);
    private static final Duration MAX_SUMMARY_CHUNK = Duration.ofDays(31);

    private final HealthDataReadService reads;
    private final ZoneId zone;

    public GoogleHealthChatRetriever(HealthDataReadService reads, ZoneId zone) {
        this.reads = reads;
        this.zone = zone;
    }

    // ---- daily metrics ----------------------------------------------------------------------------------------------

    public record DayValue(LocalDate date, double value) {
    }

    /** One stored value per local date; dates without a stored value are absent, never zero. */
    public record DailySeries(String metricKey, Range range, List<DayValue> days) {
        public int daysWithData() { return days.size(); }

        public Double total() { return days.isEmpty() ? null : days.stream().mapToDouble(DayValue::value).sum(); }

        public Double average() { return days.isEmpty() ? null : total() / days.size(); }

        public Double min() { return days.stream().map(DayValue::value).min(Double::compare).orElse(null); }

        public Double max() { return days.stream().map(DayValue::value).max(Double::compare).orElse(null); }
    }

    public DailySeries daily(AuthenticatedFirebasePrincipal principal, String metricKey, Range range) {
        var rows = reads.daily(principal, metricKey, range.start(), range.end(), SOURCE, null).metrics();
        Map<LocalDate, DailyMetricResponse> byDate = new TreeMap<>();
        for (DailyMetricResponse row : rows) {
            if (row == null || row.date() == null || !range.includes(row.date()) || !finite(row.value())) continue;
            // One value per date; a wearable record wins over another origin.
            byDate.merge(row.date(), row, (kept, other) -> !"WEARABLE".equals(kept.origin())
                    && "WEARABLE".equals(other.origin()) ? other : kept);
        }
        List<DayValue> days = byDate.values().stream().map(row -> new DayValue(row.date(), row.value())).toList();
        return new DailySeries(metricKey, range, days);
    }

    // ---- heart rate -------------------------------------------------------------------------------------------------

    /**
     * @param average            sample-weighted: the sum of every counted reading divided by their number
     * @param partialBuckets     edge buckets only partly inside the range, recomputed from their raw samples
     * @param unusableBuckets    buckets without a usable count and sum (left out, never guessed)
     */
    public record HeartRateSummary(Range range, long readings, Double average, Double min, Double max,
            int daysWithData, int partialBuckets, int unusableBuckets) {
    }

    public HeartRateSummary heartRate(AuthenticatedFirebasePrincipal principal, Range range) {
        Instant from = range.from(zone);
        Instant to = range.to(zone);
        Accumulator total = new Accumulator();
        int partial = 0;
        int unusable = 0;
        for (Instant chunkFrom = from; chunkFrom.isBefore(to); ) {
            Instant chunkTo = min(chunkFrom.plus(MAX_SUMMARY_CHUNK), to);
            var buckets = reads.samples(principal, HEART_RATE_DATA_TYPE, chunkFrom, chunkTo, SOURCE, null, "summary")
                    .summaries();
            Set<List<Instant>> edges = new LinkedHashSet<>();
            for (HealthSampleSummaryResponse bucket : buckets == null ? List.<HealthSampleSummaryResponse>of() : buckets) {
                if (bucket == null || bucket.start() == null || bucket.count() <= 0) continue;
                Instant start = bucket.start();
                Instant end = bucket.end() != null ? bucket.end() : start.plus(HEART_RATE_BUCKET);
                if (!end.isAfter(chunkFrom) || !start.isBefore(chunkTo)) continue;
                if (start.isBefore(chunkFrom) || end.isAfter(chunkTo)) {
                    edges.add(List.of(max(start, chunkFrom), min(end, chunkTo)));
                    continue;
                }
                Double sum = finite(bucket.sum()) ? bucket.sum()
                        : finite(bucket.avg()) ? bucket.avg() * bucket.count() : null;
                if (sum == null) {
                    unusable++;
                    continue;
                }
                total.add(bucket.count(), sum, bucket.min(), bucket.max(), date(start));
            }
            for (List<Instant> edge : edges) {
                if (Duration.between(edge.get(0), edge.get(1)).compareTo(MAX_RAW_RANGE) > 0
                        || !edge.get(0).isBefore(edge.get(1))) {
                    unusable++;
                    continue;
                }
                var raw = reads.samples(principal, HEART_RATE_DATA_TYPE, edge.get(0), edge.get(1), SOURCE, null, "raw")
                        .samples();
                for (HealthSampleResponse sample : raw == null ? List.<HealthSampleResponse>of() : raw) {
                    if (sample == null || sample.time() == null || !finite(sample.value())) continue;
                    total.add(1, sample.value(), sample.value(), sample.value(), date(sample.time()));
                }
                partial++;
            }
            chunkFrom = chunkTo;
        }
        return new HeartRateSummary(range, total.count, total.count == 0 ? null : total.sum / total.count,
                total.min, total.max, total.days.size(), partial, unusable);
    }

    private static final class Accumulator {
        long count;
        double sum;
        Double min;
        Double max;
        final Set<LocalDate> days = new HashSet<>();

        void add(long readings, double readingsSum, Double low, Double high, LocalDate date) {
            count += readings;
            sum += readingsSum;
            if (finite(low)) min = min == null ? low : Math.min(min, low);
            if (finite(high)) max = max == null ? high : Math.max(max, high);
            days.add(date);
        }
    }

    // ---- sleep ------------------------------------------------------------------------------------------------------

    public enum SleepPhase { DEEP, LIGHT, REM, AWAKE }

    /**
     * @param asleepMinutes minutes actually asleep (stored, or from fully known stages); null when unknown
     * @param inBedMinutes  the whole session, start to end
     * @param phases        minutes per stage; a stage that is not stored is absent (never zero)
     */
    public record SleepSession(Instant start, Instant end, boolean nap, Integer asleepMinutes, int inBedMinutes,
            Map<SleepPhase, Integer> phases) {
    }

    /** Sessions that ended on {@code wakeDate}. Main sleep and naps are kept apart. */
    public record SleepNight(LocalDate wakeDate, List<SleepSession> main, List<SleepSession> naps) {
        /** Main-sleep minutes asleep; null when there is no main sleep or any main session's value is unknown. */
        public Integer asleep() {
            if (main.isEmpty() || main.stream().anyMatch(s -> s.asleepMinutes() == null)) return null;
            return main.stream().mapToInt(SleepSession::asleepMinutes).sum();
        }

        public Integer inBed() {
            return main.isEmpty() ? null : main.stream().mapToInt(SleepSession::inBedMinutes).sum();
        }

        /** Main-sleep minutes in a stage; null unless every main session has that stage stored. */
        public Integer phase(SleepPhase phase) {
            if (main.isEmpty() || main.stream().anyMatch(s -> !s.phases().containsKey(phase))) return null;
            return main.stream().mapToInt(s -> s.phases().get(phase)).sum();
        }

        public int napMinutes() { return naps.stream().mapToInt(SleepSession::inBedMinutes).sum(); }
    }

    public record SleepSummary(Range range, List<SleepNight> nights, int duplicatesRemoved) {
        public List<SleepNight> mainNights() { return nights.stream().filter(n -> !n.main().isEmpty()).toList(); }
    }

    public SleepSummary sleep(AuthenticatedFirebasePrincipal principal, Range range) {
        // Sessions are queried by start time: start a day early so an overnight session that ends in range is found.
        Instant from = range.from(zone).minus(Duration.ofDays(1));
        var rows = reads.sessions(principal, "SLEEP", from, range.to(zone), SOURCE).sessions();
        List<SleepSession> sessions = new ArrayList<>();
        for (HealthSessionResponse row : rows == null ? List.<HealthSessionResponse>of() : rows) {
            if (row == null || row.startTime() == null || row.endTime() == null
                    || !row.endTime().isAfter(row.startTime())) continue;
            if (!range.includes(date(row.endTime()))) continue;
            sessions.add(sleepSession(row));
        }
        var unique = withoutDuplicates(sessions, Comparator
                .comparing((SleepSession s) -> s.asleepMinutes() != null)
                .thenComparing(s -> s.phases().size())
                .thenComparing(s -> !s.nap())
                .thenComparingInt(SleepSession::inBedMinutes));
        Map<LocalDate, List<SleepSession>> byWake = new TreeMap<>();
        for (SleepSession session : unique) byWake.computeIfAbsent(date(session.end()), d -> new ArrayList<>()).add(session);
        List<SleepNight> nights = new ArrayList<>();
        byWake.forEach((wake, list) -> {
            list.sort(Comparator.comparing(SleepSession::start));
            nights.add(new SleepNight(wake, list.stream().filter(s -> !s.nap()).toList(),
                    list.stream().filter(SleepSession::nap).toList()));
        });
        return new SleepSummary(range, nights, sessions.size() - unique.size());
    }

    private SleepSession sleepSession(HealthSessionResponse row) {
        Map<String, String> labels = row.labels() == null ? Map.of() : row.labels();
        boolean nap = "true".equalsIgnoreCase(labels.get("nap")) || "false".equalsIgnoreCase(labels.get("mainSleep"));
        int inBed = (int) Duration.between(row.startTime(), row.endTime()).toMinutes();
        Map<String, Double> summary = row.summary() == null ? Map.of() : row.summary();
        Map<SleepPhase, Integer> phases = phasesFromSummary(summary);
        Map<SleepPhase, Integer> fromStages = phasesFromStages(row.stages());
        if (phases.isEmpty() && fromStages != null) phases = fromStages;
        Integer asleep = null;
        Double stored = summary.get("minutesAsleep");
        if (finite(stored) && stored >= 0) {
            asleep = (int) Math.round(stored);
        } else if (fromStages != null && !fromStages.isEmpty()) {
            asleep = fromStages.entrySet().stream().filter(e -> e.getKey() != SleepPhase.AWAKE)
                    .mapToInt(Map.Entry::getValue).sum();
        }
        return new SleepSession(row.startTime(), row.endTime(), nap, asleep, inBed, phases);
    }

    private static Map<SleepPhase, Integer> phasesFromSummary(Map<String, Double> summary) {
        Map<SleepPhase, Integer> phases = new EnumMap<>(SleepPhase.class);
        for (var entry : summary.entrySet()) {
            String key = entry.getKey();
            if (key == null || !key.startsWith("stage_") || !key.endsWith("_minutes") || !finite(entry.getValue())) continue;
            SleepPhase phase = phase(key.substring("stage_".length(), key.length() - "_minutes".length()));
            if (phase != null) phases.merge(phase, (int) Math.round(entry.getValue()), Integer::sum);
        }
        return phases;
    }

    /** Minutes per stage from the stage list; null when it holds a stage type that is not one of the four known. */
    private static Map<SleepPhase, Integer> phasesFromStages(List<SessionStageResponse> stages) {
        if (stages == null || stages.isEmpty()) return null;
        Map<SleepPhase, Long> seconds = new EnumMap<>(SleepPhase.class);
        for (SessionStageResponse stage : stages) {
            SleepPhase phase = stage == null ? null : phase(stage.stage());
            if (phase == null || stage.durationSeconds() < 0) return null;
            seconds.merge(phase, stage.durationSeconds(), Long::sum);
        }
        Map<SleepPhase, Integer> minutes = new EnumMap<>(SleepPhase.class);
        seconds.forEach((phase, value) -> minutes.put(phase, (int) Math.round(value / 60.0)));
        return minutes;
    }

    static SleepPhase phase(String type) {
        if (type == null) return null;
        String t = type.toLowerCase(Locale.ROOT);
        if (t.contains("deep")) return SleepPhase.DEEP;
        if (t.contains("light")) return SleepPhase.LIGHT;
        if (t.contains("rem")) return SleepPhase.REM;
        if (t.contains("awake") || t.equals("wake") || t.endsWith("_wake")) return SleepPhase.AWAKE;
        return null;
    }

    // ---- activity ---------------------------------------------------------------------------------------------------

    public record ActivitySummary(DailySeries activeMinutes, int exerciseSessions, long exerciseMinutes,
            int duplicatesRemoved) {
    }

    public ActivitySummary activity(AuthenticatedFirebasePrincipal principal, Range range) {
        DailySeries active = daily(principal, "active_minutes", range);
        var rows = reads.sessions(principal, "EXERCISE", range.from(zone), range.to(zone), SOURCE).sessions();
        List<SleepSession> sessions = new ArrayList<>();
        for (HealthSessionResponse row : rows == null ? List.<HealthSessionResponse>of() : rows) {
            if (row == null || row.startTime() == null || row.endTime() == null
                    || !row.endTime().isAfter(row.startTime())) continue;
            sessions.add(new SleepSession(row.startTime(), row.endTime(), false, null,
                    (int) Duration.between(row.startTime(), row.endTime()).toMinutes(), Map.of()));
        }
        var unique = withoutDuplicates(sessions, Comparator.comparingInt(SleepSession::inBedMinutes));
        long minutes = unique.stream().mapToLong(SleepSession::inBedMinutes).sum();
        return new ActivitySummary(active, unique.size(), minutes, sessions.size() - unique.size());
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------

    /**
     * Sessions that overlap in time are the same activity recorded twice (HealthDataReadService exposes no external
     * id): the preferred one is kept, the rest are dropped, so time is never counted twice.
     */
    private static List<SleepSession> withoutDuplicates(List<SleepSession> sessions, Comparator<SleepSession> preference) {
        List<SleepSession> ranked = new ArrayList<>(sessions);
        ranked.sort(preference.reversed().thenComparing(SleepSession::start));
        List<SleepSession> kept = new ArrayList<>();
        for (SleepSession candidate : ranked) {
            boolean overlaps = kept.stream().anyMatch(k -> candidate.start().isBefore(k.end())
                    && k.start().isBefore(candidate.end()));
            if (!overlaps) kept.add(candidate);
        }
        kept.sort(Comparator.comparing(SleepSession::start));
        return kept;
    }

    private LocalDate date(Instant instant) {
        return LocalDate.ofInstant(instant, zone);
    }

    private static Instant min(Instant a, Instant b) { return a.isBefore(b) ? a : b; }

    private static Instant max(Instant a, Instant b) { return a.isAfter(b) ? a : b; }

    static boolean finite(Double value) { return value != null && Double.isFinite(value); }
}
