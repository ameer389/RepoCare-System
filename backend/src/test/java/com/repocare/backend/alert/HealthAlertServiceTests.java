package com.repocare.backend.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.InvalidFilterException;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.repository.HealthAlertReadRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class HealthAlertServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private final HealthAlertReadRepository repository = mock(HealthAlertReadRepository.class);
    private final HealthAlertService service = new HealthAlertService(repository);

    @Test
    void getAlertsPassesUidAndHidesDismissedAlertsByDefault() {
        when(repository.findByUid("uid-123")).thenReturn(List.of(
                alert("alert-1", "UNREAD", "MEDIUM", "MEDICAL_REPORT"),
                alert("alert-2", "READ", "LOW", "PROFILE"),
                alert("alert-3", "DISMISSED", "LOW", "SYSTEM")));

        var response = service.getAlerts(PRINCIPAL, null, null, null);

        assertThat(response.alerts()).extracting("alertId").containsExactly("alert-1", "alert-2");
        verify(repository).findByUid("uid-123");
    }

    @Test
    void getAlertsAppliesContractFilters() {
        when(repository.findByUid("uid-123")).thenReturn(List.of(
                alert("alert-1", "UNREAD", "MEDIUM", "MEDICAL_REPORT"),
                alert("alert-2", "READ", "LOW", "PROFILE"),
                alert("alert-3", "DISMISSED", "LOW", "SYSTEM")));

        var response = service.getAlerts(PRINCIPAL, "DISMISSED", "LOW", "SYSTEM");

        assertThat(response.alerts()).extracting("alertId").containsExactly("alert-3");
    }

    @Test
    void getAlertsRejectsUnsupportedFilterValues() {
        assertThatThrownBy(() -> service.getAlerts(PRINCIPAL, "ARCHIVED", null, null))
                .isInstanceOf(InvalidFilterException.class)
                .hasMessage("Unsupported status filter value.");
    }

    private HealthAlertDocument alert(String alertId, String status, String severity, String sourceType) {
        return new HealthAlertDocument(
                alertId,
                "uid-123",
                alertId,
                "Title",
                "Message",
                severity,
                sourceType,
                null,
                status,
                Instant.parse("2026-07-03T17:30:00Z"),
                null,
                null,
                Instant.parse("2026-07-03T17:30:00Z"));
    }
}
