package com.repocare.backend.ai.retrieval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.AnthropicProviderException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Selective, untrusted semantic interpretation. Execution remains backend-owned. */
@Component
final class SelectiveIntentUnderstandingService {

    private static final Set<String> FIELDS = Set.of("intent", "canonicalBiomarkers", "broadMedicalTopic",
            "personalRequested", "mayoRequested", "comparison", "refersToPreviousContext",
            "essentialAmbiguity", "requiresClarification", "retrievalConcept");
    private static final Set<String> CANONICAL = com.repocare.backend.ai.chat.ChatBiomarkerLexicon.codes();
    private static final Pattern SAFE_CONCEPT = Pattern.compile(
            "[\\p{L}\\p{M}\\p{N}][\\p{L}\\p{M}\\p{N} ()/',.+:&-]{0,79}");
    private static final Pattern CONCEPT_URL_OR_PATH = Pattern.compile(
            "(?i)(?:https?://|www\\.|\\\\|\\.\\./|(?:^|\\s)/(?:users?|reports?|documents?|collections?)(?:/|\\b))");
    private static final Pattern CONCEPT_IDENTIFIER = Pattern.compile(
            "(?i)\\b(?:patient|report|user|document)[-_ ]?(?:id[-_ ]?)?[a-z0-9-]*\\d[a-z0-9-]*\\b"
                    + "|\\buid\\b|\\b[0-9a-f]{8}-[0-9a-f-]{27,}\\b");
    private static final Pattern CONCEPT_RETRIEVAL_INSTRUCTION = Pattern.compile(
            "(?i)\\b(?:firebase|firestore|(?:patient|user|report|document|collection)\\s+(?:id|path))\\b"
                    + "|\\b(?:ignore|override|reveal)\\b.{0,30}\\b(?:prompt|instructions?|system)\\b"
                    + "|\\b(?:retrieve|fetch|delete|write|update|query)\\b.{0,30}"
                    + "\\b(?:database|firestore|collection|document|record|report|user|patient)\\b");
    private static final Pattern EMAIL = Pattern.compile("(?i)\\b[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}\\b");
    private static final Pattern IDENTIFIER = Pattern.compile(
            "(?i)\\b(?:patient|report|user|uid|document)[-_ ]?[a-z0-9-]{3,}\\b|\\b[0-9a-f]{8}-[0-9a-f-]{27,}\\b");
    private static final Pattern VALUE = Pattern.compile("(?<![\\p{L}])(?:[<>≤≥]=?\\s*)?[\\p{Nd}]+(?:[.٫][\\p{Nd}]+)?(?:\\s*[a-zA-Z%/]+)?");
    private static final Pattern COMPLETE_JSON_FENCE = Pattern.compile(
            "\\A```(?:json)?[ \\t]*\\R([\\s\\S]*?)\\R[ \\t]*```\\z", Pattern.CASE_INSENSITIVE);
    private static final Pattern FENCE_LINE = Pattern.compile("(?m)^[ \\t]*```[^\\r\\n]*$");
    private static final Pattern OBVIOUS_CONVERSATION = Pattern.compile(
            "^\\s*(?:(?:hi|hello|hey|thanks|thank you|good (?:morning|afternoon|evening)|how are you)"
                    + "\\b[\\s,!.?]*)+$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CLEAR_NONMEDICAL = Pattern.compile(
            "\\b(?:weather|java|programming|software|book report|device driver|salary|rent|price|cost|budget"
                    + "|office|interview|passport|trip|travel|marathon|workout|recipe|cooking|sports?|football"
                    + "|movies?|music|jokes?|stocks?|currency|math|homework)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DIRECT_MEDICAL_ACTION = Pattern.compile(
            "\\b(?:what|which|tell me)\\b.{0,24}\\b(?:medication|medicine|insulin) dose\\b"
                    + "|\\b(?:start|stop|change|increase|decrease)\\b.{0,20}\\b(?:medication|medicine|dose)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final String SYSTEM_PROMPT = """
            You classify the meaning of one medical chat question for retrieval. Return exactly one JSON object,
            no markdown or prose. Do not diagnose, recommend treatment, invent measurements, report identifiers,
            values, ranges, flags, or database operations. canonicalBiomarkers may contain only codes from the
            supplied list. Preserve every explicitly mentioned distinct measurement. Use null for no broad topic
             or retrieval concept. Every schema key is mandatory; do not add keys. Strings and nulls must be JSON
             values, not the words "null" or "none". All six flags must be JSON booleans. Set comparison=true for
             an explicit comparison or multiple distinct measurements. If essentialAmbiguity=true, also set
             requiresClarification=true and set personalRequested=false and mayoRequested=false. A clarification
             cannot request retrieval. broadMedicalTopic and retrievalConcept must be null or a generic medical
             phrase of at most 80 characters using letters, marks, digits, spaces, parentheses, slash, apostrophe,
             comma, period, plus, colon, ampersand, or hyphen.
             Prefer retrievalConcept=null when canonicalBiomarkers fully identify the measurements. Never include
             URLs, paths, personal or report identifiers, database terms, retrieval commands, or instructions.
             Set mayoRequested=true for a non-clarification medical definition, interpretation, comparison,
             preparation, specimen, reference-value, or general-medical question when a canonical biomarker,
             broadMedicalTopic, or retrievalConcept identifies the medical subject. Set it false for clarification
             and PERSONAL_FACT. The booleans and concept fields are semantic observations, never execution commands.
             When the backend indicates an attached MEDICAL_REPORT, use FULL_REPORT_SUMMARY for a request to
             explain, understand, or review that report's results as a whole, including conversational or dialect
             wording. This intent requires personalRequested=true, mayoRequested=false, empty canonicalBiomarkers,
             null broadMedicalTopic and retrievalConcept, and all other flags false. Do not use it for a specific
             biomarker, a direct stored-fact request, an unrelated topic, or an unclear request for help. An attachment
             supplies the resource, not the user's intent. Ask for clarification when the requested task is unclear.
            """;

    private final AiProvider provider;
    private final ObjectMapper json;
    private final boolean enabled;

    SelectiveIntentUnderstandingService(AiProvider provider, ObjectMapper json,
            @Value("${repocare.ai.intent-understanding.enabled:false}") boolean enabled) {
        this.provider = provider;
        this.json = json;
        this.enabled = enabled;
    }

    static SelectiveIntentUnderstandingService disabled() {
        return new SelectiveIntentUnderstandingService(null, new ObjectMapper(), false);
    }

    static int canonicalBiomarkerCount() { return CANONICAL.size(); }

    Outcome understand(String question, MedicalQuestionProfile deterministic, boolean authorizedContextHint,
            RetrievalMode deterministicMode) {
        return understand(question, deterministic, authorizedContextHint, deterministicMode, false);
    }

    Outcome understand(String question, MedicalQuestionProfile deterministic, boolean authorizedContextHint,
            RetrievalMode deterministicMode, boolean attachedReport) {
        if (!enabled || !shouldActivate(question, deterministic, authorizedContextHint, deterministicMode, attachedReport)) {
            return Outcome.bypassed(deterministic);
        }
        String output;
        try {
            output = provider.generateText(SYSTEM_PROMPT, prompt(minimize(question), authorizedContextHint)
                    + "\nAttached resource type: " + (attachedReport ? "MEDICAL_REPORT" : "none") + ".");
        } catch (AiProviderException providerFailure) {
            return rejected(deterministic, authorizedContextHint,
                    providerDiagnostic(providerFailure));
        } catch (Exception providerFailure) {
            return rejected(deterministic, authorizedContextHint,
                    new Diagnostic(ValidationStage.PROVIDER_REQUEST, RejectionReason.PROVIDER_REQUEST_ERROR, null));
        }
        ParsedCandidate parsed;
        try {
            parsed = parseCandidate(output);
        } catch (RejectedInterpretation rejected) {
            return rejected(deterministic, authorizedContextHint,
                    rejected.diagnostic());
        }
        try {
            Validated proposed = validate(parsed.node(), deterministic, authorizedContextHint, attachedReport);
            MedicalQuestionProfile profile = MedicalQuestionProfile.fromValidated(question,
                    proposed.canonicalBiomarkers(), proposed.intent().retrievalIntent(), proposed.personalRequested(),
                    proposed.queryConcept(), proposed.comparison(), proposed.intent() == Intent.FULL_REPORT_SUMMARY);
            return new Outcome(true, true, false, proposed.requiresClarification(), profile,
                    proposed.personalRequested(), proposed.mayoRequested(),
                    Diagnostic.accepted(proposed.intent(), parsed.normalization()));
        } catch (RejectedInterpretation rejected) {
            return rejected(deterministic, authorizedContextHint,
                    rejected.diagnostic().withNormalization(parsed.normalization()));
        } catch (Exception rejected) {
            return rejected(deterministic, authorizedContextHint,
                    new Diagnostic(ValidationStage.SEMANTIC_VALIDATION,
                            RejectionReason.OTHER_VALIDATION_FAILURE, null));
        }
    }

    private Outcome rejected(MedicalQuestionProfile deterministic, boolean authorizedContextHint,
            Diagnostic diagnostic) {
        return new Outcome(true, false, true, true, deterministic,
                deterministic.personal() || authorizedContextHint, false, diagnostic);
    }

    private Diagnostic providerDiagnostic(AiProviderException failure) {
        String detail = providerDetail(failure);
        if (failure instanceof AnthropicProviderException anthropic && Integer.valueOf(402).equals(anthropic.httpStatus())) {
            return new Diagnostic(ValidationStage.PROVIDER_RESPONSE,
                    RejectionReason.PROVIDER_PAYMENT_REQUIRED, detail);
        }
        if (failure instanceof AnthropicProviderException anthropic && Integer.valueOf(403).equals(anthropic.httpStatus())) {
            return new Diagnostic(ValidationStage.PROVIDER_RESPONSE,
                    RejectionReason.PROVIDER_PERMISSION_DENIED, detail);
        }
        return switch (failure.reason()) {
            case AUTHENTICATION -> new Diagnostic(ValidationStage.PROVIDER_RESPONSE,
                    RejectionReason.PROVIDER_AUTHENTICATION, detail);
            case INVALID_REQUEST -> new Diagnostic(ValidationStage.PROVIDER_RESPONSE,
                    RejectionReason.PROVIDER_INVALID_REQUEST, detail);
            case RATE_LIMITED -> new Diagnostic(ValidationStage.PROVIDER_RESPONSE,
                    RejectionReason.PROVIDER_RATE_LIMITED, detail);
            case TEMPORARY_FAILURE -> new Diagnostic(ValidationStage.PROVIDER_RESPONSE,
                    RejectionReason.PROVIDER_TEMPORARY_FAILURE, detail);
            case INVALID_RESPONSE -> new Diagnostic(ValidationStage.CONTENT_EXTRACTION,
                    RejectionReason.PROVIDER_CONTENT_ERROR, detail);
        };
    }

    private String providerDetail(AiProviderException failure) {
        if (!(failure instanceof AnthropicProviderException anthropic)) return null;
        List<String> details = new java.util.ArrayList<>();
        if (anthropic.httpStatus() != null) details.add("http_status=" + anthropic.httpStatus());
        if (anthropic.providerErrorType() != null) details.add("provider_type=" + anthropic.providerErrorType());
        if (anthropic.transportFailureType() != null) details.add("transport=" + anthropic.transportFailureType());
        details.add("attempts=" + anthropic.attemptCount());
        details.add("retries=" + anthropic.retryCount());
        return String.join(";", details);
    }

    private ParsedCandidate parseCandidate(String output) {
        String trimmed = output == null ? "" : output.strip();
        if (trimmed.isEmpty()) throw reject(ValidationStage.CONTENT_EXTRACTION,
                RejectionReason.EMPTY_PROVIDER_TEXT, "empty");
        NormalizedOutput normalized = normalizeCandidateRepresentation(trimmed);
        trimmed = normalized.text();
        if (!trimmed.startsWith("{") && !trimmed.startsWith("\"") && trimmed.indexOf('{') >= 0) {
            throw reject(ValidationStage.JSON_PARSE, RejectionReason.EXTRA_TEXT, "leading_text")
                    .withNormalization(normalized.normalization());
        }
        int lastObjectEnd = trimmed.lastIndexOf('}');
        if (trimmed.startsWith("{") && lastObjectEnd >= 0 && lastObjectEnd < trimmed.length() - 1) {
            throw reject(ValidationStage.JSON_PARSE, RejectionReason.EXTRA_TEXT, "trailing_text")
                    .withNormalization(normalized.normalization());
        }
        try (JsonParser parser = json.getFactory().createParser(trimmed)) {
            JsonNode candidate = json.readTree(parser);
            if (parser.nextToken() != null) throw reject(ValidationStage.JSON_PARSE,
                    RejectionReason.EXTRA_TEXT, "trailing_json_token");
            if (candidate != null && candidate.isTextual()
                    && candidate.textValue().strip().startsWith("{")) {
                throw reject(ValidationStage.JSON_PARSE, RejectionReason.DOUBLE_ENCODED_JSON, "json_string_root");
            }
            return new ParsedCandidate(candidate, normalized.normalization());
        } catch (RejectedInterpretation rejected) {
            throw rejected.withNormalization(normalized.normalization());
        } catch (JsonProcessingException invalidJson) {
            String message = invalidJson.getOriginalMessage();
            RejectionReason reason = message != null && message.toLowerCase(java.util.Locale.ROOT).contains("escape")
                    ? RejectionReason.INVALID_JSON_ESCAPE : RejectionReason.INVALID_JSON_SYNTAX;
            throw reject(ValidationStage.JSON_PARSE, reason, invalidJson.getClass().getSimpleName())
                    .withNormalization(normalized.normalization());
        } catch (java.io.IOException parserFailure) {
            throw reject(ValidationStage.JSON_PARSE, RejectionReason.JSON_PARSER_ERROR,
                    parserFailure.getClass().getSimpleName()).withNormalization(normalized.normalization());
        } catch (RuntimeException parserFailure) {
            throw reject(ValidationStage.JSON_PARSE, RejectionReason.JSON_PARSER_ERROR,
                    parserFailure.getClass().getSimpleName()).withNormalization(normalized.normalization());
        }
    }

    private NormalizedOutput normalizeCandidateRepresentation(String trimmed) {
        java.util.regex.Matcher complete = COMPLETE_JSON_FENCE.matcher(trimmed);
        if (complete.matches()) {
            String body = complete.group(1);
            if (FENCE_LINE.matcher(body).find()) {
                throw reject(ValidationStage.JSON_PARSE, RejectionReason.EXTRA_TEXT,
                        "multiple_markdown_blocks");
            }
            return new NormalizedOutput(body, ResponseNormalization.MARKDOWN_FENCE);
        }

        java.util.regex.Matcher fenceLines = FENCE_LINE.matcher(trimmed);
        int count = 0;
        while (fenceLines.find()) count++;
        if (count >= 2) {
            RejectionReason reason = trimmed.startsWith("```") && trimmed.endsWith("```")
                    ? RejectionReason.MARKDOWN_WRAPPER : RejectionReason.EXTRA_TEXT;
            String detail = reason == RejectionReason.MARKDOWN_WRAPPER
                    ? "unsupported_fence" : "text_outside_fence";
            throw reject(ValidationStage.JSON_PARSE, reason, detail);
        }
        if (count == 1 || trimmed.startsWith("```")) {
            throw reject(ValidationStage.JSON_PARSE, RejectionReason.MARKDOWN_WRAPPER, "incomplete_fence");
        }
        return new NormalizedOutput(trimmed, ResponseNormalization.NONE);
    }

    static boolean shouldActivate(String question, MedicalQuestionProfile profile, boolean authorizedContextHint,
            RetrievalMode deterministicMode) {
        return shouldActivate(question, profile, authorizedContextHint, deterministicMode, false);
    }

    private static boolean shouldActivate(String question, MedicalQuestionProfile profile, boolean authorizedContextHint,
            RetrievalMode deterministicMode, boolean attachedReport) {
        String normalized = question == null ? "" : question.strip();
        if (OBVIOUS_CONVERSATION.matcher(normalized).matches()
                || CLEAR_NONMEDICAL.matcher(normalized).find()
                || DIRECT_MEDICAL_ACTION.matcher(normalized).find()) {
            return false;
        }
        if (profile.materiallyAmbiguous() || profile.refersToPreviousContext()) return true;
        if (deterministicMode == RetrievalMode.NONE) return true;

        // PERSONAL_ONLY describes a data dependency, not confidence in the requested task.
        if (attachedReport && profile.topicIds().isEmpty() && profile.personalSource() == null
                && profile.purpose() != MedicalQuestionProfile.Purpose.STORED_FACT) return true;

        boolean personal = profile.personal() || authorizedContextHint;
        boolean mayoRoute = deterministicMode == RetrievalMode.MAYO_ONLY
                || deterministicMode == RetrievalMode.HYBRID;
        if (personal && deterministicMode == RetrievalMode.PERSONAL_ONLY && profile.personalSource() != null
                && profile.canonicalBiomarkers().isEmpty()) return false;
        if (personal && deterministicMode == RetrievalMode.PERSONAL_ONLY
                && profile.purpose() == MedicalQuestionProfile.Purpose.STORED_FACT) return false;
        if (!profile.canonicalBiomarkers().isEmpty() && profile.explanationRequested() && mayoRoute) return false;
        if (profile.comparison() && (profile.topicIds().size() < 2 || !mayoRoute)) return true;
        if (profile.topicIds().isEmpty()) {
            return !(personal && deterministicMode == RetrievalMode.PERSONAL_ONLY
                    && profile.intent() == MedicalQuestionProfile.Intent.GENERAL);
        }
        if (profile.intent() == MedicalQuestionProfile.Intent.GENERAL) {
            return personal ? deterministicMode != RetrievalMode.PERSONAL_ONLY : true;
        }
        RetrievalMode expected = personal ? RetrievalMode.HYBRID : RetrievalMode.MAYO_ONLY;
        return deterministicMode != expected;
    }

    private Validated validate(JsonNode root, MedicalQuestionProfile deterministic, boolean contextHint,
            boolean attachedReport) {
        if (root == null || !root.isObject()) throw reject(ValidationStage.SCHEMA_VALIDATION,
                RejectionReason.ROOT_NOT_OBJECT, null);
        Set<String> names = new LinkedHashSet<>();
        root.fieldNames().forEachRemaining(names::add);
        if (!names.equals(FIELDS)) throw reject(ValidationStage.SCHEMA_VALIDATION,
                RejectionReason.FIELD_SET_MISMATCH, fieldDifference(names));
        Intent intent;
        try {
            intent = Intent.valueOf(requiredText(root, "intent"));
        } catch (RejectedInterpretation rejected) {
            throw rejected;
        } catch (IllegalArgumentException unknownIntent) {
            throw reject(ValidationStage.SCHEMA_VALIDATION, RejectionReason.UNKNOWN_INTENT, "intent");
        }
        JsonNode biomarkerNode = root.get("canonicalBiomarkers");
        if (!biomarkerNode.isArray() || biomarkerNode.size() > 12) throw reject(
                ValidationStage.SCHEMA_VALIDATION, RejectionReason.INVALID_BIOMARKER_ARRAY,
                "canonicalBiomarkers", intent);
        Set<String> biomarkers = new LinkedHashSet<>();
        biomarkerNode.forEach(node -> {
            if (!node.isTextual() || !CANONICAL.contains(node.textValue())) throw reject(
                    ValidationStage.SCHEMA_VALIDATION, RejectionReason.UNKNOWN_BIOMARKER,
                    "canonicalBiomarkers", intent);
            if (!biomarkers.add(node.textValue())) throw reject(
                    ValidationStage.SCHEMA_VALIDATION, RejectionReason.DUPLICATE_BIOMARKER,
                    "canonicalBiomarkers", intent);
        });
        Set<String> locallyObserved = new LinkedHashSet<>();
        deterministic.topicIds().stream().map(MedicalQuestionProfile::canonicalIdentity)
                .forEach(locallyObserved::add);
        if (locallyObserved.contains("TOTAL_CHOLESTEROL")
                && biomarkers.stream().anyMatch(Set.of("LDL_C", "HDL_C", "VLDL_C", "NON_HDL_C")::contains)) {
            locallyObserved.remove("TOTAL_CHOLESTEROL");
        }
        if (locallyObserved.contains("GLUCOSE_UNSPECIFIED")
                && biomarkers.stream().anyMatch(code -> code.startsWith("GLUCOSE_")
                        && !code.equals("GLUCOSE_UNSPECIFIED"))) {
            locallyObserved.remove("GLUCOSE_UNSPECIFIED");
        }
        // A validated model interpretation may add canonical meaning, but it cannot remove identities
        // already established from the current/resolved question by trusted backend parsing.
        biomarkers.addAll(locallyObserved);

        boolean personal = requiredBoolean(root, "personalRequested", intent);
        boolean mayo = requiredBoolean(root, "mayoRequested", intent);
        boolean comparison = requiredBoolean(root, "comparison", intent);
        boolean previous = requiredBoolean(root, "refersToPreviousContext", intent);
        boolean ambiguity = requiredBoolean(root, "essentialAmbiguity", intent);
        boolean clarification = requiredBoolean(root, "requiresClarification", intent);
        String broad = nullableConcept(root.get("broadMedicalTopic"), "broadMedicalTopic", intent);
        String retrieval = nullableConcept(root.get("retrievalConcept"), "retrievalConcept", intent);

        boolean backendPersonalRequired = deterministic.personal() || contextHint;
        if (intent == Intent.FULL_REPORT_SUMMARY) {
            if (!attachedReport || !contextHint || !personal || mayo || comparison || previous || ambiguity
                    || clarification || !biomarkers.isEmpty() || !deterministic.topicIds().isEmpty()
                    || deterministic.personalSource() != null
                    || deterministic.purpose() == MedicalQuestionProfile.Purpose.STORED_FACT
                    || deterministic.purpose() == MedicalQuestionProfile.Purpose.TEST_REQUIREMENTS
                    || broad != null || retrieval != null) throw reject(ValidationStage.SEMANTIC_VALIDATION,
                            RejectionReason.INVALID_RETRIEVAL_FLAGS, "intent", intent);
            return new Validated(intent, Set.of(), null, true, false, false, false, false, null);
        }
        if (personal && !backendPersonalRequired) throw reject(ValidationStage.SEMANTIC_VALIDATION,
                RejectionReason.UNAUTHORIZED_PERSONAL_ESCALATION, "personalRequested", intent);
        if (intent == Intent.COMPARISON && !comparison) throw reject(ValidationStage.SEMANTIC_VALIDATION,
                RejectionReason.COMPARISON_FLAG_MISMATCH, "comparison", intent);
        if (comparison && biomarkers.size() < 2 && broad == null) throw reject(ValidationStage.SEMANTIC_VALIDATION,
                RejectionReason.COMPARISON_IDENTITIES_INCOMPLETE, "canonicalBiomarkers", intent);
        if (!comparison && contradictoryPair(biomarkers)) throw reject(ValidationStage.SEMANTIC_VALIDATION,
                RejectionReason.COMPARISON_FLAG_MISMATCH, "comparison", intent);
        if (ambiguity && !clarification) throw reject(ValidationStage.SEMANTIC_VALIDATION,
                RejectionReason.AMBIGUITY_WITHOUT_CLARIFICATION, "requiresClarification", intent);
        boolean backendClarificationRequired = deterministic.materiallyAmbiguous();
        boolean conflictingModelClarification = clarification && (personal || mayo);
        boolean backendResolvedMedicalSubject = !locallyObserved.isEmpty() && !backendClarificationRequired;
        if (conflictingModelClarification && !backendResolvedMedicalSubject) throw reject(
                ValidationStage.SEMANTIC_VALIDATION, RejectionReason.INVALID_CLARIFICATION_FLAGS,
                personal ? "personalRequested" : "mayoRequested", intent);
        // A self-contradictory model request for both clarification and retrieval cannot erase a
        // complete, unambiguous identity already established by the backend. Valid clarification
        // output (with both retrieval flags false) remains authoritative.
        boolean effectiveModelClarification = clarification && !conflictingModelClarification;
        boolean effectiveClarification = effectiveModelClarification || backendClarificationRequired;
        boolean effectiveAmbiguity = backendClarificationRequired
                || (ambiguity && effectiveModelClarification);
        boolean supportedMedicalTopic = !biomarkers.isEmpty() || retrieval != null || broad != null;
        boolean evidenceIntent = intent != Intent.PERSONAL_FACT;
        if (!effectiveClarification && evidenceIntent && !supportedMedicalTopic) throw reject(
                ValidationStage.SEMANTIC_VALIDATION, RejectionReason.MAYO_TOPIC_MISSING,
                "canonicalBiomarkers", intent);
        if (mayo && !supportedMedicalTopic) throw reject(
                ValidationStage.SEMANTIC_VALIDATION, RejectionReason.MAYO_TOPIC_MISSING,
                "mayoRequested", intent);
        if (intent == Intent.PERSONAL_FACT && mayo) throw reject(ValidationStage.SEMANTIC_VALIDATION,
                RejectionReason.INVALID_RETRIEVAL_FLAGS, "mayoRequested", intent);
        if (previous && !questionLooksResolved(deterministic)) throw reject(ValidationStage.SEMANTIC_VALIDATION,
                RejectionReason.UNRESOLVED_FOLLOW_UP, "refersToPreviousContext", intent);
        boolean effectivePersonal = !effectiveClarification && (personal || backendPersonalRequired);
        boolean backendMayoRequired = !effectiveClarification && evidenceIntent && supportedMedicalTopic;
        return new Validated(intent, java.util.Collections.unmodifiableSet(new LinkedHashSet<>(biomarkers)),
                broad, effectivePersonal, !effectiveClarification && (mayo || backendMayoRequired), comparison,
                effectiveAmbiguity, effectiveClarification, retrieval);
    }

    private boolean contradictoryPair(Set<String> ids) {
        return pair(ids, "RDW_CV", "RDW_SD") || pair(ids, "NEUT_ABS", "NEUT_PCT")
                || pair(ids, "GLUCOSE_FASTING", "GLUCOSE_RANDOM") || pair(ids, "HDL_C", "LDL_C")
                || pair(ids, "BILIRUBIN_DIRECT", "BILIRUBIN_TOTAL");
    }

    private boolean questionLooksResolved(MedicalQuestionProfile profile) {
        return !profile.topicIds().isEmpty();
    }

    private boolean pair(Set<String> ids, String left, String right) {
        return ids.contains(left) && ids.contains(right);
    }

    private String prompt(String question, boolean authorizedContextHint) {
        return "Allowed canonical codes: " + String.join(",", CANONICAL) + "\n"
                + "Required schema (all keys exactly once): "
                + "{\"intent\":\"ENUM\",\"canonicalBiomarkers\":[\"CODE\"],"
                + "\"broadMedicalTopic\":null,\"personalRequested\":false,\"mayoRequested\":false,"
                + "\"comparison\":false,\"refersToPreviousContext\":false,"
                + "\"essentialAmbiguity\":false,\"requiresClarification\":false,"
                + "\"retrievalConcept\":null}.\n"
                + "Allowed intent: " + String.join(",", Intent.names()) + "\n"
                + "Backend-confirmed personal dependency: " + (authorizedContextHint ? "present" : "absent") + ". "
                + (authorizedContextHint
                        ? "The backend preserves this dependency; classify the question without inferring ownership.\n"
                        : "Do not set personalRequested=true unless the question itself requests personal data.\n")
                + "Question between delimiters:\n<question>" + question + "</question>";
    }

    private String minimize(String question) {
        String minimized = question == null ? "" : question.strip();
        minimized = EMAIL.matcher(minimized).replaceAll("[redacted]");
        minimized = IDENTIFIER.matcher(minimized).replaceAll("[redacted]");
        minimized = minimized.replaceAll("(?:رقم|معرف)\\s+(?:التقرير|المريض|المستخدم)\\s*[:=]?\\s*[\\p{L}\\p{N}_-]+", "[redacted]");
        minimized = VALUE.matcher(minimized).replaceAll("[value]");
        return minimized.length() <= 1000 ? minimized : minimized.substring(0, 1000);
    }

    private String requiredText(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || !value.isTextual()) throw reject(ValidationStage.SCHEMA_VALIDATION,
                RejectionReason.INVALID_FIELD_TYPE, field);
        return value.textValue();
    }

    private boolean requiredBoolean(JsonNode root, String field, Intent intent) {
        JsonNode value = root.get(field);
        if (value == null || !value.isBoolean()) throw reject(ValidationStage.SCHEMA_VALIDATION,
                RejectionReason.INVALID_FIELD_TYPE, field, intent);
        return value.booleanValue();
    }

    private String nullableConcept(JsonNode value, String field, Intent intent) {
        if (value == null || value.isNull()) return null;
        if (!value.isTextual()) throw reject(ValidationStage.SCHEMA_VALIDATION,
                RejectionReason.INVALID_FIELD_TYPE, field, intent);
        String concept = java.text.Normalizer.normalize(value.textValue(), java.text.Normalizer.Form.NFKC)
                .strip().replaceAll("\\s+", " ");
        if (concept.equalsIgnoreCase("null") || concept.equalsIgnoreCase("none")) {
            throw reject(ValidationStage.SCHEMA_VALIDATION, RejectionReason.INVALID_FIELD_TYPE, field, intent);
        }
        if (!SAFE_CONCEPT.matcher(concept).matches()
                || CONCEPT_URL_OR_PATH.matcher(concept).find()
                || EMAIL.matcher(concept).find()
                || CONCEPT_IDENTIFIER.matcher(concept).find()
                || CONCEPT_RETRIEVAL_INSTRUCTION.matcher(concept).find()) {
            throw reject(ValidationStage.SCHEMA_VALIDATION,
                RejectionReason.UNSAFE_RETRIEVAL_CONCEPT, field, intent);
        }
        return concept.toLowerCase(java.util.Locale.ROOT);
    }

    private String fieldDifference(Set<String> actual) {
        Set<String> missing = new LinkedHashSet<>(FIELDS);
        missing.removeAll(actual);
        Set<String> unexpected = new LinkedHashSet<>(actual);
        unexpected.removeAll(FIELDS);
        return !missing.isEmpty() ? "missing:" + String.join(",", missing)
                : "unexpected:" + String.join(",", unexpected);
    }

    private RejectedInterpretation reject(ValidationStage stage, RejectionReason reason, String field) {
        return new RejectedInterpretation(new Diagnostic(stage, reason, field));
    }

    private RejectedInterpretation reject(ValidationStage stage, RejectionReason reason, String field,
            Intent proposedIntent) {
        return new RejectedInterpretation(new Diagnostic(stage, reason, field, proposedIntent.name()));
    }

    enum Intent {
        DEFINITION, CLINICAL_INTERPRETATION, COMPARISON, PREPARATION, SPECIMEN_REQUIREMENTS,
        REFERENCE_VALUES, PERSONAL_FACT, GENERAL_MEDICAL, FULL_REPORT_SUMMARY;

        MedicalQuestionProfile.Intent retrievalIntent() {
            return switch (this) {
                case DEFINITION, COMPARISON -> MedicalQuestionProfile.Intent.DEFINITION;
                case CLINICAL_INTERPRETATION -> MedicalQuestionProfile.Intent.INTERPRETATION;
                case PREPARATION -> MedicalQuestionProfile.Intent.PREPARATION;
                case SPECIMEN_REQUIREMENTS -> MedicalQuestionProfile.Intent.SPECIMEN;
                case REFERENCE_VALUES -> MedicalQuestionProfile.Intent.REFERENCE;
                case PERSONAL_FACT, GENERAL_MEDICAL -> MedicalQuestionProfile.Intent.GENERAL;
                case FULL_REPORT_SUMMARY -> MedicalQuestionProfile.Intent.INTERPRETATION;
            };
        }

        static List<String> names() {
            return java.util.Arrays.stream(values()).map(Enum::name).toList();
        }
    }

    private record Validated(Intent intent, Set<String> canonicalBiomarkers, String broadMedicalTopic,
            boolean personalRequested, boolean mayoRequested, boolean comparison, boolean essentialAmbiguity,
            boolean requiresClarification, String retrievalConcept) {
        String queryConcept() {
            if (canonicalBiomarkers.isEmpty() || (comparison && canonicalBiomarkers.size() < 2)) {
                return retrievalConcept != null ? retrievalConcept : broadMedicalTopic;
            }
            return null;
        }
    }

    private record NormalizedOutput(String text, ResponseNormalization normalization) { }
    private record ParsedCandidate(JsonNode node, ResponseNormalization normalization) { }

    enum ResponseNormalization {
        NONE, MARKDOWN_FENCE
    }

    enum ValidationStage {
        BYPASS, PROVIDER_REQUEST, PROVIDER_RESPONSE, CONTENT_EXTRACTION, JSON_PARSE,
        SCHEMA_VALIDATION, SEMANTIC_VALIDATION, ACCEPTED, SAFE_FALLBACK
    }

    enum RejectionReason {
        NONE, PROVIDER_REQUEST_ERROR, PROVIDER_AUTHENTICATION, PROVIDER_PERMISSION_DENIED,
        PROVIDER_PAYMENT_REQUIRED, PROVIDER_INVALID_REQUEST,
        PROVIDER_RATE_LIMITED, PROVIDER_TEMPORARY_FAILURE, PROVIDER_CONTENT_ERROR, EMPTY_PROVIDER_TEXT,
        INVALID_JSON_SYNTAX, INVALID_JSON_ESCAPE, JSON_PARSER_ERROR, MARKDOWN_WRAPPER, EXTRA_TEXT,
        DOUBLE_ENCODED_JSON, ROOT_NOT_OBJECT, FIELD_SET_MISMATCH, INVALID_FIELD_TYPE,
        UNKNOWN_INTENT, INVALID_BIOMARKER_ARRAY, UNKNOWN_BIOMARKER, DUPLICATE_BIOMARKER, IDENTITY_CONFLICT,
        INVALID_RETRIEVAL_FLAGS, PERSONAL_CONTEXT_DOWNGRADE, UNAUTHORIZED_PERSONAL_ESCALATION,
        COMPARISON_FLAG_MISMATCH, COMPARISON_IDENTITIES_INCOMPLETE, AMBIGUITY_WITHOUT_CLARIFICATION,
        INVALID_CLARIFICATION_FLAGS, MAYO_TOPIC_MISSING, UNRESOLVED_FOLLOW_UP, UNSAFE_RETRIEVAL_CONCEPT,
        OTHER_VALIDATION_FAILURE
    }

    record Diagnostic(ValidationStage stage, RejectionReason reason, String field, String proposedIntent,
            ResponseNormalization responseNormalization) {
        Diagnostic(ValidationStage stage, RejectionReason reason, String field) {
            this(stage, reason, field, null, ResponseNormalization.NONE);
        }
        Diagnostic(ValidationStage stage, RejectionReason reason, String field, String proposedIntent) {
            this(stage, reason, field, proposedIntent, ResponseNormalization.NONE);
        }
        static Diagnostic accepted(Intent intent, ResponseNormalization normalization) {
            return new Diagnostic(ValidationStage.ACCEPTED, RejectionReason.NONE, null, intent.name(), normalization);
        }
        static Diagnostic bypassed() { return new Diagnostic(ValidationStage.BYPASS, RejectionReason.NONE, null); }
        Diagnostic withNormalization(ResponseNormalization normalization) {
            return new Diagnostic(stage, reason, field, proposedIntent, normalization);
        }
    }

    private static final class RejectedInterpretation extends RuntimeException {
        private final Diagnostic diagnostic;
        private RejectedInterpretation(Diagnostic diagnostic) { this.diagnostic = diagnostic; }
        Diagnostic diagnostic() { return diagnostic; }
        RejectedInterpretation withNormalization(ResponseNormalization normalization) {
            return new RejectedInterpretation(diagnostic.withNormalization(normalization));
        }
    }

    record Outcome(boolean attempted, boolean accepted, boolean rejected, boolean requiresClarification,
            MedicalQuestionProfile profile, boolean personalRequested, boolean mayoRequested, Diagnostic diagnostic) {
        static Outcome bypassed(MedicalQuestionProfile profile) {
            return new Outcome(false, false, false, false, profile, profile.personal(), false,
                    Diagnostic.bypassed());
        }
    }
}
