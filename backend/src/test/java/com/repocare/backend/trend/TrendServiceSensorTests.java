package com.repocare.backend.trend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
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
import com.repocare.backend.sensor.SensorDailyPoint;
import com.repocare.backend.sensor.SensorReadingService;
import com.repocare.backend.trend.dto.GetTrendsResponse;
import com.repocare.backend.trend.dto.TrendPointResponse;
import com.repocare.backend.trend.dto.TrendResponse;
import com.repocare.backend.trend.dto.TrendSummaryResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TrendServiceSensorTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final Instant GENERATED_AT = Instant.parse("2026-09-19T10:00:00Z");
    private static final LocalDate DAY_1 = LocalDate.of(2026, 9, 1);

    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final SensorReadingService sensors = mock(SensorReadingService.class);
    private final TrendService service = new TrendService(
            reports, sensors, new TrendDirectionCalculator(), Clock.fixed(GENERATED_AT, ZoneOffset.UTC));

    @BeforeEach
    void defaults() {
        when(reports.findByUidOrderByUploadedAtDesc("uid-123")).thenReturn(List.of());
    }

    @Test
    void sensorTrendHasContractShapeAndPointFields() {
        givenDaily(Map.of("heartRate", days("heartRate", "bpm", 70.0, 71.0, 70.5)));

        GetTrendsResponse response = service.getTrends(PRINCIPAL, "SENSOR", null, null, null);

        assertThat(response.biomarkerTrends()).isEmpty();
        assertThat(response.healthScoreTrend()).isNull();
        TrendResponse trend = onlySensorTrend(response);
        assertThat(trend.trendId()).isEqualTo("sensor:heartRate");
        assertThat(trend.category()).isEqualTo("SENSOR");
        assertThat(trend.name()).isEqualTo("Heart Rate");
        assertThat(trend.code()).isEqualTo("heartRate");
        assertThat(trend.unit()).isEqualTo("bpm");
        assertThat(trend.points()).containsExactly(
                new TrendPointResponse(70.0, "bpm", DAY_1, "SENSOR_READING", null, null, "VALID"),
                new TrendPointResponse(71.0, "bpm", DAY_1.plusDays(1), "SENSOR_READING", null, null, "VALID"),
                new TrendPointResponse(70.5, "bpm", DAY_1.plusDays(2), "SENSOR_READING", null, null, "VALID"));
        assertThat(trend.direction()).isEqualTo("STABLE");
        assertThat(trend.summary()).isEqualTo(new TrendSummaryResponse("Heart Rate trend",
                "Daily average from your device readings over 3 days. "
                        + "The daily averages stayed about the same over this period."));
    }

    @Test
    void namesAndOrderFollowTheFixedReadingTypeList() {
        Map<String, List<SensorDailyPoint>> daily = new LinkedHashMap<>();
        daily.put("bodyTemperature", days("bodyTemperature", "celsius", 33.1, 33.2));
        daily.put("spo2", days("spo2", "percent", 97.0, 98.0));
        daily.put("heartRate", days("heartRate", "bpm", 70.0, 72.0));
        givenDaily(daily);

        GetTrendsResponse response = service.getTrends(PRINCIPAL, "SENSOR", null, null, null);

        assertThat(response.sensorTrends())
                .extracting(TrendResponse::trendId, TrendResponse::name, TrendResponse::unit)
                .containsExactly(
                        tuple("sensor:heartRate", "Heart Rate", "bpm"),
                        tuple("sensor:spo2", "Blood Oxygen (SpO2)", "percent"),
                        tuple("sensor:bodyTemperature", "Wrist Temperature", "celsius"));
    }

    @Test
    void zeroAndOneDailyPointOmitTheTrendAndNoSummaryIsCreated() {
        givenDaily(Map.of(
                "heartRate", List.of(),
                "spo2", days("spo2", "percent", 97.0)));

        GetTrendsResponse response = service.getTrends(PRINCIPAL, "SENSOR", null, null, null);

        assertThat(response.sensorTrends()).isEmpty();
        assertThat(response.hasTrendData()).isFalse();
    }

    @Test
    void twoDailyPointsReturnUnknownDirectionWithMoreDaysMessage() {
        givenDaily(Map.of("spo2", days("spo2", "percent", 90.0, 99.0)));

        TrendResponse trend = onlySensorTrend(service.getTrends(PRINCIPAL, "SENSOR", null, null, null));

        assertThat(trend.points()).hasSize(2);
        assertThat(trend.direction()).isEqualTo("UNKNOWN");
        assertThat(trend.summary().message()).isEqualTo(
                "Daily average from your device readings over 2 days. "
                        + "More days of readings are needed to show a direction.");
    }

    @Test
    void threeOrMoreDailyPointsUseTheGenericFallbackDirection() {
        // 5% generic tolerance around a median of ~80: steps of 10 are movement, steps of 1 are not.
        givenDaily(Map.of("heartRate", days("heartRate", "bpm", 70.0, 80.0, 90.0)));
        assertThat(onlySensorTrend(service.getTrends(PRINCIPAL, "SENSOR", null, null, null)).direction())
                .isEqualTo("INCREASING");

        givenDaily(Map.of("heartRate", days("heartRate", "bpm", 90.0, 80.0, 70.0)));
        assertThat(onlySensorTrend(service.getTrends(PRINCIPAL, "SENSOR", null, null, null)).direction())
                .isEqualTo("DECREASING");

        givenDaily(Map.of("heartRate", days("heartRate", "bpm", 70.0, 90.0, 70.0)));
        TrendResponse fluctuating = onlySensorTrend(service.getTrends(PRINCIPAL, "SENSOR", null, null, null));
        assertThat(fluctuating.direction()).isEqualTo("FLUCTUATING");
        assertThat(fluctuating.summary().message()).endsWith("The daily averages moved up and down over this period.");
    }

    @Test
    void limitSelectsTheLatestDaysAndReturnsThemAscendingBeforeDirection() {
        List<SensorDailyPoint> unordered = new ArrayList<>(days("heartRate", "bpm", 70.0, 90.0, 70.0, 71.0, 72.0));
        Collections.reverse(unordered);
        givenDaily(Map.of("heartRate", unordered));

        TrendResponse trend = onlySensorTrend(service.getTrends(PRINCIPAL, "SENSOR", null, null, 3));

        assertThat(trend.points()).extracting(TrendPointResponse::recordedDate)
                .containsExactly(DAY_1.plusDays(2), DAY_1.plusDays(3), DAY_1.plusDays(4));
        // Without the limit the 70 -> 90 -> 70 swing would make this FLUCTUATING.
        assertThat(trend.direction()).isEqualTo("STABLE");
    }

    @Test
    void fromAndToArePassedToSensorReadingsAndAppliedInclusivelyToDailyPoints() {
        LocalDate from = DAY_1.plusDays(1);
        LocalDate to = DAY_1.plusDays(3);
        when(sensors.getDailyAverages("uid-123", from, to))
                .thenReturn(Map.of("heartRate", days("heartRate", "bpm", 60.0, 61.0, 62.0, 63.0, 64.0)));

        TrendResponse trend = onlySensorTrend(service.getTrends(PRINCIPAL, "SENSOR", from, to, null));

        assertThat(trend.points()).extracting(TrendPointResponse::recordedDate)
                .containsExactly(DAY_1.plusDays(1), DAY_1.plusDays(2), DAY_1.plusDays(3));
        verify(sensors).getDailyAverages("uid-123", from, to);
    }

    @Test
    void biomarkerAndHealthScoreCategoriesDoNotReadSensorData() {
        givenDaily(Map.of("heartRate", days("heartRate", "bpm", 70.0, 72.0)));

        GetTrendsResponse biomarkerOnly = service.getTrends(PRINCIPAL, "BIOMARKER", null, null, null);
        GetTrendsResponse healthScoreOnly = service.getTrends(PRINCIPAL, "HEALTH_SCORE", null, null, null);

        assertThat(biomarkerOnly.sensorTrends()).isEmpty();
        assertThat(healthScoreOnly.sensorTrends()).isEmpty();
        assertThat(healthScoreOnly.healthScoreTrend()).isNull();
        verifyNoInteractions(sensors);
    }

    @Test
    void sensorCategoryDoesNotReadMedicalReports() {
        givenDaily(Map.of("heartRate", days("heartRate", "bpm", 70.0, 72.0)));

        GetTrendsResponse sensorOnly = service.getTrends(PRINCIPAL, "SENSOR", null, null, null);

        assertThat(sensorOnly.sensorTrends()).hasSize(1);
        assertThat(sensorOnly.biomarkerTrends()).isEmpty();
        assertThat(sensorOnly.healthScoreTrend()).isNull();
        verify(reports, never()).findByUidOrderByUploadedAtDesc(any());
    }

    @Test
    void noCategoryReturnsBiomarkerTrendsUnchangedAlongsideSensorTrends() {
        when(reports.findByUidOrderByUploadedAtDesc("uid-123")).thenReturn(List.of(
                ldlReport("rep-1", DAY_1, 100.0),
                ldlReport("rep-2", DAY_1.plusDays(30), 120.0)));
        GetTrendsResponse biomarkerOnly = service.getTrends(PRINCIPAL, "BIOMARKER", null, null, null);

        givenDaily(Map.of("heartRate", days("heartRate", "bpm", 70.0, 72.0)));
        GetTrendsResponse all = service.getTrends(PRINCIPAL, null, null, null, null);

        assertThat(all.biomarkerTrends()).isEqualTo(biomarkerOnly.biomarkerTrends());
        assertThat(all.biomarkerTrends()).extracting(TrendResponse::trendId).containsExactly("biomarker:LDL");
        assertThat(all.sensorTrends()).extracting(TrendResponse::trendId).containsExactly("sensor:heartRate");
        assertThat(all.healthScoreTrend()).isNull();
    }

    private void givenDaily(Map<String, List<SensorDailyPoint>> daily) {
        when(sensors.getDailyAverages("uid-123", null, null)).thenReturn(daily);
    }

    /** Consecutive daily points starting at {@link #DAY_1}. */
    private static List<SensorDailyPoint> days(String readingType, String unit, Double... values) {
        List<SensorDailyPoint> points = new ArrayList<>();
        for (int index = 0; index < values.length; index++) {
            points.add(new SensorDailyPoint(readingType, DAY_1.plusDays(index), values[index], unit, 4));
        }
        return points;
    }

    private static TrendResponse onlySensorTrend(GetTrendsResponse response) {
        assertThat(response.sensorTrends()).hasSize(1);
        return response.sensorTrends().get(0);
    }

    /** Same document shape as the existing TrendServiceTests report fixture. */
    private static MedicalReportDocument ldlReport(String reportId, LocalDate reportDate, double value) {
        BiomarkerDocument ldl = new BiomarkerDocument("LDL", "LDL display", null, value, ValueComparator.EQ, "mg/dL",
                null, null, null, null, null, "NORMAL", null);
        return new MedicalReportDocument("firestore-" + reportId, "uid-123", reportId, "Report", null, null,
                "COMPLETED", reportDate, Instant.EPOCH, null, "report.pdf", "storage/path", null, null, null, null,
                null, null, null, List.of(ldl), Instant.EPOCH, Instant.EPOCH);
    }
}
