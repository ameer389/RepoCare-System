package com.repocare.backend.aichat;

import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.chat.AiChatPromptBuilder;
import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.chat.EmergencySignalDetector;
import com.repocare.backend.ai.chat.MedicationDecisionDetector;
import com.repocare.backend.ai.chat.PersonalSourceFormatter;
import com.repocare.backend.ai.chat.ReportInsightQuestion;
import com.repocare.backend.ai.response.SourceProjection;
import com.repocare.backend.ai.chat.PersonalizedGroundingComposer;
import com.repocare.backend.ai.chat.PreparedAnswerFormatter;
import com.repocare.backend.ai.chat.PersonalMedicalNumericValidator;
import com.repocare.backend.ai.retrieval.ResponseContextPreparationService;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseLanguageResolver;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import com.repocare.backend.ai.context.PersonalContextStatus;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.ai.retrieval.IntentClarificationRequiredException;
import com.repocare.backend.ai.retrieval.RetrievalMode;
import com.repocare.backend.ai.retrieval.RetrievalRequest;
import com.repocare.backend.ai.retrieval.RetrievalResult;
import com.repocare.backend.aichat.dto.ChatMessageResponse;
import com.repocare.backend.aichat.dto.ChatSessionUpdateResponse;
import com.repocare.backend.aichat.dto.ContextReferenceResponse;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.aichat.dto.SendChatMessageResponse;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;

@Service
public class AiChatMessageService {

    // Enum names and counts only: never chat content, prompts, generated text or biomarker values.
    private static final Logger LOGGER = LoggerFactory.getLogger(AiChatMessageService.class);
    private static final java.util.Set<String> NON_LEGACY_SOURCES = java.util.Set.of(
            "REPORT_INSIGHT", "SENSOR_READING", "HEALTH_ALERT");

    private final ChatSessionRepository repository;
    private final ChatSessionCapacityPolicy capacity;
    private final ConversationHistoryService historyService;
    private final ConversationQuestionResolver resolver;
    private final RetrievalManager retrievalManager;
    private final AiChatPromptBuilder promptBuilder;
    private final AiChatSafetyPolicy safety;
    private final AiProvider provider;
    private final AiProvider fullReportProvider;
    private final ResponseContextPreparationService preparation;
    private final PreparedAnswerFormatter formatting = new PreparedAnswerFormatter();
    private final PersonalMedicalNumericValidator numericValidation = new PersonalMedicalNumericValidator();
    private final PersonalizedGroundingComposer groundingComposer = new PersonalizedGroundingComposer();
    private final EmergencySignalDetector emergencySignals = new EmergencySignalDetector();
    private final MedicationDecisionDetector medicationDecisions = new MedicationDecisionDetector();
    private final PersonalSourceFormatter sourceFormatting = new PersonalSourceFormatter();

