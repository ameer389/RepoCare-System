package com.repocare.backend.glucose.carelink;

import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.COLUMNS;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.OTHER_SERIAL;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.PATIENT_MARKER;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.SERIAL;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.sensor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.glucose.carelink.CareLinkCsvException.Kind;
import com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.Export;
import com.repocare.backend.glucose.carelink.CareLinkCsvParser.Section;
import com.repocare.backend.glucose.carelink.CareLinkCsvParser.SectionKind;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CareLinkCsvParserTests {

    private static final LocalDateTime T = LocalDateTime.of(2026, 10, 5, 8, 0);
    private final CareLinkCsvParser parser = new CareLinkCsvParser(CareLinkCsvProperties.defaults());

    private static Kind kindOf(Runnable action) {
        try {
            action.run();
            return null;
        } catch (CareLinkCsvException failure) {
            assertThat(failure.getMessage()).doesNotContain(SERIAL).doesNotContain(PATIENT_MARKER);
            return failure.kind();
        }
    }

    private Kind kindOf(byte[] bytes) {
        return kindOf(() -> parser.parse(bytes));
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void readsSectionsWithTheirDeviceRoleAndKindAndIgnoresThePreamble() {
        CareLinkCsvParser.Export export = parser.parse(CareLinkCsvFixtures.month(T, 2).bytesWithBom());

        assertThat(export.sections()).extracting(Section::role).containsExactly("Pump", "Pump", "Sensor");
        assertThat(export.sections()).extracting(Section::kind).containsExactly(SectionKind.EVENTS,
                SectionKind.AGGREGATED_AUTO_INSULIN, SectionKind.EVENTS);
        assertThat(export.sections()).allSatisfy(section -> {
            assertThat(section.device().serial()).isEqualTo(SERIAL);
            assertThat(section.device().model()).isEqualTo(CareLinkCsvFixtures.MODEL);
            assertThat(section.device().toString()).doesNotContain(SERIAL);
        });
        assertThat(export.sections().get(2).rows()).hasSize(2 * 288);
        assertThat(export.malformedRows()).isZero();
        assertThat(export.unknownColumns()).isZero();
        // The preamble (patient name, export range) is never kept.
        assertThat(export.sections()).flatExtracting(Section::rows)
                .noneMatch(row -> String.join(",", row.cells()).contains(PATIENT_MARKER));
    }

    @Test
    void crlfLfAndByteOrderMarkGiveTheSameResult() {
        Export crlf = new Export().sensorSection(List.of(sensor(T, 120), sensor(T.plusMinutes(5), 125)));
        Export lf = new Export().lf().sensorSection(List.of(sensor(T, 120), sensor(T.plusMinutes(5), 125)));

        for (byte[] bytes : List.of(crlf.bytes(), crlf.bytesWithBom(), lf.bytes(), lf.bytesWithBom())) {
            CareLinkCsvParser.Export export = parser.parse(bytes);
            assertThat(export.dataRows()).isEqualTo(2);
            assertThat(export.sections().get(0).rows().get(0).get("Sensor Glucose (mg/dL)")).isEqualTo("120");
        }
    }

    @Test
    void quotedValuesWithCommasQuotesAndLineBreaksStayInOneCell() {
        Map<String, String> alert = CareLinkCsvFixtures.row(T, "Alert", "High, \"urgent\"\nline two");
        CareLinkCsvParser.Export export = parser.parse(new Export().pump(List.of(alert, sensor(T, 140))).bytes());

        assertThat(export.dataRows()).isEqualTo(2);
        assertThat(export.malformedRows()).isZero();
        assertThat(export.sections().get(0).rows().get(0).get("Alert")).isEqualTo("High, \"urgent\"\nline two");
    }

    @Test
    void columnsAreReadByNameSoReorderedAndExtraColumnsWork() {
        List<String> reordered = new ArrayList<>(COLUMNS);
        Collections.reverse(reordered.subList(3, reordered.size()));
        reordered.add("A Future Column");
        CareLinkCsvParser.Export export = parser.parse(new Export().columns(reordered)
                .sensorSection(List.of(sensor(T, 133))).bytes());

        assertThat(export.sections().get(0).rows().get(0).get("Sensor Glucose (mg/dL)")).isEqualTo("133");
        assertThat(export.unknownColumns()).isEqualTo(1);
    }

    @Test
    void repeatedHeadersInsideASectionRemapTheSameDevice() {
        List<String> reordered = new ArrayList<>(COLUMNS);
        Collections.swap(reordered, 34, 5);
        Export export = new Export().sensorSection(List.of(sensor(T, 101)));
        export.columns(reordered).header().data(sensor(T.plusMinutes(5), 102));

        CareLinkCsvParser.Export parsed = parser.parse(export.bytes());

        assertThat(parsed.sections()).hasSize(1);
        assertThat(parsed.sections().get(0).rows()).extracting(row -> row.get("Sensor Glucose (mg/dL)"))
                .containsExactly("101", "102");
    }

    @Test
    void sectionsOfDifferentDevicesStaySeparate() {
        CareLinkCsvParser.Export export = parser.parse(new Export().sensorSection(List.of(sensor(T, 100)))
                .section("Sensor", OTHER_SERIAL, "-------", List.of(sensor(T, 200))).bytes());

        assertThat(export.sections()).extracting(section -> section.device().serial())
                .containsExactly(SERIAL, OTHER_SERIAL);
    }

    @Test
    void rowsOfTheWrongWidthAreCountedAndSkipped() {
        Export export = new Export().sensorSection(List.of(sensor(T, 100)));
        export.raw("5,2026/10/05,08:10:00,too,short");
        CareLinkCsvParser.Export parsed = parser.parse(export.bytes());

        assertThat(parsed.dataRows()).isEqualTo(1);
        assertThat(parsed.malformedRows()).isEqualTo(1);
    }

    @Test
    void anUnknownSectionLabelIsKeptAsUnknownNotGuessed() {
        CareLinkCsvParser.Export export = parser.parse(new Export()
                .section("Pump", SERIAL, "Some Future Summary", List.of(sensor(T, 100))).bytes());

        assertThat(export.sections().get(0).kind()).isEqualTo(SectionKind.UNKNOWN);
    }

    @Test
    void headerProblemsRejectTheWholeFile() {
        List<String> duplicate = new ArrayList<>(COLUMNS);
        duplicate.set(4, "Sensor Glucose (mg/dL)");
        assertThat(kindOf(new Export().columns(duplicate).sensorSection(List.of()).bytes()))
                .isEqualTo(Kind.DUPLICATE_COLUMN);

        List<String> missing = new ArrayList<>(COLUMNS);
        missing.remove("Sensor Glucose (mg/dL)");
        assertThat(kindOf(new Export().columns(missing).sensorSection(List.of()).bytes()))
                .isEqualTo(Kind.MISSING_REQUIRED_COLUMN);

        List<String> mmol = new ArrayList<>(COLUMNS);
        mmol.set(mmol.indexOf("Sensor Glucose (mg/dL)"), "Sensor Glucose (mmol/L)");
        assertThat(kindOf(new Export().columns(mmol).sensorSection(List.of()).bytes()))
                .isEqualTo(Kind.UNSUPPORTED_UNIT);

        List<String> mixedUnits = new ArrayList<>(COLUMNS);
        mixedUnits.add("BG Reading (mmol/L)");
        assertThat(kindOf(new Export().columns(mixedUnits).sensorSection(List.of()).bytes()))
                .isEqualTo(Kind.UNSUPPORTED_UNIT);
    }

    @Test
    void layoutProblemsMeanItIsNotACareLinkExport() {
        String header = String.join(",", COLUMNS);
        assertThat(kindOf(utf8("a,b,c\n1,2,3\n"))).isEqualTo(Kind.NOT_A_CARELINK_EXPORT);
        assertThat(kindOf(utf8(header + "\n"))).isEqualTo(Kind.NOT_A_CARELINK_EXPORT);           // no device marker
        assertThat(kindOf(utf8("-------,M,Pump," + SERIAL + ",-------\n1,2,3\n")))
                .isEqualTo(Kind.NOT_A_CARELINK_EXPORT);                                            // marker, no header
        assertThat(kindOf(utf8("-------,M,Pump," + SERIAL + ",-------\n")))
                .isEqualTo(Kind.NOT_A_CARELINK_EXPORT);
        assertThat(kindOf(utf8("-------,M,Pump,,-------\n" + header + "\n")))
                .isEqualTo(Kind.MISSING_DEVICE_IDENTITY);                                          // no serial
        assertThat(kindOf(utf8("-------,M,Pump\n" + header + "\n"))).isEqualTo(Kind.MISSING_DEVICE_IDENTITY);
    }

    @Test
    void nonTextAndUnsafeInputIsRefusedBeforeParsing() {
        assertThat(kindOf(new byte[0])).isEqualTo(Kind.EMPTY_FILE);
        assertThat(kindOf(utf8("  \r\n \n"))).isEqualTo(Kind.EMPTY_FILE);
        assertThat(kindOf(new byte[] {'P', 'K', 3, 4, 0, 0})).isEqualTo(Kind.UNSUPPORTED_FILE_TYPE);      // zip/xlsx
        assertThat(kindOf(utf8("%PDF-1.7\n"))).isEqualTo(Kind.UNSUPPORTED_FILE_TYPE);
        assertThat(kindOf(new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0})).isEqualTo(
                Kind.UNSUPPORTED_FILE_TYPE);                                                                // xls
        assertThat(kindOf(new byte[] {0x1F, (byte) 0x8B, 8})).isEqualTo(Kind.UNSUPPORTED_FILE_TYPE);   // gzip
        assertThat(kindOf(new byte[] {'a', ',', (byte) 0xC3, 0x28})).isEqualTo(Kind.INVALID_ENCODING); // bad UTF-8
        assertThat(kindOf(utf8("a,\u0000,b"))).isEqualTo(Kind.INVALID_ENCODING);
        assertThat(kindOf(utf8("-------,M,Pump," + SERIAL + ",-------\n" + String.join(",", COLUMNS)
                + "\n1,\"unterminated\n"))).isEqualTo(Kind.MALFORMED_CSV);
    }

    @Test
    void formulaLookingTextIsNeverEvaluated() {
        Map<String, String> row = CareLinkCsvFixtures.row(T, "Sensor Glucose (mg/dL)", "=1+2", "Alert", "@SUM(A1)");
        CareLinkCsvParser.Export export = parser.parse(new Export().sensorSection(List.of(row)).bytes());

        assertThat(export.sections().get(0).rows().get(0).get("Sensor Glucose (mg/dL)")).isEqualTo("=1+2");
        assertThat(export.sections().get(0).rows().get(0).get("Alert")).isEqualTo("@SUM(A1)");
    }

    @Test
    void sizeRowColumnAndFieldLimitsAreEnforced() {
        CareLinkCsvParser small = new CareLinkCsvParser(new CareLinkCsvProperties(true, 2_000L, 12, 60, 40, null));
        Export base = new Export().sensorSection(List.of(sensor(T, 100)));

        assertThat(kindOf(() -> small.parse(CareLinkCsvFixtures.month(T, 1).bytes()))).isEqualTo(Kind.FILE_TOO_LARGE);
        CareLinkCsvParser fewRows = new CareLinkCsvParser(new CareLinkCsvProperties(true, null, 8, null, null, null));
        assertThat(kindOf(() -> fewRows.parse(base.bytes()))).isEqualTo(Kind.TOO_MANY_ROWS);
        CareLinkCsvParser fewColumns = new CareLinkCsvParser(new CareLinkCsvProperties(true, null, null, 20, null,
                null));
        assertThat(kindOf(() -> fewColumns.parse(base.bytes()))).isEqualTo(Kind.TOO_MANY_COLUMNS);
        Map<String, String> longAlert = CareLinkCsvFixtures.row(T, "Alert", "x".repeat(600));
        assertThat(kindOf(new Export().pump(List.of(longAlert)).bytes())).isEqualTo(Kind.FIELD_TOO_LONG);
    }
}
