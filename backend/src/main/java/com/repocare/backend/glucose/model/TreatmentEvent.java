package com.repocare.backend.glucose.model;

import com.repocare.backend.firebase.document.DataProvenance;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * One canonical treatment event from one source. Carbohydrates and insulin are independent, nullable amounts: a
 * missing amount ({@code null}) is not zero, and one event may carry both.
 *
 * @param recordKey              deterministic key (see {@code CanonicalIds})
 * @param sourceRecordId         the provider's id, or {@code null}
 * @param type                   normalized category
 * @param sourceEventType        the source label, unchanged (for example {@code Correction Bolus})
 * @param occurredAt             UTC event time, microsecond precision
 * @param carbsGrams             carbohydrates entered, grams, or {@code null}
 * @param insulinUnits           insulin amount, units, or {@code null}
 * @param insulinMeasure         what {@code insulinUnits} means; {@code null} exactly when it is {@code null}
 * @param programmedInsulinUnits the programmed amount, only when the source reports it beside a delivered amount
 * @param bolusInitiation        for events with insulin; {@code null} otherwise
 * @param classificationEvidence the source fields the initiation decision was based on
 * @param conflict               the latest conflicting alternative, when {@link QualityFlag#REVISION_CONFLICT} is set
 */
public record TreatmentEvent(
        String recordKey,
        GlucoseSource source,
        String sourceRecordId,
        IdentityBasis identityBasis,
        TreatmentType type,
        String sourceEventType,
        Instant occurredAt,
        String originalTimestamp,
        String originalTimeZone,
        Double carbsGrams,
        Double insulinUnits,
        InsulinMeasure insulinMeasure,
        Double programmedInsulinUnits,
        BolusInitiation bolusInitiation,
        List<ClassificationEvidence> classificationEvidence,
        Instant sourceModifiedAt,
        Instant ingestedAt,
        Instant revisedAt,
        DataProvenance provenance,
        Set<QualityFlag> qualityFlags,
        Conflict conflict
) implements CanonicalRecord<TreatmentEvent> {

    /** A differing revision that could not be ordered against the stored one. */
    public record Conflict(Instant detectedAt, TreatmentType type, Instant occurredAt, Double carbsGrams,
            Double insulinUnits, Instant sourceModifiedAt) {
    }

    public TreatmentEvent {
        Objects.requireNonNull(recordKey, "recordKey");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(identityBasis, "identityBasis");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(ingestedAt, "ingestedAt");
        classificationEvidence = classificationEvidence == null ? List.of() : List.copyOf(classificationEvidence);
        qualityFlags = CanonicalRecord.copyFlags(qualityFlags);
    }

    @Override
    public Instant time() {
        return occurredAt;
    }

    @Override
    public boolean sameContent(TreatmentEvent other) {
        return type == other.type
                && Objects.equals(sourceEventType, other.sourceEventType)
                && occurredAt.equals(other.occurredAt)
                && Objects.equals(originalTimestamp, other.originalTimestamp)
                && Objects.equals(originalTimeZone, other.originalTimeZone)
                && Objects.equals(carbsGrams, other.carbsGrams)
                && Objects.equals(insulinUnits, other.insulinUnits)
                && insulinMeasure == other.insulinMeasure
                && Objects.equals(programmedInsulinUnits, other.programmedInsulinUnits)
                && bolusInitiation == other.bolusInitiation
                && classificationEvidence.equals(other.classificationEvidence)
                && Objects.equals(provenance, other.provenance)
                && intrinsicFlags().equals(other.intrinsicFlags());
    }

    @Override
    public TreatmentEvent revisedBy(TreatmentEvent incoming, Instant now) {
        return new TreatmentEvent(recordKey, source, incoming.sourceRecordId, incoming.identityBasis, incoming.type,
                incoming.sourceEventType, incoming.occurredAt, incoming.originalTimestamp, incoming.originalTimeZone,
                incoming.carbsGrams, incoming.insulinUnits, incoming.insulinMeasure, incoming.programmedInsulinUnits,
                incoming.bolusInitiation, incoming.classificationEvidence, incoming.sourceModifiedAt, ingestedAt, now,
                incoming.provenance, incoming.intrinsicFlags(), null);
    }

    @Override
    public TreatmentEvent withConflict(TreatmentEvent incoming, Instant now) {
        Set<QualityFlag> flags = qualityFlags.isEmpty() ? EnumSet.noneOf(QualityFlag.class)
                : EnumSet.copyOf(qualityFlags);
        flags.add(QualityFlag.REVISION_CONFLICT);
        return new TreatmentEvent(recordKey, source, sourceRecordId, identityBasis, type, sourceEventType, occurredAt,
                originalTimestamp, originalTimeZone, carbsGrams, insulinUnits, insulinMeasure, programmedInsulinUnits,
                bolusInitiation, classificationEvidence, sourceModifiedAt, ingestedAt, revisedAt, provenance, flags,
                new Conflict(now, incoming.type, incoming.occurredAt, incoming.carbsGrams, incoming.insulinUnits,
                        incoming.sourceModifiedAt));
    }

    @Override
    public boolean alreadyRecordsConflict(TreatmentEvent incoming) {
        return conflict != null
                && conflict.type() == incoming.type
                && conflict.occurredAt().equals(incoming.occurredAt)
                && Objects.equals(conflict.carbsGrams(), incoming.carbsGrams)
                && Objects.equals(conflict.insulinUnits(), incoming.insulinUnits)
                && Objects.equals(conflict.sourceModifiedAt(), incoming.sourceModifiedAt);
    }

    @Override
    public TreatmentEvent withSourceModifiedAt(Instant modifiedAt) {
        return new TreatmentEvent(recordKey, source, sourceRecordId, identityBasis, type, sourceEventType, occurredAt,
                originalTimestamp, originalTimeZone, carbsGrams, insulinUnits, insulinMeasure, programmedInsulinUnits,
                bolusInitiation, classificationEvidence, modifiedAt, ingestedAt, revisedAt, provenance, qualityFlags,
                conflict);
    }

    @Override
    public TreatmentEvent withQualityFlags(Set<QualityFlag> flags) {
        return new TreatmentEvent(recordKey, source, sourceRecordId, identityBasis, type, sourceEventType, occurredAt,
                originalTimestamp, originalTimeZone, carbsGrams, insulinUnits, insulinMeasure, programmedInsulinUnits,
                bolusInitiation, classificationEvidence, sourceModifiedAt, ingestedAt, revisedAt, provenance, flags,
                conflict);
    }
}
