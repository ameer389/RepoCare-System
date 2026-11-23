package com.repocare.backend.ai.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import com.repocare.backend.ai.response.ResponseContextSerializer;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static com.repocare.backend.ai.chat.PersonalMedicalNumericValidator.Rejection.*;

class StructuredClaimIndexDriftTests {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PersonalMedicalNumericValidator validator = new PersonalMedicalNumericValidator();

    @Test
    void fictionalCbcNineteenClaimsResolveOnlyThreeWbcIndicesWithoutMutation() throws Exception {
        for (AnswerLanguage language : AnswerLanguage.values()) {
            var context = context(rows(), language);
            String before = new ResponseContextSerializer(mapper).serialize(context);
            var claims = mapper.createArrayNode();
            for (int i = 0; i < 3; i++) claims.add(result(i, context.measurements().get(i)));
            for (int i = 0; i < 6; i++) claims.add(flag(i, context.measurements().get(i)));
            var wbc = context.measurements().get(6);
            claims.add(result(3, wbc)).add(reference(3, wbc)).add(flag(3, wbc));
            for (int i = 0; i < 7; i++) claims.add(reference(i, context.measurements().get(i)));
            assertThat(claims.size()).isEqualTo(19);
            assertThat(context.measurements().get(3).canonicalCode()).isEqualTo("MCV");
            var root = mapper.createObjectNode().set("claims", claims);
            ((ObjectNode) root).put("explanation", language == AnswerLanguage.AR
                    ? "تُقرأ النتائج ضمن السياق السريري." : "Results are interpreted in clinical context.");
            String generated = mapper.writeValueAsString(root);
            for (String output : List.of(generated, "```json\n" + generated + "\n```"))
                assertThat(validator.validate(output, context).rejection()).isEqualTo(NONE);
            assertThat(mapper.writeValueAsString(root)).isEqualTo(generated);
            assertThat(new ResponseContextSerializer(mapper).serialize(context)).isEqualTo(before);
            for (int position : List.of(9, 10, 11)) {
                assertThat(claims.get(position).path("index").intValue()).isEqualTo(3);
                assertThat(validator.validate(payload((ObjectNode) claims.get(position)), context).rejection()).isEqualTo(NONE);
                var correct = ((ObjectNode) claims.get(position)).deepCopy().put("index", 6);
                assertThat(validator.validate(payload(correct), context).rejection()).isEqualTo(NONE);
            }
            ((ObjectNode) claims.get(9)).put("value", 999);
            assertThat(validator.validate(mapper.writeValueAsString(root), context).rejection()).isEqualTo(STRUCTURED_CLAIM);
        }
    }

    @Test
    void resolvedIdentityNeverRelaxesMedicalFieldsOrTypes() throws Exception {
        var context = context(rows(), AnswerLanguage.EN);
        var wbc = rows().get(6);
        var invalid = List.of(result(3, wbc).put("value", 999), result(3, wbc).put("comparator", "LT"),
                result(3, wbc).put("unit", "mg/dL"), result(3, wbc).put("value", true),
                result(3, wbc).put("extra", "unsupported"), reference(3, wbc).put("rule", "LT"),
                reference(3, wbc).put("minimum", 0), reference(3, wbc).put("maximum", 99),
                reference(3, wbc).putNull("minimum"), reference(3, wbc).putNull("maximum"),
                reference(3, wbc).put("unit", "g/L"), flag(3, wbc).put("flag", "HIGH"),
                flag(3, wbc).putNull("flag"), flag(3, wbc).put("flag", false));
        for (var claim : invalid) reject(claim, context);
        var noFlag = new ArrayList<>(rows());
        noFlag.set(6, measurement("WBC", 7.0, "EQ", null, "AVAILABLE"));
        reject(flag(3, wbc), context(noFlag, AnswerLanguage.EN));
        assertThat(validator.validate(payload(flag(3, wbc).putNull("flag")), context(noFlag, AnswerLanguage.EN))
                .rejection()).isEqualTo(NONE);
    }

