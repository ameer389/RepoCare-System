package com.repocare.backend.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.repocare.backend.firebase.repository.NotificationRegistrationRepository;
import com.repocare.backend.notification.dto.RegisterNotificationRequest;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class NotificationRegistrationServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final Instant NOW = Instant.parse("2026-09-21T10:00:00Z");

    private final NotificationRegistrationRepository repository = mock(NotificationRegistrationRepository.class);
    private final NotificationRegistrationService service = new NotificationRegistrationService(
            repository, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void registrationUsesAuthenticatedUidAndClock() {
        service.register(PRINCIPAL, new RegisterNotificationRequest("installation-1", "secret-token", "ANDROID"));

        verify(repository).upsert("uid-123", "installation-1", "secret-token", "ANDROID", NOW);
    }

    @Test
    void deletionUsesAuthenticatedUidAndInstallation() {
        service.unregister(PRINCIPAL, "installation-1");

        verify(repository).delete("uid-123", "installation-1");
    }

    @Test
    void blankFieldsAreRejectedBeforePersistenceWithoutEchoingToken() {
        for (RegisterNotificationRequest request : new RegisterNotificationRequest[]{
                new RegisterNotificationRequest(" ", "secret-token", "ANDROID"),
                new RegisterNotificationRequest("installation-1", " ", "ANDROID"),
                new RegisterNotificationRequest("installation-1", "secret-token", " ")}) {
            assertThatThrownBy(() -> service.register(PRINCIPAL, request))
                    .isInstanceOf(NotificationRegistrationValidationException.class)
                    .hasMessageNotContaining("secret-token");
        }
        assertThatThrownBy(() -> service.unregister(PRINCIPAL, " "))
                .isInstanceOf(NotificationRegistrationValidationException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void requestStringRepresentationRedactsTokenForFrameworkDebugLogging() {
        RegisterNotificationRequest request =
                new RegisterNotificationRequest("installation-1", "secret-token", "ANDROID");

        assertThat(request.toString()).contains("fcmToken=<redacted>").doesNotContain("secret-token");
    }
}
