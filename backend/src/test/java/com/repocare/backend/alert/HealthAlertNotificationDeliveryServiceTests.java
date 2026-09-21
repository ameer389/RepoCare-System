package com.repocare.backend.alert;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.repository.NotificationRegistration;
import com.repocare.backend.firebase.repository.NotificationRegistrationRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class HealthAlertNotificationDeliveryServiceTests {

    private static final Instant NOW = Instant.parse("2026-09-21T12:00:00Z");

    private final NotificationRegistrationRepository registrations = mock(NotificationRegistrationRepository.class);
    private final HealthAlertPushSender sender = mock(HealthAlertPushSender.class);
    private final HealthAlertNotificationDeliveryService service =
            new HealthAlertNotificationDeliveryService(registrations, sender);

    @Test
    void lowNeverLooksUpRegistrations() {
        service.deliver(alert("LOW"));

        verifyNoInteractions(registrations, sender);
    }

    @Test
    void zeroRegistrationsNeedsNoSend() {
        when(registrations.findByUid("uid-1")).thenReturn(List.of());

        service.deliver(alert("MEDIUM"));

        verifyNoInteractions(sender);
    }

    @Test
    void sendsToEachInstallationEvenAfterOneSendFails() {
        when(registrations.findByUid("uid-1")).thenReturn(List.of(registration("one", "token-one"),
                registration("two", "token-two"), registration("three", "token-three")));
        when(sender.send(alert("HIGH"), "token-one")).thenThrow(new IllegalStateException("send failed"));
        when(sender.send(alert("HIGH"), "token-two")).thenReturn(HealthAlertPushSender.Result.FAILED);
        when(sender.send(alert("HIGH"), "token-three")).thenReturn(HealthAlertPushSender.Result.SENT);

        assertThatCode(() -> service.deliver(alert("HIGH"))).doesNotThrowAnyException();

        verify(sender).send(alert("HIGH"), "token-one");
        verify(sender).send(alert("HIGH"), "token-two");
        verify(sender).send(alert("HIGH"), "token-three");
        verify(registrations, never()).deleteIfTokenMatches(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void unregisteredUsesExactStoredTokenForConditionalCleanup() {
        when(registrations.findByUid("uid-1")).thenReturn(List.of(registration("one", "failed-token")));
        when(sender.send(alert("MEDIUM"), "failed-token"))
                .thenReturn(HealthAlertPushSender.Result.UNREGISTERED);

        service.deliver(alert("MEDIUM"));

        verify(registrations).deleteIfTokenMatches("uid-1", "one", "failed-token");
        verify(registrations, never()).delete(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void nonDefinitiveFailureRetainsRegistration() {
        when(registrations.findByUid("uid-1")).thenReturn(List.of(registration("one", "token-one")));
        when(sender.send(alert("MEDIUM"), "token-one")).thenReturn(HealthAlertPushSender.Result.FAILED);

        service.deliver(alert("MEDIUM"));

        verify(registrations, never()).deleteIfTokenMatches(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void registrationLookupFailureIsContained() {
        when(registrations.findByUid("uid-1")).thenThrow(new IllegalStateException("lookup failed"));

        assertThatCode(() -> service.deliver(alert("MEDIUM"))).doesNotThrowAnyException();

        verifyNoInteractions(sender);
    }

    @Test
    void cleanupFailureDoesNotStopLaterSend() {
        when(registrations.findByUid("uid-1")).thenReturn(List.of(
                registration("one", "failed-token"), registration("two", "good-token")));
        when(sender.send(alert("HIGH"), "failed-token"))
                .thenReturn(HealthAlertPushSender.Result.UNREGISTERED);
        when(sender.send(alert("HIGH"), "good-token"))
                .thenReturn(HealthAlertPushSender.Result.SENT);
        doThrow(new IllegalStateException("cleanup failed"))
                .when(registrations).deleteIfTokenMatches("uid-1", "one", "failed-token");

        assertThatCode(() -> service.deliver(alert("HIGH"))).doesNotThrowAnyException();

        verify(sender).send(alert("HIGH"), "good-token");
    }

    private HealthAlertDocument alert(String severity) {
        return new HealthAlertDocument("alert-1", "uid-1", "alert-1", "ABNORMAL_BIOMARKER",
                "Sensitive title", "Sensitive message", severity, "MEDICAL_REPORT", "report-1", "UNREAD",
                NOW, null, null, NOW);
    }

    private NotificationRegistration registration(String installationId, String token) {
        return new NotificationRegistration(installationId, token, "ANDROID", NOW, NOW);
    }
}
