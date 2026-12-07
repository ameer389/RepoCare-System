package com.repocare.backend.glucose.nightscout;

import com.fasterxml.jackson.databind.JsonNode;
import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Maps Nightscout API v3 documents to canonical raw records. It copies source facts; validation, identity and initiation
 * classification stay in the canonical normalizers. Nothing is inferred or invented.
 *
 * <p>Entries: {@code type = sgv} → CGM reading ({@code sgv}, mg/dL as stored by Nightscout); {@code type = mbg} →
 * meter reading ({@code mbg}). Calibrations and other types are counted as unsupported.
 *
 * <p>Treatments: carbohydrate entries and boluses only. Labels map as below; a record without a label is typed by its
 * amounts. Temporary basal rates, basal schedules and every other label (notes, site changes, sensor events, ...) are
 * counted as unsupported: a rate is not a delivered amount and is never converted into one.
 * Insulin is {@code DELIVERED} with its programmed amount only when the record explicitly carries both
 * {@code insulin} and {@code programmed}; otherwise {@code UNSPECIFIED}.
 *
 * <p>Identity: {@code identifier}, else {@code _id}. Revision time: {@code srvModified} (epoch ms). Deleted documents
 * ({@code isValid = false}) are passed on as deleted, never as current.
 */
public final class NightscoutMapper {

    static final String PLATFORM = "NIGHTSCOUT";

    private static final Map<String, TreatmentType> LABELS = Map.ofEntries(
            Map.entry("meal bolus", TreatmentType.MEAL_BOLUS),
            Map.entry("snack bolus", TreatmentType.MEAL_BOLUS),
            Map.entry("correction bolus", TreatmentType.CORRECTION_BOLUS),
            Map.entry("bolus", TreatmentType.BOLUS),
            Map.entry("combo bolus", TreatmentType.BOLUS),
            Map.entry("carb correction", TreatmentType.CARBOHYDRATE),
            Map.entry("carbs", TreatmentType.CARBOHYDRATE));
    /** Initiation evidence copied for the classifier; only verified CareLink fields are meaningful today. */
    private static final List<String> EVIDENCE_FIELDS = List.of("activationType", "bolusType", "type");
    private static final int MAX_PROVENANCE = 128;

    private NightscoutMapper() {
    }

    public record Entries(List<RawGlucoseRecord> records, int unsupported, int deleted) {
    }

    public record Treatments(List<RawTreatmentRecord> records, int unsupported, int deleted) {
    }

    public static Entries entries(List<JsonNode> rows) {
        List<RawGlucoseRecord> records = new ArrayList<>();
        int unsupported = 0;
        int deleted = 0;
        for (JsonNode row : rows) {
            String type = text(row, "type");
            MeasurementType measurement;
            JsonNode value;
            if ("sgv".equals(type)) {
                measurement = MeasurementType.CGM;
                value = row.path("sgv");
            } else if ("mbg".equals(type)) {
                measurement = MeasurementType.METER;
                value = row.path("mbg");
            } else {
                unsupported++;
                continue;
            }
            boolean isDeleted = isDeleted(row);
            if (isDeleted) {
                deleted++;
            }
            records.add(new RawGlucoseRecord(id(row), number(value), "mg/dL", timestamp(row, "dateString"),
                    modifiedAt(row), text(row, "direction"), measurement,
                    provenance(row, measurement == MeasurementType.CGM ? "CGM" : "METER"), isDeleted));
        }
        return new Entries(records, unsupported, deleted);
    }

    public static Treatments treatments(List<JsonNode> rows) {
        List<RawTreatmentRecord> records = new ArrayList<>();
        int unsupported = 0;
        int deleted = 0;
        for (JsonNode row : rows) {
            String label = text(row, "eventType");
            Double carbs = number(row.path("carbs"));
            Double insulin = number(row.path("insulin"));
            TreatmentType type = type(label, carbs, insulin);
            if (type == null) {
                unsupported++;
                continue;
            }
            Double programmed = number(row.path("programmed"));
            InsulinMeasure measure = null;
            Double programmedUnits = null;
            if (insulin != null) {
                boolean explicit = programmed != null;
                measure = explicit ? InsulinMeasure.DELIVERED : InsulinMeasure.UNSPECIFIED;
                programmedUnits = explicit ? programmed : null;
            }
            boolean isDeleted = isDeleted(row);
            if (isDeleted) {
                deleted++;
            }
            records.add(new RawTreatmentRecord(id(row), type, label, timestamp(row, "created_at"), modifiedAt(row),
                    carbs, insulin, measure, programmedUnits, evidence(row), provenance(row, null), isDeleted));
        }
        return new Treatments(records, unsupported, deleted);
    }

