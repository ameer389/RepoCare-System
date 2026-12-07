package com.repocare.backend.glucose.carelink;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.glucose.carelink.CareLinkCsvException.Kind;
import com.repocare.backend.glucose.carelink.CareLinkCsvParser.Device;
import com.repocare.backend.glucose.carelink.CareLinkCsvParser.Export;
import com.repocare.backend.glucose.carelink.CareLinkCsvParser.Row;
import com.repocare.backend.glucose.carelink.CareLinkCsvParser.Section;
import com.repocare.backend.glucose.carelink.CareLinkCsvParser.SectionKind;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns parsed CareLink sections into raw canonical records, deterministically and without guessing. Nothing here
 * gives advice or infers a value that the export does not state.
 *
 * <ul>
 *   <li><b>CGM</b>: {@code Sensor Glucose (mg/dL)}. <b>Meter</b>: {@code BG Reading (mg/dL)}, stored as METER so it is
 *       never counted as CGM. {@code Sensor Calibration BG} repeats the meter value: counted unsupported.</li>
 *   <li><b>Carbohydrates</b>: {@code BWZ Carb Input (grams)} above zero on a Bolus Wizard row whose status is
 *       {@code Delivered}, at that row's time, as a logged entry. Any other status: uncertain, not stored.</li>
 *   <li><b>Insulin</b>: ONLY {@code Bolus Volume Delivered (U)} of a {@code Normal} bolus. The amount selected on the
 *       same row is kept as the programmed amount. Wizard estimates, programmed-only rows, basal, prime, square and
 *       dual boluses and the daily automatic-insulin aggregates are never turned into delivered insulin, so insulin
 *       totals from a CSV are always INCOMPLETE. Initiation stays UNKNOWN (the export does not say who started a
 *       bolus); the bolus source label is kept as evidence.</li>
 *   <li><b>Bolus time</b>: CareLink writes a programming row when delivery starts and a completion row (same Bolus
 *       Number, seconds to minutes later) with the delivered amount. When exactly one programming row matches, the
 *       start time is used; otherwise the completion time, recorded in the evidence. A completion whose start may lie
 *       before the export's first row is held back as uncertain, so two overlapping exports never store one bolus
 *       at two different times.</li>
 * </ul>
 *
 * Local times are read in the user-confirmed IANA zone by the normalizer (skipped daylight-saving times are rejected,
 * repeated ones flagged). A {@code New Device Time} entry means the pump clock changed inside the export: the file is
 * refused because one zone cannot describe both clocks.
 */
public final class CareLinkCsvMapper {

    static final String PLATFORM = "CareLink CSV export";

    private static final String BG_READING = "BG Reading (mg/dL)";
    private static final String CALIBRATION_BG = "Sensor Calibration BG (mg/dL)";
    private static final String NEW_DEVICE_TIME = "New Device Time";
    private static final String BOLUS_TYPE = "Bolus Type";
    private static final String SELECTED = "Bolus Volume Selected (U)";
    private static final String DELIVERED = "Bolus Volume Delivered (U)";
    private static final String BOLUS_NUMBER = "Bolus Number";
    private static final String BOLUS_SOURCE = "Bolus Source";
    private static final String CANCELLATION = "Bolus Cancellation Reason";
    private static final String CARB_INPUT = "BWZ Carb Input (grams)";
    private static final String BWZ_STATUS = "BWZ Status";

    /** Unsupported row categories, checked in this order; the first column with a value names the row. */
    private static final Map<String, List<String>> CATEGORIES = categories();

    private static final Pattern DATE = Pattern.compile("(\\d{4})([/-])(\\d{2})\\2(\\d{2})");
    private static final Pattern TIME = Pattern.compile("(\\d{2}):(\\d{2}):(\\d{2})");
    private static final Pattern NUMBER = Pattern.compile("\\d{1,5}(\\.\\d{1,4})?");
    private static final Pattern BOLUS_ID = Pattern.compile("\\d{1,9}");
    private static final Pattern LABEL = Pattern.compile("[A-Za-z0-9 _()/.-]{1,64}");
    static final Duration MAX_DELIVERY = Duration.ofMinutes(30);
    /** Always with seconds (LocalDateTime#toString drops ":00"), so the stored original text is uniform. */
    private static final DateTimeFormatter LOCAL_TEXT = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

    /** What one stored record represents (for per-kind counts in the import summary). */
    public enum FactKind {
        CGM, METER, INSULIN, CARBS
    }

