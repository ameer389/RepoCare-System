package com.repocare.backend.ai.response;

import com.repocare.backend.firebase.document.ContextReferenceDocument;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimized chat projection of band readings or health alerts. The backend renders every value deterministically;
 * only {@code minimizedQuestion}, the answer language and value-free categories may reach a provider.
 * No identifiers, device names or raw source payloads.
 *
 * @param minimizedQuestion null when the question cannot be forwarded (known identity overlaps medical meaning);
 *                          the answer then has no generated explanation
 */
public record SourceProjection(Kind kind, ResponseContext.Language language, String minimizedQuestion,
        List<BandReading> readings, List<String> unreliableTypes, List<AlertItem> alerts,
        Map<String, ContextReferenceDocument> localReferences) {

    public enum Kind { BAND_READINGS, HEALTH_ALERTS }

    public SourceProjection {
        readings = List.copyOf(readings);
        unreliableTypes = List.copyOf(unreliableTypes);
        alerts = List.copyOf(alerts);
        localReferences = Collections.unmodifiableMap(new LinkedHashMap<>(localReferences));
    }

    /** One VALID band reading: type is heartRate, spo2 or bodyTemperature (wrist temperature). */
    public record BandReading(String type, double value, Instant recordedAt) { }

    /** One active alert; severity stays an internal enum and is never printed raw. */
    public record AlertItem(String reasonCode, String title, String message, String severity, Instant createdAt,
            LocalDate reportDate) { }

    public boolean empty() { return kind == Kind.BAND_READINGS ? readings.isEmpty() : alerts.isEmpty(); }
}