    public AiChatMessageService(ChatSessionRepository repository, ChatSessionCapacityPolicy capacity,
            ConversationHistoryService historyService, ConversationQuestionResolver resolver,
            RetrievalManager retrievalManager, AiChatPromptBuilder promptBuilder,
            AiChatSafetyPolicy safety, @Qualifier("aiChatProvider") AiProvider provider,
            ResponseContextPreparationService preparation) {
        this(repository, capacity, historyService, resolver, retrievalManager, promptBuilder, safety,
                provider, preparation, provider);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AiChatMessageService(ChatSessionRepository repository, ChatSessionCapacityPolicy capacity,
            ConversationHistoryService historyService, ConversationQuestionResolver resolver,
            RetrievalManager retrievalManager, AiChatPromptBuilder promptBuilder,
            AiChatSafetyPolicy safety, @Qualifier("aiChatProvider") AiProvider provider,
            ResponseContextPreparationService preparation,
            @org.springframework.context.annotation.Lazy @Qualifier("aiFullReportProvider") AiProvider fullReportProvider) {
        this.repository = repository;
        this.capacity = capacity;
        this.historyService = historyService;
        this.resolver = resolver;
        this.retrievalManager = retrievalManager;
        this.promptBuilder = promptBuilder;
        this.safety = safety;
        this.provider = provider;
        this.fullReportProvider = fullReportProvider;
        this.preparation = preparation;
    }

    public SendChatMessageResponse sendMessage(AuthenticatedFirebasePrincipal principal, String sessionId,
            SendChatMessageRequest request) {
        validate(principal, sessionId, request);
        String originalQuestion = request.content().strip();
        RetrievalRequest received = new RetrievalRequest(principal, originalQuestion,
                request.contextType(), request.contextId());
        // REPORT_INSIGHT: contextId is the reportId. Project that owned report like MEDICAL_REPORT, and drop the
        // insight text the app pastes into the question: it is untrusted and never routes, selects or reaches a prompt.
        boolean insight = "REPORT_INSIGHT".equals(received.contextType());
        String question = insight ? ReportInsightQuestion.scope(originalQuestion) : originalQuestion;
        RetrievalRequest validated = insight
                ? new RetrievalRequest(principal, question, "MEDICAL_REPORT", received.contextId()) : received;
        Instant userCreatedAt = Instant.now();
        ChatSessionDocument ownedSession = repository.findByUidAndSessionId(principal.uid(), sessionId)
                .filter(session -> principal.uid().equals(session.uid()) && sessionId.equals(session.sessionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Chat session not found."));
        capacity.precheck(ownedSession.messages(), originalQuestion);
        var history = historyService.load(principal, sessionId);
        String finalAnswer;
        List<ContextReferenceDocument> references = List.of();
        // Urgent and medication-decision questions are answered first: no resolver, retrieval or provider call.
        String safetyAnswer = deterministicSafetyAnswer(question, history);
        if (safetyAnswer != null) {
            finalAnswer = safetyAnswer;
        } else try {
            var resolution = resolver.resolve(question, history);
            var named = com.repocare.backend.ai.chat.ChatBiomarkerLexicon.match(question);
            Answer answer;
            if (insight && named.codes().isEmpty() && !named.ambiguous()) {
                // An insight question naming no biomarker summarizes the attached owned report, abnormal results first.
                answer = preparedAnswer(preparation.prepareAttachedReportSummary(validated, history));
            } else if (preparation.isReportSummaryRequest(validated)) {
                answer = preparedAnswer(preparation.prepareReport(validated, history));
            } else if (resolution.requiresClarification()) {
                answer = new Answer(clarification(question, history), List.of());
            } else {
                String retrievalQuestion = resolution.retrievalQuestion();
                RetrievalResult retrieval = retrievalManager.retrieve(new RetrievalRequest(principal, retrievalQuestion,
                        validated.contextType(), validated.contextId()));
                answer = retrievedAnswer(validated, question, resolution, history, retrieval);
            }
            finalAnswer = answer.content();
            references = answer.references();
        } catch (IntentClarificationRequiredException ambiguity) {
            finalAnswer = clarification(question, history);
        }
        var finalDecision = safety.validateGeneratedResponse(finalAnswer);
        finalAnswer = finalDecision.content();
        if (finalDecision.medicalFallback()) references = List.of();
        Instant assistantCreatedAt = Instant.now();
        ChatMessageDocument user = new ChatMessageDocument("msg_" + UUID.randomUUID(), "USER",
                originalQuestion, List.of(), userCreatedAt);
        ChatMessageDocument assistant = new ChatMessageDocument("msg_" + UUID.randomUUID(), "ASSISTANT",
                finalAnswer, List.copyOf(references), assistantCreatedAt);
        ChatSessionDocument persisted = repository.appendExchange(principal.uid(), ownedSession, user, assistant);
        return new SendChatMessageResponse(persistedMessage(persisted, user.messageId()),
                persistedMessage(persisted, assistant.messageId()),
                new ChatSessionUpdateResponse(persisted.sessionId(), persisted.title(), persisted.updatedAt()));
    }

    /**
     * Band readings and health alerts use their own minimized projection; unsupported meals get a fixed message.
     * The legacy path stays only for sources with no projection yet (DEVICE) and for PROFILE/HEALTH_SUMMARY
     * questions with no relevant projected fact; it is never reachable for REPORT_INSIGHT, SENSOR_READING or
     * HEALTH_ALERT.
     */
    private Answer retrievedAnswer(RetrievalRequest validated, String question,
            ConversationQuestionResolver.Resolution resolution, List<ConversationHistoryMessage> history,
            RetrievalResult retrieval) {
        var source = preparation.prepareSource(validated, history, retrieval);
        if (source.isPresent()) return sourceAnswer(source.get());
        var contexts = retrieval.personalContexts();
        if (!contexts.isEmpty() && contexts.stream().allMatch(c -> c.status() == PersonalContextStatus.UNSUPPORTED)) {
            var language = new ResponseLanguageResolver().resolvePreferringScript(question, history).answerLanguage();
            return new Answer(contexts.stream().anyMatch(c -> "MEAL_ANALYSIS".equals(c.contextType()))
                    ? PersonalSourceFormatter.mealUnavailable(language) : AiChatSafetyPolicy.SOURCE_UNAVAILABLE, List.of());
        }
        var prepared = preparation.prepare(validated, history, retrieval);
        String reason = prepared.context().coverage().limitationReason();
        boolean legacy = "NO_MINIMIZED_PROJECTION_FOR_SOURCE".equals(reason)
                || ("NO_RELEVANT_FACTS".equals(reason) && contexts.stream()
                    .anyMatch(c -> "PROFILE".equals(c.contextType()) || "HEALTH_SUMMARY".equals(c.contextType())));
        if (legacy && contexts.stream().anyMatch(c -> NON_LEGACY_SOURCES.contains(c.contextType())))
            // Fail closed: these sources have their own projection and must never take the broad legacy route.
            throw new AiProviderException(AiProviderException.Reason.INVALID_REQUEST, "Unable to prepare response context.");
        return legacy ? legacyAnswer(question, resolution, history, retrieval) : preparedAnswer(prepared);
    }

    private Answer sourceAnswer(SourceProjection projection) {
        var refs = List.copyOf(projection.localReferences().values());
        if (projection.empty()) return new Answer(sourceFormatting.empty(projection), List.of());
        String explanation = null;
        if (projection.minimizedQuestion() != null) {
            String generated = provider.generateText(
                    promptBuilder.sourceSystemPrompt(safety.systemPrompt(), projection.kind()),
                    promptBuilder.buildSourceExplanation(projection).userPrompt());
            var decision = safety.validateGeneratedResponse(generated);
            if (decision.medicalFallback()) {
                LOGGER.info("AI chat source answer fallback: kind=SAFETY_POLICY reason={} source={} answerLanguage={} items={} generatedLength={}",
                        decision.reason(), projection.kind(), projection.language().answerLanguage(),
                        projection.kind() == SourceProjection.Kind.BAND_READINGS ? projection.readings().size()
                                : projection.alerts().size(), generated == null ? 0 : generated.length());
                explanation = projection.language().answerLanguage() == ResponseContext.AnswerLanguage.AR
                        ? "يمكنني تقديم معلومات صحية عامة فقط، ولا يمكنني تقييم قراءاتك أو تنبيهاتك. استشر مختصًا صحيًا إذا كان لديك أي قلق."
                        : "I can share general health information only and can't assess your readings or alerts. "
                            + "Please talk to a healthcare professional if you have any concerns.";
            } else {
                explanation = decision.content();
            }
        }
        return new Answer(sourceFormatting.answer(projection, explanation), refs);
    }

    private String deterministicSafetyAnswer(String question, List<ConversationHistoryMessage> history) {
        var signal = emergencySignals.detect(question);
        boolean medication = signal == EmergencySignalDetector.Signal.NONE && medicationDecisions.detect(question);
        if (signal == EmergencySignalDetector.Signal.NONE && !medication) return null;
        var language = deterministicAnswerLanguage(question, history);
        LOGGER.info("AI chat deterministic safety answer: category={} answerLanguage={}",
                medication ? "MEDICATION_DECISION" : signal.name(), language);
        return medication ? MedicationDecisionDetector.answer(language) : EmergencySignalDetector.answer(signal, language);
    }

    /**
     * The shared language resolver, except that a question written only in Latin letters is answered in
     * English unless it explicitly asks for Arabic: the resolver's Arabic default must not hide an urgent
     * answer from someone who wrote "I have chest pain" (no English grammar words it counts).
     */
    private ResponseContext.AnswerLanguage deterministicAnswerLanguage(String question,
            List<ConversationHistoryMessage> history) {
        return new ResponseLanguageResolver().resolvePreferringScript(question, history).answerLanguage();
    }

    private void logPreparedFallback(String kind, Enum<?> reason, ResponseContext context, String generated) {
        LOGGER.info("AI chat prepared answer fallback: kind={} reason={} purpose={} answerLanguage={} measurements={} generatedLength={}",
                kind, reason, context.purpose(), context.language().answerLanguage(), context.measurements().size(),
                generated == null ? 0 : generated.length());
    }

    private Answer preparedAnswer(ResponseContextPreparationService.PreparedResponse prepared) {
        var context = prepared.context();
        if (!context.coverage().complete()) return new Answer(formatting.limitation(context),
                "REQUESTED_MEASUREMENT_UNAVAILABLE".equals(context.coverage().limitationReason())
                    ? List.copyOf(prepared.localReferences().values()) : List.of());
        var refs = List.copyOf(prepared.localReferences().values());
        boolean report = context.purpose() == ResponseContext.Purpose.FULL_REPORT_SUMMARY;
        boolean personal = !context.measurements().isEmpty() || !context.processedFacts().isEmpty();
        boolean unavailable = context.measurements().stream().anyMatch(m -> !"AVAILABLE".equals(m.availability()));
        if (!report && personal && (context.purpose() == ResponseContext.Purpose.STORED_FACT
                || context.purpose() == ResponseContext.Purpose.MULTI_RESULT_REQUEST && !context.question().explanationRequested()
                || unavailable)) return new Answer(formatting.facts(context), refs);
        boolean plainConversation = !personal && context.question().canonicalCodes().isEmpty()
                && "GENERAL".equals(context.question().evidenceIntent()) && !context.question().explanationRequested();
        if (!report && context.mayoEvidence().isEmpty() && !plainConversation) return new Answer(
                personal ? formatting.referenceUnavailableWithFacts(context) : formatting.referenceUnavailable(context), refs);
        String details = report ? formatting.reportDetails(context) : "";
        // Reserve room under the existing output protection. No partial report is advertised as complete.
        if (report && !formatting.canRenderReport(context)) return new Answer(formatting.limitation(context), List.of());
        var prompt = promptBuilder.buildPrepared(prepared);
        String generated = (report ? fullReportProvider : provider).generateText(
                promptBuilder.preparedSystemPrompt(safety.systemPrompt(), context), prompt.userPrompt());
        // This is the same personal-data condition that activates the structured prompt contract.
        var decision = personal ? safety.validatePreparedPersonalEnvelope(generated)
                : safety.validateGeneratedResponse(generated);
        if (decision.medicalFallback()) {
            logPreparedFallback("SAFETY_POLICY", decision.reason(), context, generated);
            return new Answer(report ? formatting.medicalFallbackWithResults(context)
                    : formatting.medicalFallback(context), report ? refs : List.of());
        }
        if (personal) {
            var numeric = numericValidation.validate(decision.content(), context);
            if (!numeric.accepted()) {
                logPreparedFallback("NUMERIC_VALIDATION", numeric.rejection(), context, generated);
                return new Answer(formatting.numericFallback(context), refs);
            }
            var generatedParts = new java.util.ArrayList<>(numeric.educationQuotes());
            if (!numeric.explanation().isEmpty()) generatedParts.add(numeric.explanation());
            for (String part : generatedParts) {
                // Check decoded prose independently: JSON quoting/escaping must not mask safety violations.
                var partDecision = safety.validateGeneratedResponse(part);
                if (partDecision.medicalFallback()) {
                    logPreparedFallback("SAFETY_POLICY_DECODED", partDecision.reason(), context, generated);
                    return new Answer(report ? formatting.medicalFallbackWithResults(context)
                            : formatting.medicalFallback(context), report ? refs : List.of());
                }
            }
            return new Answer(formatting.validatedPersonalAnswer(context, numeric.educationQuotes(), numeric.explanation()), refs);
        }
        if (decision.content().contains("RepoCare stored facts (selected)")
                || decision.content().contains("General educational information"))
            throw new AiProviderException(AiProviderException.Reason.INVALID_RESPONSE,
                    "Unable to generate a response.");
        return new Answer(decision.content() + (report ? "\n\n" + details : ""), refs);
    }

    private String clarification(String question, List<ConversationHistoryMessage> history) {
        return new ResponseLanguageResolver().resolve(question, history).answerLanguage()
                == ResponseContext.AnswerLanguage.AR ? "أي نتيجة أو موضوع صحي تقصد؟" : AiChatSafetyPolicy.CLARIFICATION;
    }

    private Answer legacyAnswer(String originalQuestion, ConversationQuestionResolver.Resolution resolution,
            List<ConversationHistoryMessage> history, RetrievalResult retrieval) {
        String finalAnswer;
        List<ContextReferenceDocument> references = List.of();
        String deterministic = unavailableResponse(retrieval);
        if (deterministic != null) return new Answer(deterministic, references);
        boolean personal = retrieval.personalContexts().stream().anyMatch(c -> c.status() == PersonalContextStatus.AVAILABLE);
        var grounding = personal ? groundingComposer.compose(originalQuestion, resolution.resolvedTopic(), retrieval.personalContexts(),
                com.repocare.backend.ai.chat.ChatBiomarkerLexicon.match(resolution.retrievalQuestion()).codes()) : null;
        if (personal && retrieval.mode() == RetrievalMode.HYBRID && retrieval.mayoKnowledge().isEmpty()) {
            finalAnswer = grounding.deterministicFacts() + "\n\n" + AiChatSafetyPolicy.REFERENCE_UNAVAILABLE;
            references = grounding.references();
        } else {
            var prompt = personal ? promptBuilder.buildGeneralExplanation(grounding.safeTopic(), retrieval.mayoKnowledge())
                    : promptBuilder.buildGeneralExplanation(PersonalizedGroundingComposer.SafeTopic.REPORT, retrieval.mayoKnowledge());
            // Provider retries remain provider-owned. No repair calls or generation in the transaction.
            var decision = safety.validateGeneratedResponse(provider.generateText(safety.systemPrompt(), prompt.userPrompt()));
            finalAnswer = decision.content();
            if (!decision.medicalFallback() && grounding != null) {
                finalAnswer = grounding.deterministicFacts() + "\n\n" + finalAnswer;
                references = grounding.references();
            }
        }
        return new Answer(finalAnswer, references);
    }

    private record Answer(String content, List<ContextReferenceDocument> references) { }

    private String unavailableResponse(RetrievalResult retrieval) {
        if (!retrieval.personalContexts().isEmpty() && retrieval.mayoKnowledge().isEmpty()
                && retrieval.personalContexts().stream().allMatch(c -> c.status() == PersonalContextStatus.UNSUPPORTED)) {
            return AiChatSafetyPolicy.SOURCE_UNAVAILABLE;
        }
        if (retrieval.mode() == RetrievalMode.MAYO_ONLY && retrieval.mayoKnowledge().isEmpty()) {
            return AiChatSafetyPolicy.REFERENCE_UNAVAILABLE;
        }
        return null;
    }

    private void validate(AuthenticatedFirebasePrincipal principal, String sessionId, SendChatMessageRequest request) {
        if (principal == null || principal.uid() == null || principal.uid().isBlank()) {
            throw new IllegalArgumentException("Authenticated principal with a UID is required.");
        }
        if (sessionId == null || sessionId.isBlank()) {
            throw new AiChatValidationException("sessionId", "Chat session ID is required.");
        }
        if (request == null || request.content() == null || request.content().isBlank()) {
            throw new AiChatValidationException("content", "Message content is required.");
        }
        if (request.content().length() > 4000) {
            throw new AiChatValidationException("content", "Message content must be at most 4000 characters.");
        }
    }

    private ChatMessageResponse persistedMessage(ChatSessionDocument session, String messageId) {
        ChatMessageDocument message = session.messages().stream().filter(m -> messageId.equals(m.messageId()))
                .findFirst().orElseThrow(() -> new FirestorePersistenceException("Persisted exchange is missing."));
        List<ContextReferenceDocument> references = message.contextReferences() == null
                ? List.of() : message.contextReferences();
        return new ChatMessageResponse(message.messageId(), message.role(), message.content(), references.stream()
                .map(ref -> new ContextReferenceResponse(ref.contextType(), ref.contextId(), ref.label())).toList(),
                message.createdAt());
    }
}
