package com.repocare.backend.glucose.normalize;

import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.GlucoseTrend;
import com.repocare.backend.glucose.model.IdentityBasis;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.QualityFlag;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Validates one {@link RawGlucoseRecord} and builds the canonical {@link GlucoseReading}. Pure and deterministic:
 * the same input and {@code now} always give the same result. No LLM, no network, no storage.
 *
 * <p>Clinically unusual values are never dropped for being unusual: anything between the measurable limits is
 * accepted, and values beyond the typical sensor range are only flagged. Values below the measurable minimum are not
 * measurements. For providers configured in {@code deviceErrorCodeProviders} (Nightscout by default), whole mg/dL
 * CGM values up to {@code maxDeviceErrorCode} (12) are reported separately as device status codes.
 */
public class GlucoseNormalizer {

    private final GlucoseValidationProperties limits;
    private final TimestampNormalizer timestamps;

    public GlucoseNormalizer(GlucoseValidationProperties limits) {
        this.limits = limits;
        this.timestamps = new TimestampNormalizer(limits);
    }

    public Normalized<GlucoseReading> normalize(GlucoseSource source, RawGlucoseRecord raw, Instant now) {
        if (raw == null) {
            return Normalized.rejected(RejectionReason.MISSING_RECORD);
        }
        if (!SourceFieldLimits.common(raw.sourceRecordId(), raw.timestamp(), raw.provenance())
                || !SourceFieldLimits.fits(raw.direction(), SourceFieldLimits.MAX_LABEL)) {
            return Normalized.rejected(RejectionReason.FIELD_TOO_LONG);
        }
        Double value = raw.value();
        if (value == null) {
            return Normalized.rejected(RejectionReason.MISSING_VALUE);
        }
        if (!Double.isFinite(value)) {
            return Normalized.rejected(RejectionReason.NON_FINITE_VALUE);
        }
        if (value < 0) {
            return Normalized.rejected(RejectionReason.NEGATIVE_VALUE);
        }
        if (raw.unit() == null || raw.unit().isBlank()) {
            return Normalized.rejected(RejectionReason.MISSING_UNIT);
        }
        Optional<GlucoseUnit> unit = GlucoseUnit.parse(raw.unit());
        if (unit.isEmpty()) {
            return Normalized.rejected(RejectionReason.UNSUPPORTED_UNIT);
        }
        Set<QualityFlag> flags = EnumSet.noneOf(QualityFlag.class);
        double mgDl = unit.get().toMgDl(value);
        if (unit.get() == GlucoseUnit.MMOL_L) {
            flags.add(QualityFlag.CONVERTED_FROM_MMOL);
        }
        if (isDeviceStatusCode(source, raw, unit.get(), value)) {
            return Normalized.rejected(RejectionReason.DEVICE_ERROR_CODE);
        }
        if (mgDl < limits.minMeasurableMgDl()) {
            return Normalized.rejected(RejectionReason.BELOW_MEASURABLE_RANGE);
        }
        if (mgDl > limits.maxMeasurableMgDl()) {
            return Normalized.rejected(RejectionReason.ABOVE_MEASURABLE_RANGE);
        }
        if (mgDl < limits.typicalSensorLowMgDl() || mgDl > limits.typicalSensorHighMgDl()) {
            flags.add(QualityFlag.OUTSIDE_TYPICAL_SENSOR_RANGE);
        }
        TimestampNormalizer.Result time = timestamps.normalize(raw.timestamp(), now);
        if (time.rejection() != null) {
            return Normalized.rejected(time.rejection());
        }
        flags.addAll(time.flags());
        if (raw.deletedAtSource()) {
            flags.add(QualityFlag.DELETED_AT_SOURCE);
        }
        GlucoseTrend.Parsed trend = GlucoseTrend.parse(raw.direction());
        if (!trend.recognized()) {
            flags.add(QualityFlag.UNRECOGNIZED_TREND);
        }
        MeasurementType type = raw.measurementType() == null ? MeasurementType.UNKNOWN : raw.measurementType();
        String sourceId = blankToNull(raw.sourceRecordId());
        IdentityBasis basis;
        String key;
        if (sourceId != null) {
            basis = IdentityBasis.SOURCE_RECORD_ID;
            key = CanonicalIds.glucoseFromSourceId(source, sourceId);
        } else {
            basis = IdentityBasis.FINGERPRINT;
            key = CanonicalIds.glucoseFingerprint(source, time.instant(), type);
            flags.add(QualityFlag.IDENTITY_FROM_FINGERPRINT);
        }
        return Normalized.accepted(new GlucoseReading(key, source, sourceId, basis, mgDl, value, unit.get().label(),
                type, time.instant(), time.original(), time.zoneUsed(), trend.trend(), blankToNull(raw.direction()),
                raw.sourceModifiedAt(), now, null, raw.provenance(), flags, null));
    }

    /**
     * Device status codes are a convention of specific uploaders: small whole mg/dL values in CGM entries of a
     * configured provider (Nightscout by default). A meter reading or another provider's value is never relabelled
     * as a code; if it is below the measurable minimum it is rejected as such, and otherwise accepted.
     */
    private boolean isDeviceStatusCode(GlucoseSource source, RawGlucoseRecord raw, GlucoseUnit unit, double value) {
        return limits.deviceErrorCodeProviders().contains(source.provider())
                && raw.measurementType() == MeasurementType.CGM
                && unit == GlucoseUnit.MG_DL
                && value == Math.rint(value)
                && value <= limits.maxDeviceErrorCode();
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
