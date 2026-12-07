package com.repocare.backend.glucose.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.repocare.backend.firebase.repository.InMemoryGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.InMemoryGlucoseSourceRepository;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.CompareQuery;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.InvalidAnalyticsQueryException;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.Query;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.ComparisonNote;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PatternChange;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.PeriodComparisonResponse;
import com.repocare.backend.glucose.analytics.GlucoseComparisonDtos.SourceCandidate;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;

/**
 * {@code GlucoseAnalyticsService.compare}: two equal-length periods of one logical source, over in-memory canonical
 * storage. All readings are synthetic.
 */
class GlucosePeriodComparisonTests {

    private static final String UID = "user-a";
    private static final String RIYADH = "Asia/Riyadh";
    private static final ZoneId RIYADH_ZONE = ZoneId.of(RIYADH);
    /** 15:00 on 30 November in Riyadh. */
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final GlucoseSource NIGHTSCOUT = GlucoseFixtures.NIGHTSCOUT;
    private static final GlucoseSource CSV = new GlucoseSource(GlucoseProvider.CARELINK_CSV, "csv-1");
    private static final GlucoseSource CSV_2 = new GlucoseSource(GlucoseProvider.CARELINK_CSV, "csv-2");

    /** Records every read, so tests can prove that only the two selected windows are read. */
    private static final class CountingRecords extends InMemoryGlucoseRecordRepository {
        final List<Instant[]> reads = new ArrayList<>();

        @Override
        public List<GlucoseReading> findReadings(String uid, GlucoseSource source, Instant from, Instant to) {
            reads.add(new Instant[] {from, to});
            return super.findReadings(uid, source, from, to);
        }
    }

    private final CountingRecords records = new CountingRecords();
    private final InMemoryGlucoseSourceRepository sources = new InMemoryGlucoseSourceRepository();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final GlucoseIngestionService ingestion = new GlucoseIngestionService(
            new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
            new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);
    private final GlucoseAnalyticsService service = new GlucoseAnalyticsService(records, sources,
            AnalyticsPolicy.DEFAULT, clock);
    private int sequence;

    private static Instant riyadh(LocalDate date) {
        return date.atStartOfDay(RIYADH_ZONE).toInstant();
    }

    private static LocalDate nov(int day) {
        return LocalDate.of(2026, 11, day);
    }

