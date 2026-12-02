package com.repocare.backend.glucose.carelink;

import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.OTHER_SERIAL;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.SERIAL;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.completion;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.meter;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.programming;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.row;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.sensor;
import static com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.wizard;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.glucose.carelink.CareLinkCsvException.Kind;
import com.repocare.backend.glucose.carelink.CareLinkCsvFixtures.Export;
import com.repocare.backend.glucose.carelink.CareLinkCsvMapper.DeviceBatch;
import com.repocare.backend.glucose.carelink.CareLinkCsvMapper.FactKind;
import com.repocare.backend.glucose.carelink.CareLinkCsvMapper.Mapped;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CareLinkCsvMapperTests {

    private static final ZoneId RIYADH = ZoneId.of("Asia/Riyadh");
    private static final LocalDateTime T = LocalDateTime.of(2026, 10, 5, 12, 0);
    private final CareLinkCsvParser parser = new CareLinkCsvParser(CareLinkCsvProperties.defaults());
    private final CareLinkCsvMapper mapper = new CareLinkCsvMapper(Duration.ofDays(92));

    private Mapped map(Export export) {
        return map(export, RIYADH);
    }

    private Mapped map(Export export, ZoneId zone) {
        return mapper.map(parser.parse(export.bytes()), zone);
    }

    /** A pump section with rows 3 h before and after the events, so no bolus sits at an edge of the export. */
    private static Export pump(List<Map<String, String>> rows) {
        List<Map<String, String>> all = new ArrayList<>(rows);
        all.add(row(T.minusHours(3), "Basal Rate (U/h)", "0.8"));
        all.add(sensor(T.minusHours(3), 100));
        all.add(sensor(T.plusHours(3), 100));
        return new Export().pump(all);
    }

    private static List<String> evidence(RawTreatmentRecord record) {
        return record.initiationEvidence().stream().map(ClassificationEvidence::toString).toList();
    }

    @Test
    void sensorGlucoseIsCgmAndBgReadingIsAMeterValueNeverMixed() {
        Mapped mapped = map(pump(List.of(sensor(T, 140), meter(T, 150),
                row(T, "Sensor Calibration BG (mg/dL)", "150"))));
        DeviceBatch batch = mapped.devices().get(0);

        assertThat(batch.readings()).extracting(r -> r.measurementType())
                .containsExactly(MeasurementType.CGM, MeasurementType.METER, MeasurementType.CGM, MeasurementType.CGM);
        assertThat(batch.readingKinds()).containsExactly(FactKind.CGM, FactKind.METER, FactKind.CGM, FactKind.CGM);
        assertThat(batch.readings().get(0).unit()).isEqualTo("mg/dL");
        assertThat(batch.readings().get(0).timestamp().text()).isEqualTo("2026-10-05 12:00:00");
        assertThat(batch.readings().get(0).timestamp().timeZone()).isEqualTo("Asia/Riyadh");
        assertThat(batch.readings().get(0).sourceRecordId()).isNull();          // never the CSV Index
        assertThat(batch.readings().get(0).provenance().deviceDisplayName()).isEqualTo(CareLinkCsvFixtures.MODEL);
        assertThat(mapped.tally().unsupported()).containsEntry("CALIBRATION_ENTRY", 1);
        assertThat(mapped.tally().observedFrom()).isEqualTo(Instant.parse("2026-10-05T06:00:00Z"));
        assertThat(mapped.tally().observedTo()).isEqualTo(Instant.parse("2026-10-05T12:00:00Z"));
    }

    @Test
    void aDeliveredBolusUsesItsLinkedStartTimeAndOnlyTheDeliveredAmount() {
        Mapped mapped = map(pump(List.of(completion(T.plusSeconds(95), 7, "4.0", "3.85"), programming(T, 7, "4.0"),
                wizard(T, "45", "Delivered"))));
        List<RawTreatmentRecord> treatments = mapped.devices().get(0).treatments();
        RawTreatmentRecord bolus = treatments.stream().filter(t -> t.type() == TreatmentType.BOLUS).findFirst()
                .orElseThrow();
        RawTreatmentRecord carbs = treatments.stream().filter(t -> t.type() == TreatmentType.CARBOHYDRATE)
                .findFirst().orElseThrow();

        assertThat(bolus.timestamp().text()).isEqualTo("2026-10-05 12:00:00");
        assertThat(bolus.insulinUnits()).isEqualTo(3.85);
        assertThat(bolus.insulinMeasure()).isEqualTo(InsulinMeasure.DELIVERED);
        assertThat(bolus.programmedInsulinUnits()).isEqualTo(4.0);
        assertThat(bolus.carbsGrams()).isNull();
        assertThat(bolus.sourceEventType()).isEqualTo("CLOSED_LOOP_BG_CORRECTION_AND_FOOD_BOLUS");
        assertThat(evidence(bolus)).containsExactly("carelink.csv.bolusType=Normal",
                "carelink.csv.bolusSource=CLOSED_LOOP_BG_CORRECTION_AND_FOOD_BOLUS",
                "carelink.csv.timeBasis=DELIVERY_START");
        assertThat(carbs.carbsGrams()).isEqualTo(45.0);
        assertThat(carbs.insulinUnits()).isNull();
        assertThat(carbs.timestamp().text()).isEqualTo("2026-10-05 12:00:00");
        assertThat(mapped.tally().linked()).isEqualTo(1);
        assertThat(mapped.tally().imported()).isEqualTo(4);   // completion, wizard, two filler sensor rows
        assertThat(mapped.tally().warnings()).containsEntry("INSULIN_TOTALS_INCOMPLETE", 1);
    }

    @Test
    void selectedAmountsWizardEstimatesBasalPrimeAndAggregatesAreNeverDeliveredInsulin() {
        Export export = pump(List.of(
                programming(T, 1, "2.0"),                                                   // never completed
                row(T.plusMinutes(1), "BWZ Estimate (U)", "3.1", "Final Bolus Estimate", "3.1"),
                row(T.plusMinutes(2), "Basal Rate (U/h)", "1.1"),
                row(T.plusMinutes(3), "Prime Type", "Manual", "Prime Volume Delivered (U)", "5.0"),
                row(T.plusMinutes(4), "Bolus Type", "Normal", "Bolus Number", "2", "Bolus Cancellation Reason",
                        "User Request")))
                .section("Pump", SERIAL, "Aggregated Auto Insulin Data", List.of(row(T, "Bolus Type", "Normal",
                        "Bolus Volume Selected (U)", "12.0", "Bolus Volume Delivered (U)", "12.0")));
        Mapped mapped = map(export);

        assertThat(mapped.devices().get(0).treatments()).isEmpty();
        assertThat(mapped.tally().uncertain()).containsEntry("BOLUS_DELIVERY_NOT_CONFIRMED", 1);
        assertThat(mapped.tally().unsupported()).containsEntry("BOLUS_WIZARD_ESTIMATE", 1)
                .containsEntry("BASAL", 2)
                .containsEntry("PRIME_OR_FILL", 1)
                .containsEntry("CANCELLED_BOLUS", 1)
                .containsEntry("AGGREGATED_DAILY_INSULIN", 1);
    }

    @Test
    void nonNormalAndZeroDeliveriesAreUnsupported() {
        Map<String, String> square = completion(T, 3, "2.0", "2.0");
        square.put("Bolus Type", "Square");
        Mapped mapped = map(pump(List.of(square, completion(T.plusMinutes(5), 4, "1.0", "0.0"))));

        assertThat(mapped.devices().get(0).treatments()).isEmpty();
        assertThat(mapped.tally().unsupported()).containsEntry("NON_NORMAL_BOLUS", 1).containsEntry("ZERO_DELIVERY",
                1);
    }

    @Test
    void withoutAUniqueStartTheCompletionTimeIsUsedAndRecorded() {
        // Two starts with the same number before one completion: the link is ambiguous.
        Mapped ambiguous = map(pump(List.of(completion(T.plusMinutes(2), 9, "1.0", "1.0"), programming(T, 9, "1.0"),
                programming(T.plusMinutes(1), 9, "1.0"))));
        RawTreatmentRecord bolus = ambiguous.devices().get(0).treatments().get(0);
        assertThat(bolus.timestamp().text()).isEqualTo("2026-10-05 12:02:00");
        assertThat(evidence(bolus)).contains("carelink.csv.timeBasis=DELIVERY_COMPLETED");
        assertThat(ambiguous.tally().warnings()).containsEntry("AMBIGUOUS_BOLUS_LINK", 1);
        assertThat(ambiguous.tally().uncertain()).containsEntry("BOLUS_DELIVERY_NOT_CONFIRMED", 2);

        Map<String, String> unnumbered = completion(T, 1, "1.0", "1.0");
        unnumbered.remove("Bolus Number");
        Mapped noNumber = map(pump(List.of(unnumbered)));
        assertThat(noNumber.devices().get(0).treatments()).hasSize(1);
        assertThat(noNumber.tally().warnings()).containsEntry("BOLUS_TIME_FROM_COMPLETION", 1);
    }

    @Test
    void boliAtTheExportEdgesAreHeldBackSoOverlappingExportsAgree() {
        // The first row of the section is a completion: its start may be in the previous export.
        Mapped start = map(new Export().pump(List.of(completion(T.plusMinutes(10), 5, "1.0", "1.0"),
                sensor(T, 100))));
        assertThat(start.devices().get(0).treatments()).isEmpty();
        assertThat(start.tally().uncertain()).containsEntry("BOLUS_START_BEFORE_EXPORT", 1);

        // The last row is a start whose completion may be in the next export.
        Mapped end = map(new Export().pump(List.of(programming(T, 6, "1.0"), sensor(T.minusHours(3), 100))));
        assertThat(end.tally().uncertain()).containsEntry("BOLUS_DELIVERY_AFTER_EXPORT", 1);
    }

    @Test
    void carbohydratesNeedADeliveredWizardEntryAndAPositiveAmount() {
        Mapped mapped = map(pump(List.of(wizard(T, "40", "Delivered"), wizard(T.plusMinutes(1), "25", "Not Delivered"),
                wizard(T.plusMinutes(2), "0", "Delivered"), wizard(T.plusMinutes(3), "12.5", "delivered"))));
        List<RawTreatmentRecord> carbs = mapped.devices().get(0).treatments();

        assertThat(carbs).extracting(RawTreatmentRecord::carbsGrams).containsExactly(40.0, 12.5);
        assertThat(carbs).allSatisfy(c -> assertThat(c.type()).isEqualTo(TreatmentType.CARBOHYDRATE));
        assertThat(mapped.tally().uncertain()).containsEntry("CARBS_WITHOUT_DELIVERED_BOLUS", 1);
        assertThat(mapped.tally().unsupported()).containsEntry("BOLUS_WIZARD_ESTIMATE", 1);
    }

    @Test
    void malformedNumbersAndTimesAreRejectedRowsNotGuesses() {
        Map<String, String> badDate = sensor(T, 100);
        badDate.put("Date", "05/10/2026");
        Mapped mapped = map(pump(List.of(row(T, "Sensor Glucose (mg/dL)", "1,5e2"),
                row(T.plusMinutes(5), "Sensor Glucose (mg/dL)", "-7"), badDate,
                row(T.plusMinutes(10), "BWZ Carb Input (grams)", "=40", "BWZ Status", "Delivered"))));

        assertThat(mapped.tally().rejected()).containsEntry("MALFORMED_NUMBER", 3).containsEntry("MALFORMED_TIMESTAMP",
                1);
        assertThat(mapped.devices().get(0).readings()).hasSize(2);  // the filler rows only
    }

    @Test
    void anExportWhoseDatesCannotBeReadIsRefused() {
        Map<String, String> row = sensor(T, 100);
        row.put("Date", "5.10.2026");
        assertThatThrownBy(() -> map(new Export().sensorSection(List.of(row))))
                .isInstanceOfSatisfying(CareLinkCsvException.class,
                        e -> assertThat(e.kind()).isEqualTo(Kind.UNSUPPORTED_DATE_FORMAT));
    }

    @Test
    void aClockChangeTooLongASpanOrNoDataRefuseTheFile() {
        assertThatThrownBy(() -> map(pump(List.of(row(T, "New Device Time", "2026/10/05 13:00:00")))))
                .isInstanceOfSatisfying(CareLinkCsvException.class,
                        e -> assertThat(e.kind()).isEqualTo(Kind.DEVICE_CLOCK_CHANGED));
        assertThatThrownBy(() -> map(new Export().sensorSection(List.of(sensor(T, 100),
                sensor(T.minusDays(93), 100)))))
                .isInstanceOfSatisfying(CareLinkCsvException.class,
                        e -> assertThat(e.kind()).isEqualTo(Kind.SPAN_TOO_LONG));
        assertThatThrownBy(() -> map(new Export().pump(List.of(row(T, "Alert", "Low battery")))))
                .isInstanceOfSatisfying(CareLinkCsvException.class,
                        e -> assertThat(e.kind()).isEqualTo(Kind.NO_SUPPORTED_DATA));
    }

    @Test
    void everyDeviceIsItsOwnBatchAndEveryRowIsAccountedOnce() {
        Export export = CareLinkCsvFixtures.month(T.toLocalDate().atStartOfDay(), 3)
                .section("Sensor", OTHER_SERIAL, "-------", List.of(sensor(T, 111)));
        Mapped mapped = map(export);

        assertThat(mapped.devices()).extracting(batch -> batch.device().serial()).containsExactly(SERIAL,
                OTHER_SERIAL);
        int accounted = mapped.tally().imported() + mapped.tally().linked()
                + mapped.tally().unsupported().values().stream().mapToInt(Integer::intValue).sum()
                + mapped.tally().uncertain().values().stream().mapToInt(Integer::intValue).sum()
                + mapped.tally().rejected().values().stream().mapToInt(Integer::intValue).sum();
        assertThat(accounted).isEqualTo(mapped.tally().rows());
        DeviceBatch main = mapped.devices().get(0);
        assertThat(main.readingKinds().stream().filter(k -> k == FactKind.CGM)).hasSize(3 * 288);
        assertThat(main.readingKinds().stream().filter(k -> k == FactKind.METER)).hasSize(3);
        assertThat(main.treatmentKinds().stream().filter(k -> k == FactKind.INSULIN)).hasSize(9);
        assertThat(main.treatmentKinds().stream().filter(k -> k == FactKind.CARBS)).hasSize(9);
        assertThat(mapped.tally().linked()).isEqualTo(9);
    }

    @Test
    void rowsWithOnlyATimeAreEmptyAndUnknownValuesAreOtherEvents() {
        Mapped mapped = map(pump(List.of(row(T), row(T, "Bolus Type", "Normal"))));

        assertThat(mapped.tally().unsupported()).containsEntry("EMPTY_ROW", 1).containsEntry("OTHER_EVENT", 1);
    }

    @Test
    void daylightSavingOverlapsAreCountedAsWarnings() {
        ZoneId newYork = ZoneId.of("America/New_York");
        LocalDateTime repeated = LocalDateTime.of(2026, 11, 1, 1, 30);    // happens twice in New York
        Mapped mapped = map(new Export().sensorSection(List.of(sensor(repeated, 100))), newYork);

        assertThat(mapped.tally().warnings()).containsEntry("AMBIGUOUS_LOCAL_TIME", 1);
    }
}