    @Test
    void missingUnknownAmbiguousCodesAndInvalidIndicesCannotBeRepaired() throws Exception {
        var context = context(rows(), AnswerLanguage.EN);
        var valid = result(3, rows().get(6));
        for (String code : List.of("UNKNOWN", "wbc", " WBC", "")) reject(valid.deepCopy().put("canonicalCode", code), context);
        reject(valid.deepCopy().putNull("canonicalCode"), context);
        reject(valid.deepCopy().put("canonicalCode", 6), context);
        var missing = valid.deepCopy();
        missing.remove("canonicalCode");
        reject(missing, context);
        for (int index : List.of(-1, 7, Integer.MAX_VALUE)) reject(valid.deepCopy().put("index", index), context);
        reject(valid.deepCopy().put("index", 3.0), context);
        reject(valid.deepCopy().put("index", "3"), context);
        reject(valid.deepCopy().put("index", Long.MAX_VALUE), context);
        reject(valid.deepCopy().putNull("index"), context);
        missing = valid.deepCopy();
        missing.remove("index");
        reject(missing, context);
        var duplicates = new ArrayList<>(rows());
        duplicates.add(rows().get(6));
        reject(valid, context(duplicates, AnswerLanguage.EN));
        duplicates.set(7, measurement("WBC", 8.0, "EQ", "HIGH", "AVAILABLE"));
        reject(valid, context(duplicates, AnswerLanguage.EN));
    }

    @Test
    void unavailableMeasurementsRequireTheirExactExistingReason() throws Exception {
        for (var unavailable : List.of(measurement("WBC", null, "EQ", null, "MISSING_VALUE"),
                measurement("WBC", 7.0, null, null, "COMPARATOR_UNAVAILABLE"),
                measurement("WBC", 7.0, "EQ", null, "UNAVAILABLE"))) {
            var rows = new ArrayList<>(rows());
            rows.set(6, unavailable);
            var context = context(rows, AnswerLanguage.EN);
            reject(result(3, rows().get(6)), context);
            var claim = mapper.createObjectNode().put("kind", "UNAVAILABLE").put("index", 3)
                    .put("canonicalCode", "WBC").put("reason", "INCORRECT_REASON");
            reject(claim, context);
            if (!"UNAVAILABLE".equals(unavailable.availability())) {
                claim.put("reason", unavailable.availability());
                assertThat(validator.validate(payload(claim), context).rejection()).isEqualTo(NONE);
                claim.put("reason", "MISSING_VALUE".equals(unavailable.availability())
                        ? "COMPARATOR_UNAVAILABLE" : "MISSING_VALUE");
                reject(claim, context);
            }
        }
    }

    @Test
    void factIndicesAreNeverResolvedByIdentity() throws Exception {
        var c = context(rows(), AnswerLanguage.EN);
        c = new ResponseContext(c.purpose(), c.language(), c.question(), c.measurements(),
                List.of(new Fact("R1", "age", "30", "PROFILE"), new Fact("R1", "weightKg", "65", "PROFILE")),
                c.mayoEvidence(), c.coverage(), c.guidance());
        var claim = mapper.createObjectNode().put("kind", "FACT").put("index", 0).put("field", "weightKg")
                .put("value", 65).put("unit", "kg");
        reject(claim, c);
        assertThat(validator.validate(payload(claim.put("index", 1)), c).rejection()).isEqualTo(NONE);
        reject(claim.put("index", 2), c);
    }

