package com.repocare.backend.ai.chat;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.repocare.backend.ai.response.ResponseContext;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Strictly validates structured personal claims, with bounded (not semantic) narrative checks.
 * Claim numbers are rendered from context. Natural explanation text is checked by the existing safety policy;
 * structured patient claims remain strictly matched to authorized context.
 * Neither narrative nor general evidence supplies expected patient values.
 */
public final class PersonalMedicalNumericValidator {
    private final ObjectMapper mapper = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private static final Set<String> COMPARATORS = Set.of("EQ", "LT", "LTE", "GT", "GTE");
    private static final Pattern JSON_FENCE = Pattern.compile(
            "\\A```(?:json)?[ \\t]*\\R([\\s\\S]*?)\\R[ \\t]*```\\z");
    private static final Pattern FENCE_LINE = Pattern.compile("(?m)^[ \\t]*```[^\\r\\n]*$");
    private static final Map<String, Set<String>> UNIT_LABELS = Map.of(
            "mg/dL", Set.of("ملغ/دل", "مجم/ديسيلتر"), "mmol/L", Set.of("ملليمول/لتر"),
            "g/dL", Set.of("غ/دل"), "U/L", Set.of("وحدة/لتر"), "kg", Set.of("كغ"), "cm", Set.of("سم"));

    // In-memory diagnostic codes only: no response content, patient identifiers or exception messages.
    public enum Rejection {
        NONE, MISSING_OUTPUT, OUTPUT_LIMIT, INCOMPLETE_COVERAGE, FENCE_FORMAT, JSON_PARSE, SCHEMA,
        STRUCTURED_CLAIM, NARRATIVE_TYPE, NARRATIVE_PLACEHOLDER,
        EDUCATION_SCHEMA, EDUCATION_SOURCE, INVALID_EVIDENCE,
        BOUNDED_VALUE_WITHOUT_COMPARATOR, BOUNDED_UNSTORED_CLASSIFICATION
    }
    /**
     * rule: a stable constant naming the failed check (the rejection, or for a structured claim
     * {@code STRUCTURED_CLAIM_<check>} such as {@code STRUCTURED_CLAIM_REFERENCE_RULE}); safe to log, never content.
     */
    public record Decision(boolean accepted, List<String> educationQuotes, String explanation,
            Rejection rejection, String exceptionClass, String rule) {
        public Decision { educationQuotes = List.copyOf(educationQuotes); }
        public Decision(boolean accepted, List<String> educationQuotes, String explanation, Rejection rejection,
                String exceptionClass) {
            this(accepted, educationQuotes, explanation, rejection, exceptionClass, rejection.name());
        }
    }

