package com.repocare.backend.sensor.googlehealth.dto;

import java.time.Instant;

/**
 * URL Flutter opens in the system browser to start Google Health consent. Valid until {@code expiresAt}.
 */
public record ConnectGoogleHealthResponse(
        String authorizationUrl,
        Instant expiresAt
) {
}
