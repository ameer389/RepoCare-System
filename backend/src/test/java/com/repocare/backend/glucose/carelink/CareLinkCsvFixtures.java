package com.repocare.backend.glucose.carelink;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds SYNTHETIC CareLink Personal CSV exports for tests: the documented layout (preamble, device marker rows,
 * repeated headers, 54 columns) with invented device serials, values and dates. Nothing here comes from a real
 * export.
 */
public final class CareLinkCsvFixtures {

    static final String MODEL = "MiniMed 780G MMT-1886";
    /** Invented serial numbers (format only). */
    static final String SERIAL = "ZZ0000001X";
    static final String OTHER_SERIAL = "ZZ0000002Y";
    static final String PATIENT_MARKER = "Synthetic-Patient-Name";

    static final List<String> COLUMNS = List.of("Index", "Date", "Time", "New Device Time", "BG Source",
            "BG Reading (mg/dL)", "Linked BG Meter ID", "Basal Rate (U/h)", "Temp Basal Amount", "Temp Basal Type",
            "Temp Basal Duration (h:mm:ss)", "Bolus Type", "Bolus Volume Selected (U)", "Bolus Volume Delivered (U)",
            "Bolus Duration (h:mm:ss)", "Prime Type", "Prime Volume Delivered (U)",
            "Estimated Reservoir Volume after Fill (U)", "Alert", "User Cleared Alerts", "Suspend", "Rewind",
            "BWZ Estimate (U)", "BWZ Target High BG (mg/dL)", "BWZ Target Low BG (mg/dL)", "BWZ Carb Ratio (g/U)",
            "BWZ Insulin Sensitivity (mg/dL/U)", "BWZ Carb Input (grams)", "BWZ BG/SG Input (mg/dL)",
            "BWZ Correction Estimate (U)", "BWZ Food Estimate (U)", "BWZ Active Insulin (U)", "BWZ Status",
            "Sensor Calibration BG (mg/dL)", "Sensor Glucose (mg/dL)", "ISIG Value", "Event Marker", "Bolus Number",
            "Bolus Cancellation Reason", "BWZ Unabsorbed Insulin Total (U)", "Final Bolus Estimate",
            "Scroll Step Size", "Insulin Action Curve Time", "Sensor Calibration Rejected Reason", "Preset Bolus",
            "Bolus Source", "BLE Network Device", "Device Update Event", "Network Device Associated Reason",
            "Network Device Disassociated Reason", "Network Device Disconnected Reason", "Sensor Exception",
            "Preset Temp Basal Name", "Sensor State");

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private CareLinkCsvFixtures() {
    }

    /** One data row: column name -> value, at a local time. */
    static Map<String, String> row(LocalDateTime time, String... columnValuePairs) {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("Date", DATE.format(time));
        row.put("Time", TIME.format(time));
        for (int i = 0; i < columnValuePairs.length; i += 2) {
            row.put(columnValuePairs[i], columnValuePairs[i + 1]);
        }
        return row;
    }

    static Map<String, String> sensor(LocalDateTime time, int mgDl) {
        return row(time, "Sensor Glucose (mg/dL)", Integer.toString(mgDl), "ISIG Value", "25.1");
    }

    static Map<String, String> meter(LocalDateTime time, int mgDl) {
        return row(time, "BG Source", "BG_SENT_FOR_CALIB", "BG Reading (mg/dL)", Integer.toString(mgDl));
    }

    static Map<String, String> wizard(LocalDateTime time, String carbs, String status) {
        return row(time, "BWZ Carb Input (grams)", carbs, "BWZ Status", status, "BWZ Estimate (U)", "1.5");
    }

    static Map<String, String> programming(LocalDateTime time, int number, String selected) {
        return row(time, "Bolus Type", "Normal", "Bolus Volume Selected (U)", selected, "Bolus Number",
                Integer.toString(number), "Bolus Source", "CLOSED_LOOP_BG_CORRECTION_AND_FOOD_BOLUS");
    }

    static Map<String, String> completion(LocalDateTime time, int number, String selected, String delivered) {
        return row(time, "Bolus Type", "Normal", "Bolus Volume Selected (U)", selected,
                "Bolus Volume Delivered (U)", delivered, "Bolus Number", Integer.toString(number), "Bolus Source",
                "CLOSED_LOOP_BG_CORRECTION_AND_FOOD_BOLUS");
    }

