package com.repocare.backend.ai.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.alert.dto.AlertResponse;
import com.repocare.backend.alert.dto.GetAlertsResponse;
import com.repocare.backend.device.DeviceService;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.HealthSummaryService;
import com.repocare.backend.profile.ProfileService;
import com.repocare.backend.report.MedicalReportService;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorReadingService;
import com.repocare.backend.sensor.dto.GetSensorReadingsResponse;
import com.repocare.backend.sensor.dto.SensorReadingResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class BandAndAlertRetrievalTests {
    private static final AuthenticatedFirebasePrincipal OWNER = new AuthenticatedFirebasePrincipal("owner", null, null, true);
    private static final Instant T0 = Instant.parse("2026-11-24T09:00:00Z");
    private final SensorReadingService sensors = mock(SensorReadingService.class);
    private final HealthAlertService alerts = mock(HealthAlertService.class);
    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final PersonalContextRetrievalService service = new PersonalContextRetrievalService(
            mock(HealthSummaryService.class), mock(MedicalReportService.class),
            alerts, sensors, mock(DeviceService.class), mock(ProfileService.class), reports);

    @Test
    void bandReadingsKeepNewestReadingAndNewestValidOnlyForTheThreeBandTypes() {
        when(sensors.getReadings(eq(OWNER), isNull(), anyString(), isNull(), isNull(), any())).thenReturn(new GetSensorReadingsResponse(List.of()));
        when(sensors.getReadings(OWNER, null, "heartRate", null, null, 20)).thenReturn(new GetSensorReadingsResponse(List.of(
                reading("heartRate", 190.0, "bpm", "SUSPECT", T0),
                reading("heartRate", 180.0, "bpm", "INVALID", T0.minusSeconds(60)),
                reading("heartRate", 74.0, "bpm", "VALID", T0.minusSeconds(120)),
                reading("heartRate", 70.0, "bpm", "VALID", T0.minusSeconds(180)))));
        when(sensors.getReadings(OWNER, null, "spo2", null, null, 20)).thenReturn(new GetSensorReadingsResponse(List.of(
                reading("spo2", 97.0, "percent", "VALID", T0))));

        var context = service.retrieveBandReadings(OWNER);

        assertThat(context.contextType()).isEqualTo("SENSOR_READING");
        var readings = ((SensorReadingsContext) context.payload()).readings();
        assertThat(readings).extracting(SensorReadingContext::readingType, SensorReadingContext::value, SensorReadingContext::quality)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("heartRate", 190.0, "SUSPECT"),
                        org.assertj.core.groups.Tuple.tuple("heartRate", 74.0, "VALID"),
                        org.assertj.core.groups.Tuple.tuple("spo2", 97.0, "VALID"));
        for (String type : PersonalContextRetrievalService.BAND_READING_TYPES)
            verify(sensors).getReadings(OWNER, null, type, null, null, 20);
        verifyNoMoreInteractions(sensors);
    }

    @Test
    void alertsCarryReasonCodeAndTheOwnedLinkedReportDateFromOneUidScopedRead() {
        when(alerts.getAlerts(OWNER, null, null, null)).thenReturn(new GetAlertsResponse(List.of(
                alert("a1", "MEDICAL_REPORT", "rep-1"), alert("a2", "MEDICAL_REPORT", "rep-missing"), alert("a3", "SENSOR_READING", "x"))));
        when(reports.findByUidAndReportIds("owner", List.of("rep-1", "rep-missing"))).thenReturn(List.of(
                report("owner", "rep-1", LocalDate.of(2026, 11, 2)), report("someone-else", "rep-missing", LocalDate.of(2026, 1, 1))));

        @SuppressWarnings("unchecked")
        var payload = (List<HealthAlertContext>) service.retrieveHealthAlerts(OWNER).payload();

        assertThat(payload).extracting(HealthAlertContext::reasonCode).containsOnly("ABNORMAL_BIOMARKER");
        assertThat(payload).extracting(HealthAlertContext::reportDate).containsExactly(LocalDate.of(2026, 11, 2), null, null);
        // Only the linked report IDs are read, in one call; the user's other reports are never read.
        verify(reports, times(1)).findByUidAndReportIds("owner", List.of("rep-1", "rep-missing"));
        verify(reports, never()).findByUidOrderByUploadedAtDesc(any());
    }

    @Test
    void alertsWithoutReportSourceNeverReadReports() {
        when(alerts.getAlerts(OWNER, null, null, null)).thenReturn(new GetAlertsResponse(List.of(alert("a3", "SENSOR_READING", "x"))));
        service.retrieveHealthAlerts(OWNER);
        verifyNoInteractions(reports);
    }

    private SensorReadingResponse reading(String type, Double value, String unit, String quality, Instant at) {
        return new SensorReadingResponse("r-" + at, "dev-1", "Band", type, value, unit, quality, "FLUTTER_BLE", at, at, null);
    }

    private AlertResponse alert(String id, String sourceType, String sourceId) {
        return new AlertResponse(id, "ABNORMAL_BIOMARKER", "Medical report needs attention",
                "2 results in this report are outside their reference ranges.", "MEDIUM", sourceType, sourceId, "UNREAD",
                T0, null, null, null);
    }

    private MedicalReportDocument report(String uid, String id, LocalDate date) {
        return new MedicalReportDocument(id, uid, id, "Report", null, List.of(), "COMPLETED", date, T0, T0, null, null,
                null, null, null, null, null, null, null, List.of(), null, null);
    }
}
