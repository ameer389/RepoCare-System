package com.repocare.backend.glucose.normalize;

import java.time.Duration;
import java.time.Instant;
import com.repocare.backend.glucose.model.GlucoseProvider;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Validation limits for canonical glucose ingestion. Every value has a documented default
 * (docs/GLUCOSE_INTELLIGENCE_PHASE2.md); none needs to be set in any environment.
 *
 * @param minMeasurableMgDl            below this a value is not a measurement and is rejected
 * @param maxDeviceErrorCode           whole mg/dL values from 0 to this are CGM device status codes, not readings
 * @param deviceErrorCodeProviders     providers whose CGM entries use those status codes (Nightscout uploaders do);
 *                                     for every other provider or measurement type such values are only rejected as
 *                                     below the measurable range, never relabelled as device codes
 * @param maxMeasurableMgDl            above this a value is rejected as not physically measurable
 * @param typicalSensorLowMgDl         below this a valid reading is flagged OUTSIDE_TYPICAL_SENSOR_RANGE (kept)
 * @param typicalSensorHighMgDl        above this a valid reading is flagged OUTSIDE_TYPICAL_SENSOR_RANGE (kept)
 * @param maxCarbsGrams                larger carbohydrate amounts are rejected as implausible input
 * @param maxInsulinUnits              larger single insulin amounts are rejected as implausible input
 * @param earliestTimestamp            older source times are rejected (no CGM data predates it)
 * @param maxFutureSkew                how far past "now" a source clock may run before a record is rejected
 * @param timestampDisagreementTolerance epoch and text times further apart than this are flagged
 * @param automaticInitiationMarkers   {@code field=value} evidence that proves automatic bolus initiation
 * @param manualInitiationMarkers      {@code field=value} evidence that proves manual initiation (none verified yet)
 */
@ConfigurationProperties(prefix = "repocare.glucose.validation")
public record GlucoseValidationProperties(
        Double minMeasurableMgDl,
        Integer maxDeviceErrorCode,
        List<GlucoseProvider> deviceErrorCodeProviders,
        Double maxMeasurableMgDl,
        Double typicalSensorLowMgDl,
        Double typicalSensorHighMgDl,
        Double maxCarbsGrams,
        Double maxInsulinUnits,
        Instant earliestTimestamp,
        Duration maxFutureSkew,
        Duration timestampDisagreementTolerance,
        List<String> automaticInitiationMarkers,
        List<String> manualInitiationMarkers
) {

    public GlucoseValidationProperties {
        minMeasurableMgDl = minMeasurableMgDl == null ? 20.0 : minMeasurableMgDl;
        maxDeviceErrorCode = maxDeviceErrorCode == null ? 12 : maxDeviceErrorCode;
        deviceErrorCodeProviders = deviceErrorCodeProviders == null ? List.of(GlucoseProvider.NIGHTSCOUT)
                : List.copyOf(deviceErrorCodeProviders);
        maxMeasurableMgDl = maxMeasurableMgDl == null ? 600.0 : maxMeasurableMgDl;
        typicalSensorLowMgDl = typicalSensorLowMgDl == null ? 40.0 : typicalSensorLowMgDl;
        typicalSensorHighMgDl = typicalSensorHighMgDl == null ? 400.0 : typicalSensorHighMgDl;
        maxCarbsGrams = maxCarbsGrams == null ? 500.0 : maxCarbsGrams;
        maxInsulinUnits = maxInsulinUnits == null ? 100.0 : maxInsulinUnits;
        earliestTimestamp = earliestTimestamp == null ? Instant.parse("2000-01-01T00:00:00Z") : earliestTimestamp;
        maxFutureSkew = maxFutureSkew == null ? Duration.ofHours(1) : maxFutureSkew;
        timestampDisagreementTolerance = timestampDisagreementTolerance == null ? Duration.ofSeconds(1)
                : timestampDisagreementTolerance;
        automaticInitiationMarkers = automaticInitiationMarkers == null
                ? List.of("carelink.activationType=AUTOCORRECTION") : List.copyOf(automaticInitiationMarkers);
        manualInitiationMarkers = manualInitiationMarkers == null ? List.of() : List.copyOf(manualInitiationMarkers);
        if (!(minMeasurableMgDl > 0 && minMeasurableMgDl <= typicalSensorLowMgDl
                && typicalSensorLowMgDl < typicalSensorHighMgDl && typicalSensorHighMgDl <= maxMeasurableMgDl)) {
            throw new IllegalArgumentException("Glucose limits must satisfy 0 < min <= typicalLow < typicalHigh <= max.");
        }
        if (maxDeviceErrorCode < 0 || maxDeviceErrorCode >= minMeasurableMgDl) {
            throw new IllegalArgumentException("Device error codes must lie below the measurable minimum.");
        }
        if (maxCarbsGrams <= 0 || maxInsulinUnits <= 0 || maxFutureSkew.isNegative()
                || timestampDisagreementTolerance.isNegative()) {
            throw new IllegalArgumentException("Glucose validation limits must be positive.");
        }
    }

    /** All defaults. */
    public static GlucoseValidationProperties defaults() {
        return new GlucoseValidationProperties(null, null, null, null, null, null, null, null, null, null, null,
                null, null);
    }
}
