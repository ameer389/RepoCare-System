package com.repocare.backend.sensor.medtronic.dto;

import java.time.Instant;

/**
 * A started Medtronic authorization. {@code authorizationUrl} opens Medtronic's own login page and contains the
 * single-use state (never the PKCE verifier). Valid until {@code expiresAt}.
 *
 * <p>The login redirects to Medtronic's native scheme ({@code redirectScheme}), which an ordinary phone browser
 * cannot hand back to RepoCare. Completion therefore needs the co-located emulator capture (Milestone 6) or, in a
 * local demo, the manual completion route.
 */
public record ConnectMedtronicResponse(
        String authorizationUrl,
        String redirectScheme,
        Instant expiresAt
) {

    @Override
    public String toString() {
        return "ConnectMedtronicResponse[redacted, expiresAt=" + expiresAt + "]";
    }
}