    /** The records of one device, in a stable order. Facts list the kind of each record, position by position. */
    public record DeviceBatch(Device device, List<RawGlucoseRecord> readings, List<FactKind> readingKinds,
            List<RawTreatmentRecord> treatments, List<FactKind> treatmentKinds) {
    }

    /** File-level accounting: every data row ends in exactly one bucket. Counts only, never values. */
    public static final class Tally {
        int rows;
        int imported;
        int linked;
        final Map<String, Integer> unsupported = new TreeMap<>();
        final Map<String, Integer> uncertain = new TreeMap<>();
        final Map<String, Integer> rejected = new TreeMap<>();
        final Map<String, Integer> warnings = new TreeMap<>();
        Instant observedFrom;
        Instant observedTo;

        public int rows() {
            return rows;
        }

        public int imported() {
            return imported;
        }

        public int linked() {
            return linked;
        }

        public Map<String, Integer> unsupported() {
            return Map.copyOf(unsupported);
        }

        public Map<String, Integer> uncertain() {
            return Map.copyOf(uncertain);
        }

        public Map<String, Integer> rejected() {
            return Map.copyOf(rejected);
        }

        public Map<String, Integer> warnings() {
            return Map.copyOf(warnings);
        }

        public Instant observedFrom() {
            return observedFrom;
        }

        public Instant observedTo() {
            return observedTo;
        }

        void warn(String code, int count) {
            if (count > 0) {
                warnings.merge(code, count, Integer::sum);
            }
        }
    }

    public record Mapped(List<DeviceBatch> devices, Tally tally) {
    }

    private final Duration maxSpan;

    public CareLinkCsvMapper(Duration maxSpan) {
        this.maxSpan = maxSpan;
    }

    /** How one data row ended. Priority: imported, uncertain, linked, rejected, unsupported. */
    private static final class RowState {
        final Row row;
        final LocalDateTime time;
        boolean produced;
        boolean linked;
        String uncertain;
        String rejected;
        String unsupported;

        RowState(Row row, LocalDateTime time) {
            this.row = row;
            this.time = time;
        }
    }

    private static final class Builder {
        final Device device;
        final List<RawGlucoseRecord> readings = new ArrayList<>();
        final List<FactKind> readingKinds = new ArrayList<>();
        final List<RawTreatmentRecord> treatments = new ArrayList<>();
        final List<FactKind> treatmentKinds = new ArrayList<>();

        Builder(Device device) {
            this.device = device;
        }
    }

    public Mapped map(Export export, ZoneId zone) {
        Tally tally = new Tally();
        Map<String, Builder> devices = new LinkedHashMap<>();
        List<RowState> all = new ArrayList<>();
        LocalDateTime earliest = null;
        LocalDateTime latest = null;
        int readableTimes = 0;
        tally.rows = export.dataRows();
        tally.rejected.merge("MALFORMED_ROW", export.malformedRows(), Integer::sum);
        tally.rejected.values().removeIf(count -> count == 0);
        tally.warn("UNKNOWN_COLUMNS_IGNORED", export.unknownColumns());
        tally.warn("INSULIN_TOTALS_INCOMPLETE", 1);

        for (Section section : export.sections()) {
            Builder builder = devices.computeIfAbsent(section.device().serial(), serial -> new Builder(section.device()));
            List<RowState> states = new ArrayList<>(section.rows().size());
            for (Row row : section.rows()) {
                LocalDateTime time = localTime(row);
                RowState state = new RowState(row, time);
                states.add(state);
                all.add(state);
                if (time == null) {
                    state.rejected = "MALFORMED_TIMESTAMP";
                    continue;
                }
                readableTimes++;
                earliest = earliest == null || time.isBefore(earliest) ? time : earliest;
                latest = latest == null || time.isAfter(latest) ? time : latest;
                if (!row.get(NEW_DEVICE_TIME).isEmpty()) {
                    throw new CareLinkCsvException(Kind.DEVICE_CLOCK_CHANGED);
                }
            }
            switch (section.kind()) {
                case EVENTS -> events(section, states, builder, zone, tally);
                case AGGREGATED_AUTO_INSULIN -> states.forEach(state -> unsupportedIfOpen(state,
                        "AGGREGATED_DAILY_INSULIN"));
                case UNKNOWN -> {
                    states.forEach(state -> unsupportedIfOpen(state, "UNKNOWN_SECTION"));
                    tally.warn("UNKNOWN_SECTION_IGNORED", 1);
                }
                default -> throw new IllegalStateException();
            }
        }
        if (tally.rows > 0 && readableTimes == 0) {
            throw new CareLinkCsvException(Kind.UNSUPPORTED_DATE_FORMAT);
        }
        if (earliest != null && Duration.between(earliest, latest).compareTo(maxSpan) > 0) {
            throw new CareLinkCsvException(Kind.SPAN_TOO_LONG);
        }
        for (RowState state : all) {
            tallyRow(state, tally);
        }
        List<DeviceBatch> batches = devices.values().stream()
                .map(b -> new DeviceBatch(b.device, List.copyOf(b.readings), List.copyOf(b.readingKinds),
                        List.copyOf(b.treatments), List.copyOf(b.treatmentKinds)))
                .toList();
        if (batches.stream().allMatch(b -> b.readings().isEmpty() && b.treatments().isEmpty())) {
            throw new CareLinkCsvException(Kind.NO_SUPPORTED_DATA);
        }
        return new Mapped(batches, tally);
    }

