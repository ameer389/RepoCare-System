package com.repocare.backend.glucose.model;

import com.repocare.backend.firebase.document.DataProvenance;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * One canonical glucose measurement from one source.
 *
 * @param recordKey         deterministic key (see {@code CanonicalIds}); stable across re-ingestion
 * @param sourceRecordId    the provider's id for the record, or {@code null} when it has none
 * @param valueMgDl         the measurement in mg/dL (converted when the source used mmol/L)
 * @param originalValue     the value exactly as the source gave it
 * @param originalUnit      the source unit, for example {@code mmol/L}
 * @param observedAt        UTC observation time, microsecond precision (Firestore timestamp precision)
 * @param originalTimestamp the source time representation, unchanged
 * @param originalTimeZone  the zone used to read a source time that had no offset, otherwise {@code null}
 * @param trend             provider-reported direction, or {@code null}; never inferred
 * @param sourceTrend       the provider's direction label, unchanged
 * @param sourceModifiedAt  provider modification time of this revision, or {@code null}
 * @param ingestedAt        when RepoCare first stored the record
 * @param revisedAt         when RepoCare last replaced its content with a newer source revision, or {@code null}
 * @param provenance        device / platform details reported by the source
 * @param conflict          the latest conflicting alternative, when {@link QualityFlag#REVISION_CONFLICT} is set
 */
public record GlucoseReading(
        String recordKey,
        GlucoseSource source,
        String sourceRecordId,
        IdentityBasis identityBasis,
        double valueMgDl,
        double originalValue,
        String originalUnit,
        MeasurementType measurementType,
        Instant observedAt,
        String originalTimestamp,
        String originalTimeZone,
        GlucoseTrend trend,
        String sourceTrend,
        Instant sourceModifiedAt,
        Instant ingestedAt,
        Instant revisedAt,
        DataProvenance provenance,
        Set<QualityFlag> qualityFlags,
        Conflict conflict
) implements CanonicalRecord<GlucoseReading> {

    /** A differing revision that could not be ordered against the stored one. */
    public record Conflict(Instant detectedAt, double valueMgDl, Instant observedAt, Instant sourceModifiedAt) {
    }

    public GlucoseReading {
        Objects.requireNonNull(recordKey, "recordKey");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(identityBasis, "identityBasis");
        Objects.requireNonNull(measurementType, "measurementType");
        Objects.requireNonNull(observedAt, "observedAt");
        Objects.requireNonNull(ingestedAt, "ingestedAt");
        qualityFlags = CanonicalRecord.copyFlags(qualityFlags);
    }

    @Override
    public Instant time() {
        return observedAt;
    }

    @Override
    public boolean sameContent(GlucoseReading other) {
        return Double.compare(valueMgDl, other.valueMgDl) == 0
                && Double.compare(originalValue, other.originalValue) == 0
                && Objects.equals(originalUnit, other.originalUnit)
                && measurementType == other.measurementType
                && observedAt.equals(other.observedAt)
                && Objects.equals(originalTimestamp, other.originalTimestamp)
                && Objects.equals(originalTimeZone, other.originalTimeZone)
                && trend == other.trend
                && Objects.equals(sourceTrend, other.sourceTrend)
                && Objects.equals(provenance, other.provenance)
                && intrinsicFlags().equals(other.intrinsicFlags());
    }

    @Override
    public GlucoseReading revisedBy(GlucoseReading incoming, Instant now) {
        return new GlucoseReading(recordKey, source, incoming.sourceRecordId, incoming.identityBasis,
                incoming.valueMgDl, incoming.originalValue, incoming.originalUnit, incoming.measurementType,
                incoming.observedAt, incoming.originalTimestamp, incoming.originalTimeZone, incoming.trend,
                incoming.sourceTrend, incoming.sourceModifiedAt, ingestedAt, now, incoming.provenance,
                incoming.intrinsicFlags(), null);
    }

    @Override
    public GlucoseReading withConflict(GlucoseReading incoming, Instant now) {
        Set<QualityFlag> flags = EnumSet.copyOf(withAll(qualityFlags));
        flags.add(QualityFlag.REVISION_CONFLICT);
        return new GlucoseReading(recordKey, source, sourceRecordId, identityBasis, valueMgDl, originalValue,
                originalUnit, measurementType, observedAt, originalTimestamp, originalTimeZone, trend, sourceTrend,
                sourceModifiedAt, ingestedAt, revisedAt, provenance, flags,
                new Conflict(now, incoming.valueMgDl, incoming.observedAt, incoming.sourceModifiedAt));
    }

    @Override
    public boolean alreadyRecordsConflict(GlucoseReading incoming) {
        return conflict != null
                && Double.compare(conflict.valueMgDl(), incoming.valueMgDl) == 0
                && conflict.observedAt().equals(incoming.observedAt)
                && Objects.equals(conflict.sourceModifiedAt(), incoming.sourceModifiedAt);
    }

    @Override
    public GlucoseReading withSourceModifiedAt(Instant modifiedAt) {
        return new GlucoseReading(recordKey, source, sourceRecordId, identityBasis, valueMgDl, originalValue,
                originalUnit, measurementType, observedAt, originalTimestamp, originalTimeZone, trend, sourceTrend,
                modifiedAt, ingestedAt, revisedAt, provenance, qualityFlags, conflict);
    }

    @Override
    public GlucoseReading withQualityFlags(Set<QualityFlag> flags) {
        return new GlucoseReading(recordKey, source, sourceRecordId, identityBasis, valueMgDl, originalValue,
                originalUnit, measurementType, observedAt, originalTimestamp, originalTimeZone, trend, sourceTrend,
                sourceModifiedAt, ingestedAt, revisedAt, provenance, flags, conflict);
    }

    private static Set<QualityFlag> withAll(Set<QualityFlag> flags) {
        return flags.isEmpty() ? EnumSet.noneOf(QualityFlag.class) : EnumSet.copyOf(flags);
    }
}
