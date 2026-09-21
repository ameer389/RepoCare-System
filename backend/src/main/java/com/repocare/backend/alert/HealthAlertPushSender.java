package com.repocare.backend.alert;

import com.repocare.backend.firebase.document.HealthAlertDocument;

/** Internal FCM boundary; provider details never escape into alert creation. */
interface HealthAlertPushSender {

    enum Result {
        SENT,
        UNREGISTERED,
        FAILED
    }

    Result send(HealthAlertDocument alert, String fcmToken);
}
