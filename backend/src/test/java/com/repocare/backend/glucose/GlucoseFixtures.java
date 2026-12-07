package com.repocare.backend.glucose;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Synthetic glucose test data. No real person's records. */
public final class GlucoseFixtures {

    public static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    public static final GlucoseSource NIGHTSCOUT = new GlucoseSource(GlucoseProvider.NIGHTSCOUT, "site-1");
    public static final GlucoseSource CSV = new GlucoseSource(GlucoseProvider.CARELINK_CSV, "csv");
    public static final DataProvenance CGM = new DataProvenance("SYNTHETIC", "Test sensor", "CGM");
    public static final ClassificationEvidence AUTOCORRECTION =
            new ClassificationEvidence("carelink.activationType", "AUTOCORRECTION");

    private GlucoseFixtures() {
    }

    public static RawGlucoseRecord reading(String id, Instant at, double mgDl) {
        return reading(id, at, mgDl, null);
    }

    public static RawGlucoseRecord reading(String id, Instant at, double mgDl, Instant modifiedAt) {
        return new RawGlucoseRecord(id, mgDl, "mg/dL", SourceTimestamp.ofEpochMillis(at.toEpochMilli()), modifiedAt,
                "Flat", MeasurementType.CGM, CGM);
    }

    /** A CSV-style reading: no source id, local time text in a zone. */
    public static RawGlucoseRecord csvReading(String localTime, String zone, double mgDl) {
        return new RawGlucoseRecord(null, mgDl, "mg/dL", SourceTimestamp.ofLocalText(localTime, zone), null, null,
                MeasurementType.CGM, null);
    }

    public static RawTreatmentRecord bolus(String id, Instant at, double units, Instant modifiedAt) {
        return new RawTreatmentRecord(id, TreatmentType.CORRECTION_BOLUS, "Correction Bolus",
                SourceTimestamp.ofEpochMillis(at.toEpochMilli()), modifiedAt, null, units, InsulinMeasure.DELIVERED,
                null, List.of(AUTOCORRECTION), null);
    }

    public static RawTreatmentRecord carbs(String id, Instant at, double grams) {
        return new RawTreatmentRecord(id, TreatmentType.CARBOHYDRATE, "Carb Correction",
                SourceTimestamp.ofEpochMillis(at.toEpochMilli()), null, grams, null, null, null, List.of(), null);
    }

    /** Readings every five minutes from {@code start} for {@code count} readings, ids {@code ns-0, ns-1, ...}. */
    public static List<RawGlucoseRecord> fiveMinuteSeries(Instant start, int count) {
        List<RawGlucoseRecord> readings = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // A smooth synthetic curve between 70 and 250 mg/dL.
            double value = Math.round(160 + 90 * Math.sin(i / 36.0));
            readings.add(reading("ns-" + i, start.plus(Duration.ofMinutes(5L * i)), value));
        }
        return readings;
    }
}
