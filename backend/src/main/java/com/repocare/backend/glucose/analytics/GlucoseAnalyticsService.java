package com.repocare.backend.glucose.analytics;

import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.firebase.document.GlucoseSourceDocument.CollectionState;
import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.glucose.analytics.CgmMetrics.Band;
import com.repocare.backend.glucose.analytics.CgmMetrics.BandShare;
import com.repocare.backend.glucose.analytics.CgmMetrics.Sample;
import com.repocare.backend.glucose.analytics.CgmMetrics.Summary;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.AnalyticsResponse;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Comparison;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Coverage;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Day;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Deltas;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.ExcludedSource;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Gap;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Hour;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.MeterContext;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Methodology;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Metrics;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.PatternFinding;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.PatternRules;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Patterns;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Period;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.PeriodSummary;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Range;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.SourceSelection;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.SourceTreatments;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Sufficiency;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.TreatmentContext;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.TreatmentTotals;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.ComparisonNote;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.ComparisonSource;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.DayCounts;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PeriodComparisonResponse;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PeriodResult;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.SourceCandidate;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentEvent;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Deterministic glucose analytics over a user's stored canonical records (docs/GLUCOSE_INTELLIGENCE_PHASE5.md).
 * Read-only and computed on demand: nothing is stored. This is also the typed seam other backend features (for
 * example the AI team's assistant) may call instead of re-deriving numbers.
 *
 * <p>Only countable CGM readings of ONE selected source are used. Meter readings, excluded records (duplicates,
 * conflicts, deleted, superseded) and other sources' CGM never enter the metrics.
 */
public class GlucoseAnalyticsService {

    public static final Set<Integer> PRESETS = Set.of(7, 14, 30);
    public static final int MAX_DAYS = 31;
    public static final int DEFAULT_DAYS = 14;
    /** A sync source counts as live when it last succeeded within this time. */
    static final Duration LIVE_FRESHNESS = Duration.ofMinutes(30);
    private static final int MAX_GAPS = 50;
    private static final Logger log = LoggerFactory.getLogger(GlucoseAnalyticsService.class);

    public enum SourceMode { AUTO, NIGHTSCOUT, CARELINK_CSV }

    /**
     * @param days      7, 14 or 30 when no dates are given ({@code null}: 14)
     * @param startDate first local date, together with {@code endDate}
     * @param endDate   last local date (inclusive); alone it anchors a preset
     * @param timeZone  IANA zone id, required
     * @param source    {@code AUTO} (default), {@code NIGHTSCOUT} or {@code CARELINK_CSV}
     */
    public record Query(Integer days, LocalDate startDate, LocalDate endDate, String timeZone, String source) {
    }

    /** A rejected query; {@code code} is the API error code. */
    public static class InvalidAnalyticsQueryException extends RuntimeException {
        private final String code;

        public InvalidAnalyticsQueryException(String code) {
            super("The analytics request is not valid.");
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    private final GlucoseRecordRepository records;
    private final GlucoseSourceRepository sources;
    private final AnalyticsPolicy policy;
    private final CgmMetrics metrics;
    private final PatternDetector patterns;
    private final Clock clock;

    public GlucoseAnalyticsService(GlucoseRecordRepository records, GlucoseSourceRepository sources,
            AnalyticsPolicy policy, Clock clock) {
        this.records = records;
        this.sources = sources;
        this.policy = policy;
        this.metrics = new CgmMetrics(policy);
        this.patterns = new PatternDetector(policy);
        this.clock = clock;
    }

    private record Window(LocalDate startDate, LocalDate endDate, int days, Instant from, Instant to, String anchor) {
    }

    private record SourceData(GlucoseSourceDocument document, List<Sample> cgm, int meter) {
        GlucoseSource source() {
            return document.source();
        }
    }

    public AnalyticsResponse analyze(String uid, Query query) {
        long started = System.nanoTime();
        Instant now = clock.instant();
        ZoneId zone = zone(query.timeZone());
        SourceMode mode = mode(query.source());
        List<GlucoseSourceDocument> documents = ordered(sources.findAll(uid)).stream()
                .filter(d -> mode == SourceMode.AUTO || d.source().provider().name().equals(mode.name()))
                .toList();
        Window window = window(query, zone, now, documents);
        LocalDate previousStart = window.startDate().minusDays(window.days());
        Instant previousFrom = previousStart.atStartOfDay(zone).toInstant();

        // One bounded read per source covering both periods; no per-day queries.
        List<SourceData> data = new ArrayList<>();
        for (GlucoseSourceDocument document : documents) {
            CollectionState state = document.state(GlucoseCollection.READINGS);
            if (!overlaps(state, previousFrom, window.to())) {
                continue;
            }
            List<GlucoseReading> stored = records.findReadings(uid, document.source(), previousFrom, window.to());
            data.add(new SourceData(document, cgm(stored), meter(stored, window.from(), window.to())));
        }
        SourceData selected = select(data, window);
        String reason;
        List<SourceData> others = new ArrayList<>();
        for (SourceData other : data) {
            if (other != selected && count(other.cgm(), window.from(), window.to()) > 0) {
                others.add(other);
            }
        }
        if (selected == null) {
            reason = "NO_SOURCE";
        } else if (!others.isEmpty()) {
            reason = "MULTIPLE_SOURCES_NOT_COMBINED";
        } else {
            reason = mode == SourceMode.AUTO ? "SINGLE_SOURCE" : "REQUESTED";
        }

        List<Sample> samples = selected == null ? List.of() : selected.cgm();
        List<Sample> current = between(samples, window.from(), window.to());
        CgmMetrics.Cadence cadence = metrics.cadence(current.size() >= 2 ? current
                : between(samples, previousFrom, window.to()));
        Duration interval = cadence.interval();
        Instant measureEnd = measureEnd(window, now, selected, interval);
        Summary summary = metrics.summarize(current, window.from(), window.to(), measureEnd, interval);
        List<ExcludedSource> excluded = others.stream()
                .map(other -> excluded(other, window, summary)).toList();
        Sufficiency sufficiency = sufficiency(summary, cadence);
        boolean representative = "REPRESENTATIVE".equals(sufficiency.status());

        Summary previous = metrics.summarize(samples, previousFrom, window.from(),
                min(window.from(), measureEnd), interval);
        Sufficiency previousSufficiency = sufficiency(previous, cadence);

        PatternDetector.Result found = patterns.detect(current, window.from(), summary.measureEnd(), zone, interval);
        AnalyticsResponse response = new AnalyticsResponse(AnalyticsPolicy.METHODOLOGY_VERSION, now,
                new Period(window.startDate(), window.endDate(), window.days(), zone.getId(), window.from(),
                        window.to(), summary.measureEnd(), summary.measureEnd().isBefore(window.to()),
                        window.anchor()),
                selection(mode, selected, excluded, reason, now),
                sufficiency,
                metricsOf(summary, current, representative, sufficiency, cadence),
                days(current, window, zone, summary.measureEnd(), interval),
                hours(current, zone),
                patternsOf(found),
                comparison(summary, sufficiency, previous, previousSufficiency, previousStart,
                        window.startDate().minusDays(1)),
                treatments(uid, documents, window),
                new MeterContext(selected == null ? 0 : selected.meter()),
                methodology());
        log.debug("Glucose analytics computed in {} ms over {} readings.",
                (System.nanoTime() - started) / 1_000_000, current.size());
        return response;
    }

    // ---------------------------------------------------------------- period comparison

    /**
     * Two equal-length periods of ONE logical CGM source (docs/GLUCOSE_INTELLIGENCE_PHASE7.md §3).
     *
     * @param days       7, 14 or 30 ({@code null}: 7)
     * @param aStartDate first local date of period A (custom mode, together with {@code bStartDate})
     * @param bStartDate first local date of period B; both {@code null}: automatic mode (A = the newest period,
     *                   anchored like {@link #analyze}; B = the equal period immediately before A)
     * @param timeZone   IANA zone id, required
     * @param source     {@code AUTO} (default), {@code NIGHTSCOUT} or {@code CARELINK_CSV}
     * @param sourceId   one exact source (connection) id of {@code source}; not allowed with {@code AUTO}
     */
    public record CompareQuery(Integer days, LocalDate aStartDate, LocalDate bStartDate, String timeZone,
            String source, String sourceId) {
    }

    public static final int COMPARE_DEFAULT_DAYS = 7;
    /** Custom periods may start at most this many days before today. */
    public static final int COMPARE_MAX_AGE_DAYS = 1095;
    private static final int MAX_SOURCE_ID_LENGTH = 128;

    private record Evaluated(Window window, List<Sample> samples, int meter, CgmMetrics.Cadence cadence,
            Summary summary, Sufficiency sufficiency) {
    }

    private record Candidate(GlucoseSourceDocument document, Evaluated a, Evaluated b) {
        boolean common() {
            return a.summary().readings() > 0 && b.summary().readings() > 0;
        }

        double weakerCoverage() {
            return Math.min(a.summary().coverage().percent(), b.summary().coverage().percent());
        }

        int weakerReadings() {
            return Math.min(a.summary().readings(), b.summary().readings());
        }
    }

    public PeriodComparisonResponse compare(String uid, CompareQuery query) {
        long started = System.nanoTime();
        Instant now = clock.instant();
        ZoneId zone = zone(query.timeZone());
        SourceMode mode = mode(query.source());
        String sourceId = sourceId(query.sourceId(), mode);
        int days = query.days() == null ? COMPARE_DEFAULT_DAYS : query.days();
        if (!PRESETS.contains(days)) {
            throw new InvalidAnalyticsQueryException("INVALID_PRESET");
        }
        if ((query.aStartDate() == null) != (query.bStartDate() == null)) {
            throw new InvalidAnalyticsQueryException("INVALID_RANGE");
        }
        boolean custom = query.aStartDate() != null;
        LocalDate today = now.atZone(zone).toLocalDate();
        Window a = null;
        Window b = null;
        if (custom) {
            // Validated before any read.
            a = customWindow(query.aStartDate(), days, zone, today);
            b = customWindow(query.bStartDate(), days, zone, today);
            if (!a.endDate().isBefore(b.startDate()) && !b.endDate().isBefore(a.startDate())) {
                throw new InvalidAnalyticsQueryException("PERIODS_OVERLAP");
            }
        }
        List<GlucoseSourceDocument> documents = ordered(sources.findAll(uid)).stream()
                .filter(d -> mode == SourceMode.AUTO || d.source().provider().name().equals(mode.name()))
                .filter(d -> sourceId == null || d.source().connectionId().equals(sourceId))
                .toList();
        if (!custom) {
            a = window(new Query(days, null, null, query.timeZone(), query.source()), zone, now, documents);
            b = window(a.startDate().minusDays(days), a.startDate().minusDays(1), days, zone, "PRECEDING");
        }

        // At most one bounded read per source and period: never the time between two distant periods.
        List<Candidate> candidates = new ArrayList<>();
        int reads = 0;
        for (GlucoseSourceDocument document : documents) {
            CollectionState state = document.state(GlucoseCollection.READINGS);
            List<GlucoseReading> storedA = List.of();
            List<GlucoseReading> storedB = List.of();
            if (overlaps(state, a.from(), a.to())) {
                storedA = records.findReadings(uid, document.source(), a.from(), a.to());
                reads++;
            }
            if (overlaps(state, b.from(), b.to())) {
                storedB = records.findReadings(uid, document.source(), b.from(), b.to());
                reads++;
            }
            List<Sample> samplesA = between(cgm(storedA), a.from(), a.to());
            List<Sample> samplesB = between(cgm(storedB), b.from(), b.to());
            candidates.add(new Candidate(document,
                    evaluate(document, a, samplesA, samplesB, meter(storedA, a.from(), a.to()), now),
                    evaluate(document, b, samplesB, samplesA, meter(storedB, b.from(), b.to()), now)));
        }
        // AUTO: the common source whose WEAKER period has the most coverage (meaningful data in both periods, not the
        // most samples in one), then the most readings in its weaker period, then provider order and source id.
        Candidate selected = null;
        int common = 0;
        for (Candidate candidate : candidates) {
            if (!candidate.common()) {
                continue;
            }
            common++;
            if (selected == null || candidate.weakerCoverage() > selected.weakerCoverage()
                    || candidate.weakerCoverage() == selected.weakerCoverage()
                    && candidate.weakerReadings() > selected.weakerReadings()) {
                selected = candidate;
            }
        }
        String reason = selected != null
                ? mode != SourceMode.AUTO ? "REQUESTED" : common == 1 ? "SINGLE_COMMON_SOURCE" : "BEST_COMMON_SOURCE"
                : mode != SourceMode.AUTO ? "REQUESTED_SOURCE_INCOMPLETE" : "NO_COMMON_SOURCE";
        List<SourceCandidate> listed = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (candidate.a().summary().readings() + candidate.b().summary().readings() == 0) {
                continue;
            }
            listed.add(new SourceCandidate(candidate.document().source().provider().name(),
                    candidate.document().source().connectionId(), kind(candidate.document()),
                    candidate.a().summary().readings(), candidate.b().summary().readings(),
                    coverageOrNull(candidate.a().summary()), coverageOrNull(candidate.b().summary()),
                    candidate.common(), candidate == selected));
        }
        String mode0 = custom ? "CUSTOM" : "AUTOMATIC";
        PeriodComparisonResponse response;
        if (selected == null) {
            response = new PeriodComparisonResponse(AnalyticsPolicy.METHODOLOGY_VERSION, now, mode0, days,
                    zone.getId(), "NO_COMMON_SOURCE",
                    new ComparisonSource(mode.name(), sourceId, null, null, null, reason), List.copyOf(listed),
                    emptyPeriod("A", a, zone, now), emptyPeriod("B", b, zone, now), null, List.of(), List.of(),
                    ComparisonNotes.RULES);
        } else {
            PatternDetector.Result patternsA = detect(selected.a(), zone);
            PatternDetector.Result patternsB = detect(selected.b(), zone);
            PeriodResult resultA = periodResult("A", selected.a(), patternsA, zone);
            PeriodResult resultB = periodResult("B", selected.b(), patternsB, zone);
            boolean both = "REPRESENTATIVE".equals(resultA.sufficiency().status())
                    && "REPRESENTATIVE".equals(resultB.sufficiency().status());
            List<ComparisonNote> notes = ComparisonNotes.notes(resultA, resultB);
            boolean limited = !ComparisonNotes.limitations(resultA, resultB).isEmpty();
            GlucoseSource source = selected.document().source();
            response = new PeriodComparisonResponse(AnalyticsPolicy.METHODOLOGY_VERSION, now, mode0, days,
                    zone.getId(), limited ? "COMPARED_WITH_LIMITATIONS" : "COMPARED",
                    new ComparisonSource(mode.name(), sourceId, source.provider().name(), source.connectionId(),
                            kind(selected.document()), reason),
                    List.copyOf(listed), resultA, resultB,
                    deltas(selected.a().summary(), selected.b().summary(), both), notes,
                    ComparisonNotes.patternChanges(patternsA, patternsB, policy), ComparisonNotes.RULES);
        }
        log.debug("Glucose period comparison computed in {} ms with {} reads over {} sources.",
                (System.nanoTime() - started) / 1_000_000, reads, documents.size());
        return response;
    }

    private static String sourceId(String value, SourceMode mode) {
        if (value == null || value.isBlank()) {
            return null;
        }
        // A source id names one connection of one provider; it is never matched across providers.
        if (mode == SourceMode.AUTO || value.trim().length() > MAX_SOURCE_ID_LENGTH) {
            throw new InvalidAnalyticsQueryException("INVALID_SOURCE");
        }
        return value.trim();
    }

    private static Window customWindow(LocalDate start, int days, ZoneId zone, LocalDate today) {
        LocalDate end = start.plusDays(days - 1L);
        if (end.isAfter(today)) {
            throw new InvalidAnalyticsQueryException("PERIOD_IN_FUTURE");
        }
        if (start.isBefore(today.minusDays(COMPARE_MAX_AGE_DAYS))) {
            throw new InvalidAnalyticsQueryException("PERIOD_TOO_OLD");
        }
        return window(start, end, days, zone, "EXPLICIT");
    }

    private Evaluated evaluate(GlucoseSourceDocument document, Window window, List<Sample> samples,
            List<Sample> other, int meter, Instant now) {
        // Each period's cadence comes from its own readings; the other period's only when it has fewer than two.
        CgmMetrics.Cadence cadence = metrics.cadence(samples.size() >= 2 ? samples : other);
        Instant end = measureEnd(window, now, new SourceData(document, samples, meter), cadence.interval());
        Summary summary = metrics.summarize(samples, window.from(), window.to(), end, cadence.interval());
        return new Evaluated(window, samples, meter, cadence, summary, sufficiency(summary, cadence));
    }

    private PatternDetector.Result detect(Evaluated period, ZoneId zone) {
        return patterns.detect(period.samples(), period.window().from(), period.summary().measureEnd(), zone,
                period.cadence().interval());
    }

    private PeriodResult periodResult(String label, Evaluated period, PatternDetector.Result found, ZoneId zone) {
        Window window = period.window();
        Summary summary = period.summary();
        boolean representative = "REPRESENTATIVE".equals(period.sufficiency().status());
        Summary requested = metrics.summarize(period.samples(), window.from(), window.to(), window.to(),
                period.cadence().interval());
        return new PeriodResult(label,
                new Period(window.startDate(), window.endDate(), window.days(), zone.getId(), window.from(),
                        window.to(), summary.measureEnd(), summary.measureEnd().isBefore(window.to()),
                        window.anchor()),
                period.sufficiency(),
                metricsOf(summary, period.samples(), representative, period.sufficiency(), period.cadence()),
                dayCounts(period.samples(), window, zone, summary.measureEnd()),
                requested.coverage().percent(), patternsOf(found), period.meter());
    }

    private static PeriodResult emptyPeriod(String label, Window window, ZoneId zone, Instant now) {
        Instant end = min(window.to(), now);
        return new PeriodResult(label, new Period(window.startDate(), window.endDate(), window.days(), zone.getId(),
                window.from(), window.to(), end, end.isBefore(window.to()), window.anchor()), null, null, null, null,
                null, 0);
    }

    private static DayCounts dayCounts(List<Sample> samples, Window window, ZoneId zone, Instant measureEnd) {
        Set<LocalDate> withData = new HashSet<>();
        for (Sample sample : samples) {
            withData.add(sample.at().atZone(zone).toLocalDate());
        }
        int with = 0;
        int without = 0;
        int notObserved = 0;
        int partial = 0;
        for (LocalDate date = window.startDate(); !date.isAfter(window.endDate()); date = date.plusDays(1)) {
            Instant from = date.atStartOfDay(zone).toInstant();
            Instant to = date.plusDays(1).atStartOfDay(zone).toInstant();
            if (!measureEnd.isAfter(from)) {
                notObserved++;
                continue;
            }
            if (measureEnd.isBefore(to)) {
                partial++;
            }
            if (withData.contains(date)) {
                with++;
            } else {
                without++;
            }
        }
        return new DayCounts(window.days(), with, without, notObserved, partial);
    }

    private static String kind(GlucoseSourceDocument document) {
        return document.source().provider() == GlucoseProvider.CARELINK_CSV ? "IMPORT" : "SYNC";
    }

    private static Double coverageOrNull(Summary summary) {
        return summary.readings() == 0 ? null : summary.coverage().percent();
    }

    // ---------------------------------------------------------------- query

    private static ZoneId zone(String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidAnalyticsQueryException("INVALID_TIME_ZONE");
        }
        try {
            ZoneId zone = ZoneId.of(value.trim());
            // An IANA region id is required: fixed offsets would silently ignore daylight saving.
            if (zone instanceof ZoneOffset || zone.getId().startsWith("UTC+") || zone.getId().startsWith("GMT+")
                    || zone.getId().startsWith("UTC-") || zone.getId().startsWith("GMT-")) {
                throw new InvalidAnalyticsQueryException("INVALID_TIME_ZONE");
            }
            return zone;
        } catch (DateTimeException invalid) {
            throw new InvalidAnalyticsQueryException("INVALID_TIME_ZONE");
        }
    }

    private static SourceMode mode(String value) {
        if (value == null || value.isBlank()) {
            return SourceMode.AUTO;
        }
        try {
            return SourceMode.valueOf(value.trim());
        } catch (IllegalArgumentException invalid) {
            throw new InvalidAnalyticsQueryException("INVALID_SOURCE");
        }
    }

    private Window window(Query query, ZoneId zone, Instant now, List<GlucoseSourceDocument> documents) {
        LocalDate today = now.atZone(zone).toLocalDate();
        if (query.startDate() != null) {
            if (query.endDate() == null || query.days() != null) {
                throw new InvalidAnalyticsQueryException("INVALID_RANGE");
            }
            long days = ChronoUnit.DAYS.between(query.startDate(), query.endDate()) + 1;
            if (days < 1 || days > MAX_DAYS || query.startDate().isAfter(today)) {
                throw new InvalidAnalyticsQueryException("INVALID_RANGE");
            }
            return window(query.startDate(), query.endDate(), (int) days, zone, "EXPLICIT");
        }
        int days = query.days() == null ? DEFAULT_DAYS : query.days();
        if (!PRESETS.contains(days)) {
            throw new InvalidAnalyticsQueryException("INVALID_PRESET");
        }
        LocalDate end;
        String anchor;
        if (query.endDate() != null) {
            if (query.endDate().minusDays(days - 1L).isAfter(today)) {
                throw new InvalidAnalyticsQueryException("INVALID_RANGE");
            }
            end = query.endDate();
            anchor = "EXPLICIT";
        } else {
            Instant latest = null;
            for (GlucoseSourceDocument document : documents) {
                Instant to = document.state(GlucoseCollection.READINGS).coverageTo();
                if (to != null && (latest == null || to.isAfter(latest))) {
                    latest = to;
                }
            }
            if (latest == null) {
                end = today;
                anchor = "TODAY";
            } else {
                LocalDate last = latest.atZone(zone).toLocalDate();
                end = last.isAfter(today) ? today : last;
                anchor = "LATEST_DATA";
            }
        }
        return window(end.minusDays(days - 1L), end, days, zone, anchor);
    }

    private static Window window(LocalDate start, LocalDate end, int days, ZoneId zone, String anchor) {
        return new Window(start, end, days, start.atStartOfDay(zone).toInstant(),
                end.plusDays(1).atStartOfDay(zone).toInstant(), anchor);
    }

    // ---------------------------------------------------------------- sources

    /** Countable CGM readings, chronological, one per instant (a same-instant tie keeps the lowest record key). */
    private static List<Sample> cgm(List<GlucoseReading> stored) {
        List<GlucoseReading> list = new ArrayList<>(stored.stream()
                .filter(r -> r.measurementType() == MeasurementType.CGM && r.countable()
                        && Double.isFinite(r.valueMgDl()) && r.valueMgDl() > 0)
                .toList());
        list.sort(Comparator.comparing(GlucoseReading::observedAt).thenComparing(GlucoseReading::recordKey));
        List<Sample> samples = new ArrayList<>();
        Instant last = null;
        for (GlucoseReading reading : list) {
            if (!reading.observedAt().equals(last)) {
                samples.add(new Sample(reading.observedAt(), reading.valueMgDl()));
                last = reading.observedAt();
            }
        }
        return samples;
    }

    private static int meter(List<GlucoseReading> stored, Instant from, Instant to) {
        return (int) stored.stream().filter(r -> r.measurementType() == MeasurementType.METER && r.countable()
                && !r.observedAt().isBefore(from) && r.observedAt().isBefore(to)).count();
    }

    /** The source with the most CGM readings in the period; ties: provider order, then source id. */
    private static SourceData select(List<SourceData> data, Window window) {
        SourceData best = null;
        int bestCount = -1;
        for (SourceData candidate : data) {
            int count = count(candidate.cgm(), window.from(), window.to());
            if (count > bestCount) {
                best = candidate;
                bestCount = count;
            }
        }
        return best;
    }

    /**
     * What an unused source holds in the period, so that choosing one source never hides data silently: its span, its
     * readings inside the selected source's gaps (including before its first reading), and its readings after the
     * selected source's observable end.
     */
    private static ExcludedSource excluded(SourceData other, Window window, Summary selected) {
        List<Sample> readings = between(other.cgm(), window.from(), window.to());
        int inGaps = 0;
        int afterEnd = 0;
        for (Sample sample : readings) {
            Instant t = sample.at();
            if (!t.isBefore(selected.measureEnd())) {
                afterEnd++;
                continue;
            }
            for (CgmMetrics.Gap gap : selected.coverage().gaps()) {
                boolean afterStart = gap.from().equals(window.from()) ? !t.isBefore(gap.from())
                        : t.isAfter(gap.from());
                if (afterStart && t.isBefore(gap.to())) {
                    inGaps++;
                    break;
                }
            }
        }
        return new ExcludedSource(other.source().provider().name(), other.source().connectionId(), readings.size(),
                readings.isEmpty() ? null : readings.get(0).at(),
                readings.isEmpty() ? null : readings.get(readings.size() - 1).at(), inGaps, afterEnd);
    }

    private SourceSelection selection(SourceMode mode, SourceData selected, List<ExcludedSource> excluded,
            String reason, Instant now) {
        if (selected == null) {
            return new SourceSelection(mode.name(), null, null, null, false, null, null, List.of(), reason);
        }
        CollectionState state = selected.document().state(GlucoseCollection.READINGS);
        boolean imported = selected.source().provider() == GlucoseProvider.CARELINK_CSV;
        boolean live = !imported && state.lastSuccessAt() != null
                && Duration.between(state.lastSuccessAt(), now).compareTo(LIVE_FRESHNESS) <= 0;
        return new SourceSelection(mode.name(), selected.source().provider().name(), selected.source().connectionId(),
                imported ? "IMPORT" : "SYNC", live, state.coverageTo(), state.lastSuccessAt(), List.copyOf(excluded),
                reason);
    }

    /**
     * The end of what the source could have observed: an import covers up to its last reading plus one cadence; a sync
     * source also up to its last successful synchronization (nothing newer existed then).
     */
    private static Instant measureEnd(Window window, Instant now, SourceData selected, Duration cadence) {
        Instant end = min(window.to(), now);
        if (selected == null) {
            return end;
        }
        CollectionState state = selected.document().state(GlucoseCollection.READINGS);
        Instant through = state.coverageTo() == null ? null : state.coverageTo().plus(cadence);
        if (selected.source().provider() != GlucoseProvider.CARELINK_CSV && state.lastSuccessAt() != null
                && (through == null || state.lastSuccessAt().isAfter(through))) {
            through = state.lastSuccessAt();
        }
        return through == null ? end : min(end, through);
    }

    // ---------------------------------------------------------------- metrics

    private Sufficiency sufficiency(Summary summary, CgmMetrics.Cadence cadence) {
        double observedDays = Duration.between(summary.from(), summary.measureEnd()).toMillis() / 86_400_000.0;
        double coverage = summary.coverage().percent();
        List<String> reasons = new ArrayList<>();
        if (summary.readings() == 0) {
            reasons.add("NO_READINGS");
        } else {
            // Compare whole days with a minute of tolerance: a 14-day window that loses an hour to DST still counts.
            if (observedDays + 1.0 / 1440 < policy.representativeDays()) {
                reasons.add("PERIOD_TOO_SHORT");
            }
            if (coverage < policy.representativeCoverage()) {
                reasons.add("LOW_COVERAGE");
            }
            if (cadence.measured() && !cadence.regular()) {
                reasons.add("IRREGULAR_CADENCE");
            }
        }
        String status = summary.readings() == 0 ? "NO_DATA" : reasons.isEmpty() ? "REPRESENTATIVE" : "DESCRIPTIVE";
        return new Sufficiency(status, List.copyOf(reasons), observedDays, coverage, policy.representativeDays(),
                policy.representativeCoverage());
    }

    private static Metrics metricsOf(Summary summary, List<Sample> current, boolean representative,
            Sufficiency sufficiency, CgmMetrics.Cadence cadence) {
        boolean any = summary.readings() > 0;
        List<Range> ranges = new ArrayList<>();
        for (BandShare share : summary.bands()) {
            ranges.add(range(share));
        }
        String gmiReason = representative ? null
                : sufficiency.reasons().isEmpty() ? "NO_READINGS" : sufficiency.reasons().get(0);
        CgmMetrics.Coverage coverage = summary.coverage();
        List<Gap> gaps = coverage.gaps().stream()
                .sorted(Comparator.comparingDouble(CgmMetrics.Gap::minutes).reversed()
                        .thenComparing(CgmMetrics.Gap::from))
                .limit(MAX_GAPS).map(g -> new Gap(g.from(), g.to(), g.minutes())).toList();
        return new Metrics(summary.readings(), any ? current.get(0).at() : null,
                any ? current.get(current.size() - 1).at() : null, summary.meanMgDl(), summary.sdMgDl(),
                summary.cvPercent(), representative ? summary.gmiPercent() : null, gmiReason, summary.minMgDl(),
                summary.maxMgDl(), any ? summary.tirPercent() : null, any ? summary.tbrPercent() : null,
                any ? summary.tarPercent() : null,
                any ? summary.band(Band.IN_RANGE).timePercent() : null,
                any ? summary.band(Band.VERY_LOW).timePercent() + summary.band(Band.LOW).timePercent() : null,
                any ? summary.band(Band.HIGH).timePercent() + summary.band(Band.VERY_HIGH).timePercent() : null,
                List.copyOf(ranges), new GlucoseAnalyticsDtos.Cadence(cadence.interval().getSeconds(),
                        cadence.measured(), cadence.regular()), new Coverage(coverage.expectedSlots(),
                        coverage.filledSlots(), coverage.percent(), coverage.gapMinutes(), coverage.gaps().size(),
                        gaps));
    }

    private static Range range(BandShare share) {
        double veryLow = AnalyticsPolicy.VERY_LOW_BELOW;
        double low = AnalyticsPolicy.LOW_BELOW;
        double inRange = AnalyticsPolicy.IN_RANGE_MAX;
        double high = AnalyticsPolicy.HIGH_MAX;
        return switch (share.band()) {
            case VERY_LOW -> range(share, null, false, veryLow, false);
            case LOW -> range(share, veryLow, true, low, false);
            case IN_RANGE -> range(share, low, true, inRange, true);
            case HIGH -> range(share, inRange, false, high, true);
            case VERY_HIGH -> range(share, high, false, null, false);
        };
    }

    private static Range range(BandShare share, Double lower, boolean lowerInclusive, Double upper,
            boolean upperInclusive) {
        return new Range(share.band().name(), lower, lowerInclusive, upper, upperInclusive, share.readings(),
                share.samplePercent(), share.minutes(), share.timePercent());
    }

    private List<Day> days(List<Sample> current, Window window, ZoneId zone, Instant measureEnd, Duration cadence) {
        List<Day> days = new ArrayList<>();
        for (LocalDate date = window.startDate(); !date.isAfter(window.endDate()); date = date.plusDays(1)) {
            Instant from = date.atStartOfDay(zone).toInstant();
            Instant to = date.plusDays(1).atStartOfDay(zone).toInstant();
            String status = !measureEnd.isAfter(from) ? "NOT_OBSERVED" : measureEnd.isBefore(to) ? "PARTIAL"
                    : "COMPLETE";
            Summary day = metrics.summarize(current, from, to, min(to, measureEnd), cadence);
            boolean any = day.readings() > 0;
            days.add(new Day(date, from, to, status, day.readings(), day.meanMgDl(), day.sdMgDl(), day.cvPercent(),
                    day.minMgDl(), day.maxMgDl(), any ? day.tirPercent() : 0, any ? day.tbrPercent() : 0,
                    any ? day.tarPercent() : 0, day.band(Band.VERY_LOW).samplePercent(),
                    day.band(Band.VERY_HIGH).samplePercent(), day.coverage().percent()));
        }
        return List.copyOf(days);
    }

    private static List<Hour> hours(List<Sample> current, ZoneId zone) {
        List<List<Double>> byHour = new ArrayList<>();
        for (int hour = 0; hour < 24; hour++) {
            byHour.add(new ArrayList<>());
        }
        for (Sample sample : current) {
            byHour.get(sample.at().atZone(zone).getHour()).add(sample.mgDl());
        }
        List<Hour> hours = new ArrayList<>();
        for (int hour = 0; hour < 24; hour++) {
            double[] values = byHour.get(hour).stream().mapToDouble(Double::doubleValue).sorted().toArray();
            int n = values.length;
            if (n == 0) {
                hours.add(new Hour(hour, 0, null, null, null, null, 0, 0, 0));
                continue;
            }
            long in = Arrays.stream(values).filter(v -> Band.of(v) == Band.IN_RANGE).count();
            long below = Arrays.stream(values).filter(v -> v < AnalyticsPolicy.LOW_BELOW).count();
            long above = Arrays.stream(values).filter(v -> v > AnalyticsPolicy.IN_RANGE_MAX).count();
            hours.add(new Hour(hour, n, Arrays.stream(values).sum() / n, percentile(values, 0.25),
                    percentile(values, 0.5), percentile(values, 0.75), 100.0 * in / n, 100.0 * below / n,
                    100.0 * above / n));
        }
        return List.copyOf(hours);
    }

    /** Linear interpolation between closest ranks (the common "type 7" definition). */
    static double percentile(double[] sorted, double p) {
        double rank = p * (sorted.length - 1);
        int lower = (int) Math.floor(rank);
        int upper = (int) Math.ceil(rank);
        return sorted[lower] + (rank - lower) * (sorted[upper] - sorted[lower]);
    }

    private Patterns patternsOf(PatternDetector.Result result) {
        List<PatternFinding> findings = result.findings().stream()
                .map(f -> new PatternFinding(f.kind().name(), f.thresholdMgDl(), f.blockStartHour(),
                        f.blockEndHour(), f.eligibleDays(), f.affectedDays(), f.affectedShare(), f.episodes(),
                        f.medianDurationMinutes(), f.affectedDates(), f.onsets()))
                .toList();
        return new Patterns(result.status().name(), result.blocks(), result.blocksWithEvidence(),
                result.lowEpisodes(), result.highEpisodes(),
                new PatternRules(policy.lowEpisodeMgDl(), policy.highEpisodeMgDl(),
                        policy.episodeMinDuration().toSeconds() / 60.0, policy.episodeMergeGap().toSeconds() / 60.0,
                        policy.blockHours(), policy.blockMinCoverage(), policy.minEligibleDays(),
                        policy.minAffectedDays(), policy.minAffectedShare()),
                findings);
    }

    private static Comparison comparison(Summary current, Sufficiency currentSufficiency, Summary previous,
            Sufficiency previousSufficiency, LocalDate previousStart, LocalDate previousEnd) {
        PeriodSummary now = periodSummary(current, currentSufficiency);
        PeriodSummary before = periodSummary(previous, previousSufficiency);
        if (current.readings() == 0 || previous.readings() == 0) {
            return new Comparison(previous.readings() == 0 ? "NO_PRIOR_DATA" : "NO_CURRENT_DATA", previousStart,
                    previousEnd, now, before, null);
        }
        boolean both = "REPRESENTATIVE".equals(currentSufficiency.status())
                && "REPRESENTATIVE".equals(previousSufficiency.status());
        return new Comparison(both ? "COMPARED" : "COMPARED_WITH_LIMITATIONS", previousStart, previousEnd, now,
                before, deltas(current, previous, both));
    }

    /** {@code a} minus {@code b}; both must have readings. GMI only when both periods are representative. */
    private static Deltas deltas(Summary a, Summary b, boolean bothRepresentative) {
        return new Deltas(a.meanMgDl() - b.meanMgDl(), a.sdMgDl() - b.sdMgDl(), a.cvPercent() - b.cvPercent(),
                bothRepresentative ? a.gmiPercent() - b.gmiPercent() : null, a.tirPercent() - b.tirPercent(),
                a.tbrPercent() - b.tbrPercent(), a.tarPercent() - b.tarPercent(),
                a.band(Band.VERY_LOW).samplePercent() - b.band(Band.VERY_LOW).samplePercent(),
                a.band(Band.VERY_HIGH).samplePercent() - b.band(Band.VERY_HIGH).samplePercent());
    }

    private static PeriodSummary periodSummary(Summary summary, Sufficiency sufficiency) {
        boolean any = summary.readings() > 0;
        boolean representative = "REPRESENTATIVE".equals(sufficiency.status());
        return new PeriodSummary(summary.readings(), summary.coverage().percent(), sufficiency.status(),
                summary.meanMgDl(), summary.sdMgDl(), summary.cvPercent(),
                representative ? summary.gmiPercent() : null, any ? summary.tirPercent() : null,
                any ? summary.tbrPercent() : null, any ? summary.tarPercent() : null,
                any ? summary.band(Band.VERY_LOW).samplePercent() : null,
                any ? summary.band(Band.VERY_HIGH).samplePercent() : null);
    }

    // ---------------------------------------------------------------- treatments

    private TreatmentContext treatments(String uid, List<GlucoseSourceDocument> documents, Window window) {
        Map<GlucoseSource, TreatmentTotals> bySource = new LinkedHashMap<>();
        for (GlucoseSourceDocument document : documents) {
            if (!overlaps(document.state(GlucoseCollection.TREATMENTS), window.from(), window.to())) {
                continue;
            }
            List<TreatmentEvent> events = records.findTreatments(uid, document.source(), window.from(), window.to());
            TreatmentTotals totals = totals(events, window);
            if (totals.deliveredBoluses() + totals.carbEntries() + totals.otherInsulinRecords()
                    + totals.excludedRecords() > 0) {
                bySource.put(document.source(), totals);
            }
        }
        List<SourceTreatments> list = bySource.entrySet().stream()
                .map(e -> new SourceTreatments(e.getKey().provider().name(), e.getKey().connectionId(), e.getValue()))
                .toList();
        if (list.size() > 1) {
            return new TreatmentContext(false, list, null, "CROSS_SOURCE_TREATMENTS_UNVERIFIED");
        }
        return new TreatmentContext(false, list, list.isEmpty() ? null : list.get(0).totals(),
                list.isEmpty() ? "NO_TREATMENTS" : null);
    }

    private static TreatmentTotals totals(List<TreatmentEvent> events, Window window) {
        int boluses = 0;
        double units = 0;
        int carbEntries = 0;
        double grams = 0;
        int otherInsulin = 0;
        int excluded = 0;
        for (TreatmentEvent event : events) {
            if (event.occurredAt().isBefore(window.from()) || !event.occurredAt().isBefore(window.to())) {
                continue;
            }
            if (!event.countable()) {
                excluded++;
                continue;
            }
            if (event.insulinUnits() != null) {
                if (event.type().isBolus() && event.insulinMeasure() == InsulinMeasure.DELIVERED) {
                    boluses++;
                    units += event.insulinUnits();
                } else {
                    otherInsulin++;
                }
            }
            if (event.carbsGrams() != null) {
                carbEntries++;
                grams += event.carbsGrams();
            }
        }
        return new TreatmentTotals(boluses, units, carbEntries, grams, otherInsulin, excluded);
    }

    private static Methodology methodology() {
        return new Methodology("SAMPLE_COUNT", "SAMPLE_COUNT", "CADENCE_SLOTS", "LONGER_THAN_MAX_15MIN_3CADENCES",
                List.of("doi:10.2337/dci19-0028", "doi:10.2337/dc18-1581"));
    }

    // ---------------------------------------------------------------- helpers

    private static boolean overlaps(CollectionState state, Instant from, Instant to) {
        return state.coverageFrom() != null && state.coverageTo() != null && state.coverageFrom().isBefore(to)
                && !state.coverageTo().isBefore(from);
    }

    private static List<GlucoseSourceDocument> ordered(List<GlucoseSourceDocument> documents) {
        List<GlucoseSourceDocument> list = new ArrayList<>(documents);
        list.sort(Comparator.comparing((GlucoseSourceDocument d) -> d.source().provider())
                .thenComparing(d -> d.source().connectionId()));
        return list;
    }

    private static List<Sample> between(List<Sample> samples, Instant from, Instant to) {
        return samples.stream().filter(s -> !s.at().isBefore(from) && s.at().isBefore(to)).toList();
    }

    private static int count(List<Sample> samples, Instant from, Instant to) {
        return between(samples, from, to).size();
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
