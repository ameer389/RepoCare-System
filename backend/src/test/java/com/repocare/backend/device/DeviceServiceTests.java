package com.repocare.backend.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.DeviceDocument;
import com.repocare.backend.firebase.repository.DeviceReadRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DeviceServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private final DeviceReadRepository repository = mock(DeviceReadRepository.class);
    private final DeviceService service = new DeviceService(repository);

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

    private DeviceDocument device(String deviceId) {
        return new DeviceDocument(
                deviceId,
                "uid-123",
                deviceId,
                "Oximeter Sensor",
                "OXIMETER",
                "RASPBERRY_PI_GATEWAY",
                "gateway-1",
                "SYNCED",
                82,
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse("2026-07-01T10:00:00Z"),
                Instant.parse("2026-07-04T12:00:00Z"));
    }
}
