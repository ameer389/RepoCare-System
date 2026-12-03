package com.repocare.backend.glucose.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.repocare.backend.firebase.repository.InMemoryGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.InMemoryGlucoseSourceRepository;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.AnalyticsResponse;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Day;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.SourceTreatments;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.InvalidAnalyticsQueryException;
import com.repocare.backend.glucose.analytics.GlucoseAnalyticsService.Query;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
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
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;

/** The analytics service over in-memory canonical storage, with synthetic data only. */
class GlucoseAnalyticsServiceTests {

    private static final String UID = "user-a";
    private static final String RIYADH = "Asia/Riyadh";
    private static final ZoneId RIYADH_ZONE = ZoneId.of(RIYADH);
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final GlucoseSource NIGHTSCOUT = GlucoseFixtures.NIGHTSCOUT;
    private static final GlucoseSource CSV = new GlucoseSource(GlucoseProvider.CARELINK_CSV, "csv-1");
    private static final LocalDate NOV_1 = LocalDate.of(2026, 11, 1);

    private final InMemoryGlucoseRecordRepository records = new InMemoryGlucoseRecordRepository();
    private final InMemoryGlucoseSourceRepository sources = new InMemoryGlucoseSourceRepository();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final GlucoseIngestionService ingestion = new GlucoseIngestionService(
            new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
            new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);
    private final GlucoseAnalyticsService service = new GlucoseAnalyticsService(records, sources,
            AnalyticsPolicy.DEFAULT, clock);

    private static RawGlucoseRecord csv(Instant at, double mgDl, MeasurementType type) {
        String local = at.atZone(RIYADH_ZONE).toLocalDateTime().toString().replace('T', ' ');
        return new RawGlucoseRecord(null, mgDl, "mg/dL", SourceTimestamp.ofLocalText(local, RIYADH), null, null,
                type, null);
    }

