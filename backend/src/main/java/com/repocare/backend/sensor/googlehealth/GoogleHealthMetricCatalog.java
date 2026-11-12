package com.repocare.backend.sensor.googlehealth;

import static com.repocare.backend.sensor.googlehealth.GoogleHealthJson.number;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Metrics RepoCare synchronizes from Google Health v4 (design G10). Adding a metric is a catalog entry: the data type,
 * where its value lives in the API payload, how it is fetched, which scope it needs, and where it is stored.
 *
 * <p>Field names follow the official REST reference (users.dataTypes.dataPoints). int64 fields arrive as strings.
 */
public final class GoogleHealthMetricCatalog {

    public static final String FAMILY_WEARABLES = "google-wearables";

    private static final String AF = GoogleHealthScopes.ACTIVITY_AND_FITNESS;
    private static final String HM = GoogleHealthScopes.HEALTH_METRICS;
    private static final String SL = GoogleHealthScopes.SLEEP;

    private static final List<Metric> METRICS = List.of(
            // Full-resolution samples → healthSamples.
            sample("heart_rate_samples", "heart-rate", "heartRate", HM, true, "bpm", BucketSize.HOUR, false,
                    payload -> value(number(payload.path("beatsPerMinute")))),
            sample("hrv_samples", "heart-rate-variability", "heartRateVariability", HM, true, "ms", BucketSize.DAY,
                    false, payload -> value(number(payload.path("rootMeanSquareOfSuccessiveDifferencesMilliseconds")))),
            sample("spo2_samples", "oxygen-saturation", "oxygenSaturation", HM, true, "percent", BucketSize.DAY, false,
                    payload -> value(number(payload.path("percentage")))),
            sample("core_temperature_samples", "core-body-temperature", "coreBodyTemperature", HM, false, "celsius",
                    BucketSize.DAY, false, payload -> value(number(payload.path("temperatureCelsius")))),
            sample("glucose_samples", "blood-glucose", "bloodGlucose", HM, false, "mg/dL", BucketSize.DAY, false,
                    payload -> value(number(payload.path("bloodGlucoseMilligramsPerDeciliter")))),
            interval("steps_samples", "steps", "steps", AF, "count", true,
                    payload -> value(number(payload.path("count")))),
            interval("distance_samples", "distance", "distance", AF, "m", true,
                    payload -> value(scale(number(payload.path("millimeters")), 0.001))),

            // Daily records → healthDailyMetrics.
            daily("resting_heart_rate", "daily-resting-heart-rate", "dailyRestingHeartRate", HM, "bpm",
                    payload -> value(number(payload.path("beatsPerMinute")))),
            daily("hrv", "daily-heart-rate-variability", "dailyHeartRateVariability", HM, "ms",
                    payload -> withValues(number(payload.path("averageHeartRateVariabilityMilliseconds")),
                            "deepSleepRmssd", number(payload.path("deepSleepRootMeanSquareOfSuccessiveDifferencesMilliseconds")),
                            "nonRemHeartRate", number(payload.path("nonRemHeartRateBeatsPerMinute")))),
            daily("spo2", "daily-oxygen-saturation", "dailyOxygenSaturation", HM, "percent",
                    payload -> withValues(number(payload.path("averagePercentage")),
                            "lower", number(payload.path("lowerBoundPercentage")),
                            "upper", number(payload.path("upperBoundPercentage")))),
            daily("respiratory_rate", "daily-respiratory-rate", "dailyRespiratoryRate", HM, "breaths/min",
                    payload -> value(number(payload.path("breathsPerMinute")))),
            daily("sleep_temperature", "daily-sleep-temperature-derivations", "dailySleepTemperatureDerivations", HM,
                    "celsius", payload -> withValues(number(payload.path("nightlyTemperatureCelsius")),
                            "baseline", number(payload.path("baselineTemperatureCelsius")))),
            daily("vo2_max", "daily-vo2-max", "dailyVo2Max", AF, "ml/kg/min",
                    payload -> withLabel(number(payload.path("vo2Max")),
                            "cardioFitnessLevel", GoogleHealthJson.text(payload.path("cardioFitnessLevel")))),

            // Daily totals from dailyRollUp → healthDailyMetrics.
            rollup("steps", "steps", "steps", AF, "count", 90,
                    rollupValue -> value(number(rollupValue.path("countSum")))),
            rollup("distance", "distance", "distance", AF, "m", 90,
                    rollupValue -> value(scale(number(rollupValue.path("millimetersSum")), 0.001))),
            rollup("floors", "floors", "floors", AF, "count", 90,
                    rollupValue -> value(number(rollupValue.path("countSum")))),
            rollup("elevation_gain", "altitude", "altitude", AF, "m", 90,
                    rollupValue -> value(scale(number(rollupValue.path("gainMillimetersSum")), 0.001))),
            rollup("total_calories", "total-calories", "totalCalories", AF, "kcal", 14,
                    rollupValue -> value(number(rollupValue.path("kcalSum")))),
            rollup("active_calories", "active-energy-burned", "activeEnergyBurned", AF, "kcal", 90,
                    rollupValue -> value(number(rollupValue.path("kcalSum")))),
            rollup("active_zone_minutes", "active-zone-minutes", "activeZoneMinutes", AF, "minutes", 90,
                    GoogleHealthMetricCatalog::activeZoneMinutes),
            rollup("active_minutes", "active-minutes", "activeMinutes", AF, "minutes", 14,
                    GoogleHealthMetricCatalog::activeMinutes),

            // Body measurements (usually manual or scale): latest value per civil day → healthDailyMetrics.
            latestOfDay("weight", "weight", "weight", HM, "kg",
                    payload -> value(scale(number(payload.path("weightGrams")), 0.001))),
            latestOfDay("body_fat", "body-fat", "bodyFat", HM, "percent",
                    payload -> value(number(payload.path("percentage")))),
            latestOfDay("height", "height", "height", HM, "cm",
                    payload -> value(scale(number(payload.path("heightMillimeters")), 0.1))),

            // Sessions → healthSessions.
            session("sleep_sessions", "sleep", "sleep", SL, Kind.SLEEP_SESSION),
            session("exercise_sessions", "exercise", "exercise", AF, Kind.EXERCISE_SESSION));

