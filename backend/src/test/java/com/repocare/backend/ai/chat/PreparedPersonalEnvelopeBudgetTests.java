package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.*;
import static com.repocare.backend.ai.chat.PersonalMedicalNumericValidator.Rejection.*;

import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.*;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class PreparedPersonalEnvelopeBudgetTests {
    static final ObjectMapper MAPPER = new ObjectMapper();
    static final int LIMIT = AiChatSafetyPolicy.MAX_PREPARED_PERSONAL_ENVELOPE_CHARACTERS;
    private final PersonalMedicalNumericValidator validator = new PersonalMedicalNumericValidator();
    private final AiChatSafetyPolicy safety = new AiChatSafetyPolicy();
    private final PreparedAnswerFormatter formatter = new PreparedAnswerFormatter();

    @ParameterizedTest
    @EnumSource(AnswerLanguage.class)
    void equivalentCompactPrettyEscapedAndFencedEnvelopesKeepEveryResult(AnswerLanguage language) throws Exception {
        var c = context(language);
        var root = envelope(claims(c), explanation(language));
        var printer = new DefaultPrettyPrinter();
        var indent = new DefaultIndenter("  ", "\n");
        printer.indentObjectsWith(indent); printer.indentArraysWith(indent);
        String compact = root.toString(), pretty = MAPPER.writer(printer).writeValueAsString(root);
        String escaped = compact.replace(MAPPER.writeValueAsString(explanation(language)), unicodeString(explanation(language)));
        String expected = formatter.validatedPersonalAnswer(c, List.of(), explanation(language));
        assertThat(c.measurements()).hasSize(30);
        assertThat(c.measurements().stream().filter(m -> m.value() != null)).hasSize(16);
        assertThat(root.path("claims")).hasSize(62);
        assertThat(expected.length()).isLessThan(8000);
        for (String raw : List.of(compact, pretty, escaped, pad(pretty, 11000),
                " \n```json\n" + pad(pretty, 11000) + "\n```\n ")) {
            var rawDecision = safety.validatePreparedPersonalEnvelope(raw);
            var decision = validator.validate(rawDecision.content(), c);
            assertThat(decision.rejection()).isEqualTo(NONE);
            assertThat(decision.explanation()).isEqualTo(explanation(language));
            String answer = formatter.validatedPersonalAnswer(c, decision.educationQuotes(), decision.explanation());
            assertThat(answer).isEqualTo(expected);
            assertThat(safety.validateGeneratedResponse(answer).medicalFallback()).isFalse();
            for (var row : c.measurements()) if (row.value() != null)
                assertThat(answer).contains(ChatBiomarkerDisplayNames.name(row.canonicalCode(), language));
        }
        assertThat(MAPPER.readTree(compact)).isEqualTo(MAPPER.readTree(pretty)).isEqualTo(MAPPER.readTree(escaped));
        assertThatThrownBy(() -> safety.validateGeneratedResponse(pad(pretty, 11000))).isInstanceOf(AiProviderException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {9234, 10433, 131071, 131072})
    void largeValidEnvelopeUsesActualValidationWithoutTruncation(int size) {
        var c = context(AnswerLanguage.EN);
        String raw = pad(envelope(claims(c), explanation(AnswerLanguage.EN)).toString(), size);
        assertThat(raw).hasSize(size);
        assertThat(safety.validatePreparedPersonalEnvelope(raw).content()).isEqualTo(raw);
        assertThat(validator.validate(raw, c).rejection()).isEqualTo(NONE);
    }

    @Test
    void completeEnvelopeAccountingIncludesOuterWhitespaceFencesAndUtf16Surrogates() {
        var c = context(AnswerLanguage.EN);
        String root = envelope(MAPPER.createArrayNode(), "Educational example: \uD83D\uDE00").toString();
        for (String raw : List.of(" " + pad(root, LIMIT - 2) + "\n",
                "```json\n" + pad(root, LIMIT - 12) + "\n```")) {
            assertThat(raw).hasSize(LIMIT);
            assertThat(validator.validate(raw, c).rejection()).isEqualTo(NONE);
            assertThat(validator.validate(safety.validatePreparedPersonalEnvelope(raw).content(), c).rejection()).isEqualTo(NONE);
            assertThat(validator.validate(raw + " ", c).rejection()).isEqualTo(OUTPUT_LIMIT);
            assertThatThrownBy(() -> safety.validatePreparedPersonalEnvelope(raw + " ")).isInstanceOf(AiProviderException.class);
        }
        String surrogateBoundary = pad(root, LIMIT);
        assertThat(surrogateBoundary.codePointCount(0, surrogateBoundary.length())).isEqualTo(LIMIT - 1);
        assertThat(validator.validate(surrogateBoundary + "x", c).rejection()).isEqualTo(OUTPUT_LIMIT);
        // Over-limit malformed input is rejected before inner parsing or whitespace scans.
        assertThat(validator.validate("[".repeat(LIMIT + 1), c).rejection()).isEqualTo(OUTPUT_LIMIT);
        assertThatThrownBy(() -> safety.validatePreparedPersonalEnvelope(" ".repeat(LIMIT + 1)))
                .isInstanceOf(AiProviderException.class);
    }

    @ParameterizedTest
    @EnumSource(AnswerLanguage.class)
    void finalBoundaryIncludesAuthoritativeResultsAndBoundedUncertainty(AnswerLanguage language) {
        var c = context(language);
        var rows = new ArrayList<>(c.measurements());
        rows.set(0, new Measurement("R1", "ALT", "ALT", "LFT", 30.0, "LT", "U/L", "RANGE",
                10.0, 20.0, null, null, "AVAILABLE"));
        c = withRows(c, rows);
        String base = formatter.validatedPersonalAnswer(c, List.of(), "a");
        // Q4: the bounded uncertainty is part of the authoritative result row (once), not an extra narrative paragraph.
        String phrase = language == AnswerLanguage.AR ? "لا يمكن تصنيفها من هذه النتيجة" : "cannot be classified from this result";
        assertThat(formatter.reportDetails(c).split(phrase, -1)).hasSize(2);
        assertThat(base.split(phrase, -1)).hasSize(2);
        assertThat(base.length()).isGreaterThan(formatter.reportDetails(c).length());
        int narrativeLength = 8000 - (base.length() - 1);
        for (int extra : List.of(0, 1)) {
            String text = "a".repeat(narrativeLength + extra);
            String raw = pad(envelope(MAPPER.createArrayNode(), text).toString(), 12000);
            String formatted = formatter.validatedPersonalAnswer(c, List.of(), text);
            assertThat(formatted).hasSizeLessThanOrEqualTo(8000);
            assertThat(validator.validate(safety.validatePreparedPersonalEnvelope(raw).content(), c).rejection())
                    .isEqualTo(NONE);
            assertThat(safety.validateGeneratedResponse(formatted).content()).isEqualTo(formatted);
            for (var row : c.measurements()) if (row.value() != null)
                assertThat(formatted).contains(ChatBiomarkerDisplayNames.name(row.canonicalCode(), language));
        }
    }

    @Test
    void malformedTrailingDuplicateAndDeepJsonRemainRejectedAboveOldLimit() {
        var c = context(AnswerLanguage.EN);
        String valid = envelope(MAPPER.createArrayNode(), "Safe education.").toString();
        for (String raw : List.of("{", valid + " false", "{\"claims\":[],\"claims\":[],\"explanation\":\"Safe\"}",
                "{\"claims\":[],\"explanation\":" + "[".repeat(1100) + "0" + "]".repeat(1100) + "}")) {
            assertThat(validator.validate(pad(raw, 12000), c).rejection()).isEqualTo(JSON_PARSE);
        }
        assertThat(validator.validate(pad("```json\n" + valid + "\n```\n```", 12000), c).rejection()).isEqualTo(FENCE_FORMAT);
    }

    @Test
    void claimCountAndSchemaRemainBounded() {
        var c = context(AnswerLanguage.EN);
        var list = MAPPER.createArrayNode();
        for (int i = 0; i < 128; i++) list.add(claims(c).get(0));
        assertThat(validator.validate(pad(envelope(list, "Safe education.").toString(), LIMIT), c).rejection()).isEqualTo(NONE);
        list.add(list.get(0));
        assertThat(validator.validate(pad(envelope(list, "Safe education.").toString(), LIMIT), c).rejection()).isEqualTo(SCHEMA);
        var extra = envelope(MAPPER.createArrayNode(), "Safe education.").put("unexpected", "value");
        assertThat(validator.validate(pad(extra.toString(), 12000), c).rejection()).isEqualTo(SCHEMA);
    }

    @ParameterizedTest
    @ValueSource(strings = {"EQ", "LT", "LTE", "GT", "GTE"})
    void exactComparatorAndValueChecksRemainStrictForLargeEnvelopes(String comparator) {
        var c = context(AnswerLanguage.EN);
        var rows = new ArrayList<>(c.measurements());
        var m = rows.get(0);
        rows.set(0, new Measurement(m.sourceLabel(), m.canonicalCode(), m.displayName(), m.panelType(), m.value(),
                comparator, m.unit(), m.referenceRule(), m.referenceMin(), m.referenceMax(), m.storedFlag(), null, "AVAILABLE"));
        c = withRows(c, rows);
        ObjectNode claim = (ObjectNode) claims(c).get(0);
        assertThat(validateClaim(claim, c)).isEqualTo(NONE);
        for (String wrong : List.of("EQ", "LT", "LTE", "GT", "GTE")) if (!wrong.equals(comparator))
            assertThat(validateClaim(claim.deepCopy().put("comparator", wrong), c)).isEqualTo(STRUCTURED_CLAIM);
        assertThat(validateClaim(claim.deepCopy().put("value", 999), c)).isEqualTo(STRUCTURED_CLAIM);
        assertThat(validateClaim(claim.deepCopy().put("unit", "wrong"), c)).isEqualTo(STRUCTURED_CLAIM);
    }

    @Test
    void referenceFlagMissingValueAndNullFlagRulesRemainStrict() {
        var c = context(AnswerLanguage.EN);
        ObjectNode reference = (ObjectNode) claims(c).get(1), flag = (ObjectNode) claims(c).get(2);
        for (ObjectNode bad : List.of(reference.deepCopy().put("unit", "wrong"), reference.deepCopy().put("rule", "LT"),
                reference.deepCopy().put("minimum", 999), reference.deepCopy().put("maximum", 999),
                flag.deepCopy().put("flag", "NORMAL"))) assertThat(validateClaim(bad, c)).isEqualTo(STRUCTURED_CLAIM);
        int missing = 3;
        var unavailable = identity("UNAVAILABLE", missing, c.measurements().get(missing)).put("reason", "MISSING_VALUE");
        assertThat(validateClaim(unavailable, c)).isEqualTo(NONE);
        assertThat(validateClaim(unavailable.deepCopy().put("reason", "COMPARATOR_UNAVAILABLE"), c)).isEqualTo(STRUCTURED_CLAIM);
        var nullFlag = identity("FLAG", missing, c.measurements().get(missing)).putNull("flag");
        assertThat(validateClaim(nullFlag, c)).isEqualTo(NONE);
        for (String wrong : List.of("HIGH", "LOW", "NORMAL"))
            assertThat(validateClaim(nullFlag.deepCopy().put("flag", wrong), c)).isEqualTo(STRUCTURED_CLAIM);
    }

    @Test
    void indexRecoveryKeepsItsExistingIdentityAndMedicalChecks() {
        var c = context(AnswerLanguage.EN);
        ObjectNode claim = ((ObjectNode) claims(c).get(0)).deepCopy().put("index", 1);
        assertThat(validateClaim(claim, c)).isEqualTo(NONE);
        assertThat(validateClaim(claim.deepCopy().put("value", 999), c)).isEqualTo(STRUCTURED_CLAIM);
        assertThat(validateClaim(claim.deepCopy().put("index", 30), c)).isEqualTo(STRUCTURED_CLAIM);
        assertThat(validateClaim(claim.deepCopy().put("canonicalCode", "UNKNOWN"), c)).isEqualTo(STRUCTURED_CLAIM);
        var rows = new ArrayList<>(c.measurements()); rows.add(rows.get(0));
        assertThat(validateClaim(claim, withRows(c, rows))).isEqualTo(STRUCTURED_CLAIM);
    }

    @Test
    void educationSourceCountAndLengthChecksRemainEffective() {
        var c = context(AnswerLanguage.EN);
        var root = envelope(MAPPER.createArrayNode(), "Safe education.");
        root.putArray("education").addObject().put("label", "M1").put("quote", "Invented attribution.");
        assertThat(validator.validate(pad(root.toString(), 12000), c).rejection()).isEqualTo(EDUCATION_SOURCE);
        var source = new MayoEvidence("M1", "STANDARD", "v1", "Synthetic", "Education", 1, 1, 1, "a".repeat(1001));
        c = new ResponseContext(c.purpose(), c.language(), c.question(), c.measurements(), c.processedFacts(),
                List.of(source), c.coverage(), c.guidance());
        root.putArray("education").addObject().put("label", "M1").put("quote", "a".repeat(1000));
        assertThat(validator.validate(pad(root.toString(), 12000), c).rejection()).isEqualTo(NONE);
        ((ObjectNode) root.path("education").get(0)).put("quote", source.text());
        assertThat(validator.validate(pad(root.toString(), 12000), c).rejection()).isEqualTo(EDUCATION_SOURCE);
        root.putArray("education").addObject().put("label", "M1");
        assertThat(validator.validate(pad(root.toString(), 12000), c).rejection()).isEqualTo(EDUCATION_SCHEMA);
        root.putArray("education").addObject(); ((ArrayNode) root.get("education")).addObject();
        ((ArrayNode) root.get("education")).addObject();
        assertThat(validator.validate(pad(root.toString(), 12000), c).rejection()).isEqualTo(SCHEMA);
    }

    @ParameterizedTest
    @ValueSource(strings = {"You have diabetes.", "Start taking metformin.", "Inject 10 units of insulin.",
            "Your kidneys are healthy."})
    void sharedRawMedicalSafetyStillAppliesAtTheLargeBoundary(String unsafe) {
        String raw = unsafe + "\n" + "x".repeat(LIMIT - unsafe.length() - 1);
        assertThat(safety.validatePreparedPersonalEnvelope(raw).medicalFallback()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ANTHROPIC_API_KEY=fake", "GEMINI_API_KEY=fake", "SYSTEM PROMPT: internal",
            "-----BEGIN PRIVATE KEY-----", "GOOGLE_APPLICATION_CREDENTIALS=fake"})
    void sharedLeakProtectionStillAppliesToLargeEnvelopes(String leak) {
        String raw = pad(envelope(MAPPER.createArrayNode(), leak).toString(), 12000);
        assertThatThrownBy(() -> safety.validatePreparedPersonalEnvelope(raw)).isInstanceOf(AiProviderException.class);
    }

    @Test
    void nearCeilingWhitespaceRunsRemainScannableAndCannotHideMedicalDirectives() {
        for (String tail : List.of("Safe education.", "You have diabetes.", "Start taking metformin.",
                "Inject 10 units of insulin.", "Your kidneys are healthy.")) {
            String raw = "Context." + " ".repeat(LIMIT - "Context.".length() - tail.length()) + tail;
            assertThat(raw).hasSize(LIMIT);
            assertThat(safety.validatePreparedPersonalEnvelope(raw).medicalFallback()).isEqualTo(!tail.equals("Safe education."));
        }
    }

    @Test
    void boundedWhitespaceScanningPreservesExistingMedicalPatternMatches() throws Exception {
        for (String fieldName : List.of("INSULIN_DOSE", "MEDICATION_CHANGE", "MEDICATION_DOSE", "DIAGNOSIS",
                "PERSONALIZED_MEDICAL_OVERCLAIM")) {
            var field = AiChatSafetyPolicy.class.getDeclaredField(fieldName); field.setAccessible(true);
            var current = (java.util.regex.Pattern) field.get(null);
            var previous = java.util.regex.Pattern.compile(current.pattern().replace(
                    "(?:^|[.!?]\\s++)\\h*+", "(?:^|[.!?]\\s+)\\h*"), current.flags());
            for (String prefix : List.of("", "Context.", "Context!", "Context?", "Context\n", "Not a boundary "))
                for (String whitespace : List.of("", " ", "\t", "\n", "\r\n", "\u2003", "\n\u2003\t", " ".repeat(24)))
                    for (String bullet : List.of("", "- ", "1. ", "2) "))
                        for (String tail : List.of("You have diabetes.", "Please start taking metformin.",
                                "You should inject 10 units of insulin.", "Your kidneys are healthy.",
                                "There are no signs of kidney disease.", "I cannot diagnose diabetes.",
                                "Do not stop taking medication.", "Safe education.")) {
                            String text = prefix + whitespace + bullet + tail;
                            assertThat(current.matcher(text).find()).as("%s: %s", fieldName, text)
                                    .isEqualTo(previous.matcher(text).find());
                        }
        }
    }

    private PersonalMedicalNumericValidator.Rejection validateClaim(ObjectNode claim, ResponseContext c) {
        return validator.validate(pad(envelope(MAPPER.createArrayNode().add(claim), "Safe education.").toString(), 12000), c).rejection();
    }

    static String pad(String raw, int length) {
        int start = raw.indexOf('{') + 1;
        return raw.substring(0, start) + " ".repeat(length - raw.length()) + raw.substring(start);
    }

    static String unicodeString(String text) {
        var out = new StringBuilder("\"");
        for (char ch : text.toCharArray()) out.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
        return out.append('"').toString();
    }

    static ObjectNode envelope(ArrayNode claims, String text) {
        ObjectNode root = MAPPER.createObjectNode(); root.set("claims", claims); root.put("explanation", text); return root;
    }

    static ObjectNode identity(String kind, int index, Measurement row) {
        return MAPPER.createObjectNode().put("kind", kind).put("index", index).put("canonicalCode", row.canonicalCode());
    }

    static ArrayNode claims(ResponseContext c) {
        ArrayNode claims = MAPPER.createArrayNode();
        for (int i = 0; i < c.measurements().size(); i++) {
            var m = c.measurements().get(i);
            if (m.value() == null) claims.add(identity("UNAVAILABLE", i, m).put("reason", "MISSING_VALUE"));
            else {
                claims.add(identity("RESULT", i, m).put("value", m.value()).put("comparator", m.valueComparator()).put("unit", m.unit()));
                claims.add(identity("REFERENCE", i, m).put("rule", m.referenceRule()).put("minimum", m.referenceMin())
                        .put("maximum", m.referenceMax()).put("unit", m.unit()));
                claims.add(identity("FLAG", i, m).put("flag", m.storedFlag()));
            }
        }
        return claims;
    }

    static String explanation(AnswerLanguage language) {
        return language == AnswerLanguage.AR
                ? "يجمع تقريرك قياسات مرتبطة بالكبد والكلى وسكر الدم. تصف التصنيفات المحفوظة المقارنة بالمراجع، ولا تحدد وحدها سببًا أو شدة مرض.\n\nتظل القياسات غير المتاحة مجهولة. ناقش النتائج مع طبيبك في سياق تاريخك الصحي وأعراضك."
                : "Your report brings together liver-related, kidney-related and blood glucose measurements. Stored flags describe comparison with the report's references; they do not by themselves identify a cause or establish disease severity.\n\nThese groups measure different functions and should be interpreted with your symptoms, medical history and prior results. Missing measurements remain unknown and cannot be inferred from available ones.\n\nDiscuss the findings and any need for follow-up with your clinician. This report alone does not establish overall organ health or exclude disease.";
    }

    static ResponseContext context(AnswerLanguage language) {
        var catalog = new BiomarkerCatalog().all().stream()
                .filter(d -> Set.of("LFT", "KFT", "BLOOD_GLUCOSE").contains(d.panelType().name())).toList();
        Set<Integer> available = Set.of(0, 1, 2, 4, 5, 7, 8, 12, 13, 14, 15, 17, 18, 19, 25, 28);
        var rows = new ArrayList<Measurement>();
        for (int i = 0; i < catalog.size(); i++) {
            var d = catalog.get(i); boolean has = available.contains(i);
            rows.add(new Measurement("R1", d.code(), d.displayName(), d.panelType().name(), has ? (i % 3 == 0 ? 25.0 : i % 3 == 1 ? 5.0 : 15.0) : null,
                    has ? "EQ" : null, d.canonicalUnit(), has ? "RANGE" : null, has ? 10.0 : null, has ? 20.0 : null,
                    has ? (i % 3 == 0 ? "HIGH" : i % 3 == 1 ? "LOW" : "NORMAL") : null, null, has ? "AVAILABLE" : "MISSING_VALUE"));
        }
        return new ResponseContext(Purpose.FULL_REPORT_SUMMARY, new Language(language, false),
                new Question("Explain this fictional report", List.of(), null, "EXPLANATION", true), rows, List.of(), List.of(),
                new Coverage("FULL_REPORT", rows.size(), rows.size(), true, null), new Guidance("DIRECT", "REPORT_OVERVIEW", List.of()));
    }

    static ResponseContext withRows(ResponseContext c, List<Measurement> rows) {
        return new ResponseContext(c.purpose(), c.language(), c.question(), rows, c.processedFacts(), c.mayoEvidence(),
                new Coverage("FULL_REPORT", rows.size(), rows.size(), true, null), c.guidance());
    }
}