    /**
     * The supported type for a label, or {@code null} for an unsupported event. A known bolus label without insulin
     * but with carbohydrates is a carbohydrate entry; a bolus label without insulin is unsupported (nothing to keep).
     */
    static TreatmentType type(String label, Double carbs, Double insulin) {
        if (label == null || label.isBlank()) {
            return insulin != null ? TreatmentType.BOLUS : carbs != null ? TreatmentType.CARBOHYDRATE : null;
        }
        TreatmentType mapped = LABELS.get(label.trim().toLowerCase(Locale.ROOT));
        if (mapped == null) {
            return null;
        }
        if (mapped.isBolus() && insulin == null) {
            return carbs != null ? TreatmentType.CARBOHYDRATE : null;
        }
        if (mapped == TreatmentType.CARBOHYDRATE && carbs == null) {
            return null;
        }
        return mapped;
    }

    /**
     * The server modification time used for paging and checkpoints: {@code srvModified}, else (documents not written
     * through API v3) the record time Nightscout falls back to: {@code date} for entries, {@code created_at} otherwise.
     */
    static Long serverModified(JsonNode row, String collection) {
        JsonNode modified = row.path("srvModified");
        if (modified.isIntegralNumber()) {
            return modified.asLong();
        }
        if (NightscoutClient.ENTRIES.equals(collection)) {
            JsonNode date = row.path("date");
            return date.isIntegralNumber() ? date.asLong() : null;
        }
        String createdAt = text(row, "created_at");
        if (createdAt == null) {
            JsonNode date = row.path("date");
            return date.isIntegralNumber() ? date.asLong() : null;
        }
        try {
            return OffsetDateTime.parse(createdAt).toInstant().toEpochMilli();
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }

    static String id(JsonNode row) {
        String identifier = text(row, "identifier");
        return identifier != null ? identifier : text(row, "_id");
    }

    private static boolean isDeleted(JsonNode row) {
        JsonNode valid = row.path("isValid");
        return valid.isBoolean() && !valid.asBoolean();
    }

    private static Instant modifiedAt(JsonNode row) {
        JsonNode modified = row.path("srvModified");
        return modified.isIntegralNumber() ? Instant.ofEpochMilli(modified.asLong()) : null;
    }

    /** Epoch {@code date} when present, plus the source text (the normalizer flags disagreement). */
    private static SourceTimestamp timestamp(JsonNode row, String textField) {
        JsonNode date = row.path("date");
        Long epoch = date.isIntegralNumber() ? date.asLong() : null;
        return new SourceTimestamp(epoch, text(row, textField), null);
    }

    private static List<ClassificationEvidence> evidence(JsonNode row) {
        JsonNode carelink = row.path("carelink");
        List<ClassificationEvidence> evidence = new ArrayList<>();
        if (carelink.isObject()) {
            for (String field : EVIDENCE_FIELDS) {
                String value = text(carelink, field);
                if (value != null) {
                    evidence.add(new ClassificationEvidence("carelink." + field, value));
                }
            }
        }
        return evidence;
    }

    /** Device text is descriptive only: an over-long value is dropped, never truncated or used for identity. */
    private static DataProvenance provenance(JsonNode row, String recordingMethod) {
        String device = text(row, "device");
        if (device == null) {
            device = text(row, "enteredBy");
        }
        if (device != null && device.length() > MAX_PROVENANCE) {
            device = null;
        }
        return new DataProvenance(PLATFORM, device, recordingMethod);
    }

    private static Double number(JsonNode value) {
        if (value.isNumber() && Double.isFinite(value.asDouble())) {
            return value.asDouble();
        }
        if (value.isTextual()) {
            try {
                double parsed = Double.parseDouble(value.asText().trim());
                return Double.isFinite(parsed) ? parsed : null;
            } catch (NumberFormatException notNumber) {
                return null;
            }
        }
        return null;
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isTextual()) {
            return null;
        }
        String text = value.asText().trim();
        return text.isEmpty() ? null : text;
    }
}
