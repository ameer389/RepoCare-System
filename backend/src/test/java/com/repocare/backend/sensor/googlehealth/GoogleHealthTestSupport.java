package com.repocare.backend.sensor.googlehealth;

import java.security.SecureRandom;
import java.time.Duration;

final class GoogleHealthTestSupport {

    /** 32 bytes 0x00..0x1f — a test-only key. */
    static final String KEY_ONE = "k1:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
    /** 32 bytes 0x20..0x3f — a test-only key. */
    static final String KEY_TWO = "k2:ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=";

    private GoogleHealthTestSupport() {
    }

    static GoogleHealthProperties properties() {
        return new GoogleHealthProperties(
                true,
                "client-id.apps.googleusercontent.com",
                "client-secret",
                "https://backend.example.com/api/v1/devices/google-health/callback",
                "repocare://devices/google-health",
                KEY_ONE,
                "k1",
                true,
                30,
                7,
                Duration.ofMinutes(15),
                Duration.ofSeconds(60),
                Duration.ofSeconds(20),
                false,
                "https://accounts.example.com/o/oauth2/v2/auth",
                "https://oauth2.example.com/token",
                "https://oauth2.example.com/revoke",
                "https://health.example.com/v4",
                Duration.ofMinutes(10));
    }

    static GoogleHealthTokenCipher cipher() {
        return new GoogleHealthTokenCipher(KEY_ONE, "k1", new SecureRandom());
    }
}
