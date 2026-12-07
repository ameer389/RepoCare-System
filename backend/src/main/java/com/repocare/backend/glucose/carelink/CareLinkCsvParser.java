package com.repocare.backend.glucose.carelink;

import com.fasterxml.jackson.databind.MappingIterator;
import com.fasterxml.jackson.dataformat.csv.CsvMapper;
import com.fasterxml.jackson.dataformat.csv.CsvParser;
import com.fasterxml.jackson.dataformat.csv.CsvSchema;
import com.repocare.backend.glucose.carelink.CareLinkCsvException.Kind;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads the STRUCTURE of a Medtronic CareLink Personal CSV export: device sections, their headers and their rows.
 * It assigns no clinical meaning (that is {@link CareLinkCsvMapper}'s job) and never evaluates anything: every cell
 * stays text.
 *
 * <p>A CareLink export starts with a patient preamble (name, export range, device list) that RepoCare ignores and never
 * stores. Then come one or more sections, each introduced by a marker row and a header row:
 *
 * <pre>
 * -------,MiniMed 780G MMT-1886,Pump,ZZ0000000X,-------          (marker: model, role, serial, label)
 * Index,Date,Time,New Device Time,...,Sensor Glucose (mg/dL),... (header)
 * 1,2026/11/02,08:15:00,,...                                     (rows)
 * </pre>
 *
 * Rules: columns are read by NAME, so reordered and additional columns are fine (unknown names are counted and
 * ignored, never guessed). A duplicated column name, a missing required column, a mmol/L column, a header without a
 * device marker, or a marker without a serial number rejects the whole file. A data row whose width differs from its
 * header is counted as malformed and skipped. Strict UTF-8 (a byte order mark is allowed), CRLF or LF, RFC 4180
 * quoting (via Jackson CSV, not manual splitting).
 */
public final class CareLinkCsvParser {

    static final String INDEX = "Index";
    static final String DATE = "Date";
    static final String TIME = "Time";
    static final String SENSOR_GLUCOSE = "Sensor Glucose (mg/dL)";

    /** Columns RepoCare knows in CareLink exports (MiniMed 7xx series). Others are counted and ignored. */
    static final Set<String> KNOWN_COLUMNS = Set.of(INDEX, DATE, TIME, "New Device Time", "BG Source",
            "BG Reading (mg/dL)", "Linked BG Meter ID", "Basal Rate (U/h)", "Temp Basal Amount", "Temp Basal Type",
            "Temp Basal Duration (h:mm:ss)", "Bolus Type", "Bolus Volume Selected (U)", "Bolus Volume Delivered (U)",
            "Bolus Duration (h:mm:ss)", "Prime Type", "Prime Volume Delivered (U)",
            "Estimated Reservoir Volume after Fill (U)", "Alert", "User Cleared Alerts", "Suspend", "Rewind",
            "BWZ Estimate (U)", "BWZ Target High BG (mg/dL)", "BWZ Target Low BG (mg/dL)", "BWZ Carb Ratio (g/U)",
            "BWZ Insulin Sensitivity (mg/dL/U)", "BWZ Carb Input (grams)", "BWZ BG/SG Input (mg/dL)",
            "BWZ Correction Estimate (U)", "BWZ Food Estimate (U)", "BWZ Active Insulin (U)", "BWZ Status",
            "Sensor Calibration BG (mg/dL)", SENSOR_GLUCOSE, "ISIG Value", "Event Marker", "Bolus Number",
            "Bolus Cancellation Reason", "BWZ Unabsorbed Insulin Total (U)", "Final Bolus Estimate",
            "Scroll Step Size", "Insulin Action Curve Time", "Sensor Calibration Rejected Reason", "Preset Bolus",
            "Bolus Source", "BLE Network Device", "Device Update Event", "Network Device Associated Reason",
            "Network Device Disassociated Reason", "Network Device Disconnected Reason", "Sensor Exception",
            "Preset Temp Basal Name", "Sensor State");

    private static final Pattern MARKER = Pattern.compile("-{3,}");
    private static final Pattern MMOL_COLUMN = Pattern.compile("(?i).*\\(\\s*mmol\\s*/\\s*l\\s*\\).*");
    private static final Pattern SERIAL = Pattern.compile("[A-Za-z0-9-]{4,32}");
    private static final Pattern MODEL = Pattern.compile("[A-Za-z0-9 ._()/+-]{1,64}");
    private static final String AGGREGATED_LABEL = "aggregated auto insulin data";

    private final CareLinkCsvProperties limits;
    private final CsvMapper mapper = CsvMapper.builder().enable(CsvParser.Feature.WRAP_AS_ARRAY).build();

    public CareLinkCsvParser(CareLinkCsvProperties limits) {
        this.limits = limits;
    }

    /** What a section holds, from its marker label. */
    public enum SectionKind {
        /** Event rows (label {@code -------}). */
        EVENTS,
        /** Daily totals of automatic insulin; not individual deliveries. */
        AGGREGATED_AUTO_INSULIN,
        /** A label RepoCare does not know: rows are counted as unsupported, never interpreted. */
        UNKNOWN
    }

    /** The device of a section. {@code serial} is identity input only: never logged, returned or stored as text. */
    public record Device(String model, String serial) {

        @Override
        public String toString() {
            return "Device[model=" + model + "]";
        }
    }

    /** Column positions of one header, by name. */
    public record Header(Map<String, Integer> positions, int width) {

        public boolean has(String column) {
            return positions.containsKey(column);
        }

        /** The trimmed cell, or {@code ""} when the column is absent or empty. */
        public String cell(String[] row, String column) {
            Integer position = positions.get(column);
            return position == null ? "" : row[position].trim();
        }
    }

    public record Row(Header header, String[] cells) {

        public String get(String column) {
            return header.cell(cells, column);
        }
    }

    /** {@code role} is the marker's device role ({@code Pump}, {@code Sensor}, ...), kept only as a label. */
    public record Section(Device device, String role, SectionKind kind, List<Row> rows) {
    }

    /**
     * @param malformedRows  rows whose width differs from their header (skipped)
     * @param unknownColumns distinct column names RepoCare does not know (ignored)
     */
    public record Export(List<Section> sections, int malformedRows, int unknownColumns) {

        public int dataRows() {
            return sections.stream().mapToInt(section -> section.rows().size()).sum();
        }
    }

    public Export parse(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new CareLinkCsvException(Kind.EMPTY_FILE);
        }
        if (bytes.length > limits.maxFileBytes()) {
            throw new CareLinkCsvException(Kind.FILE_TOO_LARGE);
        }
        if (isBinaryContainer(bytes)) {
            throw new CareLinkCsvException(Kind.UNSUPPORTED_FILE_TYPE);
        }
        String text = decode(bytes);
        if (text.isBlank()) {
            throw new CareLinkCsvException(Kind.EMPTY_FILE);
        }
        return structure(text);
    }

    /** Archives, PDFs and legacy/OOXML spreadsheets by their signatures (the extension alone is not trusted). */
    private static boolean isBinaryContainer(byte[] bytes) {
        return startsWith(bytes, 'P', 'K', 3, 4) || startsWith(bytes, 'P', 'K', 5, 6)
                || startsWith(bytes, 'P', 'K', 7, 8)
                || startsWith(bytes, '%', 'P', 'D', 'F')
                || startsWith(bytes, 0xD0, 0xCF, 0x11, 0xE0)
                || startsWith(bytes, 0x1F, 0x8B)
                || startsWith(bytes, 'R', 'a', 'r', '!')
                || startsWith(bytes, '7', 'z', 0xBC, 0xAF);
    }

    private static boolean startsWith(byte[] bytes, int... signature) {
        if (bytes.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((bytes[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private static String decode(byte[] bytes) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException notUtf8) {
            throw new CareLinkCsvException(Kind.INVALID_ENCODING);
        }
        if (text.indexOf('\u0000') >= 0) {
            throw new CareLinkCsvException(Kind.INVALID_ENCODING);
        }
        return text.startsWith("﻿") ? text.substring(1) : text;
    }

    private Export structure(String text) {
        List<Section> sections = new ArrayList<>();
        Map<String, Boolean> unknownColumns = new HashMap<>();
        int malformed = 0;
        int records = 0;
        String[] pendingMarker = null;
        boolean expectingHeader = false;
        Device device = null;
        String role = null;
        SectionKind kind = null;
        Header header = null;
        List<Row> rows = null;
        try (MappingIterator<String[]> iterator = mapper.readerFor(String[].class).with(CsvSchema.emptySchema())
                .readValues(text)) {
            while (iterator.hasNextValue()) {
                String[] row = iterator.nextValue();
                if (++records > limits.maxRecords()) {
                    throw new CareLinkCsvException(Kind.TOO_MANY_ROWS);
                }
                checkLimits(row);
                if (isBlank(row)) {
                    continue;
                }
                if (isMarker(row)) {
                    pendingMarker = row;
                    expectingHeader = true;
                    continue;
                }
                if (isHeader(row)) {
                    if (expectingHeader) {
                        if (rows != null) {
                            sections.add(new Section(device, role, kind, List.copyOf(rows)));
                        }
                        device = device(pendingMarker);
                        role = label(pendingMarker, 2);
                        kind = kind(label(pendingMarker, 4));
                        rows = new ArrayList<>();
                        expectingHeader = false;
                    } else if (rows == null) {
                        // A header with no device marker before it: not a CareLink layout.
                        throw new CareLinkCsvException(Kind.NOT_A_CARELINK_EXPORT);
                    }
                    // A repeated header inside a section re-maps the columns of the same device.
                    header = header(row, unknownColumns);
                    continue;
                }
                if (expectingHeader) {
                    // A marker must be followed by its header.
                    throw new CareLinkCsvException(Kind.NOT_A_CARELINK_EXPORT);
                }
                if (rows == null) {
                    continue; // patient preamble: ignored, never stored or logged
                }
                if (row.length != header.width()) {
                    malformed++;
                    continue;
                }
                rows.add(new Row(header, row));
            }
        } catch (IOException | RuntimeException failure) {
            if (failure instanceof CareLinkCsvException known) {
                throw known;
            }
            throw new CareLinkCsvException(Kind.MALFORMED_CSV);
        }
        if (expectingHeader) {
            throw new CareLinkCsvException(Kind.NOT_A_CARELINK_EXPORT);
        }
        if (rows != null) {
            sections.add(new Section(device, role, kind, List.copyOf(rows)));
        }
        if (sections.isEmpty()) {
            throw new CareLinkCsvException(Kind.NOT_A_CARELINK_EXPORT);
        }
        return new Export(List.copyOf(sections), malformed, unknownColumns.size());
    }

    private void checkLimits(String[] row) {
        if (row.length > limits.maxColumns()) {
            throw new CareLinkCsvException(Kind.TOO_MANY_COLUMNS);
        }
        for (String cell : row) {
            if (cell != null && cell.length() > limits.maxFieldChars()) {
                throw new CareLinkCsvException(Kind.FIELD_TOO_LONG);
            }
        }
    }

    private static boolean isBlank(String[] row) {
        for (String cell : row) {
            if (cell != null && !cell.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static boolean isMarker(String[] row) {
        return MARKER.matcher(row[0].trim()).matches();
    }

    private static boolean isHeader(String[] row) {
        return row.length >= 3 && INDEX.equals(row[0].trim()) && DATE.equals(row[1].trim())
                && TIME.equals(row[2].trim());
    }

    private static String label(String[] marker, int position) {
        return marker.length > position ? marker[position].trim() : "";
    }

    private static Device device(String[] marker) {
        String serial = label(marker, 3);
        if (!SERIAL.matcher(serial).matches()) {
            throw new CareLinkCsvException(Kind.MISSING_DEVICE_IDENTITY);
        }
        String model = label(marker, 1);
        return new Device(MODEL.matcher(model).matches() ? model : null, serial.toUpperCase(Locale.ROOT));
    }

    private static SectionKind kind(String label) {
        if (MARKER.matcher(label).matches()) {
            return SectionKind.EVENTS;
        }
        return AGGREGATED_LABEL.equals(label.toLowerCase(Locale.ROOT)) ? SectionKind.AGGREGATED_AUTO_INSULIN
                : SectionKind.UNKNOWN;
    }

    private static Header header(String[] row, Map<String, Boolean> unknownColumns) {
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < row.length; i++) {
            String name = row[i].trim();
            if (name.isEmpty()) {
                continue;
            }
            if (MMOL_COLUMN.matcher(name).matches()) {
                throw new CareLinkCsvException(Kind.UNSUPPORTED_UNIT);
            }
            if (positions.putIfAbsent(name, i) != null) {
                throw new CareLinkCsvException(Kind.DUPLICATE_COLUMN);
            }
            if (!KNOWN_COLUMNS.contains(name)) {
                unknownColumns.put(name, Boolean.TRUE);
            }
        }
        if (!positions.containsKey(SENSOR_GLUCOSE)) {
            throw new CareLinkCsvException(Kind.MISSING_REQUIRED_COLUMN);
        }
        return new Header(Map.copyOf(positions), row.length);
    }
}