    private GoogleHealthMetricCatalog() {
    }

    public static List<Metric> all() {
        return METRICS;
    }

    public static Optional<Metric> byKey(String key) {
        return METRICS.stream().filter(metric -> metric.key().equals(key)).findFirst();
    }

    public enum Kind {
        SAMPLE, INTERVAL_SAMPLE, DAILY_RECORD, DAILY_ROLLUP, DAILY_LATEST_SAMPLE, SLEEP_SESSION, EXERCISE_SESSION
    }

    public enum BucketSize {
        HOUR(Duration.ofHours(1), "PT1H"),
        DAY(Duration.ofDays(1), "P1D");

        private final Duration duration;
        private final String code;

        BucketSize(Duration duration, String code) {
            this.duration = duration;
            this.code = code;
        }

        public Duration duration() {
            return duration;
        }

        public String code() {
            return code;
        }
    }

    @FunctionalInterface
    public interface ValueExtractor {
        MetricValue extract(JsonNode payload);
    }

    /** Primary value plus optional extra numeric values and labels; a null primary value means "no data". */
    public record MetricValue(Double value, Map<String, Double> values, Map<String, String> labels) {
    }

    /**
     * @param key           checkpoint key and, for daily metrics, the stored metric name
     * @param dataType      API data type identifier (path segment)
     * @param field         DataPoint union field in responses (camelCase, e.g. {@code heartRate}); see
     *                      {@link #filterField()} for the filter prefix
     * @param wearablesOnly request {@code dataSourceFamily=google-wearables}
     * @param maxRangeDays  dailyRollUp range and page limit for this type
     */
    public record Metric(
            String key,
            String dataType,
            String field,
            Kind kind,
            String scope,
            boolean wearablesOnly,
            String unit,
            BucketSize bucketSize,
            boolean additive,
            int maxRangeDays,
            ValueExtractor extractor
    ) {

        public boolean isSessionKind() {
            return kind == Kind.SLEEP_SESSION || kind == Kind.EXERCISE_SESSION;
        }

        public boolean isSampleKind() {
            return kind == Kind.SAMPLE || kind == Kind.INTERVAL_SAMPLE;
        }

        /**
         * AIP-160 filter prefix: the data type in snake_case ({@code heart-rate} → {@code heart_rate}). Verified
         * against the live API: the camelCase union field ({@code heartRate.sample_time...}) is rejected with
         * {@code INVALID_DATA_POINT_FILTER}, even though one reference example uses camelCase.
         */
        public String filterField() {
            return dataType.replace('-', '_');
        }
    }