    public Decision validate(String generated, ResponseContext context) {
        try {
            if (generated == null) return rejected(Rejection.MISSING_OUTPUT);
            // Match raw safety: count all UTF-16 code units, including whitespace and fences, before parsing.
            if (generated.length() > AiChatSafetyPolicy.MAX_PREPARED_PERSONAL_ENVELOPE_CHARACTERS)
                return rejected(Rejection.OUTPUT_LIMIT);
            if (!context.coverage().complete()) return rejected(Rejection.INCOMPLETE_COVERAGE);
            String json = generated.strip();
            if (json.startsWith("```")) {
                var fence = JSON_FENCE.matcher(json);
                if (!fence.matches()) return rejected(Rejection.FENCE_FORMAT);
                json = fence.group(1).strip();
                // Accept one surrounding fence only, never nested or multiple blocks.
                if (FENCE_LINE.matcher(json).find()) return rejected(Rejection.FENCE_FORMAT);
            }
            JsonNode root = mapper.readTree(json);
            if (root == null || !root.isObject() || !root.has("claims")
                    || !(root.has("education") || root.has("explanation"))) return rejected(Rejection.SCHEMA);
            var keys = root.fieldNames();
            while (keys.hasNext()) if (!Set.of("claims", "education", "explanation").contains(keys.next()))
                return rejected(Rejection.SCHEMA);
            JsonNode educationItems = root.has("education") ? root.get("education") : mapper.createArrayNode();
            if (!root.path("claims").isArray() || !educationItems.isArray()
                    || root.path("claims").size() > 128 || educationItems.size() > 2) return rejected(Rejection.SCHEMA);
            for (JsonNode claim : root.path("claims")) {
                String failure = claimFailure(claim, context);
                if (failure != null) return new Decision(false, List.of(), "", Rejection.STRUCTURED_CLAIM, null,
                        "STRUCTURED_CLAIM_" + failure);
            }
            String explanation = "";
            if (root.has("explanation")) {
                if (!root.get("explanation").isTextual()) return rejected(Rejection.NARRATIVE_TYPE);
                explanation = root.get("explanation").textValue().strip();
                // Numeric prose is not a typed patient claim. Do not infer its meaning from digits
                // or operators; validate claims above and render authoritative facts from context.
                if (explanation.contains("{{") || explanation.contains("}}")
                        || explanation.contains("RepoCare stored facts (selected)")) return rejected(Rejection.NARRATIVE_PLACEHOLDER);
                // Bounded results (< 160, > 60): never a bare bound number, never an unstored classification.
                switch (BoundedResultNarrativeCheck.check(explanation, context)) {
                    case BOUND_WITHOUT_COMPARATOR -> { return rejected(Rejection.BOUNDED_VALUE_WITHOUT_COMPARATOR); }
                    case UNSTORED_CLASSIFICATION -> { return rejected(Rejection.BOUNDED_UNSTORED_CLASSIFICATION); }
                    case ACCEPTED -> { }
                }
            }
            List<String> quotes = new ArrayList<>();
            for (JsonNode education : educationItems) {
                if (!fields(education, "label", "quote") || !education.path("label").isTextual()
                        || !education.path("quote").isTextual()) return rejected(Rejection.EDUCATION_SCHEMA);
                String quote = education.path("quote").textValue();
                String label = education.path("label").textValue();
                if (quote.isBlank() || quote.length() > 1000) return new Decision(false, List.of(), "",
                        Rejection.EDUCATION_SOURCE, null, "EDUCATION_SOURCE_LENGTH");
                if (context.mayoEvidence().stream().noneMatch(e -> e.label().equals(label)))
                    return new Decision(false, List.of(), "", Rejection.EDUCATION_SOURCE, null, "EDUCATION_SOURCE_LABEL");
                // Q9 (live A10/G3): still verbatim, compared after the same Unicode and whitespace normalization on both
                // sides (PDF evidence keeps ligatures, line breaks and typographic quotes that a model's copy drops).
                String verbatim = quoteText(quote);
                if (context.mayoEvidence().stream().noneMatch(e -> e.label().equals(label)
                        && (e.text().contains(quote) || containsVerbatim(e.text(), verbatim))))
                    return new Decision(false, List.of(), "", Rejection.EDUCATION_SOURCE, null, "EDUCATION_SOURCE_QUOTE");
                quotes.add(quote);
            }
            // Reuse the existing final-answer ceiling, including all backend-rendered records.
            // The formatter compacts other rows first, then keeps only complete explanation paragraphs.
            if (new PreparedAnswerFormatter().validatedPersonalAnswer(context, quotes, explanation).length() > 8000)
                return rejected(Rejection.OUTPUT_LIMIT);
            return new Decision(true, quotes, explanation, Rejection.NONE, null);
        } catch (java.io.IOException failure) {
            return new Decision(false, List.of(), "", Rejection.JSON_PARSE, failure.getClass().getSimpleName());
        } catch (IllegalArgumentException failure) {
            return new Decision(false, List.of(), "", Rejection.INVALID_EVIDENCE, failure.getClass().getSimpleName());
        }
    }

