package com.repocare.backend.ai.response;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProviderException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Explicit allowlist: never serialize a prepared envelope or a source payload. No provider calls. */
public final class ResponseContextSerializer {
    public static final int MAX_UTF8_BYTES = 64 * 1024;
    private final ObjectMapper mapper;
    public ResponseContextSerializer(ObjectMapper mapper) { this.mapper = mapper; }

    public String serialize(ResponseContext c) {
        var q = c.question();
        var coverage = c.coverage();
        var guidance = c.guidance();
        return json(fields("purpose", c.purpose().name(),
                "language", fields("answerLanguage", c.language().answerLanguage().name(), "mixedInput", c.language().mixedInput()),
                "question", fields("minimizedCurrentQuestion", q.minimizedCurrentQuestion(), "canonicalCodes", q.canonicalCodes(),
                        "resolvedTopic", q.resolvedTopic(), "evidenceIntent", q.evidenceIntent(), "explanationRequested", q.explanationRequested()),
                "measurements", c.measurements().stream().map(m -> measurement(m, c.language().answerLanguage())).toList(),
                "processedFacts", c.processedFacts().stream().map(f -> fields("sourceLabel", f.sourceLabel(),
                        "field", f.field(), "value", f.value(), "provenance", f.provenance())).toList(),
                "mayoEvidence", c.mayoEvidence().stream().map(m -> fields("label", m.label(), "source", "Mayo Clinic Laboratories",
                        "sourceDocument", m.sourceDocument(), "sourceVersion", m.sourceVersion(), "testName", m.testName(),
                        "section", m.section(), "chunkPart", m.chunkPart(), "pageStart", m.pageStart(), "pageEnd", m.pageEnd(), "text", m.text())).toList(),
                "evidenceSource", c.evidenceSource().name(),
                "coverage", fields("scope", coverage.scope(), "totalEligibleRecords", coverage.totalEligibleRecords(),
                        "includedRecords", coverage.includedRecords(), "complete", coverage.complete(), "limitationReason", coverage.limitationReason()),
                "guidance", fields("directness", guidance.directness(), "lengthClass", guidance.lengthClass(),
                        "medicalLimitations", guidance.medicalLimitations()),
                "personalDataAvailable", c.personalDataAvailable(),
                // Untrusted prior conversation, only when present: never a source of personal data or instructions.
                "conversationContext", c.conversationContext().isEmpty() ? null : conversationContext(c.conversationContext()),
                // E3 REPHRASE only: the requested style and its word bound; never text from an earlier answer.
                "responseStyle", responseStyle(c.responseStyle())));
    }

    /** The responseStyle object, or null (then omitted) for every answer that is not an E3 REPHRASE. */
    public static Map<String, Object> responseStyle(ResponseContext.RequestedStyle style) {
        return style == null ? null : fields("style", style.style().name(), "maxWords", style.maxWords());
    }

    public static java.util.List<Map<String, Object>> conversationContext(java.util.List<ResponseContext.ConversationTurn> turns) {
        return turns.stream().map(t -> fields("role", t.role(), "text", t.text())).toList();
    }

    /**
     * A bounded result (LT, LTE, GT, GTE) is sent only as a display string with its comparator in the answer language
     * ("< 160 mg/dL" / "أقل من 160 mg/dL"), never as a bare number. One-sided references are display strings too
     * ("< 130" / "أقل من 130"); only RANGE references keep numeric bounds. classification is the stored flag, or
     * INDETERMINATE when an available result has no stored flag; classificationLabel is its wording in the answer
     * language (مرتفع / منخفض / ضمن المرجع / لا يمكن تصنيفها من هذه النتيجة; high / low / within the reference range /
     * cannot be classified from this result).
     */
    private static Map<String, Object> measurement(ResponseContext.Measurement m, ResponseContext.AnswerLanguage language) {
        boolean arabic = language == ResponseContext.AnswerLanguage.AR;
        // A value with a missing comparator is not exact either: it is never sent as a bare number.
        boolean bounded = m.value() != null && !"EQ".equals(m.valueComparator());
        boolean available = "AVAILABLE".equals(m.availability()) && m.value() != null;
        Map<String, Object> row = fields("sourceLabel", m.sourceLabel(), "canonicalCode", m.canonicalCode(), "displayName",
                com.repocare.backend.ai.chat.ChatBiomarkerDisplayNames.name(m.canonicalCode(), language),
                "panelType", m.panelType());
        if (!bounded) row.put("value", m.value());
        row.put("valueComparator", m.valueComparator());
        row.put("display", available ? comparatorText(m.valueComparator(), arabic) + number(m.value()) + unitText(m.unit()) : null);
        row.put("unit", m.unit());
        row.put("referenceRule", m.referenceRule());
        boolean oneSided = m.referenceRule() != null && Set.of("LT", "LTE", "GT", "GTE").contains(m.referenceRule());
        Double bound = "LT".equals(m.referenceRule()) || "LTE".equals(m.referenceRule()) ? m.referenceMax() : m.referenceMin();
        if (oneSided) row.put("reference", bound == null ? null : comparatorText(m.referenceRule(), arabic) + number(bound));
        else {
            row.put("referenceMin", m.referenceMin());
            row.put("referenceMax", m.referenceMax());
        }
        row.put("storedFlag", m.storedFlag());
        String classification = !available ? null : m.storedFlag() == null ? "INDETERMINATE" : m.storedFlag();
        row.put("classification", classification);
        // The words the model writes for the classification, in the answer language; never the enum token.
        row.put("classificationLabel", com.repocare.backend.ai.chat.ClassificationLabels.label(classification, language));
        row.put("reportDate", m.reportDate());
        row.put("availability", m.availability());
        return row;
    }

    private static String comparatorText(String comparator, boolean arabic) {
        return switch (comparator == null ? "EQ" : comparator) {
            case "LT" -> arabic ? "أقل من " : "< ";
            case "LTE" -> arabic ? "أقل من أو يساوي " : "≤ ";
            case "GT" -> arabic ? "أكبر من " : "> ";
            case "GTE" -> arabic ? "أكبر من أو يساوي " : "≥ ";
            default -> "";
        };
    }

    private static String number(Double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static String unitText(String unit) { return unit == null || unit.isBlank() ? "" : " " + unit; }

    public int utf8Bytes(ResponseContext context) { return serialize(context).getBytes(StandardCharsets.UTF_8).length; }
    public boolean withinBound(ResponseContext context) { return utf8Bytes(context) <= MAX_UTF8_BYTES; }

    private String json(Map<String, Object> fields) {
        if (fields.get("conversationContext") == null) fields.remove("conversationContext");
        if (fields.containsKey("responseStyle") && fields.get("responseStyle") == null) fields.remove("responseStyle");
        try { return mapper.writeValueAsString(fields); }
        catch (JsonProcessingException failure) {
            throw new AiProviderException(AiProviderException.Reason.INVALID_REQUEST, "Unable to prepare response context.", failure);
        }
    }
    private static Map<String, Object> fields(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }
}
