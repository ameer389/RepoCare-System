package com.repocare.backend.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.device.dto.RegisterDeviceRequest;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.firebase.repository.DeviceWriteRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class DeviceServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final Instant NOW = Instant.parse("2026-11-22T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final DeviceReadRepository repository = mock(DeviceReadRepository.class);
    private final DeviceWriteRepository writeRepository = mock(DeviceWriteRepository.class);
    private final DeviceService service = new DeviceService(repository, writeRepository, CLOCK);

    @Test
    void getDevicesPassesAuthenticatedUidAndMapsDeviceDtos() {
        when(repository.findByUidOrderByUpdatedAtDesc("uid-123")).thenReturn(List.of(device("dev-1")));

        var response = service.getDevices(PRINCIPAL);

        assertThat(response.devices()).hasSize(1);
        assertThat(response.devices().get(0).deviceId()).isEqualTo("dev-1");
        assertThat(response.devices().get(0).gatewayId()).isEqualTo("gateway-1");
        verify(repository).findByUidOrderByUpdatedAtDesc("uid-123");
    }

    @Test
    void getDeviceReturnsNotFoundWhenRepositoryDoesNotFindDeviceForUid() {
        when(repository.findByUidAndDeviceId("uid-123", "dev-2")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getDevice(PRINCIPAL, "dev-2"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Device not found.");
    }

    @Test
    void registerCreatesConnectedDeviceWithBackendOwnedFieldsAndTrimmedName() {
        when(repository.existsByUidAndDeviceTypeAndConnectionSource("uid-123", "REPOCARE_BAND", "FLUTTER_BLE"))
                .thenReturn(false);

        var response = service.registerDevice(PRINCIPAL,
                new RegisterDeviceRequest("  RepoCare Band  ", "REPOCARE_BAND", "FLUTTER_BLE", null));

        ArgumentCaptor<DeviceDocument> captor = ArgumentCaptor.forClass(DeviceDocument.class);
        verify(writeRepository).create(captor.capture());
        DeviceDocument stored = captor.getValue();
        assertThat(stored.deviceId()).startsWith("dev_");
        assertThat(stored.firestoreDocumentId()).isEqualTo(stored.deviceId());
        assertThat(stored.uid()).isEqualTo("uid-123");
        assertThat(stored.deviceName()).isEqualTo("RepoCare Band");
        assertThat(stored.deviceType()).isEqualTo("REPOCARE_BAND");
        assertThat(stored.connectionSource()).isEqualTo("FLUTTER_BLE");
        assertThat(stored.gatewayId()).isNull();
        assertThat(stored.status()).isEqualTo("CONNECTED");
        assertThat(stored.batteryLevel()).isNull();
        assertThat(stored.lastSyncAt()).isNull();
        assertThat(stored.createdAt()).isEqualTo(NOW);
        assertThat(stored.updatedAt()).isEqualTo(NOW);

        assertThat(response.deviceId()).isEqualTo(stored.deviceId());
        assertThat(response.status()).isEqualTo("CONNECTED");
        assertThat(response.createdAt()).isEqualTo(NOW);
    }

    @Test
    void registerAcceptsManualTestSourceAndKeepsNameAtExactlyMaximumLength() {
        when(repository.existsByUidAndDeviceTypeAndConnectionSource("uid-123", "OXIMETER", "MANUAL_TEST"))
                .thenReturn(false);
        String name = "a".repeat(DeviceService.MAX_DEVICE_NAME_LENGTH);

        service.registerDevice(PRINCIPAL, new RegisterDeviceRequest("  " + name + "  ", "OXIMETER", "MANUAL_TEST", null));

        ArgumentCaptor<DeviceDocument> captor = ArgumentCaptor.forClass(DeviceDocument.class);
        verify(writeRepository).create(captor.capture());
        assertThat(captor.getValue().deviceName()).isEqualTo(name);
        assertThat(captor.getValue().connectionSource()).isEqualTo("MANUAL_TEST");
    }

    @ParameterizedTest
    @ValueSource(strings = {"RASPBERRY_PI_GATEWAY", "EXTERNAL_API", "UNKNOWN", "flutter_ble"})
    void registerRejectsSourcesOutsideFlutterAndManualTest(String source) {
        assertThatThrownBy(() -> service.registerDevice(PRINCIPAL,
                new RegisterDeviceRequest("Band", "REPOCARE_BAND", source, null)))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("connectionSource"));

        verifyNoInteractions(writeRepository);
    }

    @Test
    void registerRejectsUnsupportedDeviceType() {
        assertThatThrownBy(() -> service.registerDevice(PRINCIPAL,
                new RegisterDeviceRequest("Band", "SMARTWATCH", "FLUTTER_BLE", null)))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("deviceType"));

        verifyNoInteractions(writeRepository);
    }

    @Test
    void registerRejectsNameLongerThanMaximumAfterTrimming() {
        String tooLong = "a".repeat(DeviceService.MAX_DEVICE_NAME_LENGTH + 1);

        assertThatThrownBy(() -> service.registerDevice(PRINCIPAL,
                new RegisterDeviceRequest("   " + tooLong + "   ", "REPOCARE_BAND", "FLUTTER_BLE", null)))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("deviceName"));

        verifyNoInteractions(writeRepository);
    }

    @Test
    void registerRejectsBlankNameAfterTrimming() {
        assertThatThrownBy(() -> service.registerDevice(PRINCIPAL,
                new RegisterDeviceRequest("   ", "REPOCARE_BAND", "FLUTTER_BLE", null)))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("deviceName"));

        verifyNoInteractions(writeRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Repo\nCare", "Repo\rCare", "Repo\tBand", "Ba\u0000nd", "Band\u007F1", "Band\u0085x"})
    void registerRejectsControlCharactersInsideTheName(String name) {
        assertThatThrownBy(() -> service.registerDevice(PRINCIPAL,
                new RegisterDeviceRequest(name, "REPOCARE_BAND", "FLUTTER_BLE", null)))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> {
                    var apiError = ((InvalidFilterException) error).getErrors().get(0);
                    assertThat(apiError.field()).isEqualTo("deviceName");
                    assertThat(apiError.message()).isEqualTo("Device name must not contain control characters.");
                });

        verifyNoInteractions(writeRepository);
    }

    @Test
    void registerKeepsNonLatinNamesAndTrimsSurroundingLineBreaks() {
        when(repository.existsByUidAndDeviceTypeAndConnectionSource(any(), any(), any())).thenReturn(false);

        assertThat(service.registerDevice(PRINCIPAL,
                new RegisterDeviceRequest("\n سوار ريبوكير \n", "REPOCARE_BAND", "FLUTTER_BLE", null)).deviceName())
                .isEqualTo("سوار ريبوكير");
    }

    @Test
    void registerRejectsGatewayIdForFlutterBleSource() {
        assertThatThrownBy(() -> service.registerDevice(PRINCIPAL,
                new RegisterDeviceRequest("Band", "REPOCARE_BAND", "FLUTTER_BLE", "gateway-1")))
                .isInstanceOf(InvalidFilterException.class)
                .satisfies(error -> assertThat(((InvalidFilterException) error).getErrors().get(0).field())
                        .isEqualTo("gatewayId"));

        verifyNoInteractions(writeRepository);
    }

    @Test
    void registerReturnsConflictWhenSameDeviceTypeAndSourceAlreadyRegistered() {
        when(repository.existsByUidAndDeviceTypeAndConnectionSource("uid-123", "REPOCARE_BAND", "FLUTTER_BLE"))
                .thenReturn(true);

        assertThatThrownBy(() -> service.registerDevice(PRINCIPAL,
                new RegisterDeviceRequest("Band again", "REPOCARE_BAND", "FLUTTER_BLE", null)))
                .isInstanceOf(DeviceAlreadyRegisteredException.class)
                .hasMessage("Device is already registered.");

        verify(writeRepository, never()).create(any());
    }

    @Test
    void registerAllowsSameDeviceTypeWithDifferentSource() {
        when(repository.existsByUidAndDeviceTypeAndConnectionSource("uid-123", "OXIMETER", "RASPBERRY_PI_GATEWAY"))
                .thenReturn(true);
        when(repository.existsByUidAndDeviceTypeAndConnectionSource("uid-123", "OXIMETER", "FLUTTER_BLE"))
                .thenReturn(false);

        service.registerDevice(PRINCIPAL,
                new RegisterDeviceRequest("Oximeter", "OXIMETER", "FLUTTER_BLE", null));

        verify(writeRepository).create(any(DeviceDocument.class));
        // Registration checks one (type, source) pair and never reads the user's device list.
        verify(repository).existsByUidAndDeviceTypeAndConnectionSource("uid-123", "OXIMETER", "FLUTTER_BLE");
        verify(repository, never()).findByUidOrderByUpdatedAtDesc(any());
    }

    private DeviceDocument device(String deviceId) {
        return device(deviceId, "OXIMETER", "RASPBERRY_PI_GATEWAY");
    }

    private DeviceDocument device(String deviceId, String deviceType, String connectionSource) {
        return new DeviceDocument(
                deviceId,
                "uid-123",
                deviceId,
                "Oximeter Sensor",
                deviceType,
                connectionSource,
                "gateway-1",
                "SYNCED",
                82,
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse("2026-07-01T10:00:00Z"),
                Instant.parse("2026-07-04T12:00:00Z"));
    }
}
