package com.repocare.backend.glucose.normalize;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.TreatmentType;
import java.time.Instant;
import java.util.List;

/**
 * A treatment as a provider adapter read it, before validation. The adapter maps the source label to a
 * {@link TreatmentType} and copies the raw label into {@code sourceEventType}. It also copies the source fields that
 * may show who started a bolus into {@code initiationEvidence}, without deciding anything itself.
 *
 * @param carbsGrams             grams as given, or {@code null} when the source has no carbohydrate amount
 * @param insulinUnits           units as given, or {@code null} when the source has no insulin amount
 * @param insulinMeasure         what the amount means, when the source says so; {@code null} means unspecified
 * @param programmedInsulinUnits programmed amount, only when the source reports it beside a DELIVERED amount
 * @param deletedAtSource        the source marked this revision deleted (kept as history, never counted)
 */
public record RawTreatmentRecord(
        String sourceRecordId,
        TreatmentType type,
        String sourceEventType,
        SourceTimestamp timestamp,
        Instant sourceModifiedAt,
        Double carbsGrams,
        Double insulinUnits,
        InsulinMeasure insulinMeasure,
        Double programmedInsulinUnits,
        List<ClassificationEvidence> initiationEvidence,
        DataProvenance provenance,
        boolean deletedAtSource
) {

    public RawTreatmentRecord {
        initiationEvidence = initiationEvidence == null ? List.of() : List.copyOf(initiationEvidence);
    }

    /** A record that is not deleted at its source. */
    public RawTreatmentRecord(String sourceRecordId, TreatmentType type, String sourceEventType,
            SourceTimestamp timestamp, Instant sourceModifiedAt, Double carbsGrams, Double insulinUnits,
            InsulinMeasure insulinMeasure, Double programmedInsulinUnits, List<ClassificationEvidence> initiationEvidence,
            DataProvenance provenance) {
        this(sourceRecordId, type, sourceEventType, timestamp, sourceModifiedAt, carbsGrams, insulinUnits,
                insulinMeasure, programmedInsulinUnits, initiationEvidence, provenance, false);
    }
}