    private static void unsupportedIfOpen(RowState state, String category) {
        if (state.rejected == null) {
            state.unsupported = category;
        }
    }

    private static void tallyRow(RowState state, Tally tally) {
        if (state.produced) {
            tally.imported++;
        } else if (state.uncertain != null) {
            tally.uncertain.merge(state.uncertain, 1, Integer::sum);
        } else if (state.linked) {
            tally.linked++;
        } else if (state.rejected != null) {
            tally.rejected.merge(state.rejected, 1, Integer::sum);
        } else {
            tally.unsupported.merge(state.unsupported != null ? state.unsupported : category(state.row), 1,
                    Integer::sum);
        }
    }

    private record Delivery(RowState state, String number) {
    }

    private void events(Section section, List<RowState> states, Builder builder, ZoneId zone, Tally tally) {
        String model = section.device().model();
        List<RowState> programming = new ArrayList<>();
        List<Delivery> completions = new ArrayList<>();
        LocalDateTime sectionStart = null;
        LocalDateTime sectionEnd = null;
        for (RowState state : states) {
            if (state.time == null) {
                continue;
            }
            sectionStart = sectionStart == null || state.time.isBefore(sectionStart) ? state.time : sectionStart;
            sectionEnd = sectionEnd == null || state.time.isAfter(sectionEnd) ? state.time : sectionEnd;
            Row row = state.row;
            SourceTimestamp timestamp = timestamp(state.time, zone);
            countAmbiguousTime(state.time, zone, tally);

            String sensor = row.get(CareLinkCsvParser.SENSOR_GLUCOSE);
            if (!sensor.isEmpty()) {
                Double value = number(sensor);
                if (value == null) {
                    state.rejected = "MALFORMED_NUMBER";
                } else {
                    builder.readings.add(new RawGlucoseRecord(null, value, "mg/dL", timestamp, null, null,
                            MeasurementType.CGM, new DataProvenance(PLATFORM, model, "Sensor glucose")));
                    builder.readingKinds.add(FactKind.CGM);
                    state.produced = true;
                    observe(state.time, zone, tally);
                }
            }
            String meter = row.get(BG_READING);
            if (!meter.isEmpty()) {
                Double value = number(meter);
                if (value == null) {
                    state.rejected = "MALFORMED_NUMBER";
                } else {
                    builder.readings.add(new RawGlucoseRecord(null, value, "mg/dL", timestamp, null, null,
                            MeasurementType.METER, new DataProvenance(PLATFORM, model, "Blood glucose meter")));
                    builder.readingKinds.add(FactKind.METER);
                    state.produced = true;
                }
            }
            String delivered = row.get(DELIVERED);
            if (!delivered.isEmpty()) {
                completions.add(new Delivery(state, row.get(BOLUS_NUMBER)));
            } else if (!row.get(BOLUS_TYPE).isEmpty() && !row.get(SELECTED).isEmpty()
                    && row.get(CANCELLATION).isEmpty()) {
                programming.add(state);
            }
            String carbs = row.get(CARB_INPUT);
            if (!carbs.isEmpty()) {
                Double grams = number(carbs);
                if (grams == null) {
                    state.rejected = "MALFORMED_NUMBER";
                } else if (grams > 0) {
                    if ("delivered".equals(row.get(BWZ_STATUS).toLowerCase(Locale.ROOT))) {
                        builder.treatments.add(new RawTreatmentRecord(null, TreatmentType.CARBOHYDRATE,
                                "BWZ Carb Input", timestamp, null, grams, null, null, null,
                                List.of(new ClassificationEvidence("carelink.csv.entry", "BOLUS_WIZARD")),
                                new DataProvenance(PLATFORM, model, "Bolus Wizard")));
                        builder.treatmentKinds.add(FactKind.CARBS);
                        state.produced = true;
                    } else {
                        state.uncertain = "CARBS_WITHOUT_DELIVERED_BOLUS";
                    }
                }
            }
        }
        boluses(programming, completions, sectionStart, sectionEnd, builder, model, zone, tally);
    }

