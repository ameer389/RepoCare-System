package com.repocare.backend.healthsummary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.BiomarkerHighlightDocument;
import com.repocare.backend.firebase.document.ConnectedDeviceSummaryDocument;
import com.repocare.backend.firebase.document.HealthAlertSummaryDocument;
import com.repocare.backend.firebase.document.HealthSummaryDocument;
import com.repocare.backend.firebase.repository.HealthSummaryReadRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class HealthSummaryServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private final HealthSummaryReadRepository repository = mock(HealthSummaryReadRepository.class);
    private final HealthSummaryService service = new HealthSummaryService(repository);

    @Test
    void getHealthSummaryPassesUidAndMapsStoredSummary() {
        when(repository.findByUid("uid-123")).thenReturn(Optional.of(summary()));

        var response = service.getHealthSummary(PRINCIPAL);

        assertThat(response.healthScore()).isEqualTo(82);
        assertThat(response.overallStatus()).isEqualTo("GOOD");
        assertThat(response.latestBiomarkers()).hasSize(1);
        assertThat(response.activeAlerts()).hasSize(1);
        assertThat(response.connectedDevices()).hasSize(1);
        verify(repository).findByUid("uid-123");
    }

    @Test
    void getHealthSummaryReturnsContractIncompleteStateWhenNoSummaryExists() {
        when(repository.findByUid("uid-123")).thenReturn(Optional.empty());

        var response = service.getHealthSummary(PRINCIPAL);

        assertThat(response.healthScore()).isNull();
        assertThat(response.overallStatus()).isEqualTo("INCOMPLETE");
        assertThat(response.latestBiomarkers()).isEmpty();
        assertThat(response.connectedDevices()).isEmpty();
        assertThat(response.activeAlerts()).singleElement()
                .satisfies(alert -> {
                    assertThat(alert.alertId()).isEqualTo("alert_incomplete_profile");
                    assertThat(alert.severity()).isEqualTo("LOW");
                    assertThat(alert.sourceType()).isEqualTo("SYSTEM");
                });
        assertThat(response.lastUpdated()).isNotNull();
    }

    private HealthSummaryDocument summary() {
        return new HealthSummaryDocument(
                "doc",
                "uid-123",
                82,
                "GOOD",
                "Stable summary.",
                "rep-1",
                LocalDate.parse("2026-06-20"),
                List.of(new BiomarkerHighlightDocument(
                        "HGB", "Hemoglobin", 14.2, "g/dL", "NORMAL", "rep-1",
                        LocalDate.parse("2026-06-20"))),
                List.of(new HealthAlertSummaryDocument(
                        "alert-1", "Glucose needs attention", "Message", "MEDIUM", "MEDICAL_REPORT", "rep-1")),
                List.of(new ConnectedDeviceSummaryDocument(
                        "dev-1", "Oximeter Sensor", Instant.parse("2026-07-03T16:20:00Z"), "SYNCED")),
                Instant.parse("2026-07-03T16:20:00Z"),
                Instant.parse("2026-07-03T17:30:00Z"));
    }
}
