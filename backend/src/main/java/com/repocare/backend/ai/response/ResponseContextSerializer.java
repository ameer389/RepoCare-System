package com.repocare.backend.ai.response;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProviderException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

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
                "measurements", c.measurements().stream().map(m -> fields("sourceLabel", m.sourceLabel(),
                        "canonicalCode", m.canonicalCode(), "displayName",
                        com.repocare.backend.ai.chat.ChatBiomarkerDisplayNames.name(m.canonicalCode(), c.language().answerLanguage()),
                        "panelType", m.panelType(),
                        "value", m.value(), "valueComparator", m.valueComparator(), "unit", m.unit(),
                        "referenceRule", m.referenceRule(), "referenceMin", m.referenceMin(), "referenceMax", m.referenceMax(),
                        "storedFlag", m.storedFlag(), "reportDate", m.reportDate(), "availability", m.availability())).toList(),
                "processedFacts", c.processedFacts().stream().map(f -> fields("sourceLabel", f.sourceLabel(),
                        "field", f.field(), "value", f.value(), "provenance", f.provenance())).toList(),
                "mayoEvidence", c.mayoEvidence().stream().map(m -> fields("label", m.label(), "source", "Mayo Clinic Laboratories",
                        "sourceDocument", m.sourceDocument(), "sourceVersion", m.sourceVersion(), "testName", m.testName(),
                        "section", m.section(), "chunkPart", m.chunkPart(), "pageStart", m.pageStart(), "pageEnd", m.pageEnd(), "text", m.text())).toList(),
                "coverage", fields("scope", coverage.scope(), "totalEligibleRecords", coverage.totalEligibleRecords(),
                        "includedRecords", coverage.includedRecords(), "complete", coverage.complete(), "limitationReason", coverage.limitationReason()),
                "guidance", fields("directness", guidance.directness(), "lengthClass", guidance.lengthClass(),
                        "medicalLimitations", guidance.medicalLimitations()),
                "personalDataAvailable", c.personalDataAvailable()));
    }

    public int utf8Bytes(ResponseContext context) { return serialize(context).getBytes(StandardCharsets.UTF_8).length; }
    public boolean withinBound(ResponseContext context) { return utf8Bytes(context) <= MAX_UTF8_BYTES; }

    private String json(Map<String, Object> fields) {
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
