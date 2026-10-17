package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.*;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.context.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PersonalizedGroundingComposerTests {
    private final PersonalizedGroundingComposer composer = new PersonalizedGroundingComposer();

    @ParameterizedTest
    @ValueSource(strings = {"Stored text.", "Stored text?", "Stored text!",
            "Stored text. \t", "Stored text? \t", "Stored text! \t"})
    void fieldPreservesTerminalPunctuationAndTrailingWhitespace(String value) {
        var summary = new HealthSummaryContext(null, null, value, null, null,
                List.of(), List.of(), List.of(), null, null);
        assertThat(compose("Explain", null, "HEALTH_SUMMARY", summary).deterministicFacts())
                .isEqualTo("RepoCare stored facts (selected):\nStored processed health summary: " + value);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", " \t", "Stored text", "Stored text \t"})
    void fieldPreservesNullEmptyBlankAndUnpunctuatedValueBehavior(String value) {
        var summary = new HealthSummaryContext(null, null, value, null, null,
                List.of(), List.of(), List.of(), null, null);
        String expected = value == null
                ? "No stored facts available in this health summary information context."
                : "Stored processed health summary: " + value + ".";
        assertThat(compose("Explain", null, "HEALTH_SUMMARY", summary).deterministicFacts())
                .isEqualTo("RepoCare stored facts (selected):\n" + expected);
    }

    @Test
    void latestSummaryAttentionSentenceDoesNotReceiveADuplicatePeriod() {
        var summary = new HealthSummaryContext(80, "ATTENTION",
                "3 results in your blood count (CBC) may need attention.", null, null,
                List.of(), List.of(), List.of(), null, null);
        assertThat(compose("Explain", null, "HEALTH_SUMMARY", summary).deterministicFacts())
                .isEqualTo("RepoCare stored facts (selected):\n"
                        + "Stored health summary score: 80.\n"
                        + "Stored health summary status: ATTENTION.\n"
                        + "Stored processed health summary: 3 results in your blood count (CBC) may need attention.");
    }

    @Test
    void longestBiomarkerMatchUsesExactStoredFactsWithoutInference() {
        var report = report(List.of(biomarker("BILIRUBIN", "Bilirubin", 9.9),
                biomarker("TOTAL_BILIRUBIN", "Total Bilirubin", 0.9),
                biomarker("DIRECT_BILIRUBIN", "Direct Bilirubin", 0.2)));
        var result = compose("Explain my TOTAL BILIRUBIN", null, "MEDICAL_REPORT", report);
        assertThat(result.safeTopic()).isEqualTo(PersonalizedGroundingComposer.SafeTopic.TOTAL_BILIRUBIN);
        assertThat(result.deterministicFacts()).contains("Total Bilirubin: 0.9 mg/dL.",
                "The stored reference range in this report is 0.2–1.2 mg/dL.", "The report flags this result as NORMAL.")
                .doesNotContain("9.9", "Direct Bilirubin", "healthy", "good sign", "reassuring", "no concerns", "functioning");
    }

    @Test
    void missingNamedReportBiomarkerDoesNotFallBackToUnrelatedMeasurements() {
        var stored = report(List.of(biomarker("ALT", "ALT", 42.0), biomarker("AST", "AST", 35.0)));
        assertThat(compose("What is my hemoglobin result?", "hemoglobin", "MEDICAL_REPORT", stored).deterministicFacts())
                .contains("The requested biomarker could not be matched in this report.")
                .doesNotContain("42", "35", "ALT", "AST", "NORMAL");
        assertThat(compose("What is my WBC result?", null, "MEDICAL_REPORT", stored).deterministicFacts())
                .contains("The requested biomarker could not be matched in this report.")
                .doesNotContain("42", "35", "ALT", "AST");
    }

    @ParameterizedTest
    @CsvSource({"fasting glucose, GLUCOSE_FASTING", "random glucose, GLUCOSE_RANDOM", "glucose, GLUCOSE_UNSPECIFIED"})
    void glucoseLookupNeverSubstitutesADifferentStoredGlucoseMeasurement(String question, String code) {
        var other = biomarker("GLUCOSE", "Glucose", 999.0);
        if (code.equals("GLUCOSE_UNSPECIFIED")) other = biomarker("GLUCOSE_RANDOM", "Glucose", 999.0);
        var missing = compose("What was my " + question + " result?", "glucose", "MEDICAL_REPORT", report(List.of(other)));
        assertThat(missing.deterministicFacts()).contains("requested biomarker could not be matched").doesNotContain("999");
        var present = compose("What was my " + question + " result?", "glucose", "MEDICAL_REPORT",
                report(List.of(other, biomarker(code, "Stored glucose", 5.4))));
        assertThat(present.deterministicFacts()).contains("Stored glucose: 5.4 mg/dL.").doesNotContain("999");
    }

    @Test
    void nullBiomarkerIsNeverInventedAndUnmatchedReportsAreBounded() {
        var report = report(List.of(biomarker("ALT", "ALT", null), biomarker("AST", "AST", null),
                biomarker("TOTAL_BILIRUBIN", "Total Bilirubin", 0.9), biomarker("FOURTH", "Fourth", 987.65)));
        assertThat(compose("ALT", "ALT", "MEDICAL_REPORT", report).deterministicFacts())
                .contains("ALT: no stored value available.").doesNotContain("0.9", "NORMAL", "0.2", "AST");
        var general = compose("SENTINEL_QUESTION", null, "MEDICAL_REPORT", report);
        assertThat(general.safeTopic()).isEqualTo(PersonalizedGroundingComposer.SafeTopic.REPORT);
        assertThat(general.deterministicFacts()).contains("ALT", "AST", "0.9").doesNotContain("987.65", "Fourth");
    }

    @Test
    void resolvedCanonicalTopicWinsButArbitraryTopicsAndStoredNamesCannotCrossBoundary() {
        var report = report(List.of(biomarker("TOTAL_BILIRUBIN", "Total Bilirubin", 0.9)));
        assertThat(compose("total bilirubin", "glucose", "MEDICAL_REPORT", report).safeTopic())
                .isEqualTo(PersonalizedGroundingComposer.SafeTopic.GLUCOSE);
        var hostile = report(List.of(biomarker("SENTINEL_CODE", "SENTINEL_PERSONAL_LABEL 9876", 1.0)));
        var result = compose("SENTINEL_PERSONAL_LABEL 9876", "SENTINEL_RESOLVED 123", "MEDICAL_REPORT", hostile);
        assertThat(result.safeTopic()).isEqualTo(PersonalizedGroundingComposer.SafeTopic.REPORT);
    }

    @Test
    void profileFactsAreUserProvidedAndReferencesDeduplicated() {
        var profile = new HealthProfileContext(35, "FEMALE", 170.0, 65.0, List.of("Diabetes", "Hypertension"),
                List.of("Fitness"), List.of("Pollen"), List.of("SENTINEL_MEDICATION"));
        var context = context("PROFILE", profile);
        var result = composer.compose("Explain", null, List.of(context, context,
                RetrievedPersonalContext.unsupported("MEAL_ANALYSIS", "secret", "Meal", "SENTINEL_REASON")));
        assertThat(result.safeTopic()).isEqualTo(PersonalizedGroundingComposer.SafeTopic.PROFILE);
        assertThat(result.deterministicFacts()).contains("User-provided profile age: 35.",
                "User-provided profile conditions: Diabetes.\nUser-provided profile conditions: Hypertension.",
                "User-provided profile medications: SENTINEL_MEDICATION.", "User-provided profile allergies: Pollen.")
                .doesNotContain("SENTINEL_REASON");
        assertThat(result.references()).hasSize(1);
        assertThat(result.references().get(0).contextId()).isEqualTo("private-id");
        assertThatThrownBy(() -> result.references().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void onlyValidFiniteSensorsBecomeFacts() {
        List<SensorReadingContext> readings = new ArrayList<>();
        readings.add(new SensorReadingContext("heartRate", 72.0, "bpm", "VALID", "PRIVATE_DEVICE", null));
        for (String quality : Arrays.asList(null, "INVALID", "UNKNOWN", "SUSPECT", "valid"))
            readings.add(new SensorReadingContext("heartRate", 98765.0, "bpm", quality, "PRIVATE_DEVICE", null));
        for (Double value : Arrays.asList(null, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY))
            readings.add(new SensorReadingContext("heartRate", value, "bpm", "VALID", "PRIVATE_DEVICE", null));
        var result = compose("heartRate", null, "SENSOR_READING", new SensorReadingsContext(readings));
        assertThat(result.safeTopic()).isEqualTo(PersonalizedGroundingComposer.SafeTopic.HEART_RATE);
        assertThat(result.deterministicFacts()).contains("72 bpm").doesNotContain("98765", "NaN", "Infinity", "PRIVATE_DEVICE");
        var absent = compose("Explain", null, "SENSOR_READING", new SensorReadingsContext(readings.subList(1, readings.size())));
        assertThat(absent.deterministicFacts()).contains("No stored facts available").doesNotContain("72", "98765");
    }

    @Test
    void summaryInsightAlertsAndDevicesRemainLocalWithGenericTopics() {
        var alert = new HealthAlertContext("alert-id", "SENTINEL_ALERT", "SENTINEL_MESSAGE", "HIGH", null, null, "ACTIVE", null);
        var device = new DeviceContext("device-id", "SENTINEL_DEVICE", "WEARABLE", "BLE", "CONNECTED", 90, null);
        var summary = new HealthSummaryContext(80, "GOOD", "SENTINEL_SUMMARY", "report-id", null,
                List.of(new BiomarkerHighlightContext("TOTAL_BILIRUBIN", "Total Bilirubin", 0.9, "mg/dL", "NORMAL", null, null)),
                List.of(alert), List.of(new DeviceSummaryContext("id", "SENTINEL_DEVICE", null, "CONNECTED")), null, null);
        assertThat(compose("total bilirubin", null, "HEALTH_SUMMARY", summary).safeTopic())
                .isEqualTo(PersonalizedGroundingComposer.SafeTopic.TOTAL_BILIRUBIN);
        assertThat(compose("Explain", null, "HEALTH_SUMMARY", summary).deterministicFacts()).contains("80", "SENTINEL_SUMMARY");
        var insight = new ReportInsightContext("id", "SENTINEL_INSIGHT",
                List.of(new AbnormalFindingContext("ALT", "ALT", "HIGH", "SENTINEL_FINDING")), null);
        assertThat(compose("Explain", null, "REPORT_INSIGHT", insight).deterministicFacts())
                .contains("Stored/processed report insight; not a primary measurement.", "SENTINEL_INSIGHT", "SENTINEL_FINDING");
        for (Object payload : List.of(alert, List.of(alert))) {
            var result = compose("SENTINEL_MESSAGE", null, "HEALTH_ALERT", payload);
            assertThat(result.safeTopic()).isEqualTo(PersonalizedGroundingComposer.SafeTopic.ALERT);
            assertThat(result.deterministicFacts()).contains("SENTINEL_ALERT", "SENTINEL_MESSAGE");
        }
        for (Object payload : List.of(device, new DevicesContext(List.of(device)), new DevicesContext(List.of()))) {
            var result = compose("SENTINEL_DEVICE", null, "DEVICE", payload);
            assertThat(result.safeTopic()).isEqualTo(PersonalizedGroundingComposer.SafeTopic.DEVICE);
            assertThat(result.references()).hasSize(1);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    @SuppressWarnings({"unchecked", "rawtypes"})
    void malformedProfileElementsRejectedWithoutStringification(int field) {
        Object hostile = new Object() { @Override public String toString() { throw new AssertionError("No stringify"); } };
        for (Object invalid : Arrays.asList(Map.of("secret", "SENTINEL"), List.of("SENTINEL"), 123, true, hostile, null)) {
            List<String> malformed = (List) Arrays.asList("valid", invalid);
            var profile = new HealthProfileContext(null, null, null, null,
                    field == 0 ? malformed : List.of(), field == 1 ? malformed : List.of(),
                    field == 2 ? malformed : List.of(), field == 3 ? malformed : List.of());
            assertThatThrownBy(() -> compose("Question", null, "PROFILE", profile)).isInstanceOf(AiProviderException.class)
                    .hasMessage("Unable to prepare response context.");
        }
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void malformedNestedContextsOutsideSelectedSubsetStillRejected() {
        List bad = List.of(biomarker("ALT", "ALT", 1.0), Map.of("secret", "SENTINEL"));
        assertThatThrownBy(() -> compose("ALT", null, "MEDICAL_REPORT", report(bad)))
                .isInstanceOf(AiProviderException.class).hasMessage("Unable to prepare response context.");
        for (String type : List.of("PROFILE", "MEDICAL_REPORT", "HEALTH_SUMMARY", "DEVICE", "SENSOR_READING", "REPORT_INSIGHT", "GENERAL"))
            assertThatThrownBy(() -> compose("Q", null, type, Map.of("secret", "SENTINEL"))).isInstanceOf(AiProviderException.class);
        assertThatThrownBy(() -> compose("Q", null, "HEALTH_ALERT", List.of(Map.of("secret", "SENTINEL"))))
                .isInstanceOf(AiProviderException.class);
    }

    @Test
    void completeFactsAreSelectedBeforeFormattingWithoutTruncatingStoredText() {
        var profile = new HealthProfileContext(35, "x".repeat(9000), null, null, List.of(), List.of(), List.of(), List.of());
        var result = compose("Explain", null, "PROFILE", profile);
        assertThat(result.deterministicFacts()).contains("age: 35.").doesNotContain("xxx");
        assertThat(result.deterministicFacts().length()).isLessThan(3100);
    }

    @ParameterizedTest
    @CsvSource({"EQ,14.2,14.2", "LT,5,< 5", "LTE,5,\u2264 5", "GT,60,> 60", "GTE,60,\u2265 60"})
    void patientComparatorIsPreservedForReportsAndSummaryWithoutChangingOtherTruth(
            String comparator, double value, String formatted) {
        var marker = new MedicalReportBiomarkerContext("CREATININE", "Creatinine", value,
                comparator, "mL/min/1.73m\u00b2", 10.0, 90.0, "NORMAL");
        var highlight = new BiomarkerHighlightContext(marker.code(), marker.displayName(), value,
                comparator, marker.unit(), marker.flag(), "source-report", null);
        var reportFacts = compose("Creatinine", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts();
        var summaryFacts = compose("Creatinine", null, "HEALTH_SUMMARY", summary(highlight)).deterministicFacts();
        for (String facts : List.of(reportFacts, summaryFacts)) {
            assertThat(facts).contains("RepoCare recorded Creatinine: " + formatted + " mL/min/1.73m\u00b2.",
                    "The report flags this result as NORMAL.").doesNotContain("comparator is missing");
            if (!comparator.equals("EQ")) {
                assertThat(facts).doesNotContain("RepoCare recorded Creatinine: " + formatted.substring(2) + " mL/min/1.73m\u00b2.");
            }
        }
        assertThat(reportFacts).contains("The stored reference range in this report is 10\u201390 mL/min/1.73m\u00b2.");
        assertThat(summaryFacts).doesNotContain("reference range");
        assertThat(marker.valueComparator()).isEqualTo(comparator);
        assertThat(marker.value()).isEqualTo(value);
        assertThat(marker.referenceMin()).isEqualTo(10.0);
        assertThat(marker.referenceMax()).isEqualTo(90.0);
        assertThat(highlight.valueComparator()).isEqualTo(comparator);
        assertThat(highlight.sourceReportId()).isEqualTo("source-report");
    }

    @Test
    void absentOrUnsupportedComparatorNeverClaimsAnExactValueOrInfersAnOperator() {
        for (String comparator : Arrays.asList(null, "", "gt", ">", "UNKNOWN_SENTINEL")) {
            var marker = new MedicalReportBiomarkerContext("CREATININE", "Creatinine", 60.0,
                    comparator, "mL/min/1.73m\u00b2", 10.0, 90.0, "HIGH");
            var highlight = new BiomarkerHighlightContext(marker.code(), marker.displayName(), marker.value(),
                    comparator, marker.unit(), marker.flag(), null, null);
            for (String facts : List.of(
                    compose("Creatinine > 60", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts(),
                    compose("Creatinine > 60", null, "HEALTH_SUMMARY", summary(highlight)).deterministicFacts())) {
                assertThat(facts).contains("a numeric value is stored, but its comparator is missing or unsupported",
                        "exact or bounded result meaning is unavailable", "Stored result unit: mL/min/1.73m\u00b2.",
                        "The report flags this result as HIGH.")
                        .doesNotContain("60", "UNKNOWN_SENTINEL", "<", ">", "\u2264", "\u2265");
            }
            assertThat(marker.value()).isEqualTo(60.0);
            assertThat(highlight.value()).isEqualTo(60.0);
            assertThat(compose("Creatinine", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts())
                    .contains("10\u201390 mL/min/1.73m\u00b2");
        }
    }

    @Test
    void nullValuesRemainUnavailableForBothSourcesEvenIfComparatorIsPresent() {
        for (String comparator : Arrays.asList(null, "EQ", "LT", "LTE", "GT", "GTE", "INVALID")) {
            var marker = new MedicalReportBiomarkerContext("ALT", "ALT", null, comparator, "U/L", 1.0, 40.0, "HIGH");
            var highlight = new BiomarkerHighlightContext("ALT", "ALT", null, comparator, "U/L", "HIGH", null, null);
            for (String facts : List.of(
                    compose("ALT", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts(),
                    compose("ALT", null, "HEALTH_SUMMARY", summary(highlight)).deterministicFacts())) {
                assertThat(facts).contains("ALT: no stored value available.")
                        .doesNotContain("numeric value is stored", "HIGH", "40", "U/L", "<", ">", "\u2264", "\u2265");
            }
        }
    }

    @Test
    void compatibilityConstructorsPreserveUnknownComparatorInsteadOfInventingEq() {
        var marker = new MedicalReportBiomarkerContext("ALT", "ALT", 60.0, "U/L", null, null, "HIGH");
        var highlight = new BiomarkerHighlightContext("ALT", "ALT", 60.0, "U/L", "HIGH", null, null);
        assertThat(marker.valueComparator()).isNull();
        assertThat(highlight.valueComparator()).isNull();
        assertThat(compose("ALT", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts())
                .contains("a numeric value is stored").doesNotContain("ALT: 60");
        assertThat(compose("ALT", null, "HEALTH_SUMMARY", summary(highlight)).deterministicFacts())
                .contains("a numeric value is stored").doesNotContain("ALT: 60");
    }

    @ParameterizedTest
    @CsvSource({"480.0,480", "11.0,11", "13.5,13.5", "5.4,5.4", "0.0,0", "-0.0,0",
            "-11.0,-11", "-5.4,-5.4", "0.000001,0.000001", "10000000.0,10000000",
            "13.1234567890123,13.1234567890123"})
    void numericFactsUsePlainDecimalsWithoutRoundingOrChangingStoredValues(double value, String expected) {
        var marker = new MedicalReportBiomarkerContext("PLT", "Platelet Count", value,
                "EQ", "10^3/\u00b5L", null, null, "HIGH");
        var highlight = new BiomarkerHighlightContext(marker.code(), marker.displayName(), value,
                "EQ", marker.unit(), marker.flag(), null, null);
        for (String facts : List.of(
                compose("Explain", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts(),
                compose("Explain", null, "HEALTH_SUMMARY", summary(highlight)).deterministicFacts())) {
            assertThat(facts).isEqualTo("RepoCare stored facts (selected):\n"
                    + "RepoCare recorded Platelet Count: " + expected + " 10^3/\u00b5L.\n"
                    + "The report flags this result as HIGH.");
        }
        var profile = new HealthProfileContext(null, null, value, value, List.of(), List.of(), List.of(), List.of());
        assertThat(compose("Explain", null, "PROFILE", profile).deterministicFacts())
                .isEqualTo("RepoCare stored facts (selected):\nUser-provided profile height (cm): " + expected
                        + ".\nUser-provided profile weight (kg): " + expected + ".");
        var reading = new SensorReadingContext("heartRate", value, "bpm", "VALID", null, null);
        assertThat(compose("Explain", null, "SENSOR_READING", new SensorReadingsContext(List.of(reading)))
                .deterministicFacts()).isEqualTo("RepoCare stored facts (selected):\nRepoCare recorded sensor heartRate: "
                        + expected + " bpm.");
        assertThat(marker.value()).isEqualTo(value);
        assertThat(highlight.value()).isEqualTo(value);
        assertThat(profile.heightCm()).isEqualTo(value);
        assertThat(reading.value()).isEqualTo(value);
    }

    @ParameterizedTest
    @CsvSource({"11.0,13.5,11\u201313.5", "-5.4,0.0,-5.4\u20130"})
    void pairedReferenceBoundariesUseTheSameNumericDisplay(double minimum, double maximum, String range) {
        var marker = new MedicalReportBiomarkerContext("PLT", "Platelet Count", "CBC", 480.0,
                "EQ", "10^3/\u00b5L", minimum, maximum, "RANGE", "LOW");
        assertThat(compose("Explain", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts())
                .contains("The stored reference range in this report is " + range + " 10^3/\u00b5L.",
                        "The report flags this result as LOW.");
        assertThat(marker.referenceMin()).isEqualTo(minimum);
        assertThat(marker.referenceMax()).isEqualTo(maximum);
        assertThat(marker.referenceRule()).isEqualTo("RANGE");
    }

    @ParameterizedTest
    @CsvSource({"11.0,,minimum,11", ",5.4,maximum,5.4"})
    void oneSidedReferenceBoundaryPreservesMissingSide(Double minimum, Double maximum, String side, String expected) {
        var marker = new MedicalReportBiomarkerContext("PLT", "Platelet Count", 480.0,
                "EQ", "10^3/\u00b5L", minimum, maximum, null);
        assertThat(compose("Explain", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts())
                .isEqualTo("RepoCare stored facts (selected):\nRepoCare recorded Platelet Count: 480 10^3/\u00b5L.\n"
                        + "Stored reference " + side + " 10^3/\u00b5L: " + expected + ".");
    }

    @Test
    void numericLookingTextAndUnitsRemainUnchangedAndNullProfileNumbersStayOmitted() {
        var profile = new HealthProfileContext(null, "11.0", null, null,
                List.of(), List.of(), List.of(), List.of("5.4 mg", "480.0"));
        assertThat(compose("Explain", null, "PROFILE", profile).deterministicFacts())
                .isEqualTo("RepoCare stored facts (selected):\nUser-provided profile gender: 11.0.\n"
                        + "User-provided profile medications: 5.4 mg.\nUser-provided profile medications: 480.0.");
        var marker = new MedicalReportBiomarkerContext("TEST", "Test 11.0", 11.0, "EQ", "unit 1.0", null, null, null);
        assertThat(compose("Explain", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts())
                .isEqualTo("RepoCare stored facts (selected):\nRepoCare recorded Test 11.0: 11 unit 1.0.");
    }

    private HealthSummaryContext summary(BiomarkerHighlightContext marker) {
        return new HealthSummaryContext(null, null, null, null, null,
                List.of(marker), List.of(), List.of(), null, null);
    }

    @ParameterizedTest
    @CsvSource({
            "LT,,200,mg/dL,< 200 mg/dL", "LTE,,200,mg/dL,\u2264 200 mg/dL",
            "GT,60,,mL/min/1.73m\u00b2,> 60 mL/min/1.73m\u00b2",
            "GTE,60,,mL/min/1.73m\u00b2,\u2265 60 mL/min/1.73m\u00b2",
            "LT,,5.4,mg/dL,< 5.4 mg/dL", "LTE,,5.4,mg/dL,\u2264 5.4 mg/dL",
            "GT,13.5,,mg/dL,> 13.5 mg/dL", "GTE,13.5,,mg/dL,\u2265 13.5 mg/dL",
            "LT,,200,,< 200"})
    void oneSidedReferenceRulesPreserveStrictnessIndependentlyOfThePatientComparator(
            String rule, Double minimum, Double maximum, String unit, String reference) {
        var marker = new MedicalReportBiomarkerContext("CHOLESTEROL", "Total Cholesterol", "LIPID_PROFILE",
                60.0, "GT", unit, minimum, maximum, rule, "HIGH");
        String suffix = unit == null ? "" : " " + unit;
        assertThat(compose("Explain", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts())
                .isEqualTo("RepoCare stored facts (selected):\nRepoCare recorded Total Cholesterol: > 60" + suffix
                        + ".\nThe stored reference threshold in this report is " + reference
                        + ".\nThe report flags this result as HIGH.");
        assertThat(marker.value()).isEqualTo(60.0);
        assertThat(marker.valueComparator()).isEqualTo("GT");
        assertThat(marker.referenceMin()).isEqualTo(minimum);
        assertThat(marker.referenceMax()).isEqualTo(maximum);
        assertThat(marker.referenceRule()).isEqualTo(rule);
        assertThat(marker.unit()).isEqualTo(unit);
        assertThat(marker.flag()).isEqualTo("HIGH");
    }

    @ParameterizedTest
    @CsvSource({"NONE,,", "NONE,10,200", ",,", "UNKNOWN,10,200", "'',10,200",
            "LT,,", "LT,10,", "LT,10,200", "LTE,,", "LTE,10,", "LTE,10,200",
            "GT,,", "GT,,200", "GT,10,200", "GTE,,", "GTE,,200", "GTE,10,200",
            "RANGE,,", "RANGE,10,", "RANGE,,200", "RANGE,200,10", "RANGE,10,10"})
    void absentOrInconsistentExplicitReferenceInformationNeverInventsAThreshold(
            String rule, Double minimum, Double maximum) {
        var marker = new MedicalReportBiomarkerContext("CHOLESTEROL", "Total Cholesterol", "LIPID_PROFILE",
                60.0, "GT", "mg/dL", minimum, maximum, rule, "NORMAL");
        assertThat(compose("Explain", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts())
                .isEqualTo("RepoCare stored facts (selected):\nRepoCare recorded Total Cholesterol: > 60 mg/dL.\n"
                        + "The report flags this result as NORMAL.");
    }

    @Test
    void referenceRuleCannotSupplyAMissingPatientComparatorOrValue() {
        var marker = new MedicalReportBiomarkerContext("CHOLESTEROL", "Total Cholesterol", "LIPID_PROFILE",
                60.0, null, "mg/dL", null, 200.0, "LT", "HIGH");
        assertThat(compose("Explain", null, "MEDICAL_REPORT", report(List.of(marker))).deterministicFacts())
                .contains("its comparator is missing or unsupported", "Stored result unit: mg/dL.",
                        "The stored reference threshold in this report is < 200 mg/dL.",
                        "The report flags this result as HIGH.")
                .doesNotContain("60", "RepoCare recorded Total Cholesterol: <");
        var missingValue = new MedicalReportBiomarkerContext("CHOLESTEROL", "Total Cholesterol", "LIPID_PROFILE",
                null, "GT", "mg/dL", null, 200.0, "LT", "HIGH");
        assertThat(compose("Explain", null, "MEDICAL_REPORT", report(List.of(missingValue))).deterministicFacts())
                .isEqualTo("RepoCare stored facts (selected):\nRepoCare recorded Total Cholesterol: no stored value available.");
    }

    private PersonalizedGroundingComposer.GroundingResult compose(String question, String topic, String type, Object payload) {
        return composer.compose(question, topic, List.of(context(type, payload)));
    }
    private RetrievedPersonalContext context(String type, Object payload) {
        return RetrievedPersonalContext.available(type, "private-id", "PRIVATE_LABEL", payload);
    }
    private MedicalReportContext report(List<MedicalReportBiomarkerContext> biomarkers) {
        return new MedicalReportContext("private-id", "PRIVATE_REPORT", "LAB", "COMPLETED", null, biomarkers);
    }
    private MedicalReportBiomarkerContext biomarker(String code, String name, Double value) {
        return new MedicalReportBiomarkerContext(code, name, value, value == null ? null : "EQ", "mg/dL", 0.2, 1.2, "NORMAL");
    }
}