    private void boluses(List<RowState> programming, List<Delivery> completions, LocalDateTime sectionStart,
            LocalDateTime sectionEnd, Builder builder, String model, ZoneId zone, Tally tally) {
        // Candidate starts per completion, and completions per start, to accept only one-to-one links.
        Map<RowState, List<RowState>> startsOf = new LinkedHashMap<>();
        Map<RowState, Integer> claims = new LinkedHashMap<>();
        for (Delivery completion : completions) {
            List<RowState> starts = new ArrayList<>();
            if (BOLUS_ID.matcher(completion.number()).matches()) {
                for (RowState start : programming) {
                    if (completion.number().equals(start.row.get(BOLUS_NUMBER))
                            && !start.time.isAfter(completion.state().time)
                            && !start.time.plus(MAX_DELIVERY).isBefore(completion.state().time)) {
                        starts.add(start);
                        claims.merge(start, 1, Integer::sum);
                    }
                }
            }
            startsOf.put(completion.state(), starts);
        }
        for (Delivery completion : completions) {
            RowState state = completion.state();
            Row row = state.row;
            if (!"normal".equals(row.get(BOLUS_TYPE).toLowerCase(Locale.ROOT))) {
                state.unsupported = "NON_NORMAL_BOLUS";
                continue;
            }
            Double units = number(row.get(DELIVERED));
            if (units == null) {
                state.rejected = "MALFORMED_NUMBER";
                continue;
            }
            if (units == 0) {
                state.unsupported = "ZERO_DELIVERY";
                continue;
            }
            List<RowState> starts = startsOf.get(state);
            LocalDateTime time;
            String basis;
            if (starts.size() == 1 && claims.get(starts.get(0)) == 1) {
                RowState start = starts.get(0);
                start.linked = true;
                time = start.time;
                basis = "DELIVERY_START";
            } else if (starts.isEmpty() && state.time.minus(MAX_DELIVERY).isBefore(sectionStart)) {
                // Its programming row may be just before this export: another export would store the start time.
                state.uncertain = "BOLUS_START_BEFORE_EXPORT";
                continue;
            } else {
                time = state.time;
                basis = "DELIVERY_COMPLETED";
                tally.warn(starts.isEmpty() ? "BOLUS_TIME_FROM_COMPLETION" : "AMBIGUOUS_BOLUS_LINK", 1);
            }
            Double selected = number(row.get(SELECTED));
            List<ClassificationEvidence> evidence = new ArrayList<>();
            evidence.add(new ClassificationEvidence("carelink.csv.bolusType", "Normal"));
            String source = label(row.get(BOLUS_SOURCE));
            if (source != null) {
                evidence.add(new ClassificationEvidence("carelink.csv.bolusSource", source));
            }
            evidence.add(new ClassificationEvidence("carelink.csv.timeBasis", basis));
            builder.treatments.add(new RawTreatmentRecord(null, TreatmentType.BOLUS,
                    source != null ? source : "Normal bolus", timestamp(time, zone), null, null, units,
                    InsulinMeasure.DELIVERED, selected != null && selected > 0 ? selected : null, evidence,
                    new DataProvenance(PLATFORM, model, "Pump bolus")));
            builder.treatmentKinds.add(FactKind.INSULIN);
            state.produced = true;
        }
        for (RowState start : programming) {
            if (!start.linked && start.uncertain == null) {
                start.uncertain = start.time.plus(MAX_DELIVERY).isAfter(sectionEnd) ? "BOLUS_DELIVERY_AFTER_EXPORT"
                        : "BOLUS_DELIVERY_NOT_CONFIRMED";
            }
        }
    }

    private static void countAmbiguousTime(LocalDateTime time, ZoneId zone, Tally tally) {
        if (zone.getRules().getValidOffsets(time).size() > 1) {
            tally.warn("AMBIGUOUS_LOCAL_TIME", 1);
        }
    }

