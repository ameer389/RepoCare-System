package com.repocare.backend.glucose.normalize;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.glucose.model.MeasurementType;
import java.time.Instant;

/**
 * A glucose record as a provider adapter read it, before any validation. Adapters copy source fields here without
 * interpreting them; {@link GlucoseNormalizer} decides what is valid.
 *
 * @param sourceRecordId   the provider's record id, or {@code null} / blank when it has none
 * @param value            the numeric value as given, or {@code null}
 * @param unit             {@code mg/dL} or {@code mmol/L} (spelling variants accepted), or {@code null}
 * @param timestamp        the source time
 * @param sourceModifiedAt the provider's modification time of this revision (Nightscout {@code srvModified}), or
 *                         {@code null}
 * @param direction        the provider's trend label, or {@code null}
 * @param measurementType  CGM, meter or unknown
 * @param provenance       device and platform details, or {@code null}
 * @param deletedAtSource  the source marked this revision deleted (kept as history, never counted)
 */
public record RawGlucoseRecord(
        String sourceRecordId,
        Double value,
        String unit,
        SourceTimestamp timestamp,
        Instant sourceModifiedAt,
        String direction,
        MeasurementType measurementType,
        DataProvenance provenance,
        boolean deletedAtSource
) {

    /** A record that is not deleted at its source. */
    public RawGlucoseRecord(String sourceRecordId, Double value, String unit, SourceTimestamp timestamp,
            Instant sourceModifiedAt, String direction, MeasurementType measurementType, DataProvenance provenance) {
        this(sourceRecordId, value, unit, timestamp, sourceModifiedAt, direction, measurementType, provenance, false);
    }
}