    private static Metric sample(String key, String dataType, String field, String scope, boolean wearablesOnly,
            String unit, BucketSize bucket, boolean additive, ValueExtractor extractor) {
        return new Metric(key, dataType, field, Kind.SAMPLE, scope, wearablesOnly, unit, bucket, additive, 0, extractor);
    }

    private static Metric interval(String key, String dataType, String field, String scope, String unit,
            boolean additive, ValueExtractor extractor) {
        return new Metric(key, dataType, field, Kind.INTERVAL_SAMPLE, scope, true, unit, BucketSize.DAY, additive, 0,
                extractor);
    }

    private static Metric daily(String key, String dataType, String field, String scope, String unit,
            ValueExtractor extractor) {
        return new Metric(key, dataType, field, Kind.DAILY_RECORD, scope, true, unit, null, false, 0, extractor);
    }

    private static Metric rollup(String key, String dataType, String field, String scope, String unit,
            int maxRangeDays, ValueExtractor extractor) {
        return new Metric(key, dataType, field, Kind.DAILY_ROLLUP, scope, true, unit, null, true, maxRangeDays,
                extractor);
    }

    private static Metric latestOfDay(String key, String dataType, String field, String scope, String unit,
            ValueExtractor extractor) {
        return new Metric(key, dataType, field, Kind.DAILY_LATEST_SAMPLE, scope, false, unit, null, false, 0,
                extractor);
    }

    private static Metric session(String key, String dataType, String field, String scope, Kind kind) {
        // Source-family filtering is not supported for sleep; exercise keeps all sources and tags origin.
        return new Metric(key, dataType, field, kind, scope, false, null, null, false, 0, null);
    }

    private static MetricValue value(Double value) {
        return new MetricValue(value, Map.of(), Map.of());
    }

    private static MetricValue withValues(Double value, Object... namedValues) {
        Map<String, Double> values = new LinkedHashMap<>();
        for (int i = 0; i + 1 < namedValues.length; i += 2) {
            if (namedValues[i + 1] instanceof Double number) {
                values.put((String) namedValues[i], number);
            }
        }
        return new MetricValue(value, values, Map.of());
    }

    private static MetricValue withLabel(Double value, String name, String label) {
        return new MetricValue(value, Map.of(), label == null ? Map.of() : Map.of(name, label));
    }

    private static Double scale(Double value, double factor) {
        return value == null ? null : value * factor;
    }

    private static MetricValue activeZoneMinutes(JsonNode rollupValue) {
        Double fatBurn = number(rollupValue.path("sumInFatBurnHeartZone"));
        Double cardio = number(rollupValue.path("sumInCardioHeartZone"));
        Double peak = number(rollupValue.path("sumInPeakHeartZone"));
        if (fatBurn == null && cardio == null && peak == null) {
            return value(null);
        }
        double total = (fatBurn == null ? 0 : fatBurn) + (cardio == null ? 0 : cardio) + (peak == null ? 0 : peak);
        return withValues(total, "fatBurn", fatBurn, "cardio", cardio, "peak", peak);
    }

    private static MetricValue activeMinutes(JsonNode rollupValue) {
        JsonNode levels = rollupValue.path("activeMinutesRollupByActivityLevel");
        if (!levels.isArray() || levels.isEmpty()) {
            return value(null);
        }
        Map<String, Double> byLevel = new LinkedHashMap<>();
        double total = 0;
        for (JsonNode level : levels) {
            Double minutes = number(level.path("activeMinutesSum"));
            if (minutes != null) {
                total += minutes;
                String name = GoogleHealthJson.text(level.path("activityLevel"));
                if (name != null) {
                    byLevel.put(name.toLowerCase(java.util.Locale.ROOT), minutes);
                }
            }
        }
        return new MetricValue(total, byLevel, Map.of());
    }
}