    /** Null when the claim matches the authorized context; otherwise the failed check (a constant, never content). */
    private String claimFailure(JsonNode c, ResponseContext context) {
        if (!c.isObject() || !c.path("kind").isTextual() || !c.path("index").isIntegralNumber()
                || !c.path("index").canConvertToInt() || c.path("index").intValue() < 0) return "SHAPE";
        int index = c.path("index").intValue();
        String kind = c.path("kind").textValue();
        if (kind.equals("FACT")) {
            if (!fields(c, "kind", "index", "field", "value", "unit")) return "FACT_SHAPE";
            if (index >= context.processedFacts().size()) return "FACT_INDEX";
            var f = context.processedFacts().get(index);
            String unit = switch (f.field()) { case "weightKg" -> "kg"; case "heightCm" -> "cm"; default -> null; };
            boolean value = Set.of("weightKg", "heightCm", "age", "healthScore").contains(f.field())
                    ? numeric(c.get("value"), new BigDecimal(f.value())) : text(c.get("value"), f.value());
            if (!text(c.get("field"), f.field())) return "FACT_FIELD";
            if (!value) return "FACT_VALUE";
            return unit(c.get("unit"), unit) ? null : "FACT_UNIT";
        }
        if (index >= context.measurements().size()) return "INDEX";
        var m = context.measurements().get(index);
        JsonNode code = c.get("canonicalCode");
        if (code == null || !code.isTextual() || code.textValue().isBlank()) return "CODE";
        if (!text(code, m.canonicalCode())) {
            // Resolve identity only, never values: ambiguous codes cannot repair a wrong index.
            // Keep the claim and context untouched and reuse every strict check below.
            ResponseContext.Measurement resolved = null;
            for (var candidate : context.measurements()) {
                if (!text(code, candidate.canonicalCode())) continue;
                if (resolved != null) return "CODE";
                resolved = candidate;
            }
            if (resolved == null) return "CODE";
            m = resolved;
        }
        boolean comparable = COMPARATORS.contains(m.valueComparator() == null ? "" : m.valueComparator());
        return switch (kind) {
            case "RESULT" -> !fields(c, "kind", "index", "canonicalCode", "value", "comparator", "unit") ? "RESULT_SHAPE"
                    : !"AVAILABLE".equals(m.availability()) || m.value() == null || !comparable ? "RESULT_UNAVAILABLE"
                    : !numeric(c.get("value"), decimal(m.value())) ? "RESULT_VALUE"
                    : !Objects.equals(comparator(c.get("comparator")), m.valueComparator()) ? "RESULT_COMPARATOR"
                    : !unit(c.get("unit"), m.unit()) ? "RESULT_UNIT" : null;
            case "REFERENCE" -> !referenceFields(c, m) ? "REFERENCE_SHAPE"
                    : !referenceRule(c.get("rule"), m.referenceRule()) ? "REFERENCE_RULE"
                    : !numeric(bound(c, "minimum"), decimal(m.referenceMin())) ? "REFERENCE_MINIMUM"
                    : !numeric(bound(c, "maximum"), decimal(m.referenceMax())) ? "REFERENCE_MAXIMUM"
                    : !unit(c.get("unit"), m.unit()) ? "REFERENCE_UNIT" : null;
            case "FLAG" -> !fields(c, "kind", "index", "canonicalCode", "flag") ? "FLAG_SHAPE"
                    : flag(c.get("flag"), m.storedFlag()) ? null : "FLAG_VALUE";
            case "UNAVAILABLE" -> fields(c, "kind", "index", "canonicalCode", "reason")
                    && (m.value() == null || !comparable)
                    && text(c.get("reason"), m.value() == null ? "MISSING_VALUE" : !comparable ? "COMPARATOR_UNAVAILABLE" : null)
                    ? null : "UNAVAILABLE";
            default -> "KIND";
        };
    }

    /**
     * Q9 (live D3): a one-sided reference ("< 130") has no stored minimum; a REFERENCE claim may then omit the
     * "minimum" key (and likewise "maximum" when no maximum is stored). An omitted key means null and is checked as null,
     * so every present number is still matched exactly against the stored record.
     */
    private boolean referenceFields(JsonNode c, ResponseContext.Measurement m) {
        if (fields(c, "kind", "index", "canonicalCode", "rule", "minimum", "maximum", "unit")) return true;
        if (m.referenceMin() == null && !c.has("minimum") && fields(c, "kind", "index", "canonicalCode", "rule", "maximum", "unit"))
            return true;
        return m.referenceMax() == null && !c.has("maximum")
                && fields(c, "kind", "index", "canonicalCode", "rule", "minimum", "unit");
    }