    /** Five-minute CGM readings from {@code start}; reading i is kept when {@code keep} accepts it. */
    private void store(String uid, GlucoseSource source, Instant start, int count, IntPredicate keep,
            IntToDoubleFunction value) {
        List<RawGlucoseRecord> raws = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            if (!keep.test(i)) {
                continue;
            }
            Instant at = start.plus(Duration.ofMinutes(5L * i));
            double mgDl = value.applyAsDouble(i);
            if (source.provider() == GlucoseProvider.CARELINK_CSV) {
                String local = at.atZone(RIYADH_ZONE).toLocalDateTime().toString().replace('T', ' ');
                raws.add(new RawGlucoseRecord(null, mgDl, "mg/dL", SourceTimestamp.ofLocalText(local, RIYADH), null,
                        null, MeasurementType.CGM, null));
            } else {
                raws.add(GlucoseFixtures.reading("r-" + sequence++, at, mgDl));
            }
        }
        ingestion.ingestReadings(uid, source, raws, null);
    }

    private void store(GlucoseSource source, LocalDate from, int days, IntToDoubleFunction value) {
        store(UID, source, riyadh(from), days * 288, i -> true, value);
    }

    private PeriodComparisonResponse automatic(Integer days, String source, String sourceId) {
        return service.compare(UID, new CompareQuery(days, null, null, RIYADH, source, sourceId));
    }

    private PeriodComparisonResponse custom(int days, LocalDate a, LocalDate b) {
        return service.compare(UID, new CompareQuery(days, a, b, RIYADH, null, null));
    }

    private static ComparisonNote note(PeriodComparisonResponse response, String code) {
        return response.notes().stream().filter(n -> n.code().equals(code)).findFirst().orElseThrow();
    }

    private static List<String> codes(PeriodComparisonResponse response) {
        return response.notes().stream().map(ComparisonNote::code).toList();
    }

    @Test
    void automaticModeComparesTheNewestWeekWithTheEqualWeekBeforeItAsAMinusB() {
        // B: 16–22 Nov alternating 120 / 60 mg/dL; A: 23–29 Nov all 120. Data ends on the 29th.
        store(CSV, nov(16), 14, i -> i < 7 * 288 && i % 2 == 1 ? 60 : 120);

        PeriodComparisonResponse response = automatic(null, null, null);

        assertThat(response.mode()).isEqualTo("AUTOMATIC");
        assertThat(response.days()).isEqualTo(7);
        assertThat(response.methodologyVersion()).isEqualTo("glucose-analytics-1");
        assertThat(response.a().period().startDate()).isEqualTo(nov(23));
        assertThat(response.a().period().endDate()).isEqualTo(nov(29));
        assertThat(response.a().period().anchor()).isEqualTo("LATEST_DATA");
        assertThat(response.b().period().startDate()).isEqualTo(nov(16));
        assertThat(response.b().period().endDate()).isEqualTo(nov(22));
        assertThat(response.b().period().anchor()).isEqualTo("PRECEDING");
        // Exact, equal, adjacent half-open bounds.
        assertThat(response.a().period().from()).isEqualTo(riyadh(nov(23)));
        assertThat(response.a().period().to()).isEqualTo(riyadh(nov(30)));
        assertThat(response.b().period().from()).isEqualTo(riyadh(nov(16)));
        assertThat(response.b().period().to()).isEqualTo(response.a().period().from());

        assertThat(response.source().provider()).isEqualTo("CARELINK_CSV");
        assertThat(response.source().sourceId()).isEqualTo("csv-1");
        assertThat(response.source().kind()).isEqualTo("IMPORT");
        assertThat(response.source().reason()).isEqualTo("SINGLE_COMMON_SOURCE");

        assertThat(response.a().metrics().tirPercent()).isEqualTo(100.0);
        assertThat(response.b().metrics().tirPercent()).isEqualTo(50.0);
        assertThat(response.b().metrics().tbrPercent()).isEqualTo(50.0);
        assertThat(response.deltas().tirPp()).isEqualTo(50.0);
        assertThat(response.deltas().tbrPp()).isEqualTo(-50.0);
        assertThat(response.deltas().meanMgDl()).isEqualTo(30.0);
        // A week is never representative: GMI and its difference are withheld, TIR/mean/CV are not.
        assertThat(response.a().metrics().gmiPercent()).isNull();
        assertThat(response.a().metrics().gmiSuppressedReason()).isEqualTo("PERIOD_TOO_SHORT");
        assertThat(response.deltas().gmiPp()).isNull();
        assertThat(response.a().metrics().cvPercent()).isNotNull();
        assertThat(response.status()).isEqualTo("COMPARED_WITH_LIMITATIONS");

        assertThat(note(response, "TIR_ROSE")).satisfies(n -> {
            assertThat(n.a()).isEqualTo(100.0);
            assertThat(n.b()).isEqualTo(50.0);
            assertThat(n.difference()).isEqualTo(50.0);
        });
        assertThat(codes(response)).contains("TBR_FELL", "NOT_REPRESENTATIVE").doesNotContain("TBR_ROSE");
        assertThat(note(response, "NOT_REPRESENTATIVE").period()).isNull();
        assertThat(response.a().dayCounts().requested()).isEqualTo(7);
        assertThat(response.a().dayCounts().withReadings()).isEqualTo(7);
        assertThat(response.a().requestedCoveragePercent()).isEqualTo(100.0);
    }

    @Test
    void aRiseInTimeInRangeNeverHidesARiseInLows() {
        // B (2–15 Nov): 60% in range, 40% high. A (16–29 Nov): 80% in range, 10% high, 10% very low.
        store(CSV, nov(2), 28, i -> i < 14 * 288 ? (i % 10 < 6 ? 120 : 200)
                : i % 10 < 8 ? 120 : i % 10 == 8 ? 200 : 50);

        PeriodComparisonResponse response = automatic(14, null, null);

        assertThat(response.a().period().startDate()).isEqualTo(nov(16));
        assertThat(response.b().period().startDate()).isEqualTo(nov(2));
        assertThat(response.a().sufficiency().status()).isEqualTo("REPRESENTATIVE");
        assertThat(response.b().sufficiency().status()).isEqualTo("REPRESENTATIVE");
        assertThat(response.status()).isEqualTo("COMPARED");
        // 4032 readings per period: the 10-reading pattern repeats 403.2 times.
        assertThat(response.deltas().tirPp()).isCloseTo(20.0, within(0.05));
        assertThat(response.deltas().tbrPp()).isCloseTo(10.0, within(0.05));
        // Both periods representative: GMI difference is allowed.
        assertThat(response.deltas().gmiPp()).isNotNull();
        assertThat(response.deltas().gmiPp()).isCloseTo(
                CgmMetrics.gmi(response.a().metrics().meanMgDl()) - CgmMetrics.gmi(response.b().metrics().meanMgDl()),
                within(1e-9));
        assertThat(codes(response)).containsExactly("TIR_ROSE", "TBR_ROSE", "VERY_LOW_ROSE");
        assertThat(note(response, "TBR_ROSE").a()).isCloseTo(10.0, within(0.05));
        assertThat(note(response, "TBR_ROSE").b()).isZero();
        // A real zero is zero; it is not "no data".
        assertThat(response.b().metrics().tbrPercent()).isEqualTo(0.0);
    }

    @Test
    void presetsHaveExactEqualLengthsAndAMissingPeriodIsNoDataNotZero() {
        store(CSV, nov(1), 29, i -> 120);

        for (int days : List.of(7, 14, 30)) {
            PeriodComparisonResponse response = automatic(days, null, null);
            assertThat(response.days()).isEqualTo(days);
            assertThat(response.a().period().endDate()).isEqualTo(nov(29));
            assertThat(response.a().period().days()).isEqualTo(days);
            assertThat(response.b().period().days()).isEqualTo(days);
            assertThat(response.b().period().endDate()).isEqualTo(response.a().period().startDate().minusDays(1));
            assertThat(Duration.between(response.a().period().from(), response.a().period().to()))
                    .isEqualTo(Duration.ofDays(days));
            assertThat(Duration.between(response.b().period().from(), response.b().period().to()))
                    .isEqualTo(Duration.ofDays(days));
        }
        // 30 days: B (1–30 Oct) has no readings, so nothing is compared and nothing is shown as zero.
        PeriodComparisonResponse month = automatic(30, null, null);
        assertThat(month.b().period().startDate()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(month.status()).isEqualTo("NO_COMMON_SOURCE");
        assertThat(month.deltas()).isNull();
        assertThat(month.a().metrics()).isNull();
        assertThat(month.candidates()).singleElement().satisfies(c -> {
            assertThat(c.readingsA()).isEqualTo(29 * 288);
            assertThat(c.readingsB()).isZero();
            assertThat(c.coverageB()).isNull();
            assertThat(c.common()).isFalse();
        });
    }

    @Test
    void customPeriodsMayBeDistantAndInEitherOrderAndOnlyTheirWindowsAreRead() {
        store(CSV, LocalDate.of(2026, 6, 1), 7, i -> 150);
        store(CSV, nov(10), 7, i -> 120);
        records.reads.clear();

        PeriodComparisonResponse later = custom(7, nov(10), LocalDate.of(2026, 6, 1));

        assertThat(later.mode()).isEqualTo("CUSTOM");
        assertThat(later.a().period().startDate()).isEqualTo(nov(10));
        assertThat(later.a().period().endDate()).isEqualTo(nov(16));
        assertThat(later.b().period().endDate()).isEqualTo(LocalDate.of(2026, 6, 7));
        assertThat(later.a().period().anchor()).isEqualTo("EXPLICIT");
        assertThat(later.deltas().meanMgDl()).isEqualTo(-30.0);
        // Exactly one read per period, never the five months in between.
        assertThat(records.reads).hasSize(2);
        assertThat(records.reads).allSatisfy(r -> assertThat(Duration.between(r[0], r[1]))
                .isEqualTo(Duration.ofDays(7)));

        PeriodComparisonResponse earlier = custom(7, LocalDate.of(2026, 6, 1), nov(10));
        // A is always the first argument, also when it is the earlier period: the sign follows A minus B.
        assertThat(earlier.deltas().meanMgDl()).isEqualTo(30.0);
        assertThat(codes(earlier)).contains("TIR_SIMILAR");
    }

    @Test
    void invalidOverlappingAndFuturePeriodsAreRejectedBeforeAnyRead() {
        store(CSV, nov(1), 29, i -> 120);
        records.reads.clear();

        assertCode(new CompareQuery(7, nov(1), nov(5), RIYADH, null, null), "PERIODS_OVERLAP");
        assertCode(new CompareQuery(7, nov(5), nov(1), RIYADH, null, null), "PERIODS_OVERLAP");
        assertCode(new CompareQuery(7, nov(25), nov(1), RIYADH, null, null), "PERIOD_IN_FUTURE");
        assertCode(new CompareQuery(7, nov(1), LocalDate.of(2027, 1, 1), RIYADH, null, null), "PERIOD_IN_FUTURE");
        assertCode(new CompareQuery(7, nov(1), null, RIYADH, null, null), "INVALID_RANGE");
        assertCode(new CompareQuery(10, null, null, RIYADH, null, null), "INVALID_PRESET");
        assertCode(new CompareQuery(7, LocalDate.of(2023, 1, 1), nov(1), RIYADH, null, null), "PERIOD_TOO_OLD");
        assertCode(new CompareQuery(7, null, null, "+03:00", null, null), "INVALID_TIME_ZONE");
        assertCode(new CompareQuery(7, null, null, RIYADH, "DEXCOM", null), "INVALID_SOURCE");
        // A source id belongs to one provider; with AUTO it would be ambiguous.
        assertCode(new CompareQuery(7, null, null, RIYADH, "AUTO", "csv-1"), "INVALID_SOURCE");
        assertCode(new CompareQuery(7, null, null, RIYADH, "CARELINK_CSV", "x".repeat(129)), "INVALID_SOURCE");
        assertThat(records.reads).isEmpty();

        // Adjacent periods and a period ending today are valid.
        assertThat(custom(7, nov(8), nov(1)).status()).isNotEqualTo("NO_COMMON_SOURCE");
        assertThat(custom(7, nov(24), nov(1)).a().period().endDate()).isEqualTo(nov(30));
    }

    @Test
    void localDaysFollowDaylightSavingAndStayEqualInCalendarDays() {
        ZoneId newYork = ZoneId.of("America/New_York");
        Instant start = LocalDate.of(2026, 10, 15).atStartOfDay(newYork).toInstant();
        Instant end = LocalDate.of(2026, 11, 5).atStartOfDay(newYork).toInstant();
        store(UID, NIGHTSCOUT, start, (int) Duration.between(start, end).toMinutes() / 5, i -> true, i -> 130);

        // A contains the end of daylight saving (1 November 2026): 169 hours. B: 168 hours.
        PeriodComparisonResponse response = service.compare(UID, new CompareQuery(7, LocalDate.of(2026, 10, 29),
                LocalDate.of(2026, 10, 15), "America/New_York", null, null));

        assertThat(Duration.between(response.a().period().from(), response.a().period().to()))
                .isEqualTo(Duration.ofHours(169));
        assertThat(Duration.between(response.b().period().from(), response.b().period().to()))
                .isEqualTo(Duration.ofHours(168));
        assertThat(response.a().metrics().coverage().expectedSlots()).isEqualTo(169 * 12);
        assertThat(response.a().metrics().coverage().percent()).isEqualTo(100.0);
        assertThat(response.b().metrics().coverage().percent()).isEqualTo(100.0);
        assertThat(response.a().dayCounts().withReadings()).isEqualTo(7);
        assertThat(response.timeZone()).isEqualTo("America/New_York");
    }

    @Test
    void bothPeriodsUseOneLogicalSourceAndAnExplicitSourceNeverFallsBack() {
        // Nightscout: period A only. CSV: both periods.
        store(NIGHTSCOUT, nov(23), 7, i -> 200);
        store(CSV, nov(16), 14, i -> 120);

        PeriodComparisonResponse auto = automatic(7, null, null);
        assertThat(auto.source().provider()).isEqualTo("CARELINK_CSV");
        assertThat(auto.source().reason()).isEqualTo("SINGLE_COMMON_SOURCE");
        assertThat(auto.a().metrics().meanMgDl()).isEqualTo(120.0);
        assertThat(auto.candidates()).extracting(SourceCandidate::provider, SourceCandidate::common,
                        SourceCandidate::selected)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("NIGHTSCOUT", false, false),
                        org.assertj.core.groups.Tuple.tuple("CARELINK_CSV", true, true));

        PeriodComparisonResponse nightscout = automatic(7, "NIGHTSCOUT", null);
        assertThat(nightscout.status()).isEqualTo("NO_COMMON_SOURCE");
        assertThat(nightscout.source().reason()).isEqualTo("REQUESTED_SOURCE_INCOMPLETE");
        assertThat(nightscout.source().provider()).isNull();
        assertThat(nightscout.a().metrics()).isNull();
        assertThat(nightscout.candidates()).singleElement().satisfies(c -> {
            assertThat(c.provider()).isEqualTo("NIGHTSCOUT");
            assertThat(c.readingsA()).isEqualTo(7 * 288);
            assertThat(c.readingsB()).isZero();
        });

        PeriodComparisonResponse missing = automatic(7, "CARELINK_CSV", "csv-2");
        assertThat(missing.status()).isEqualTo("NO_COMMON_SOURCE");
        assertThat(missing.source().requestedSourceId()).isEqualTo("csv-2");
        assertThat(missing.candidates()).isEmpty();
    }

    @Test
    void anExactSourceIdSelectsOneConnectionOfAProvider() {
        store(CSV, nov(16), 14, i -> 120);
        store(CSV_2, nov(16), 14, i -> 160);

        PeriodComparisonResponse second = automatic(7, "CARELINK_CSV", "csv-2");

        assertThat(second.source().sourceId()).isEqualTo("csv-2");
        assertThat(second.source().reason()).isEqualTo("REQUESTED");
        assertThat(second.a().metrics().meanMgDl()).isEqualTo(160.0);
        assertThat(second.candidates()).extracting(SourceCandidate::sourceId).containsExactly("csv-2");
    }

    @Test
    void autoPrefersMeaningfulCoverageInBothPeriodsAndBreaksTiesByProviderOrder() {
        // Nightscout: A complete, B only 10% of each day. CSV: A 70%, B 60% of each day.
        store(UID, NIGHTSCOUT, riyadh(nov(16)), 14 * 288, i -> i >= 7 * 288 || i % 288 < 29, i -> 140);
        store(UID, CSV, riyadh(nov(16)), 14 * 288, i -> i % 288 < (i >= 7 * 288 ? 202 : 173), i -> 120);

        PeriodComparisonResponse response = automatic(7, null, null);

        assertThat(response.source().provider()).isEqualTo("CARELINK_CSV");
        assertThat(response.source().reason()).isEqualTo("BEST_COMMON_SOURCE");
        assertThat(response.candidates()).hasSize(2).allSatisfy(c -> assertThat(c.common()).isTrue());
        // The single-period analytics would choose Nightscout, which has the most readings in A alone.
        assertThat(service.analyze(UID, new Query(7, null, null, RIYADH, null)).source().provider())
                .isEqualTo("NIGHTSCOUT");
    }

    @Test
    void identicalCandidatesAreRankedDeterministically() {
        store(NIGHTSCOUT, nov(16), 14, i -> 120);
        store(CSV, nov(16), 14, i -> 120);

        PeriodComparisonResponse response = automatic(7, null, null);

        assertThat(response.source().provider()).isEqualTo("NIGHTSCOUT");
        assertThat(response.source().reason()).isEqualTo("BEST_COMMON_SOURCE");
        assertThat(automatic(7, null, null).source().provider()).isEqualTo("NIGHTSCOUT");
    }

    @Test
    void partialAndFewerObservedDaysAreLimitationsAndUnobservedDaysAreCounted() {
        // The import ends at noon on the 28th: period A (23–29) is observed for 5.5 days, B (16–22) for 7.
        store(UID, CSV, riyadh(nov(16)), 12 * 288 + 144, i -> true, i -> 120);

        PeriodComparisonResponse response = custom(7, nov(23), nov(16));

        assertThat(response.a().period().partial()).isTrue();
        // Last reading 11:55; an import is observed through its last reading plus one cadence.
        assertThat(response.a().sufficiency().observedDays()).isCloseTo(5.5, within(1e-9));
        assertThat(response.a().dayCounts().notObserved()).isEqualTo(1);
        assertThat(response.a().dayCounts().partial()).isEqualTo(1);
        assertThat(response.a().dayCounts().withReadings()).isEqualTo(6);
        assertThat(response.a().requestedCoveragePercent()).isLessThan(response.a().metrics().coverage().percent());
        assertThat(note(response, "FEWER_DAYS_OBSERVED").period()).isEqualTo("A");
        assertThat(note(response, "PARTIAL_PERIOD").period()).isEqualTo("A");
        assertThat(response.status()).isEqualTo("COMPARED_WITH_LIMITATIONS");
    }

    @Test
    void sparseAndDissimilarCoverageIsALimitation() {
        // A: complete. B: data only during half of each day.
        store(UID, CSV, riyadh(nov(16)), 14 * 288, i -> i >= 7 * 288 || i % 288 < 144, i -> 120);

        PeriodComparisonResponse response = custom(7, nov(23), nov(16));

        assertThat(note(response, "LOW_COVERAGE").period()).isEqualTo("B");
        assertThat(note(response, "COVERAGE_DIFFERS")).satisfies(n -> {
            assertThat(n.a()).isEqualTo(100.0);
            assertThat(n.b()).isEqualTo(50.0);
            assertThat(n.difference()).isEqualTo(50.0);
        });
        assertThat(response.b().dayCounts().withReadings()).isEqualTo(7);
    }

    @Test
    void anIrregularCadenceIsALimitation() {
        // A: complete, but at alternating 3 / 7 minute intervals. B: regular five-minute readings.
        List<RawGlucoseRecord> irregular = new ArrayList<>();
        Instant at = riyadh(nov(23));
        for (int i = 0; at.isBefore(riyadh(nov(30))); i++) {
            irregular.add(GlucoseFixtures.reading("irr-" + i, at, 120));
            at = at.plus(Duration.ofMinutes(i % 2 == 0 ? 3 : 7));
        }
        ingestion.ingestReadings(UID, NIGHTSCOUT, irregular, null);
        store(NIGHTSCOUT, nov(16), 7, i -> 120);

        PeriodComparisonResponse response = custom(7, nov(23), nov(16));

        assertThat(note(response, "IRREGULAR_CADENCE").period()).isEqualTo("A");
        assertThat(response.a().metrics().cadence().regular()).isFalse();
        assertThat(response.b().metrics().cadence().regular()).isTrue();
        assertThat(response.status()).isEqualTo("COMPARED_WITH_LIMITATIONS");
    }

    @Test
    void withoutDataNothingIsComparedAndAnotherUsersDataIsInvisible() {
        store("user-b", NIGHTSCOUT, riyadh(nov(16)), 14 * 288, i -> true, i -> 150);

        PeriodComparisonResponse response = automatic(7, null, null);

        assertThat(response.status()).isEqualTo("NO_COMMON_SOURCE");
        assertThat(response.source().reason()).isEqualTo("NO_COMMON_SOURCE");
        assertThat(response.candidates()).isEmpty();
        assertThat(response.a().period().anchor()).isEqualTo("TODAY");
        assertThat(response.a().period().endDate()).isEqualTo(nov(30));
        assertThat(response.b().metrics()).isNull();
        assertThat(response.notes()).isEmpty();
        assertThat(response.patternChanges()).isEmpty();
        // Another user's source id is not found either.
        assertThat(automatic(7, "NIGHTSCOUT", "site-1").candidates()).isEmpty();
    }

    @Test
    void patternChangesStateEachPeriodsEvidenceAndNeverCallAMissingBlockAbsent() {
        // A (23–29): every night 00:00–00:30 below 70. B (16–22): in range all day.
        store(CSV, nov(16), 14, i -> i >= 7 * 288 && i % 288 < 6 ? 60 : 120);

        PeriodComparisonResponse response = automatic(7, null, null);

        PatternChange lows = response.patternChanges().stream().filter(c -> c.kind().equals("LOW")).findFirst()
                .orElseThrow();
        assertThat(lows.blockStartHour()).isZero();
        assertThat(lows.blockEndHour()).isEqualTo(3);
        assertThat(lows.a().status()).isEqualTo("DETECTED");
        assertThat(lows.a().affectedDays()).isEqualTo(7);
        assertThat(lows.a().eligibleDays()).isEqualTo(7);
        assertThat(lows.b().status()).isEqualTo("NOT_DETECTED");
        assertThat(lows.b().eligibleDays()).isEqualTo(7);
        assertThat(lows.b().affectedDays()).isNull();
    }

    @Test
    void aBlockWithoutDataInOnePeriodHasInsufficientEvidenceNotAnAbsentPattern() {
        // As above, but B has no readings between 00:00 and 03:00.
        store(UID, CSV, riyadh(nov(16)), 14 * 288, i -> i >= 7 * 288 || i % 288 >= 36,
                i -> i >= 7 * 288 && i % 288 < 6 ? 60 : 120);

        PatternChange lows = automatic(7, null, null).patternChanges().get(0);

        assertThat(lows.kind()).isEqualTo("LOW");
        assertThat(lows.a().status()).isEqualTo("DETECTED");
        assertThat(lows.b().status()).isEqualTo("INSUFFICIENT_EVIDENCE");
        assertThat(lows.b().eligibleDays()).isZero();
    }

    private void assertCode(CompareQuery query, String code) {
        assertThatThrownBy(() -> service.compare(UID, query)).isInstanceOf(InvalidAnalyticsQueryException.class)
                .satisfies(e -> assertThat(((InvalidAnalyticsQueryException) e).code()).isEqualTo(code));
    }
}
