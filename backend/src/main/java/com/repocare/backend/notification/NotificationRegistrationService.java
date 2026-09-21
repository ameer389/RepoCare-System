package com.repocare.backend.notification;

import com.repocare.backend.firebase.repository.NotificationRegistrationRepository;
import com.repocare.backend.notification.dto.RegisterNotificationRequest;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class NotificationRegistrationService {

    private final NotificationRegistrationRepository repository;
    private final Clock clock;

    @Autowired
    public NotificationRegistrationService(NotificationRegistrationRepository repository) {
        this(repository, Clock.systemUTC());
    }

    NotificationRegistrationService(NotificationRegistrationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public void register(AuthenticatedFirebasePrincipal principal, RegisterNotificationRequest request) {
        if (request == null) {
            throw new NotificationRegistrationValidationException("request", "Registration request is required.");
        }
        requireText(request.installationId(), "installationId");
        requireText(request.fcmToken(), "fcmToken");
        requireText(request.platform(), "platform");
        repository.upsert(principal.uid(), request.installationId(), request.fcmToken(), request.platform(),
                Instant.now(clock));
    }

    public void unregister(AuthenticatedFirebasePrincipal principal, String installationId) {
        requireText(installationId, "installationId");
        repository.delete(principal.uid(), installationId);
    }

    private void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new NotificationRegistrationValidationException(field, field + " is required.");
        }
    }
}