    @Test
    void repairedClaimsStillHonorEnvelopeNarrativeEducationAndOutputGuards() throws Exception {
        var c = context(rows(), AnswerLanguage.EN);
        ObjectNode root = (ObjectNode) mapper.readTree(payload(result(3, rows().get(6))));
        assertThat(validator.validate(root.deepCopy().put("explanation", 42).toString(), c).rejection()).isEqualTo(NARRATIVE_TYPE);
        assertThat(validator.validate(root.deepCopy().put("explanation", "{{placeholder}}").toString(), c).rejection()).isEqualTo(NARRATIVE_PLACEHOLDER);
        assertThat(validator.validate(root.deepCopy().put("extra", true).toString(), c).rejection()).isEqualTo(SCHEMA);
        assertThat(validator.validate(root.deepCopy().put("explanation", "x".repeat(AiChatSafetyPolicy.MAX_PREPARED_PERSONAL_ENVELOPE_CHARACTERS + 1)).toString(), c).rejection()).isEqualTo(OUTPUT_LIMIT);
        var education = root.deepCopy();
        education.putArray("education").addObject().put("label", "M1").put("quote", "Invented source.");
        assertThat(validator.validate(education.toString(), c).rejection()).isEqualTo(EDUCATION_SOURCE);
        education.putArray("education").addObject().put("label", "M1");
        assertThat(validator.validate(education.toString(), c).rejection()).isEqualTo(EDUCATION_SCHEMA);
    }

    private void reject(ObjectNode claim, ResponseContext context) throws Exception {
        assertThat(validator.validate(payload(claim), context).rejection()).isEqualTo(STRUCTURED_CLAIM);
    }
    private String payload(ObjectNode claim) throws Exception {
        var root = mapper.createObjectNode().put("explanation", "Results need clinical context.");
        root.putArray("claims").add(claim);
        return mapper.writeValueAsString(root);
    }
    private ObjectNode result(int index, Measurement m) {
        return mapper.createObjectNode().put("kind", "RESULT").put("index", index).put("canonicalCode", m.canonicalCode())
                .put("value", m.value()).put("comparator", m.valueComparator()).put("unit", m.unit());
    }
    private ObjectNode reference(int index, Measurement m) {
        return mapper.createObjectNode().put("kind", "REFERENCE").put("index", index).put("canonicalCode", m.canonicalCode())
                .put("rule", m.referenceRule()).put("minimum", m.referenceMin()).put("maximum", m.referenceMax()).put("unit", m.unit());
    }
    private ObjectNode flag(int index, Measurement m) {
        return mapper.createObjectNode().put("kind", "FLAG").put("index", index).put("canonicalCode", m.canonicalCode()).put("flag", m.storedFlag());
    }
    private Measurement measurement(String code, Double value, String comparator, String flag, String availability) {
        return new Measurement("R1", code, code, "CBC", value, comparator, "10^9/L", "RANGE", 4.0, 11.0,
                flag, null, availability);
    }
    private List<Measurement> rows() {
        // Fictional regression data; only the MCV/WBC positions model the observed failure.
        return List.of(measurement("HGB", 7.0, "EQ", "NORMAL", "AVAILABLE"),
                measurement("RBC", 7.0, "EQ", "NORMAL", "AVAILABLE"), measurement("HCT", 7.0, "EQ", "NORMAL", "AVAILABLE"),
                measurement("MCV", 7.0, "EQ", "NORMAL", "AVAILABLE"), measurement("MCH", 7.0, "EQ", "NORMAL", "AVAILABLE"),
                measurement("MCHC", 7.0, "EQ", "NORMAL", "AVAILABLE"), measurement("WBC", 7.0, "EQ", "NORMAL", "AVAILABLE"));
    }
    private ResponseContext context(List<Measurement> rows, AnswerLanguage language) {
        return new ResponseContext(Purpose.FULL_REPORT_SUMMARY, new Language(language, false),
                new Question("Explain this fictional report", List.of(), null, "EXPLANATION", true), rows, List.of(), List.of(),
                new Coverage("FULL_REPORT", rows.size(), rows.size(), true, null), new Guidance("DIRECT", "REPORT_OVERVIEW", List.of()));
    }
}
