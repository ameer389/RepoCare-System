package com.repocare.backend.sensor.medtronic.bridge;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;

/**
 * One normalized glucose reading from the bridge (mg/dL, UTC). {@code direction} is present only on the newest
 * reading and is never inferred. {@code sourceRecordId} is {@code sg-<epoch ms>} and stable across syncs.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CareLinkReading(
        String source,
        int sgv,
        String direction,
        Instant recordedAt,
        String sourceRecordId
) {
}
