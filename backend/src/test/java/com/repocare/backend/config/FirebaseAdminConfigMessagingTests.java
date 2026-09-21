package com.repocare.backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.context.annotation.Profile;

class FirebaseAdminConfigMessagingTests {

    @Test
    void messagingBeanUsesExistingFirebaseAppAndConfigRemainsOutsideTestProfile() {
        FirebaseApp app = mock(FirebaseApp.class);
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        try (MockedStatic<FirebaseMessaging> firebase = Mockito.mockStatic(FirebaseMessaging.class)) {
            firebase.when(() -> FirebaseMessaging.getInstance(app)).thenReturn(messaging);

            assertThat(new FirebaseAdminConfig().firebaseMessaging(app)).isSameAs(messaging);

            firebase.verify(() -> FirebaseMessaging.getInstance(app));
        }
        assertThat(FirebaseAdminConfig.class.getAnnotation(Profile.class).value()).containsExactly("!test");
    }
}
