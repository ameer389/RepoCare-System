package com.repocare.backend.sensor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.firebase.document.SensorReadingDocument;
import com.repocare.backend.firebase.repository.SensorReadingReadRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class SensorReadingServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private final SensorReadingReadRepository repository = mock(SensorReadingReadRepository.class);
    private final SensorReadingService service = new SensorReadingService(repository);

    @Test
    void getReadingsPassesUidFiltersAndDefaultLimit() {
        Instant from = Instant.parse("2026-07-04T00:00:00Z");
        Instant to = Instant.parse("2026-07-05T00:00:00Z");
        when(repository.findByUid("uid-123", "dev-1", "spo2", from, to, 50))
                .thenReturn(List.of(reading("r-1", "dev-1", "spo2", "2026-07-04T12:00:00Z")));

        var response = service.getReadings(PRINCIPAL, "dev-1", "spo2", from, to, null);

        assertThat(response.readings()).hasSize(1);
        assertThat(response.readings().get(0).deviceName()).isEqualTo("Oximeter Sensor");
        verify(repository).findByUid("uid-123", "dev-1", "spo2", from, to, 50);
    }

    @Test
    void getLatestReadingsReturnsLatestPerDeviceAndReadingTypeFromSortedCandidates() {
        when(repository.findLatestCandidatesByUid("uid-123", null, null, 200))
                .thenReturn(List.of(
                        reading("new-spo2", "dev-1", "spo2", "2026-07-04T12:00:00Z"),
                        reading("old-spo2", "dev-1", "spo2", "2026-07-04T11:00:00Z"),
                        reading("heart", "dev-2", "heartRate", "2026-07-04T12:00:00Z")));

        var response = service.getLatestReadings(PRINCIPAL, null, null);

        assertThat(response.latestReadings()).extracting("readingId").containsExactly("new-spo2", "heart");
        verify(repository).findLatestCandidatesByUid("uid-123", null, null, 200);
    }

    @Test
    void getReadingsRejectsUnsupportedReadingTypeAndLimit() {
        assertThatThrownBy(() -> service.getReadings(PRINCIPAL, null, "temperature", null, null, null))
                .isInstanceOf(InvalidFilterException.class)
                .hasMessage("Reading type is not supported.");

        assertThatThrownBy(() -> service.getReadings(PRINCIPAL, null, null, null, null, 0))
                .isInstanceOf(InvalidFilterException.class)
                .hasMessage("Limit must be between 1 and 200.");
    }

    private SensorReadingDocument reading(String readingId, String deviceId, String readingType, String recordedAt) {
        return new SensorReadingDocument(
                readingId,
                "uid-123",
                readingId,
                deviceId,
                "Oximeter Sensor",
                readingType,
                97.0,
                "percent",
                "VALID",
                "RASPBERRY_PI_GATEWAY",
                Instant.parse(recordedAt),
                Instant.parse("2026-07-04T12:00:05Z"),
                "batch-1");
    }
}
