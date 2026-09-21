package com.repocare.backend.alert;

import com.repocare.backend.firebase.document.HealthAlertDocument;
import com.repocare.backend.firebase.repository.NotificationRegistration;
import com.repocare.backend.firebase.repository.NotificationRegistrationRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class HealthAlertNotificationDeliveryService {

    private static final Logger LOGGER = LoggerFactory.getLogger(HealthAlertNotificationDeliveryService.class);

    private final NotificationRegistrationRepository registrations;
    private final HealthAlertPushSender sender;

    HealthAlertNotificationDeliveryService(
            NotificationRegistrationRepository registrations,
            HealthAlertPushSender sender
    ) {
        this.registrations = registrations;
        this.sender = sender;
    }

    public void deliver(HealthAlertDocument alert) {
        if (!"MEDIUM".equals(alert.severity()) && !"HIGH".equals(alert.severity())) {
            return;
        }
        List<NotificationRegistration> current;
        try {
            current = registrations.findByUid(alert.uid());
        } catch (RuntimeException exception) {
            LOGGER.warn("Health Alert notification registration lookup failed for alert {}.", alert.alertId());
            return;
        }
        for (NotificationRegistration registration : current) {
            try {
                HealthAlertPushSender.Result result = sender.send(alert, registration.fcmToken());
                if (result == HealthAlertPushSender.Result.UNREGISTERED) {
                    try {
                        registrations.deleteIfTokenMatches(
                                alert.uid(), registration.installationId(), registration.fcmToken());
                    } catch (RuntimeException exception) {
                        LOGGER.warn("Health Alert invalid-registration cleanup failed for alert {}.", alert.alertId());
                    }
                } else if (result == HealthAlertPushSender.Result.FAILED) {
                    LOGGER.warn("Health Alert push send failed for alert {}.", alert.alertId());
                }
            } catch (RuntimeException exception) {
                LOGGER.warn("Health Alert push send failed for alert {}.", alert.alertId());
            }
        }
    }
}