    /** Builder for one export. Sections are written in the order they were added. */
    public static final class Export {
        private final List<String> lines = new ArrayList<>();
        private List<String> columns = COLUMNS;
        private int index;
        private String newline = "\r\n";

        Export() {
            lines.add("Last Name,First Name,Patient ID,Start Date,End Date,Device,,,,,,");
            lines.add(PATIENT_MARKER + ",Synthetic,,2026/10/01,2026/10/31,MiniMed 780G,,,,");
            lines.add("Serial Number," + SERIAL + ",,,,,,,,");
            lines.add("");
            lines.add("");
        }

        Export lf() {
            newline = "\n";
            return this;
        }

        Export columns(List<String> columns) {
            this.columns = columns;
            return this;
        }

        Export section(String role, String serial, String label, List<Map<String, String>> rows) {
            lines.add("-------," + MODEL + "," + role + "," + serial + "," + label);
            header();
            for (Map<String, String> row : rows) {
                data(row);
            }
            lines.add("");
            return this;
        }

        Export pump(List<Map<String, String>> rows) {
            return section("Pump", SERIAL, "-------", rows);
        }

        Export sensorSection(List<Map<String, String>> rows) {
            return section("Sensor", SERIAL, "-------", rows);
        }

        Export raw(String line) {
            lines.add(line);
            return this;
        }

        Export header() {
            lines.add(String.join(",", columns));
            return this;
        }

        Export data(Map<String, String> row) {
            List<String> cells = new ArrayList<>();
            for (String column : columns) {
                String value = "Index".equals(column) ? Integer.toString(++index) : row.getOrDefault(column, "");
                cells.add(value.contains(",") || value.contains("\"") || value.contains("\n")
                        ? "\"" + value.replace("\"", "\"\"") + "\"" : value);
            }
            lines.add(String.join(",", cells));
            return this;
        }

        String text() {
            return String.join(newline, lines) + newline;
        }

        public byte[] bytes() {
            return text().getBytes(StandardCharsets.UTF_8);
        }

        byte[] bytesWithBom() {
            byte[] body = bytes();
            byte[] out = new byte[body.length + 3];
            out[0] = (byte) 0xEF;
            out[1] = (byte) 0xBB;
            out[2] = (byte) 0xBF;
            System.arraycopy(body, 0, out, 3, body.length);
            return out;
        }
    }

    /**
     * A synthetic month: CGM every 5 minutes, three meals a day (wizard + programming + completion), one meter reading
     * a day, basal and alert rows, an aggregated daily-insulin section. Newest rows first, as CareLink writes them.
     */
    public static Export month(LocalDateTime start, int days) {
        List<Map<String, String>> pump = new ArrayList<>();
        List<Map<String, String>> sensor = new ArrayList<>();
        List<Map<String, String>> aggregated = new ArrayList<>();
        int bolusNumber = 1;
        for (int day = 0; day < days; day++) {
            LocalDateTime midnight = start.plusDays(day);
            for (int meal : new int[] {8, 13, 19}) {
                LocalDateTime at = midnight.plusHours(meal);
                pump.add(wizard(at, Integer.toString(30 + meal), "Delivered"));
                pump.add(programming(at, bolusNumber, "3.5"));
                pump.add(completion(at.plusSeconds(90), bolusNumber, "3.5", "3.5"));
                bolusNumber = bolusNumber % 99 + 1;
            }
            int dayOfYear = midnight.getDayOfYear();   // values depend on the date, so overlapping exports agree
            pump.add(meter(midnight.plusHours(7), 110 + dayOfYear % 20));
            pump.add(row(midnight.plusHours(6), "Basal Rate (U/h)", "0.8"));
            pump.add(row(midnight.plusHours(23), "Alert", "Alert On High"));
            aggregated.add(row(midnight.plusHours(23).plusMinutes(59), "Bolus Type", "Normal",
                    "Bolus Volume Selected (U)", "12.3", "Bolus Volume Delivered (U)", "12.3", "Bolus Source",
                    "CLOSED_LOOP_AUTO_INSULIN"));
            for (int slot = 0; slot < 288; slot++) {
                sensor.add(sensor(midnight.plus(Duration.ofMinutes(5L * slot)), 90 + (slot * 7 + dayOfYear) % 120));
            }
        }
        java.util.Collections.reverse(pump);
        java.util.Collections.reverse(sensor);
        java.util.Collections.reverse(aggregated);
        return new Export().pump(pump).section("Pump", SERIAL, "Aggregated Auto Insulin Data", aggregated)
                .sensorSection(sensor);
    }
}
