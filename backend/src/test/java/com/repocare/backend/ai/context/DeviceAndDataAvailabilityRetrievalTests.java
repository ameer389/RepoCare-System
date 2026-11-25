package com.repocare.backend.ai.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.repocare.backend.alert.HealthAlertService;
import com.repocare.backend.device.DeviceService;
import com.repocare.backend.device.dto.DeviceResponse;
import com.repocare.backend.device.dto.GetDevicesResponse;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.HealthSummaryService;
import com.repocare.backend.profile.ProfileService;
import com.repocare.backend.report.MedicalReportService;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.sensor.SensorReadingService;
import com.repocare.backend.sensor.dto.GetSensorReadingsResponse;
import com.repocare.backend.sensor.dto.SensorReadingResponse;
import com.repocare.backend.sensor.googlehealth.GoogleHealthConnectionService;
import com.repocare.backend.sensor.googlehealth.dto.GoogleHealthStatusResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class DeviceAndDataAvailabilityRetrievalTests {
    private static final AuthenticatedFirebasePrincipal OWNER = new AuthenticatedFirebasePrincipal("owner", null, null, true);
    private static final Instant T0 = Instant.parse("2026-11-24T09:00:00Z");
    private final DeviceService devices = mock(DeviceService.class);
    private final SensorReadingService sensors = mock(SensorReadingService.class);
    private final MedicalReportReadRepository reports = mock(MedicalReportReadRepository.class);
    private final GoogleHealthConnectionService googleHealth = mock(GoogleHealthConnectionService.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<GoogleHealthConnectionService> provider = mock(ObjectProvider.class);
    private final PersonalContextRetrievalService service = new PersonalContextRetrievalService(mock(HealthSummaryService.class),
            mock(MedicalReportService.class), mock(HealthAlertService.class), sensors, devices, mock(ProfileService.class),
            reports, provider);

    @Test
    void devicesIncludeALinkedGoogleHealthConnectionWithoutIdentifiers() {
        when(devices.getDevices(OWNER)).thenReturn(new GetDevicesResponse(List.of(new DeviceResponse("dev-1", "My band",
                "REPOCARE_BAND", "FLUTTER_BLE", null, "CONNECTED", 80, T0, T0, T0))));
        when(provider.getIfAvailable()).thenReturn(googleHealth);
        when(googleHealth.status("owner")).thenReturn(status("CONNECTED"));

        var payload = (DevicesContext) service.retrieveDevices(OWNER).payload();

        assertThat(payload.devices()).extracting(DeviceContext::deviceType, DeviceContext::status)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("REPOCARE_BAND", "CONNECTED"),
                        org.assertj.core.groups.Tuple.tuple("GOOGLE_HEALTH", "CONNECTED"));
        assertThat(payload.devices().get(1).lastSyncAt()).isEqualTo(T0);
    }

    @Test
    void notConnectedDisabledOrFailingGoogleHealthIsOmitted() {
        when(devices.getDevices(OWNER)).thenReturn(new GetDevicesResponse(List.of()));
        when(provider.getIfAvailable()).thenReturn(googleHealth);
        when(googleHealth.status("owner")).thenReturn(status(GoogleHealthConnectionService.STATUS_NOT_CONNECTED));
        assertThat(((DevicesContext) service.retrieveDevices(OWNER).payload()).devices()).isEmpty();
        when(googleHealth.status("owner")).thenThrow(new IllegalStateException("down"));
        assertThat(((DevicesContext) service.retrieveDevices(OWNER).payload()).devices()).isEmpty();
        when(provider.getIfAvailable()).thenReturn(null);
        assertThat(((DevicesContext) service.retrieveDevices(OWNER).payload()).devices()).isEmpty();
    }

    @Test
    void personalDataExistenceChecksOneBandReadingFirstThenCompletedReports() {
        when(sensors.getReadings(OWNER, null, null, null, null, 1)).thenReturn(new GetSensorReadingsResponse(List.of(
                new SensorReadingResponse("r", "d", "Band", "heartRate", 70.0, "bpm", "VALID", "FLUTTER_BLE", T0, T0, null))));
        assertThat(service.hasPersonalData(OWNER)).isTrue();
        verifyNoInteractions(reports);

        when(sensors.getReadings(OWNER, null, null, null, null, 1)).thenReturn(new GetSensorReadingsResponse(List.of()));
        // Owner and COMPLETED filtering happen in the bounded repository check (at most one report read).
        when(reports.existsCompletedByUid("owner")).thenReturn(false);
        assertThat(service.hasPersonalData(OWNER)).isFalse();
        when(reports.existsCompletedByUid("owner")).thenReturn(true);
        assertThat(service.hasPersonalData(OWNER)).isTrue();
        when(reports.existsCompletedByUid("owner")).thenThrow(new IllegalStateException("firestore"));
        assertThat(service.hasPersonalData(OWNER)).isNull();
        verify(reports, never()).findByUidOrderByUploadedAtDesc(any());
    }

    @Test
    void defaultCompletedReportCheckKeepsTheOwnerAndStatusRules() {
        MedicalReportReadRepository listOnly = mock(MedicalReportReadRepository.class, CALLS_REAL_METHODS);
        doReturn(List.of(report("owner", "FAILED"), report("someone-else", "COMPLETED")))
                .when(listOnly).findByUidOrderByUploadedAtDesc("owner");
        assertThat(listOnly.existsCompletedByUid("owner")).isFalse();
        doReturn(List.of(report("owner", "FAILED"), report("owner", "COMPLETED")))
                .when(listOnly).findByUidOrderByUploadedAtDesc("owner");
        assertThat(listOnly.existsCompletedByUid("owner")).isTrue();
    }

    private GoogleHealthStatusResponse status(String value) {
        return new GoogleHealthStatusResponse(value, null, T0, T0, null, List.of(), List.of(), List.of(), null);
    }

    private MedicalReportDocument report(String uid, String status) {
        return new MedicalReportDocument("r1", uid, "r1", "Report", null, List.of(), status, null, T0, T0, null, null,
                null, null, null, null, null, null, null, List.of(), null, null);
    }
}