    /** NFKC (ligatures), typographic quotes and dashes to ASCII, every whitespace run to one space. Words are unchanged. */
    static String quoteText(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC)
                .replaceAll("[\\u2018\\u2019\\u201A\\u201B\\u2032]", "'")
                .replaceAll("[\\u201C\\u201D\\u201E\\u201F\\u2033]", "\"")
                .replaceAll("[\\u2010-\\u2015\\u2212]", "-").replace("­", "")
                .replaceAll("\\s+", " ").strip();
    }

    /** The evidence as quoteText, plus the same text with line-break hyphenation joined ("hepato- cytes"). */
    private static boolean containsVerbatim(String evidence, String quote) {
        String text = quoteText(evidence);
        return text.contains(quote) || text.replaceAll("(?<=\\p{L})- (?=\\p{Ll})", "").contains(quote);
    }

    private static JsonNode bound(JsonNode claim, String key) {
        return claim.has(key) ? claim.get(key) : com.fasterxml.jackson.databind.node.NullNode.getInstance();
    }

    private boolean referenceRule(JsonNode node, String expected) {
        if (expected == null) return node != null && node.isNull();
        if ("RANGE".equals(expected)) return node != null && node.isTextual()
                && Set.of("range", "مدى", "نطاق").contains(token(node.textValue()));
        return COMPARATORS.contains(expected) && !expected.equals("EQ") && expected.equals(comparator(node));
    }
    private boolean flag(JsonNode node, String expected) {
        if (expected == null) return node != null && node.isNull();
        if (node == null || !node.isTextual()) return false;
        String actual = switch (token(node.textValue())) {
            case "low", "منخفض" -> "LOW";
            case "normal", "within range", "طبيعي", "ضمن المرجع" -> "NORMAL";
            case "high", "مرتفع" -> "HIGH";
            default -> "";
        };
        return Set.of("LOW", "NORMAL", "HIGH").contains(expected) && actual.equals(expected);
    }
    private String comparator(JsonNode node) {
        if (node == null || !node.isTextual()) return null;
        return switch (token(node.textValue())) {
            case "eq", "=", "exactly", "يساوي" -> "EQ";
            case "lt", "<", "less than", "below", "أقل من", "اقل من" -> "LT";
            case "lte", "<=", "≤", "at most", "or less", "أقل من أو يساوي", "اقل من او يساوي" -> "LTE";
            case "gt", ">", "greater than", "above", "أكبر من", "اكبر من" -> "GT";
            case "gte", ">=", "≥", "at least", "or more", "أكبر من أو يساوي", "اكبر من او يساوي" -> "GTE";
            default -> null;
        };
    }
    private String token(String value) { return Normalizer.normalize(value, Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "); }
    private BigDecimal decimal(Double value) {
        if (value != null && !Double.isFinite(value)) throw new IllegalArgumentException("Invalid evidence.");
        return value == null ? null : BigDecimal.valueOf(value);
    }
    private boolean numeric(JsonNode node, BigDecimal expected) {
        if (node == null) return false;
        if (expected == null) return node.isNull();
        if (!node.isNumber() && !node.isTextual()) return false;
        if (node.isNumber()) return node.decimalValue().compareTo(expected) == 0;
        String raw = node.textValue().strip().replace('\u066b', '.');
        StringBuilder normalized = new StringBuilder();
        raw.codePoints().forEach(cp -> normalized.appendCodePoint(Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER
                ? '0' + Character.digit(cp, 10) : cp));
        String value = normalized.toString();
        return value.matches("-?[0-9]+(?:\\.[0-9]+)?") && new BigDecimal(value).compareTo(expected) == 0;
    }
    private boolean unit(JsonNode node, String expected) {
        if (text(node, expected)) return true;
        return expected != null && node != null && node.isTextual()
                && UNIT_LABELS.getOrDefault(expected, Set.of()).contains(node.textValue());
    }
    private boolean text(JsonNode node, String expected) {
        return node != null && (expected == null ? node.isNull() : node.isTextual() && expected.equals(node.textValue()));
    }
    private boolean fields(JsonNode node, String... names) {
        if (node == null || !node.isObject() || node.size() != names.length) return false;
        return Arrays.stream(names).allMatch(node::has);
    }
    private Decision rejected(Rejection reason) { return new Decision(false, List.of(), "", reason, null); }
}
