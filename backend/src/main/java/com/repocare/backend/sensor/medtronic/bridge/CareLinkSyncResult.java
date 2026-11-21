package com.repocare.backend.sensor.medtronic.bridge;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.List;

/**
 * Bridge {@code POST /carelink/sync} result.
 *
 * @param session          the refreshed complete session when {@code sessionRefreshed}; otherwise {@code null}
 * @param upstreamStale    CareLink data older than 20 minutes: {@code readings} is empty and must not be shown as fresh
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CareLinkSyncResult(
        List<CareLinkReading> readings,
        CareLinkSession session,
        boolean sessionRefreshed,
        String deviceFamily,
        String sensorState,
        Instant lastDeviceUpdateAt,
        boolean upstreamStale,
        Instant fetchedAt
) {

    public CareLinkSyncResult {
        readings = readings == null ? List.of() : List.copyOf(readings);
    }

    @Override
    public String toString() {
        return "CareLinkSyncResult[readings=" + readings.size() + ", sessionRefreshed=" + sessionRefreshed
                + ", upstreamStale=" + upstreamStale + "]";
    }
}
