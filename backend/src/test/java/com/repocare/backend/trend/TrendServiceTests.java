package com.repocare.backend.trend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorReadingService;
import com.repocare.backend.trend.dto.GetTrendsResponse;
import com.repocare.backend.trend.dto.TrendPointResponse;
import com.repocare.backend.trend.dto.TrendResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TrendServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final Instant GENERATED_AT = Instant.parse("2026-09-19T10:00:00Z");

    private final MedicalReportReadRepository repository = mock(MedicalReportReadRepository.class);
    // Unstubbed, this returns no daily points, so the biomarker scenarios below run exactly as before.
    private final SensorReadingService sensorReadingService = mock(SensorReadingService.class);
    private final TrendService service = new TrendService(
            repository,
            sensorReadingService,
            new TrendDirectionCalculator(),
            Clock.fixed(GENERATED_AT, ZoneOffset.UTC)
    );

    @BeforeEach
    void defaultToNoReports() {
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of());
    }

    @Test
    void usesOnlyAuthenticatedUidAndReturnsInjectableGenerationTime() {
        GetTrendsResponse response = service.getTrends(PRINCIPAL, null, null, null, null);

        assertThat(response.generatedAt()).isEqualTo(GENERATED_AT);
        verify(repository).findByUidOrderByUploadedAtDesc("uid-123");
    }

    @Test
    void sensorAndHealthScoreCategoriesRemainEmptyWithoutQueryingMedicalReports() {
        GetTrendsResponse sensors = service.getTrends(PRINCIPAL, "SENSOR", null, null, null);
        GetTrendsResponse healthScore = service.getTrends(PRINCIPAL, "HEALTH_SCORE", null, null, null);

        assertEmptyShape(sensors);
        assertEmptyShape(healthScore);
        verifyNoInteractions(repository);
    }

    @Test
    void validatesCategoryRangeAndPositiveLimitAsTrendSpecificErrors() {
        assertValidation("category", () -> service.getTrends(PRINCIPAL, "biomarker", null, null, null));
        assertValidation("from", () -> service.getTrends(
                PRINCIPAL, null, LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1), null));
        assertValidation("limit", () -> service.getTrends(PRINCIPAL, null, null, null, 0));
        assertValidation("limit", () -> service.getTrends(PRINCIPAL, null, null, null, -1));
        verify(repository, never()).findByUidOrderByUploadedAtDesc(PRINCIPAL.uid());
    }

    @Test
    void eligibilityUsesCompletedExactValuesAndPreservesMedicalTruth() {
        LocalDate date1 = LocalDate.of(2026, 1, 10);
        LocalDate date2 = LocalDate.of(2026, 2, 10);
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                report("not-complete", "FAILED", date1, Instant.parse("2030-01-01T00:00:00Z"),
                        biomarker("LDL", 999.0, ValueComparator.EQ, "HIGH")),
                report("no-dates-at-all", "COMPLETED", null, null,
                        biomarker("LDL", 999.0, ValueComparator.EQ, "HIGH")),
                report("report-2", "COMPLETED", date2, Instant.parse("2020-01-01T00:00:00Z"),
                        biomarker("LDL", 110.0, ValueComparator.EQ, "HIGH"),
                        biomarker("NULL_VALUE", null, ValueComparator.EQ, null),
                        biomarker("NULL_COMPARATOR", 1.0, null, null),
                        biomarker("LT", 1.0, ValueComparator.LT, null),
                        biomarker("LTE", 1.0, ValueComparator.LTE, null),
                        biomarker("GT", 1.0, ValueComparator.GT, null),
                        biomarker("GTE", 1.0, ValueComparator.GTE, null)),
                report("report-1", "COMPLETED", date1, Instant.parse("2035-01-01T00:00:00Z"),
                        biomarker("LDL", 100.0, ValueComparator.EQ, "NORMAL"))
        ));

        GetTrendsResponse response = service.getTrends(PRINCIPAL, "BIOMARKER", null, null, null);

        assertThat(response.biomarkerTrends()).hasSize(1);
        TrendResponse trend = response.biomarkerTrends().get(0);
        assertThat(trend.code()).isEqualTo("LDL");
        assertThat(trend.direction()).isEqualTo("UNKNOWN");
        assertThat(trend.points()).extracting(TrendPointResponse::recordedDate).containsExactly(date1, date2);
        assertThat(trend.points()).extracting(TrendPointResponse::sourceId)
                .containsExactly("report-1", "report-2");
        assertThat(trend.points()).extracting(TrendPointResponse::flag).containsExactly("NORMAL", "HIGH");
        assertThat(trend.points()).extracting(TrendPointResponse::quality).containsOnlyNulls();
        assertThat(trend.points()).extracting(TrendPointResponse::sourceType).containsOnly("MEDICAL_REPORT");
    }

    @Test
    void reportWithoutReportDateUsesTheRiyadhDateOfUploadedAtLikeHealthSummary() {
        // TR-1: 2026-03-09T21:30Z is 2026-03-10 00:30 in Riyadh.
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                report("legacy", "COMPLETED", null, Instant.parse("2026-03-09T21:30:00Z"),
                        biomarker("LDL", 130.0, ValueComparator.EQ, "HIGH")),
                datedReport("report-1", 10, 100.0)));

        TrendResponse trend = onlyTrend(service.getTrends(PRINCIPAL, "BIOMARKER", null, null, null));

        assertThat(trend.points()).extracting(TrendPointResponse::recordedDate)
                .containsExactly(LocalDate.of(2026, 1, 10), LocalDate.of(2026, 3, 10));
        assertThat(trend.points()).extracting(TrendPointResponse::sourceId).containsExactly("report-1", "legacy");
        assertThat(trend.points()).extracting(TrendPointResponse::flag).containsExactly("NORMAL", "HIGH");
    }

    @Test
    void dateFiltersApplyToTheEffectiveDateOfAReportWithoutReportDate() {
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                report("legacy", "COMPLETED", null, Instant.parse("2026-03-09T21:30:00Z"),
                        biomarker("LDL", 130.0, ValueComparator.EQ, "HIGH")),
                datedReport("report-1", 10, 100.0)));

        GetTrendsResponse riyadhDay = service.getTrends(PRINCIPAL, "BIOMARKER",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 10), null);
        GetTrendsResponse utcDayOnly = service.getTrends(PRINCIPAL, "BIOMARKER",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 9), null);

        assertThat(onlyTrend(riyadhDay).points()).hasSize(2);
        assertThat(utcDayOnly.biomarkerTrends()).isEmpty();
    }

    @Test
    void onePointIsOmittedAndBoundedValuesDoNotSatisfyMinimumPointCount() {
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                report("report-1", "COMPLETED", LocalDate.of(2026, 1, 1), Instant.EPOCH,
                        biomarker("LDL", 100.0, ValueComparator.EQ, "NORMAL")),
                report("report-2", "COMPLETED", LocalDate.of(2026, 2, 1), Instant.EPOCH,
                        biomarker("LDL", 110.0, ValueComparator.LT, "NORMAL"))
        ));

        assertThat(service.getTrends(PRINCIPAL, null, null, null, null).biomarkerTrends()).isEmpty();
    }

    @Test
    void twoPointsReturnUnknownWithDeterministicHistorySummary() {
        stubSeries("LDL", 100.0, 110.0);

        TrendResponse trend = onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null));

        assertThat(trend.trendId()).isEqualTo("biomarker:LDL");
        assertThat(trend.category()).isEqualTo("BIOMARKER");
        assertThat(trend.direction()).isEqualTo("UNKNOWN");
        assertThat(trend.summary().title()).isEqualTo("LDL display history");
        assertThat(trend.summary().message()).isEqualTo(
                "Two LDL display results are available. More usable dates are needed to determine a direction.");
    }

    @Test
    void classifiesDirectionsAndCreatesCorrespondingDeterministicSummaries() {
        assertDirectionAndMessage(List.of(100.0, 106.0, 112.0), "INCREASING", "values increased");
        assertDirectionAndMessage(List.of(112.0, 106.0, 100.0), "DECREASING", "values decreased");
        assertDirectionAndMessage(List.of(100.0, 103.0, 105.0), "STABLE", "remained relatively stable");
        assertDirectionAndMessage(List.of(100.0, 110.0, 100.0), "FLUCTUATING", "moved up and down");
    }

    @Test
    void unlistedCodeUsesGenericFivePercentTolerance() {
        stubSeries("UNLISTED", 100.0, 106.0, 112.0);

        assertThat(onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null)).direction())
                .isEqualTo("INCREASING");
    }

    @ParameterizedTest
    @CsvSource({
            "ALT, 12.6",
            "AST, 8.6",
            "BILIRUBIN_TOTAL, 20.2",
            "TRIGLYCERIDES, 19.8",
            "LDL_C, 7.4",
            "NEUT_ABS, 12.5",
            "UREA, 13.1"
    })
    void approvedExactCodesUseTheirExactEflmInformedDirectionalNoiseTolerance(
            String code,
            double tolerancePercent
    ) {
        double toleranceAtSeriesLevel = 500.0d * tolerancePercent / 100.0d;
        stubSeries(
                code,
                500.0d - toleranceAtSeriesLevel + 0.01d,
                500.0d,
                500.0d + toleranceAtSeriesLevel - 0.01d
        );

        assertThat(onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null)).direction())
                .isEqualTo("STABLE");

        stubSeries(
                code,
                500.0d - toleranceAtSeriesLevel - 0.01d,
                500.0d,
                500.0d + toleranceAtSeriesLevel + 0.01d
        );

        assertThat(onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null)).direction())
                .isEqualTo("INCREASING");
    }

    @Test
    void neutrophilPercentageDoesNotUseAbsoluteCountOverride() {
        stubSeries("NEUT_PCT", 100.0, 106.0, 112.0);

        assertThat(onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null)).direction())
                .isEqualTo("INCREASING");
    }

    @Test
    void movementBeyondAltToleranceStillBecomesDirectional() {
        stubSeries("ALT", 100.0, 120.0, 140.0);

        assertThat(onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null)).direction())
                .isEqualTo("INCREASING");
    }

    @Test
    void sameDayIdenticalPointsAreReturnedSeparatelyButCountOnceForDirection() {
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                datedReport("report-b", 1, 100.0),
                datedReport("report-a", 1, 100.0),
                datedReport("report-2", 2, 110.0),
                datedReport("report-3", 3, 120.0)
        ));

        TrendResponse trend = onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null));

        assertThat(trend.points()).hasSize(4);
        assertThat(trend.points()).extracting(TrendPointResponse::sourceId)
                .containsExactly("report-a", "report-b", "report-2", "report-3");
        assertThat(trend.direction()).isEqualTo("INCREASING");
    }

    @Test
    void conflictingSameDayIsExcludedOnlyFromDirectionCalculation() {
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                datedReport("conflict-a", 1, 50.0),
                datedReport("conflict-b", 1, 500.0),
                datedReport("report-2", 2, 100.0),
                datedReport("report-3", 3, 110.0),
                datedReport("report-4", 4, 120.0)
        ));

        TrendResponse trend = onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null));

        assertThat(trend.points()).hasSize(5);
        assertThat(trend.direction()).isEqualTo("INCREASING");
    }

    @Test
    void ambiguityThatLeavesFewerThanThreeDatesReturnsUnknown() {
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                datedReport("conflict-a", 1, 50.0),
                datedReport("conflict-b", 1, 500.0),
                datedReport("report-2", 2, 100.0),
                datedReport("report-3", 3, 110.0)
        ));

        TrendResponse trend = onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null));

        assertThat(trend.direction()).isEqualTo("UNKNOWN");
        assertThat(trend.summary().message()).isEqualTo(
                "LDL display has multiple historical results, but there are not enough unambiguous dates to determine a direction.");
    }

    @Test
    void dateFiltersAreInclusiveAndLimitSelectsLatestPointsThenReturnsThemAscending() {
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                datedReport("report-1", 1, 100.0),
                datedReport("report-2", 2, 130.0),
                datedReport("report-3", 3, 100.0),
                datedReport("report-4", 4, 90.0),
                datedReport("report-5", 5, 80.0)
        ));

        GetTrendsResponse response = service.getTrends(
                PRINCIPAL,
                "BIOMARKER",
                LocalDate.of(2026, 1, 2),
                LocalDate.of(2026, 1, 4),
                3
        );
        TrendResponse trend = onlyTrend(response);

        assertThat(trend.points()).extracting(TrendPointResponse::recordedDate).containsExactly(
                LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 3), LocalDate.of(2026, 1, 4));
        assertThat(trend.direction()).isEqualTo("DECREASING");
    }

    @Test
    void directionIsCalculatedAfterLimit() {
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                datedReport("report-1", 1, 100.0),
                datedReport("report-2", 2, 130.0),
                datedReport("report-3", 3, 100.0),
                datedReport("report-4", 4, 90.0)
        ));

        TrendResponse full = onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null));
        TrendResponse limited = onlyTrend(service.getTrends(PRINCIPAL, null, null, null, 3));

        assertThat(full.direction()).isEqualTo("FLUCTUATING");
        assertThat(limited.direction()).isEqualTo("DECREASING");
    }

    @Test
    void trendOrderUsesCanonicalCodeAndSameDateOrderUsesSourceId() {
        LocalDate date = LocalDate.of(2026, 1, 1);
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                report("z-report", "COMPLETED", date, Instant.EPOCH,
                        biomarker("ZZZ", 1.0, ValueComparator.EQ, null),
                        biomarker("AAA", 1.0, ValueComparator.EQ, null)),
                report("a-report", "COMPLETED", date, Instant.EPOCH,
                        biomarker("ZZZ", 1.0, ValueComparator.EQ, null),
                        biomarker("AAA", 1.0, ValueComparator.EQ, null))
        ));

        List<TrendResponse> trends = service.getTrends(PRINCIPAL, null, null, null, null).biomarkerTrends();

        assertThat(trends).extracting(TrendResponse::code).containsExactly("AAA", "ZZZ");
        assertThat(trends.get(0).points()).extracting(TrendPointResponse::sourceId)
                .containsExactly("a-report", "z-report");
    }

    @Test
    void incompatibleUnitsFailSafeByOmittingTheTrend() {
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(List.of(
                report("report-1", "COMPLETED", LocalDate.of(2026, 1, 1), Instant.EPOCH,
                        biomarker("LDL", 100.0, ValueComparator.EQ, "NORMAL")),
                report("report-2", "COMPLETED", LocalDate.of(2026, 2, 1), Instant.EPOCH,
                        biomarkerWithUnit("LDL", 2.5, ValueComparator.EQ, "mmol/L", "NORMAL"))
        ));

        assertThat(service.getTrends(PRINCIPAL, null, null, null, null).biomarkerTrends()).isEmpty();
    }

    private void assertDirectionAndMessage(List<Double> values, String direction, String messageFragment) {
        stubSeries("LDL", values.toArray(Double[]::new));
        TrendResponse trend = onlyTrend(service.getTrends(PRINCIPAL, null, null, null, null));
        assertThat(trend.direction()).isEqualTo(direction);
        assertThat(trend.summary().message()).contains(messageFragment);
    }

    private void stubSeries(String code, Double... values) {
        List<MedicalReportDocument> reports = java.util.stream.IntStream.range(0, values.length)
                .mapToObj(index -> report(
                        "report-" + index,
                        "COMPLETED",
                        LocalDate.of(2026, 1, 1).plusDays(index),
                        Instant.EPOCH,
                        biomarker(code, values[index], ValueComparator.EQ, "NORMAL")))
                .toList();
        when(repository.findByUidOrderByUploadedAtDesc(PRINCIPAL.uid())).thenReturn(reports);
    }

    private MedicalReportDocument datedReport(String reportId, int day, double value) {
        return report(reportId, "COMPLETED", LocalDate.of(2026, 1, day), Instant.EPOCH,
                biomarker("LDL", value, ValueComparator.EQ, "NORMAL"));
    }

    private MedicalReportDocument report(
            String reportId,
            String status,
            LocalDate reportDate,
            Instant uploadedAt,
            BiomarkerDocument... biomarkers
    ) {
        return new MedicalReportDocument(
                "firestore-" + reportId,
                PRINCIPAL.uid(),
                reportId,
                "Report",
                null,
                null,
                status,
                reportDate,
                uploadedAt,
                null,
                "report.pdf",
                "storage/path",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(biomarkers),
                uploadedAt,
                uploadedAt
        );
    }

    private BiomarkerDocument biomarker(
            String code,
            Double value,
            ValueComparator comparator,
            String flag
    ) {
        return biomarkerWithUnit(code, value, comparator, "mg/dL", flag);
    }

    private BiomarkerDocument biomarkerWithUnit(
            String code,
            Double value,
            ValueComparator comparator,
            String unit,
            String flag
    ) {
        return new BiomarkerDocument(
                code,
                code + " display",
                null,
                value,
                comparator,
                unit,
                null,
                null,
                null,
                null,
                null,
                flag,
                null
        );
    }

    private TrendResponse onlyTrend(GetTrendsResponse response) {
        assertThat(response.biomarkerTrends()).hasSize(1);
        return response.biomarkerTrends().get(0);
    }

    private void assertEmptyShape(GetTrendsResponse response) {
        assertThat(response.biomarkerTrends()).isEmpty();
        assertThat(response.sensorTrends()).isEmpty();
        assertThat(response.healthScoreTrend()).isNull();
    }

    private void assertValidation(String field, Runnable invocation) {
        assertThatThrownBy(invocation::run)
                .isInstanceOf(TrendValidationException.class)
                .satisfies(exception -> assertThat(((TrendValidationException) exception).getErrors())
                        .extracting("field")
                        .containsExactly(field));
    }
}
