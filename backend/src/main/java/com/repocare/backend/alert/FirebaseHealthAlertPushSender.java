package com.repocare.backend.alert;

import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
class FirebaseHealthAlertPushSender implements HealthAlertPushSender {

    static final String PUSH_TITLE = "RepoCare Health Alert";
    static final String PUSH_BODY = "New health information needs your attention.";

    private final FirebaseMessaging messaging;

    FirebaseHealthAlertPushSender(FirebaseMessaging messaging) {
        this.messaging = messaging;
    }

    @Override
    public Result send(HealthAlertDocument alert, String fcmToken) {
        Message.Builder builder = Message.builder()
                .setToken(fcmToken)
                .setNotification(Notification.builder().setTitle(PUSH_TITLE).setBody(PUSH_BODY).build())
                .putData("alertId", alert.alertId())
                .putData("sourceType", alert.sourceType());
        if (alert.sourceId() != null && !alert.sourceId().isBlank()) {
            builder.putData("sourceId", alert.sourceId());
        }
        try {
            messaging.send(builder.build());
            return Result.SENT;
        } catch (FirebaseMessagingException exception) {
            return exception.getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED
                    ? Result.UNREGISTERED : Result.FAILED;
        } catch (RuntimeException exception) {
            return Result.FAILED;
        }
    }
}
