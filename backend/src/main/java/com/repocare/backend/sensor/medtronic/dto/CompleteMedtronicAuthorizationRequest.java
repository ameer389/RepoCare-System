package com.repocare.backend.sensor.medtronic.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Completes an authorization this user started. The code is useless without the PKCE verifier, which only the
 * backend holds, and the state must be unexpired, unused, and bound to the caller's uid.
 * Sent in the body (never the query string) so neither value reaches access logs.
 */
public record CompleteMedtronicAuthorizationRequest(
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9_-]{22,256}$", message = "has an invalid format")
        String state,
        @NotBlank
        @Size(max = 2048)
        @Pattern(regexp = "^[\\x21-\\x7E]+$", message = "has an invalid format")
        String code
) {

    @Override
    public String toString() {
        return "CompleteMedtronicAuthorizationRequest[redacted]";
    }
}
