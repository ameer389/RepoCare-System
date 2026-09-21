package com.repocare.backend.alert;

import static org.mockito.Mockito.mock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Avoids initializing Firebase Messaging in Spring's test profile. */
@Configuration
@Profile("test")
class TestHealthAlertPushSenderConfig {

    @Bean
    HealthAlertPushSender healthAlertPushSender() {
        return mock(HealthAlertPushSender.class);
    }
}
