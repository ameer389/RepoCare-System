package com.repocare.backend.firebase.document;

/**
 * Where a measurement came from, as reported by the provider (for example platform {@code FITBIT}, a wearable's display
 * name, and {@code PASSIVELY_MEASURED}).
 */
public record DataProvenance(
        String platform,
        String deviceDisplayName,
        String recordingMethod
) {
}
