package com.repocare.backend.ai.response;

import com.repocare.backend.firebase.document.ContextReferenceDocument;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimized chat projection of one personal source the backend renders deterministically: band readings, health
 * alerts, the health summary, connected devices, the health profile overview, Google Health data or CGM glucose
 * data. No identifiers, device names, free text or raw source payloads. Only band values with their backend range
 * flags, the health-summary score fields and the backend-computed health-data facts (source, dates, values with
 * units, coverage) may reach a provider, alongside the minimized question and value-free categories.
 *
 * @param minimizedQuestion null when the question cannot be forwarded (known identity overlaps medical meaning);
 *                          the answer then has no generated explanation
 */
public record SourceProjection(Kind kind, ResponseContext.Language language, String minimizedQuestion,
        List<BandReading> readings, List<String> unreliableTypes, List<AlertItem> alerts,
        Map<String, ContextReferenceDocument> localReferences, HealthSummaryItem summary, List<DeviceItem> devices,
        ProfileOverview profile, HealthData healthData) {

    public enum Kind { BAND_READINGS, HEALTH_ALERTS, HEALTH_SUMMARY, DEVICES, PROFILE_OVERVIEW, GOOGLE_HEALTH, CGM_GLUCOSE }

    public SourceProjection {
        readings = List.copyOf(readings);
        unreliableTypes = List.copyOf(unreliableTypes);
        alerts = List.copyOf(alerts);
        devices = devices == null ? List.of() : List.copyOf(devices);
        localReferences = Collections.unmodifiableMap(new LinkedHashMap<>(localReferences));
    }

    /** Every source except Google Health and CGM glucose. */
    public SourceProjection(Kind kind, ResponseContext.Language language, String minimizedQuestion,
            List<BandReading> readings, List<String> unreliableTypes, List<AlertItem> alerts,
            Map<String, ContextReferenceDocument> localReferences, HealthSummaryItem summary, List<DeviceItem> devices,
            ProfileOverview profile) {
        this(kind, language, minimizedQuestion, readings, unreliableTypes, alerts, localReferences, summary, devices,
                profile, null);
    }

    /** Band readings or alerts only. */
    public SourceProjection(Kind kind, ResponseContext.Language language, String minimizedQuestion,
            List<BandReading> readings, List<String> unreliableTypes, List<AlertItem> alerts,
            Map<String, ContextReferenceDocument> localReferences) {
        this(kind, language, minimizedQuestion, readings, unreliableTypes, alerts, localReferences, null, List.of(), null);
    }

    /** Google Health or CGM glucose: the backend-rendered answer, the facts a provider may see, and whether any data was found. */
    public static SourceProjection healthData(Kind kind, ResponseContext.Language language, String minimizedQuestion,
            HealthData healthData) {
        return new SourceProjection(kind, language, minimizedQuestion, List.of(), List.of(), List.of(), Map.of(), null,
                List.of(), null, healthData);
    }

    /**
     * Google Health or CGM glucose numbers computed in the backend. text: the deterministic answer shown to the user.
     * facts: the same lines without markup (source, exact dates, values with units, days with data), the only health
     * data a provider may see. hasData false: nothing stored for the period, answered with the text alone.
     */
    public record HealthData(String text, List<String> facts, boolean hasData) {
        public HealthData {
            facts = List.copyOf(facts);
        }
    }

    /** General-education resting/usual ranges. A deterministic label, never a diagnosis. */
    public enum TypicalRange { WITHIN, BELOW, ABOVE, NOT_CLASSIFIED }

    /** One VALID band reading: type is heartRate, spo2 or bodyTemperature (wrist temperature). */
    public record BandReading(String type, double value, Instant recordedAt) {
        public static final double HEART_RATE_MIN = 60, HEART_RATE_MAX = 100, SPO2_MIN = 95, SPO2_MAX = 100;

        /** Backend-computed; the model must use it and never compute or contradict it. */
        public TypicalRange typicalRange() {
            return switch (type) {
                case "heartRate" -> value < HEART_RATE_MIN ? TypicalRange.BELOW
                        : value > HEART_RATE_MAX ? TypicalRange.ABOVE : TypicalRange.WITHIN;
                case "spo2" -> value < SPO2_MIN ? TypicalRange.BELOW : TypicalRange.WITHIN;
                // Wrist temperature varies with the environment: never classified.
                default -> TypicalRange.NOT_CLASSIFIED;
            };
        }

        /** {min, max} of the range the flag refers to, or an empty array. */
        public double[] rangeBounds() {
            return switch (type) {
                case "heartRate" -> new double[] {HEART_RATE_MIN, HEART_RATE_MAX};
                case "spo2" -> new double[] {SPO2_MIN, SPO2_MAX};
                default -> new double[0];
            };
        }
    }

    /** One active alert; severity stays an internal enum and is never printed raw. */
    public record AlertItem(String reasonCode, String title, String message, String severity, Instant createdAt,
            LocalDate reportDate) { }

    /** Health summary fields; no report ids, no biomarker names or values. */
    public record HealthSummaryItem(Integer healthScore, String overallStatus, List<ScoreBasisRow> scoreBasis,
            List<AttentionRow> attentionItems, Instant lastUpdated) {
        public HealthSummaryItem {
            scoreBasis = List.copyOf(scoreBasis);
            attentionItems = List.copyOf(attentionItems);
        }
    }

    /** component BMI, LIPIDS or GLUCOSE; status USED or UNAVAILABLE; reason one of the neutral reason codes. */
    public record ScoreBasisRow(String component, String status, Integer points, String reason) { }

    /** type MEDICAL_REPORT or PROFILE_BMI; panel a panel type or null. */
    public record AttentionRow(String type, String panel, Integer count, LocalDate reportDate) { }

    /** A connected device or provider: the type selects a fixed name in user words; never the stored name or id. */
    public record DeviceItem(String deviceType, String status, Instant lastSyncAt) { }

    /** Presence only, never values or free text. */
    public record ProfileOverview(boolean age, boolean height, boolean weight, int healthGoals) { }

    public boolean empty() {
        return switch (kind) {
            case BAND_READINGS -> readings.isEmpty();
            case HEALTH_ALERTS -> alerts.isEmpty();
            case DEVICES -> devices.isEmpty();
            case HEALTH_SUMMARY -> summary == null;
            case PROFILE_OVERVIEW -> profile == null;
            case GOOGLE_HEALTH, CGM_GLUCOSE -> healthData == null || !healthData.hasData();
        };
    }
}
