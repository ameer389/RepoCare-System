package com.repocare.backend.ai.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.*;

class PersonalMedicalNumericValidatorTests {
    private final PersonalMedicalNumericValidator validator = new PersonalMedicalNumericValidator();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void fiveComparatorMeaningsAreDistinctAndNeverInferred() throws Exception {
        for (String stored : List.of("EQ", "LT", "LTE", "GT", "GTE")) {
            var context = context(List.of(row("HDL_C", 160.0, stored, "LOW", "RANGE", 40.0, 60.0)), false);
            for (String claimed : List.of("EQ", "LT", "LTE", "GT", "GTE")) {
                assertThat(validator.validate(payload(result(0, "HDL_C", "160.00", claimed, "mg/dL")), context).accepted())
                        .as("stored %s versus claimed %s", stored, claimed).isEqualTo(stored.equals(claimed));
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"LT|below|١٦٠٫٠", "LT|less than|160", "LT|أقل من|١٦٠",
            "LTE|or less|160", "LTE|اقل من او يساوي|۱۶۰", "GT|above|160", "GTE|at least|160", "GTE|أكبر من أو يساوي|١٦٠"})
    void controlledWordingAndLocalizedNumbersMatchExactly(String stored, String claimed, String value) throws Exception {
        assertThat(validator.validate(payload(result(0, "HDL_C", value, claimed, "mg/dL")),
                context(List.of(row("HDL_C", 160.0, stored, null, null, null, null)), true)).accepted()).isTrue();
    }

    @Test
    void noToleranceRoundingApproximationOrArbitraryUnitConversion() throws Exception {
        var context = context(List.of(row("HDL_C", 160.0, "EQ", null, null, null, null)), false);
        for (Object value : List.of("160.000000000000000001", "161", "١٦١", "about 160", "one hundred sixty", "1e2", "160 or less", 0, -160)) {
            assertThat(validator.validate(payload(result(0, "HDL_C", value, "EQ", "mg/dL")), context).accepted()).as("%s", value).isFalse();
        }
        assertThat(validator.validate(payload(result(0, "HDL_C", 160, "EQ", "ملغ/دل")), context).accepted()).isTrue();
        assertThat(validator.validate(payload(result(0, "HDL_C", 1.6, "EQ", "g/L")), context).accepted()).isFalse();
        assertThat(validator.validate(payload(result(0, "HDL_C", 160, "EQ", "MG/DL")), context).accepted()).isFalse();
    }

    @Test
    void indexAndCanonicalIdentityPreventSwitchedResultsAndGlucoseSubtypes() throws Exception {
        var context = context(List.of(row("HDL_C", 160.0, "EQ", "LOW", null, null, null),
                row("LDL_C", 100.0, "EQ", "HIGH", null, null, null), row("GLUCOSE_FASTING", 100.0, "EQ", null, null, null, null)), false);
        assertThat(validator.validate(payload(result(0, "HDL_C", 160, "EQ", "mg/dL"), result(1, "LDL_C", 100, "EQ", "mg/dL")), context).accepted()).isTrue();
        for (var claim : List.of(result(0, "HDL_C", 100, "EQ", "mg/dL"), result(1, "LDL_C", 160, "EQ", "mg/dL"),
                result(0, "LDL_C", 160, "EQ", "mg/dL"), result(2, "GLUCOSE_RANDOM", 100, "EQ", "mg/dL"),
                result(3, "POTASSIUM", 4, "EQ", "mmol/L"))) {
            assertThat(validator.validate(payload(claim), context).accepted()).isFalse();
        }
    }

    @Test
    void conflictingDuplicateRowsAreBoundToTheirActualIndex() throws Exception {
        var context = context(List.of(row("HDL_C", 160.0, "LT", null, null, null, null), row("HDL_C", 100.0, "GT", null, null, null, null)), false);
        assertThat(validator.validate(payload(result(1, "HDL_C", 100, "GT", "mg/dL")), context).accepted()).isTrue();
        assertThat(validator.validate(payload(result(0, "HDL_C", 100, "GT", "mg/dL")), context).accepted()).isFalse();
    }

    @Test
    void resultAndReferenceRolesCannotBeExchanged() throws Exception {
        var context = context(List.of(row("HDL_C", 160.0, "EQ", null, "RANGE", 40.0, 60.0)), false);
        assertThat(validator.validate(payload(reference("RANGE", 40, 60)), context).accepted()).isTrue();
        assertThat(validator.validate(payload(reference("RANGE", 40, 160)), context).accepted()).isFalse();
        assertThat(validator.validate(payload(result(0, "HDL_C", 60, "EQ", "mg/dL")), context).accepted()).isFalse();
    }

    @Test
    void referencesPreserveOneSidedStrictnessBoundariesAndUnknownRules() throws Exception {
        for (String rule : List.of("LT", "LTE", "GT", "GTE")) {
            boolean lower = rule.startsWith("G");
            Double min = lower ? 40.0 : null, max = lower ? null : 60.0;
            var context = context(List.of(row("HDL_C", 160.0, "EQ", null, rule, min, max)), false);
            assertThat(validator.validate(payload(reference(rule, min, max)), context).accepted()).isTrue();
            assertThat(validator.validate(payload(reference(rule.equals("LT") ? "LTE" : "LT", min, max)), context).accepted()).isFalse();
            assertThat(validator.validate(payload(reference(rule, min == null ? 0 : min, max)), context).accepted()).isEqualTo(min != null);
        }
        var unknown = context(List.of(row("HDL_C", 160.0, "EQ", null, null, 40.0, null)), false);
        assertThat(validator.validate(payload(reference(null, 40, null)), unknown).accepted()).isTrue();
        assertThat(validator.validate(payload(reference("GT", 40, null)), unknown).accepted()).isFalse();
    }

    @Test
    void missingValuesAndUnknownComparatorsNeverBecomeEqOrZero() throws Exception {
        for (String comparator : Arrays.asList(null, "UNSUPPORTED")) {
            var context = context(List.of(row("HDL_C", 160.0, comparator, null, null, null, null)), false);
            assertThat(validator.validate(payload(result(0, "HDL_C", 160, "EQ", "mg/dL")), context).accepted()).isFalse();
            assertThat(validator.validate(payload(fields("kind", "UNAVAILABLE", "index", 0, "canonicalCode", "HDL_C", "reason", "COMPARATOR_UNAVAILABLE")), context).accepted()).isTrue();
        }
        var missing = context(List.of(row("HDL_C", null, "EQ", null, null, null, null)), false);
        assertThat(validator.validate(payload(result(0, "HDL_C", 0, "EQ", "mg/dL")), missing).accepted()).isFalse();
        assertThat(validator.validate(payload(fields("kind", "UNAVAILABLE", "index", 0, "canonicalCode", "HDL_C", "reason", "MISSING_VALUE")), missing).accepted()).isTrue();
        var unavailable = new Measurement("R1", "HDL_C", "HDL", "LIPID", 160.0, "EQ", "mg/dL", null, null, null, null, null, "UNAVAILABLE");
        assertThat(validator.validate(payload(result(0, "HDL_C", 160, "EQ", "mg/dL")), context(List.of(unavailable), false)).accepted()).isFalse();
    }

    @Test
    void storedFlagsAndMissingFlagsRequireExactControlledReportClaims() throws Exception {
        for (String flag : Arrays.asList("LOW", "NORMAL", "HIGH", null)) {
            var context = context(List.of(row("HDL_C", 160.0, "EQ", flag, null, null, null)), false);
            assertThat(validator.validate(payload(fields("kind", "FLAG", "index", 0, "canonicalCode", "HDL_C", "flag", flag)), context).accepted()).isTrue();
            for (String other : List.of("LOW", "NORMAL", "HIGH")) assertThat(validator.validate(payload(fields("kind", "FLAG",
                    "index", 0, "canonicalCode", "HDL_C", "flag", other)), context).accepted()).isEqualTo(other.equals(flag));
        }
        var low = context(List.of(row("HDL_C", 160.0, "EQ", "LOW", null, null, null)), true);
        assertThat(validator.validate(payload(fields("kind", "FLAG", "index", 0, "canonicalCode", "HDL_C", "flag", "منخفض")), low).accepted()).isTrue();
    }

    @Test
    void educationNumbersAreReferenceQuotesNeverExpectedPersonalValues() throws Exception {
        var context = context(List.of(row("HDL_C", 160.0, "EQ", null, null, null, null)), false);
        var reference = new MayoEvidence("M1", "STANDARD", "v1", "HDL", "Reference", 1, 1, 1, "A general reference may mention 200 mg/dL.");
        context = withEducation(context, List.of(reference));
        String json = mapper.writeValueAsString(fields("claims", List.of(), "education", List.of(fields("label", "M1", "quote", reference.text()))));
        assertThat(validator.validate(json, context).educationQuotes()).containsExactly(reference.text());
        assertThat(validator.validate(json.replace("200", "160"), context).accepted()).isFalse();
        assertThat(validator.validate(json.replace("M1", "M2"), context).accepted()).isFalse();
        var ar = context(List.of(row("HDL_C", 160.0, "EQ", null, null, null, null)), true);
        assertThat(validator.validate(json, withEducation(ar, List.of(reference))).accepted()).isTrue();
        var arabic = new MayoEvidence("M1", "STANDARD", "v1", "HDL", "Reference", 1, 1, 1, "قد تذكر المعلومات المرجعية العامة قيمة ٢٠٠ ملغ/دل.");
        String arabicJson = mapper.writeValueAsString(fields("claims", List.of(), "education", List.of(fields("label", "M1", "quote", arabic.text()))));
        assertThat(validator.validate(arabicJson, withEducation(ar, List.of(arabic))).accepted()).isTrue();
    }

    @Test
    void unknownFreeTextDuplicateKeysAndTrailingContentCannotBypassContract() throws Exception {
        var context = context(List.of(row("HDL_C", 160.0, "EQ", null, null, null, null)), false);
        for (String output : List.of("Your HDL is 160.", "Your HDL is one hundred sixty.",
                "{\"claims\":[],\"education\":[],\"narrative\":\"Your potassium is 4\"}",
                "{\"claims\":[],\"claims\":[],\"education\":[]}", "{\"claims\":[],\"education\":[]} {}",
                "[]", "null")) {
            assertThat(validator.validate(output, context).accepted()).as(output).isFalse();
        }
    }

    @Test
    void rawAndSingleFencedJsonAcceptTheSameVerifiedClaimsAndArabicExplanation() throws Exception {
        var context = context(List.of(row("HDL_C", 50.0, "EQ", "NORMAL", "RANGE", 40.0, 60.0)), true);
        String explanation = "يساعد HDL على إعادة الكوليسترول إلى الكبد. نتيجتك ضمن المرجع المحفوظ في التقرير.";
        String json = mapper.writeValueAsString(fields("claims", List.of(
                result(0, "HDL_C", 50, "EQ", "mg/dL"), reference("RANGE", 40, 60),
                fields("kind", "FLAG", "index", 0, "canonicalCode", "HDL_C", "flag", "NORMAL")),
                "education", List.of(), "explanation", explanation));
        for (String output : representations(json)) {
            var decision = validator.validate(output, context);
            assertThat(decision.accepted()).isTrue();
            assertThat(decision.explanation()).isEqualTo(explanation);
            assertThat(decision.educationQuotes()).isEmpty();
        }
    }

    @Test
    void malformedFencesProseAndMultipleBlocksRemainRejected() {
        var context = context(List.of(row("HDL_C", 50.0, "EQ", "NORMAL", "RANGE", 40.0, 60.0)), true);
        String json = "{\"claims\":[],\"education\":[]}";
        String fenced = "```json\n" + json + "\n```";
        for (String output : List.of(
                "```json\n" + json, json + "\n```", "```json\n" + json + "\n``",
                "````json\n" + json + "\n````", "```javascript\n" + json + "\n```",
                "```json " + json + "```", "```json\n" + json + "```",
                "Here is the answer:\n" + fenced, fenced + "\nAdditional text.",
                "Here is the answer: " + json, json + " Additional text.",
                fenced + "\n" + fenced, "```json\n" + fenced + "\n```")) {
            assertThat(validator.validate(output, context).accepted()).isFalse();
        }
    }

    @Test
    void fencingDoesNotRelaxJsonSchemaOrStructuredNumericValidation() throws Exception {
        var context = context(List.of(row("HDL_C", 50.0, "EQ", "NORMAL", "RANGE", 40.0, 60.0)), true);
        var invalid = new ArrayList<>(List.of(
                "{\"claims\":[],\"education\":", "[]", "null",
                "{\"claims\":[],\"claims\":[],\"education\":[]}",
                "{\"claims\":[],\"education\":[]} {}",
                "{\"claims\":[],\"education\":[],\"narrative\":\"unexpected\"}"));
        for (var claim : List.of(result(0, "HDL_C", 51, "EQ", "mg/dL"),
                result(0, "HDL_C", 50, "LT", "mg/dL"), result(0, "HDL_C", 50, "EQ", "g/L"),
                reference("RANGE", 40, 61),
                fields("kind", "FLAG", "index", 0, "canonicalCode", "HDL_C", "flag", "LOW"))) {
            invalid.add(payload(claim));
        }
        for (String json : invalid) for (String output : representations(json)) {
            assertThat(validator.validate(output, context).accepted()).isFalse();
        }
    }

    private List<String> representations(String json) {
        return List.of(json, " \n" + json + "\t ", " \n```json\n" + json + "\n```\t ",
                "```\n" + json + "\n```", "```json \t\r\n\r\n" + json + "\r\n\r\n \t```\r\n",
                "```\r\n" + json + "\r\n```");
    }

    @Test
    void boundedNarrativeDoesNotRelaxStructuredClaimValidation() throws Exception {
        var context = context(List.of(row("HDL_C", 160.0, "LT", "LOW", "RANGE", 40.0, 60.0)), false);
        String explanation = "HDL helps carry cholesterol back to the liver. The stored finding deserves discussion in clinical context.";
        var envelope = fields("claims", List.of(result(0, "HDL_C", 160, "LT", "mg/dL")),
                "education", List.of(), "explanation", explanation);
        assertThat(validator.validate(mapper.writeValueAsString(envelope), context).explanation()).isEqualTo(explanation);
        for (var bad : List.of(result(0, "HDL_C", 161, "LT", "mg/dL"), result(0, "HDL_C", 160, "LTE", "mg/dL"),
                result(0, "LDL_C", 160, "LT", "mg/dL"),
                fields("kind", "FLAG", "index", 0, "canonicalCode", "HDL_C", "flag", "NORMAL"))) {
            envelope.put("claims", List.of(bad));
            assertThat(validator.validate(mapper.writeValueAsString(envelope), context).accepted()).isFalse();
        }
    }

    @Test
    void narrativeHasExplicitSizeAndSyntaxBoundsWithoutRequiringSourceQuotation() throws Exception {
        var context = context(List.of(row("HDL_C", 160.0, "EQ", null, null, null, null)), true);
        var envelope = fields("claims", List.of(), "education", List.of(), "explanation", "ا".repeat(3000));
        assertThat(validator.validate(mapper.writeValueAsString(envelope), context).accepted()).isTrue();
        for (Object bad : Arrays.asList("ا".repeat(8001), null, 42, List.of("explanation"),
                "{{measurement:0}}")) {
            envelope.put("explanation", bad);
            assertThat(validator.validate(mapper.writeValueAsString(envelope), context).accepted()).as("%s", bad).isFalse();
        }
        envelope.put("explanation", "يساعد HDL في نقل الكوليسترول إلى الكبد. ناقش النتيجة مع الطبيب ضمن سياق حالتك.");
        assertThat(validator.validate(mapper.writeValueAsString(envelope), context).accepted()).isTrue();
    }

    @Test
    void processedFactClaimsUseOnlyCurrentAuthorizedFacts() throws Exception {
        var base = context(List.of(), false);
        var context = new ResponseContext(base.purpose(), base.language(), base.question(), List.of(),
                List.of(new Fact("R1", "weightKg", "65.5", "USER_PROVIDED_PROFILE")), List.of(), base.coverage(), base.guidance());
        var claim = fields("kind", "FACT", "index", 0, "field", "weightKg", "value", "٦٥٫٥", "unit", "كغ");
        assertThat(validator.validate(payload(claim), context).accepted()).isTrue();
        claim.put("value", 70);
        assertThat(validator.validate(payload(claim), context).accepted()).isFalse();
        assertThat(validator.validate(payload(claim), base).accepted()).isFalse();
    }

    private Map<String, Object> result(int index, String code, Object value, String comparator, String unit) {
        return fields("kind", "RESULT", "index", index, "canonicalCode", code, "value", value, "comparator", comparator, "unit", unit);
    }
    private Map<String, Object> reference(String rule, Object min, Object max) {
        return fields("kind", "REFERENCE", "index", 0, "canonicalCode", "HDL_C", "rule", rule, "minimum", min, "maximum", max, "unit", "mg/dL");
    }
    @SafeVarargs private final String payload(Map<String, Object>... claims) throws Exception {
        return mapper.writeValueAsString(fields("claims", List.of(claims), "education", List.of()));
    }
    private Map<String, Object> fields(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }
    private Measurement row(String code, Double value, String comparator, String flag, String rule, Double min, Double max) {
        return new Measurement("R1", code, code, "LIPID", value, comparator, "mg/dL", rule, min, max, flag, null, "AVAILABLE");
    }
    private ResponseContext context(List<Measurement> rows, boolean arabic) {
        return new ResponseContext(Purpose.PERSONAL_INTERPRETATION, new Language(arabic ? AnswerLanguage.AR : AnswerLanguage.EN, false),
                new Question("Untrusted claimed value 999", List.of("HDL_C"), null, "INTERPRETATION", true), rows, List.of(), List.of(),
                new Coverage("QUESTION", rows.size(), rows.size(), true, null), new Guidance("DIRECT", "CONCISE", List.of()));
    }
    private ResponseContext withEducation(ResponseContext c, List<MayoEvidence> education) {
        return new ResponseContext(c.purpose(), c.language(), c.question(), c.measurements(), c.processedFacts(), education, c.coverage(), c.guidance());
    }
}