    private static void observe(LocalDateTime time, ZoneId zone, Tally tally) {
        List<ZoneOffset> offsets = zone.getRules().getValidOffsets(time);
        if (offsets.isEmpty()) {
            return; // skipped by a daylight-saving change: the normalizer rejects it
        }
        Instant instant = time.toInstant(offsets.get(0));
        tally.observedFrom = tally.observedFrom == null || instant.isBefore(tally.observedFrom) ? instant
                : tally.observedFrom;
        tally.observedTo = tally.observedTo == null || instant.isAfter(tally.observedTo) ? instant : tally.observedTo;
    }

    /** ISO local text for the normalizer; the zone is the one the user confirmed. */
    private static SourceTimestamp timestamp(LocalDateTime time, ZoneId zone) {
        return SourceTimestamp.ofLocalText(LOCAL_TEXT.format(time), zone.getId());
    }

    /** {@code yyyy/MM/dd} (or {@code yyyy-MM-dd}) and {@code HH:mm:ss}; anything else is not read. */
    static LocalDateTime localTime(Row row) {
        Matcher date = DATE.matcher(row.get(CareLinkCsvParser.DATE));
        Matcher time = TIME.matcher(row.get(CareLinkCsvParser.TIME));
        if (!date.matches() || !time.matches()) {
            return null;
        }
        try {
            return LocalDateTime.of(Integer.parseInt(date.group(1)), Integer.parseInt(date.group(3)),
                    Integer.parseInt(date.group(4)), Integer.parseInt(time.group(1)), Integer.parseInt(time.group(2)),
                    Integer.parseInt(time.group(3)));
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    /** A plain non-negative decimal with a dot ({@code 120}, {@code 1.25}); no signs, exponents or commas. */
    static Double number(String text) {
        return NUMBER.matcher(text).matches() ? Double.valueOf(text) : null;
    }

    private static String label(String text) {
        return LABEL.matcher(text).matches() ? text : null;
    }

    private static String category(Row row) {
        for (Map.Entry<String, List<String>> category : CATEGORIES.entrySet()) {
            for (String column : category.getValue()) {
                if (!row.get(column).isEmpty()) {
                    return category.getKey();
                }
            }
        }
        for (Map.Entry<String, Integer> column : row.header().positions().entrySet()) {
            String name = column.getKey();
            if (!CareLinkCsvParser.INDEX.equals(name) && !CareLinkCsvParser.DATE.equals(name)
                    && !CareLinkCsvParser.TIME.equals(name) && !row.cells()[column.getValue()].isBlank()) {
                return "OTHER_EVENT";
            }
        }
        return "EMPTY_ROW";   // only Index, Date and Time
    }

    private static Map<String, List<String>> categories() {
        Map<String, List<String>> categories = new LinkedHashMap<>();
        categories.put("CALIBRATION_ENTRY", List.of(CALIBRATION_BG, "Sensor Calibration Rejected Reason"));
        categories.put("CANCELLED_BOLUS", List.of(CANCELLATION));
        categories.put("BOLUS_WIZARD_ESTIMATE", List.of(BWZ_STATUS, CARB_INPUT, "BWZ Estimate (U)",
                "Final Bolus Estimate", "BWZ Correction Estimate (U)", "BWZ Food Estimate (U)"));
        categories.put("BASAL", List.of("Basal Rate (U/h)", "Temp Basal Amount", "Temp Basal Type",
                "Temp Basal Duration (h:mm:ss)", "Preset Temp Basal Name"));
        categories.put("PRIME_OR_FILL", List.of("Prime Type", "Prime Volume Delivered (U)",
                "Estimated Reservoir Volume after Fill (U)"));
        categories.put("SUSPEND_OR_REWIND", List.of("Suspend", "Rewind"));
        categories.put("ALERT", List.of("Alert", "User Cleared Alerts"));
        categories.put("SENSOR_STATUS", List.of("Sensor Exception", "Sensor State", "ISIG Value"));
        categories.put("EVENT_MARKER", List.of("Event Marker"));
        categories.put("DEVICE_STATUS", List.of("BLE Network Device", "Device Update Event",
                "Network Device Associated Reason", "Network Device Disassociated Reason",
                "Network Device Disconnected Reason"));
        categories.put("SETTINGS", List.of("Scroll Step Size", "Insulin Action Curve Time", "Preset Bolus",
                "BWZ Target High BG (mg/dL)", "BWZ Target Low BG (mg/dL)", "BWZ Carb Ratio (g/U)",
                "BWZ Insulin Sensitivity (mg/dL/U)"));
        return java.util.Collections.unmodifiableMap(categories);
    }
}
