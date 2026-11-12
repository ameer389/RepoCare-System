package com.repocare.backend.sensor.googlehealth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/**
 * Explicit confirmation for deleting RepoCare's copy of the user's Google Health data.
 */
public record DeleteGoogleHealthDataRequest(
        @NotNull(message = "Confirmation is required.")
        @AssertTrue(message = "Confirmation is required.")
        Boolean confirm
) {
}