    /** {@code count} five-minute CSV CGM readings from {@code start}; value of the i-th reading from {@code value}. */
    private void importCsv(Instant start, int count, IntToDoubleFunction value) {
        List<RawGlucoseRecord> raws = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            raws.add(csv(start.plus(Duration.ofMinutes(5L * i)), value.applyAsDouble(i), MeasurementType.CGM));
        }
        ingestion.ingestReadings(UID, CSV, raws, null);
    }

    private void syncNightscout(String uid, Instant start, int count, IntToDoubleFunction value) {
        List<RawGlucoseRecord> raws = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            raws.add(GlucoseFixtures.reading("ns-" + i, start.plus(Duration.ofMinutes(5L * i)),
                    value.applyAsDouble(i)));
        }
        ingestion.ingestReadings(uid, NIGHTSCOUT, raws, null);
    }

    private static Instant riyadh(LocalDate date) {
        return date.atStartOfDay(RIYADH_ZONE).toInstant();
    }

    private AnalyticsResponse analyze(Integer days, LocalDate start, LocalDate end, String source) {
        return service.analyze(UID, new Query(days, start, end, RIYADH, source));
    }

    @Test
    void aCsvOnlyUserGetsAPeriodAnchoredAtTheirLatestDataWithExactMetrics() {
        // 14 complete local days, alternating 100 / 200 mg/dL.
        importCsv(riyadh(NOV_1), 14 * 288, i -> i % 2 == 0 ? 100 : 200);

        AnalyticsResponse response = analyze(14, null, null, null);

        assertThat(response.methodologyVersion()).isEqualTo("glucose-analytics-1");
        assertThat(response.period().startDate()).isEqualTo(NOV_1);
        assertThat(response.period().endDate()).isEqualTo(NOV_1.plusDays(13));
        assertThat(response.period().anchor()).isEqualTo("LATEST_DATA");
        assertThat(response.period().partial()).isFalse();
        assertThat(response.source().provider()).isEqualTo("CARELINK_CSV");
        assertThat(response.source().kind()).isEqualTo("IMPORT");
        assertThat(response.source().live()).isFalse();
        assertThat(response.source().reason()).isEqualTo("SINGLE_SOURCE");
        assertThat(response.metrics().readings()).isEqualTo(4032);
        assertThat(response.metrics().meanMgDl()).isEqualTo(150.0);
        assertThat(response.metrics().sdMgDl()).isEqualTo(50.0);
        assertThat(response.metrics().cvPercent()).isCloseTo(100.0 / 3, within(1e-9));
        assertThat(response.metrics().gmiPercent()).isCloseTo(3.31 + 0.02392 * 150, within(1e-12));
        assertThat(response.metrics().tirPercent()).isEqualTo(50.0);
        assertThat(response.metrics().tarPercent()).isEqualTo(50.0);
        assertThat(response.metrics().tbrPercent()).isZero();
        assertThat(response.metrics().coverage().percent()).isEqualTo(100.0);
        assertThat(response.metrics().coverage().expectedSlots()).isEqualTo(4032);
        assertThat(response.metrics().coverage().gapCount()).isZero();
        assertThat(response.metrics().cadence().seconds()).isEqualTo(300);
        assertThat(response.sufficiency().status()).isEqualTo("REPRESENTATIVE");
        assertThat(response.days()).hasSize(14).allSatisfy(d -> assertThat(d.status()).isEqualTo("COMPLETE"));
        assertThat(response.hours()).hasSize(24).allSatisfy(h -> assertThat(h.readings()).isEqualTo(168));
        assertThat(response.hours().get(0).medianMgDl()).isEqualTo(150.0);
        assertThat(response.patterns().status()).isEqualTo("NONE_DETECTED");
        assertThat(response.comparison().status()).isEqualTo("NO_PRIOR_DATA");
        assertThat(response.comparison().deltas()).isNull();
    }

    @Test
    void aPartialPeriodNeverCountsUnobservedTimeAndSuppressesGmi() {
        importCsv(riyadh(NOV_1), 14 * 288, i -> 120);

        AnalyticsResponse response = analyze(7, null, NOV_1.plusDays(14), null);

        assertThat(response.period().startDate()).isEqualTo(NOV_1.plusDays(8));
        assertThat(response.period().partial()).isTrue();
        assertThat(response.period().measureEnd()).isEqualTo(riyadh(NOV_1.plusDays(14)));
        assertThat(response.metrics().coverage().expectedSlots()).isEqualTo(6 * 288);
        assertThat(response.metrics().coverage().percent()).isEqualTo(100.0);
        assertThat(response.days().get(6).status()).isEqualTo("NOT_OBSERVED");
        assertThat(response.days().get(6).readings()).isZero();
        assertThat(response.sufficiency().status()).isEqualTo("DESCRIPTIVE");
        assertThat(response.sufficiency().reasons()).containsExactly("PERIOD_TOO_SHORT");
        assertThat(response.sufficiency().observedDays()).isEqualTo(6.0);
        assertThat(response.metrics().gmiPercent()).isNull();
        assertThat(response.metrics().gmiSuppressedReason()).isEqualTo("PERIOD_TOO_SHORT");
        assertThat(response.metrics().meanMgDl()).isEqualTo(120.0);
    }

    @Test
    void aLiveSyncPeriodEndsNowAndNotAtTheEndOfToday() {
        Instant start = NOW.minus(Duration.ofDays(2));
        syncNightscout(UID, start, 576, i -> 140);

        AnalyticsResponse response = analyze(7, null, null, null);

        assertThat(response.source().kind()).isEqualTo("SYNC");
        assertThat(response.source().live()).isTrue();
        assertThat(response.period().endDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(response.period().measureEnd()).isEqualTo(NOW);
        assertThat(response.period().partial()).isTrue();
        assertThat(response.metrics().coverage().percent()).isLessThan(100.0);
        assertThat(response.days().get(6).status()).isEqualTo("PARTIAL");
        assertThat(response.sufficiency().reasons()).contains("PERIOD_TOO_SHORT", "LOW_COVERAGE");
    }

    @Test
    void overlappingSourcesAreNeverAddedTogether() {
        importCsv(riyadh(NOV_1), 14 * 288, i -> 100);
        syncNightscout(UID, riyadh(NOV_1.plusDays(10)), 4 * 288, i -> 200);

        AnalyticsResponse auto = analyze(null, NOV_1, NOV_1.plusDays(13), "AUTO");
        assertThat(auto.source().provider()).isEqualTo("CARELINK_CSV");
        assertThat(auto.source().reason()).isEqualTo("MULTIPLE_SOURCES_NOT_COMBINED");
        assertThat(auto.source().excluded()).singleElement()
                .satisfies(e -> assertThat(e.cgmReadings()).isEqualTo(4 * 288));
        assertThat(auto.metrics().readings()).isEqualTo(14 * 288);
        assertThat(auto.metrics().meanMgDl()).isEqualTo(100.0);

        AnalyticsResponse nightscout = analyze(null, NOV_1, NOV_1.plusDays(13), "NIGHTSCOUT");
        assertThat(nightscout.source().provider()).isEqualTo("NIGHTSCOUT");
        assertThat(nightscout.source().reason()).isEqualTo("REQUESTED");
        assertThat(nightscout.source().excluded()).isEmpty();
        assertThat(nightscout.metrics().readings()).isEqualTo(4 * 288);
        assertThat(nightscout.metrics().meanMgDl()).isEqualTo(200.0);
        assertThat(nightscout.metrics().coverage().percent()).isLessThan(100.0);
    }

    @Test
    void choosingOneSourceStatesWhatTheOtherHoldsInGapsAndAfterTheEnd() {
        // CSV: 14 days with a two-hour gap on day 5. Nightscout: exactly that gap, and the day after the CSV ends.
        Instant gapStart = riyadh(NOV_1.plusDays(4)).plus(Duration.ofHours(10));
        Instant gapEnd = gapStart.plus(Duration.ofHours(2));
        List<RawGlucoseRecord> csvRaws = new ArrayList<>();
        List<RawGlucoseRecord> nsRaws = new ArrayList<>();
        for (int i = 0; i < 14 * 288; i++) {
            Instant at = riyadh(NOV_1).plus(Duration.ofMinutes(5L * i));
            if (!at.isBefore(gapStart) && at.isBefore(gapEnd)) {
                nsRaws.add(GlucoseFixtures.reading("g-" + i, at, 180));
            } else {
                csvRaws.add(csv(at, 120, MeasurementType.CGM));
            }
        }
        for (int i = 0; i < 288; i++) {
            nsRaws.add(GlucoseFixtures.reading("d-" + i, riyadh(NOV_1.plusDays(14)).plus(Duration.ofMinutes(5L * i)),
                    200));
        }
        ingestion.ingestReadings(UID, CSV, csvRaws, null);
        ingestion.ingestReadings(UID, NIGHTSCOUT, nsRaws, null);

        AnalyticsResponse response = analyze(null, NOV_1, NOV_1.plusDays(14), "AUTO");

        assertThat(response.source().provider()).isEqualTo("CARELINK_CSV");
        assertThat(response.metrics().readings()).isEqualTo(14 * 288 - 24);
        assertThat(response.metrics().meanMgDl()).isEqualTo(120.0);
        assertThat(response.period().measureEnd()).isEqualTo(riyadh(NOV_1.plusDays(14)));
        assertThat(response.days().get(14).status()).isEqualTo("NOT_OBSERVED");
        assertThat(response.source().excluded()).singleElement().satisfies(other -> {
            assertThat(other.provider()).isEqualTo("NIGHTSCOUT");
            assertThat(other.cgmReadings()).isEqualTo(24 + 288);
            assertThat(other.readingsInSelectedGaps()).isEqualTo(24);
            assertThat(other.readingsAfterSelectedEnd()).isEqualTo(288);
            assertThat(other.firstReadingAt()).isEqualTo(gapStart);
        });
    }

    @Test
    void meterReadingsDuplicatesAndConflictsNeverEnterCgmMetrics() {
        Instant t = riyadh(NOV_1).plus(Duration.ofHours(8));
        ingestion.ingestReadings(UID, CSV, List.of(
                csv(t, 100, MeasurementType.CGM),
                csv(t.plusSeconds(300), 110, MeasurementType.CGM),
                csv(t.plusSeconds(300), 110, MeasurementType.CGM), // identical duplicate: counted once
                csv(t.plusSeconds(600), 120, MeasurementType.CGM),
                csv(t.plusSeconds(600), 300, MeasurementType.CGM), // conflict: neither counts
                csv(t.plusSeconds(900), 400, MeasurementType.METER)), null);

        AnalyticsResponse response = analyze(7, null, null, null);

        assertThat(response.metrics().readings()).isEqualTo(2);
        assertThat(response.metrics().meanMgDl()).isEqualTo(105.0);
        assertThat(response.meter().readings()).isEqualTo(1);
        assertThat(response.metrics().maxMgDl()).isEqualTo(110.0);
    }

    @Test
    void anotherUsersDataIsInvisible() {
        syncNightscout("user-b", NOW.minus(Duration.ofDays(1)), 100, i -> 150);

        AnalyticsResponse response = analyze(14, null, null, null);

        assertThat(response.sufficiency().status()).isEqualTo("NO_DATA");
        assertThat(response.sufficiency().reasons()).containsExactly("NO_READINGS");
        assertThat(response.period().anchor()).isEqualTo("TODAY");
        assertThat(response.source().reason()).isEqualTo("NO_SOURCE");
        assertThat(response.metrics().readings()).isZero();
        assertThat(response.metrics().meanMgDl()).isNull();
        assertThat(response.metrics().tirPercent()).isNull();
        assertThat(response.metrics().gmiPercent()).isNull();
        assertThat(response.patterns().status()).isEqualTo("INSUFFICIENT_EVIDENCE");
        assertThat(response.treatments().combined()).isNull();
    }

    @Test
    void equalPeriodsAreComparedInAbsoluteAndPercentagePointDifferences() {
        // 28 days: the first 14 alternate 100 / 200, the last 14 alternate 120 / 220.
        importCsv(riyadh(NOV_1), 28 * 288, i -> i < 14 * 288 ? (i % 2 == 0 ? 100 : 200) : (i % 2 == 0 ? 120 : 220));

        AnalyticsResponse response = analyze(14, null, null, null);

        assertThat(response.comparison().status()).isEqualTo("COMPARED");
        assertThat(response.comparison().previousStartDate()).isEqualTo(NOV_1);
        assertThat(response.comparison().previousEndDate()).isEqualTo(NOV_1.plusDays(13));
        assertThat(response.comparison().deltas().meanMgDl()).isCloseTo(20.0, within(1e-9));
        assertThat(response.comparison().deltas().sdMgDl()).isCloseTo(0.0, within(1e-9));
        assertThat(response.comparison().deltas().gmiPp()).isCloseTo(0.02392 * 20, within(1e-9));
        assertThat(response.comparison().deltas().tirPp()).isCloseTo(0.0, within(1e-9));
        assertThat(response.comparison().previous().coveragePercent()).isEqualTo(100.0);
    }

    @Test
    void aShortPriorPeriodIsComparedWithLimitations() {
        importCsv(riyadh(NOV_1.plusDays(5)), 23 * 288, i -> 150);

        AnalyticsResponse response = analyze(14, null, null, null);

        assertThat(response.comparison().status()).isEqualTo("COMPARED_WITH_LIMITATIONS");
        assertThat(response.comparison().previous().sufficiency()).isEqualTo("DESCRIPTIVE");
        assertThat(response.comparison().deltas().gmiPp()).isNull();
        assertThat(response.comparison().deltas().meanMgDl()).isEqualTo(0.0);
    }

    @Test
    void treatmentsArePerSourceContextAndNeverCombinedAcrossSources() {
        Instant t = riyadh(NOV_1).plus(Duration.ofHours(12));
        importCsv(riyadh(NOV_1), 288, i -> 150);
        String local = t.atZone(RIYADH_ZONE).toLocalDateTime().toString().replace('T', ' ');
        ingestion.ingestTreatments(UID, CSV, List.of(
                new RawTreatmentRecord(null, TreatmentType.MEAL_BOLUS, "Meal", SourceTimestamp.ofLocalText(local,
                        RIYADH), null, 45.0, 4.5, InsulinMeasure.DELIVERED, null, List.of(), null),
                new RawTreatmentRecord(null, TreatmentType.BOLUS, "Bolus", SourceTimestamp.ofLocalText(
                        t.plusSeconds(3600).atZone(RIYADH_ZONE).toLocalDateTime().toString().replace('T', ' '),
                        RIYADH), null, null, 2.0, InsulinMeasure.PROGRAMMED, null, List.of(), null)), null);

        AnalyticsResponse single = analyze(7, null, null, null);
        assertThat(single.treatments().insulinComplete()).isFalse();
        assertThat(single.treatments().combined().deliveredBoluses()).isEqualTo(1);
        assertThat(single.treatments().combined().deliveredBolusUnits()).isEqualTo(4.5);
        assertThat(single.treatments().combined().carbEntries()).isEqualTo(1);
        assertThat(single.treatments().combined().carbGrams()).isEqualTo(45.0);
        assertThat(single.treatments().combined().otherInsulinRecords()).isEqualTo(1);

        ingestion.ingestTreatments(UID, NIGHTSCOUT, List.of(GlucoseFixtures.bolus("b-1", t, 4.5, null)), null);
        AnalyticsResponse both = analyze(7, null, null, null);
        assertThat(both.treatments().combined()).isNull();
        assertThat(both.treatments().combinedUnavailableReason()).isEqualTo("CROSS_SOURCE_TREATMENTS_UNVERIFIED");
        assertThat(both.treatments().sources()).extracting(SourceTreatments::provider)
                .containsExactly("NIGHTSCOUT", "CARELINK_CSV");
    }

    @Test
    void localDaysFollowDaylightSavingInTheRequestedZone() {
        ZoneId newYork = ZoneId.of("America/New_York");
        Instant start = LocalDate.of(2026, 3, 7).atStartOfDay(newYork).toInstant();
        Instant end = LocalDate.of(2026, 3, 10).atStartOfDay(newYork).toInstant();
        int count = (int) Duration.between(start, end).toMinutes() / 5;
        syncNightscout(UID, start, count, i -> 130);

        AnalyticsResponse response = service.analyze(UID, new Query(null, LocalDate.of(2026, 3, 7),
                LocalDate.of(2026, 3, 9), "America/New_York", null));

        List<Day> days = response.days();
        assertThat(days).extracting(Day::readings).containsExactly(288, 276, 288);
        assertThat(Duration.between(days.get(1).from(), days.get(1).to())).isEqualTo(Duration.ofHours(23));
        assertThat(days).allSatisfy(d -> assertThat(d.coveragePercent()).isEqualTo(100.0));
        assertThat(response.metrics().coverage().expectedSlots()).isEqualTo(count);
        assertThat(response.period().days()).isEqualTo(3);
    }

    @Test
    void invalidQueriesAreRejectedWithACode() {
        assertCode(new Query(14, null, null, null, null), "INVALID_TIME_ZONE");
        assertCode(new Query(14, null, null, "Mars/Olympus", null), "INVALID_TIME_ZONE");
        assertCode(new Query(14, null, null, "+03:00", null), "INVALID_TIME_ZONE");
        assertCode(new Query(14, null, null, "UTC+03:00", null), "INVALID_TIME_ZONE");
        assertCode(new Query(10, null, null, RIYADH, null), "INVALID_PRESET");
        assertCode(new Query(null, NOV_1, null, RIYADH, null), "INVALID_RANGE");
        assertCode(new Query(7, NOV_1, NOV_1.plusDays(6), RIYADH, null), "INVALID_RANGE");
        assertCode(new Query(null, NOV_1, NOV_1.minusDays(1), RIYADH, null), "INVALID_RANGE");
        assertCode(new Query(null, NOV_1, NOV_1.plusDays(31), RIYADH, null), "INVALID_RANGE");
        assertCode(new Query(null, LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 6), RIYADH, null),
                "INVALID_RANGE");
        assertCode(new Query(7, null, LocalDate.of(2027, 1, 30), RIYADH, null), "INVALID_RANGE");
        assertCode(new Query(14, null, null, RIYADH, "DEXCOM"), "INVALID_SOURCE");

        // The largest explicit range is accepted.
        assertThat(service.analyze(UID, new Query(null, NOV_1, NOV_1.plusDays(30), RIYADH, null)).period().days())
                .isEqualTo(31);
    }

    private void assertCode(Query query, String code) {
        assertThatThrownBy(() -> service.analyze(UID, query)).isInstanceOf(InvalidAnalyticsQueryException.class)
                .satisfies(e -> assertThat(((InvalidAnalyticsQueryException) e).code()).isEqualTo(code));
    }
}
