package com.repocare.backend.aichat;

import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.chat.AiChatPromptBuilder;
import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ChatTopicClassifier;
import com.repocare.backend.ai.chat.GeneralKnowledgePolicy;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.chat.EmergencySignalDetector;
import com.repocare.backend.ai.chat.MedicationDecisionDetector;
import com.repocare.backend.ai.chat.PersonalSourceFormatter;
import com.repocare.backend.ai.chat.ReportInsightQuestion;
import com.repocare.backend.ai.chat.SourceExplanationNumbers;
import com.repocare.backend.ai.response.SourceProjection;
import com.repocare.backend.ai.chat.PreparedAnswerFormatter;
import com.repocare.backend.ai.chat.PersonalMedicalNumericValidator;
import com.repocare.backend.ai.retrieval.ResponseContextPreparationService;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseLanguageResolver;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import com.repocare.backend.ai.context.NoCompletedMedicalReportException;
import com.repocare.backend.ai.context.PersonalContextStatus;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.ai.retrieval.IntentClarificationRequiredException;
import com.repocare.backend.ai.retrieval.RequestedResultNotFoundException;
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
    static final String NO_COMPLETED_REPORT_EN = "You don't have a completed medical report yet.";
    static final String NO_COMPLETED_REPORT_AR = "لا يوجد لديك تقرير طبي مكتمل حتى الآن.";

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
    private final EmergencySignalDetector emergencySignals = new EmergencySignalDetector();
    private final MedicationDecisionDetector medicationDecisions = new MedicationDecisionDetector();
    private final PersonalSourceFormatter sourceFormatting = new PersonalSourceFormatter();
    private final ChatTopicClassifier topics = new ChatTopicClassifier();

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
            // Clearly non-health questions get one fixed decline, with no personal-data read and no provider call.
            // Ambiguous or unlisted questions take the normal guarded pipeline.
            var topic = topics.classify(question, resolution.retrievalQuestion(), validated.contextType());
            boolean health = topic == ChatTopicClassifier.Topic.HEALTH;
            Answer answer;
            if (topic == ChatTopicClassifier.Topic.NON_HEALTH) {
                var language = deterministicAnswerLanguage(question, history);
                LOGGER.info("AI chat non-health decline: source=GATE answerLanguage={}", language);
                answer = new Answer(ChatTopicClassifier.decline(language), List.of());
            } else if (insight && named.codes().isEmpty() && !named.ambiguous()) {
                // An insight question naming no biomarker summarizes the attached owned report, abnormal results first.
                answer = preparedAnswer(preparation.prepareAttachedReportSummary(validated, history), principal, health);
            } else if (preparation.isReportSummaryRequest(validated)) {
                answer = preparedAnswer(preparation.prepareReport(validated, history), principal, health);
            } else if (resolution.requiresClarification()) {
                answer = new Answer(clarification(question, history), List.of());
            } else {
                String retrievalQuestion = resolution.retrievalQuestion();
                RetrievalResult retrieval = retrievalManager.retrieve(new RetrievalRequest(principal, retrievalQuestion,
                        validated.contextType(), validated.contextId()));
                answer = retrievedAnswer(validated, question, retrievalQuestion, history, retrieval, health);
            }
            finalAnswer = answer.content();
            references = answer.references();
        } catch (IntentClarificationRequiredException ambiguity) {
            finalAnswer = clarification(question, history);
        } catch (RequestedResultNotFoundException missing) {
            // None of the user's recent COMPLETED reports holds this biomarker: say so, never "unavailable in the source".
            finalAnswer = notFoundInReports(missing.canonicalCode(), question, history);
        } catch (NoCompletedMedicalReportException none) {
            // A latest-report or "my <biomarker>" question from a user with no COMPLETED report: a chat answer, not a 404.
            finalAnswer = new ResponseLanguageResolver().resolvePreferringScript(question, history).answerLanguage()
                    == ResponseContext.AnswerLanguage.AR ? NO_COMPLETED_REPORT_AR : NO_COMPLETED_REPORT_EN;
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
     * Sources the backend renders itself (band readings, alerts, health summary, devices, profile overview) use their
     * own minimized projection; unsupported meals get a fixed message; everything else is a prepared answer.
     * There is no legacy general-explanation route: a source with no projection fails closed.
     */
    private Answer retrievedAnswer(RetrievalRequest validated, String question, String retrievalQuestion,
            List<ConversationHistoryMessage> history, RetrievalResult retrieval, boolean health) {
        var source = preparation.prepareSource(validated, history, retrieval, retrievalQuestion);
        if (source.isPresent()) return sourceAnswer(source.get());
        var contexts = retrieval.personalContexts();
        if (!contexts.isEmpty() && contexts.stream().allMatch(c -> c.status() == PersonalContextStatus.UNSUPPORTED)) {
            var language = new ResponseLanguageResolver().resolvePreferringScript(question, history).answerLanguage();
            return new Answer(contexts.stream().anyMatch(c -> "MEAL_ANALYSIS".equals(c.contextType()))
                    ? PersonalSourceFormatter.mealUnavailable(language) : AiChatSafetyPolicy.SOURCE_UNAVAILABLE, List.of());
        }
        var prepared = preparation.prepare(validated, history, retrieval);
        if ("NO_MINIMIZED_PROJECTION_FOR_SOURCE".equals(prepared.context().coverage().limitationReason()))
            // Fail closed: a source without a minimized projection never reaches a provider.
            throw new AiProviderException(AiProviderException.Reason.INVALID_REQUEST, "Unable to prepare response context.");
        return preparedAnswer(prepared, validated.principal(), health);
    }

    private Answer sourceAnswer(SourceProjection projection) {
        var refs = List.copyOf(projection.localReferences().values());
        if (projection.empty()) return new Answer(sourceFormatting.empty(projection), List.of());
        String explanation = null;
        if (projection.minimizedQuestion() != null) {
            String generated = provider.generateText(
                    promptBuilder.sourceSystemPrompt(safety.systemPrompt(), projection.kind()),
                    promptBuilder.buildSourceExplanation(projection, sourceFormatting).userPrompt());
            var decision = safety.validateGeneratedResponse(generated);
            if (!decision.medicalFallback() && SourceExplanationNumbers.checked(projection.kind())
                    && !SourceExplanationNumbers.onlyAllowed(decision.content(),
                        SourceExplanationNumbers.allowed(projection, sourceFormatting))) {
                // A number the backend did not supply: keep the deterministic list, drop the explanation.
                LOGGER.info("AI chat source answer fallback: kind=NUMERIC_VALIDATION reason=UNSUPPORTED_NUMBER source={} answerLanguage={} generatedLength={}",
                        projection.kind(), projection.language().answerLanguage(), generated == null ? 0 : generated.length());
                explanation = PersonalSourceFormatter.unverifiedNote(projection);
            } else if (decision.medicalFallback()) {
                LOGGER.info("AI chat source answer fallback: kind=SAFETY_POLICY reason={} source={} answerLanguage={} generatedLength={}",
                        decision.reason(), projection.kind(), projection.language().answerLanguage(),
                        generated == null ? 0 : generated.length());
                // The existing localized medical fallback replaces the explanation; the backend list stays.
                explanation = projection.language().answerLanguage() == ResponseContext.AnswerLanguage.AR
                        ? PreparedAnswerFormatter.MEDICAL_FALLBACK_AR : AiChatSafetyPolicy.MEDICAL_FALLBACK;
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
        LOGGER.info("AI chat prepared answer fallback: kind={} reason={} purpose={} evidenceSource={} answerLanguage={} measurements={} generatedLength={}",
                kind, reason, context.purpose(), context.evidenceSource(), context.language().answerLanguage(),
                context.measurements().size(), generated == null ? 0 : generated.length());
    }

    /**
     * Evidence source: MAYO when approved Mayo evidence was selected; otherwise GENERAL_KNOWLEDGE for health questions,
     * personal answers and report summaries (cautious general education, never attributed to a source), and NONE for
     * plain conversation such as greetings. There is no pre-generation refusal when Mayo evidence is missing.
     */
    private Answer preparedAnswer(ResponseContextPreparationService.PreparedResponse prepared,
            AuthenticatedFirebasePrincipal principal, boolean health) {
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
        var evidence = !context.mayoEvidence().isEmpty() ? ResponseContext.EvidenceSource.MAYO
                : report || personal || health ? ResponseContext.EvidenceSource.GENERAL_KNOWLEDGE
                : ResponseContext.EvidenceSource.NONE;
        boolean generalKnowledge = evidence == ResponseContext.EvidenceSource.GENERAL_KNOWLEDGE;
        // The backend appends the general-information line; report summaries keep their own footer instead.
        boolean note = generalKnowledge && !report;
        String details = report ? formatting.reportDetails(context) : "";
        // Reserve room under the existing output protection. No partial report is advertised as complete.
        if (report && !formatting.canRenderReport(context)) return new Answer(formatting.limitation(context), List.of());
        // F: the model may say the user has no data only when an existence check says so.
        prepared = preparation.withPersonalDataAvailability(prepared, principal);
        prepared = new ResponseContextPreparationService.PreparedResponse(prepared.context().withEvidenceSource(evidence),
                prepared.localReferences(), prepared.providerReadyJson());
        context = prepared.context();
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
                if (!generalKnowledge) continue;
                var attribution = GeneralKnowledgePolicy.attributionRejection(part);
                if (attribution.isPresent()) {
                    // Deterministic: the stored results stay, the explanation is replaced; no repair call.
                    logPreparedFallback("SOURCE_ATTRIBUTION", attribution.get(), context, generated);
                    return new Answer(formatting.generalKnowledgeFallback(context), refs);
                }
            }
            String answer = formatting.validatedPersonalAnswer(context, numeric.educationQuotes(), numeric.explanation());
            return new Answer(note && !numeric.explanation().isBlank()
                    ? formatting.withGeneralKnowledgeNote(context, answer) : answer, refs);
        }
        if (decision.content().contains("RepoCare stored facts (selected)")
                || decision.content().contains("General educational information"))
            throw new AiProviderException(AiProviderException.Reason.INVALID_RESPONSE,
                    "Unable to generate a response.");
        if (!report && ChatTopicClassifier.isDecline(decision.content())) {
            // The model judged the question not about health: the fixed decline, without the general-information line.
            LOGGER.info("AI chat non-health decline: source=MODEL answerLanguage={}", context.language().answerLanguage());
            return new Answer(ChatTopicClassifier.decline(context.language().answerLanguage()), List.of());
        }
        if (generalKnowledge) {
            var attribution = GeneralKnowledgePolicy.attributionRejection(decision.content());
            if (attribution.isPresent()) {
                logPreparedFallback("SOURCE_ATTRIBUTION", attribution.get(), context, generated);
                return new Answer(formatting.generalKnowledgeFallback(context), report ? refs : List.of());
            }
        }
        String answer = decision.content() + (report ? "\n\n" + details : "");
        return new Answer(note ? formatting.withGeneralKnowledgeNote(context, answer) : answer, refs);
    }

    private String clarification(String question, List<ConversationHistoryMessage> history) {
        return new ResponseLanguageResolver().resolve(question, history).answerLanguage()
                == ResponseContext.AnswerLanguage.AR ? "أي نتيجة أو موضوع صحي تقصد؟" : AiChatSafetyPolicy.CLARIFICATION;
    }

    private String notFoundInReports(String canonicalCode, String question, List<ConversationHistoryMessage> history) {
        var language = new ResponseLanguageResolver().resolvePreferringScript(question, history).answerLanguage();
        String name = com.repocare.backend.ai.chat.ChatBiomarkerDisplayNames.name(canonicalCode, language);
        return language == ResponseContext.AnswerLanguage.AR
                ? "لم أجد " + name + " في تقاريرك."
                : "I couldn't find " + name + " in your reports.";
    }

    private record Answer(String content, List<ContextReferenceDocument> references) { }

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
