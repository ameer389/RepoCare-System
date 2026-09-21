package com.repocare.backend.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;
import com.repocare.backend.firebase.document.HealthAlertDocument;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class FirebaseHealthAlertPushSenderTests {

    private static final Instant NOW = Instant.parse("2026-09-21T12:00:00Z");

    private final FirebaseMessaging messaging = mock(FirebaseMessaging.class);
    private final FirebaseHealthAlertPushSender sender = new FirebaseHealthAlertPushSender(messaging);

    @Test
    void sendsExactGenericDisplayAndOnlyApprovedRoutingData() throws Exception {
        when(messaging.send(any(Message.class))).thenReturn("provider-message-id");

        assertThat(sender.send(alert("report-1"), "stored-token"))
                .isEqualTo(HealthAlertPushSender.Result.SENT);

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(messaging).send(captor.capture());
        Message message = captor.getValue();
        Notification notification = (Notification) ReflectionTestUtils.getField(message, "notification");
        assertThat(ReflectionTestUtils.getField(notification, "title"))
                .isEqualTo("RepoCare Health Alert");
        assertThat(ReflectionTestUtils.getField(notification, "body"))
                .isEqualTo("New health information needs your attention.");
        assertThat(ReflectionTestUtils.getField(message, "token")).isEqualTo("stored-token");
        assertThat(ReflectionTestUtils.getField(message, "data"))
                .isEqualTo(Map.of("alertId", "alert-1", "sourceType", "MEDICAL_REPORT", "sourceId", "report-1"));
    }

    @Test
    void nullOrBlankSourceIdIsOmitted() throws Exception {
        when(messaging.send(any(Message.class))).thenReturn("provider-message-id");

        sender.send(alert(null), "token-one");
        sender.send(alert("  "), "token-two");

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(messaging, org.mockito.Mockito.times(2)).send(captor.capture());
        for (Message message : captor.getAllValues()) {
            assertThat(ReflectionTestUtils.getField(message, "data"))
                    .isEqualTo(Map.of("alertId", "alert-1", "sourceType", "MEDICAL_REPORT"));
        }
    }

    @Test
    void onlyUnregisteredErrorIsDefinitiveCleanupSignal() throws Exception {
        FirebaseMessagingException unregistered = mock(FirebaseMessagingException.class);
        FirebaseMessagingException invalidArgument = mock(FirebaseMessagingException.class);
        FirebaseMessagingException unavailable = mock(FirebaseMessagingException.class);
        FirebaseMessagingException unknown = mock(FirebaseMessagingException.class);
        when(unregistered.getMessagingErrorCode()).thenReturn(MessagingErrorCode.UNREGISTERED);
        when(invalidArgument.getMessagingErrorCode()).thenReturn(MessagingErrorCode.INVALID_ARGUMENT);
        when(unavailable.getMessagingErrorCode()).thenReturn(MessagingErrorCode.UNAVAILABLE);
        when(messaging.send(any(Message.class)))
                .thenThrow(unregistered, invalidArgument, unavailable, unknown);

        assertThat(sender.send(alert("report-1"), "token"))
                .isEqualTo(HealthAlertPushSender.Result.UNREGISTERED);
        assertThat(sender.send(alert("report-1"), "token"))
                .isEqualTo(HealthAlertPushSender.Result.FAILED);
        assertThat(sender.send(alert("report-1"), "token"))
                .isEqualTo(HealthAlertPushSender.Result.FAILED);
        assertThat(sender.send(alert("report-1"), "token"))
                .isEqualTo(HealthAlertPushSender.Result.FAILED);
    }

    @Test
    void unexpectedProviderRuntimeFailureDoesNotEscape() throws Exception {
        when(messaging.send(any(Message.class))).thenThrow(new IllegalStateException("provider failure"));

        assertThat(sender.send(alert("report-1"), "token"))
                .isEqualTo(HealthAlertPushSender.Result.FAILED);
    }

    private HealthAlertDocument alert(String sourceId) {
        return new HealthAlertDocument("alert-1", "uid-1", "alert-1", "ABNORMAL_BIOMARKER",
                "Sensitive report title", "Sensitive report message", "HIGH", "MEDICAL_REPORT", sourceId,
                "UNREAD", NOW, null, null, NOW);
    }
}
