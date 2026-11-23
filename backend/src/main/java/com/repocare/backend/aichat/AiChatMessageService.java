package com.repocare.backend.aichat;

import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.chat.AiChatPromptBuilder;
import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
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
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;

@Service
public class AiChatMessageService {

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
        RetrievalRequest validated = new RetrievalRequest(principal, originalQuestion,
                request.contextType(), request.contextId());
        Instant userCreatedAt = Instant.now();
        ChatSessionDocument ownedSession = repository.findByUidAndSessionId(principal.uid(), sessionId)
                .filter(session -> principal.uid().equals(session.uid()) && sessionId.equals(session.sessionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Chat session not found."));
        capacity.precheck(ownedSession.messages(), originalQuestion);
        var history = historyService.load(principal, sessionId);
        var resolution = resolver.resolve(originalQuestion, history);
        String finalAnswer;
        List<ContextReferenceDocument> references = List.of();
        try {
            Answer answer;
            if (preparation.isReportSummaryRequest(validated)) {
                answer = preparedAnswer(preparation.prepareReport(validated, history));
            } else if (resolution.requiresClarification()) {
                answer = new Answer(clarification(originalQuestion, history), List.of());
            } else {
                String retrievalQuestion = resolution.retrievalQuestion();
                RetrievalResult retrieval = retrievalManager.retrieve(new RetrievalRequest(principal, retrievalQuestion,
                        validated.contextType(), validated.contextId()));
                var prepared = preparation.prepare(validated, history, retrieval);
                String reason = prepared.context().coverage().limitationReason();
                boolean legacy = "NO_MINIMIZED_PROJECTION_FOR_SOURCE".equals(reason)
                        || ("NO_RELEVANT_FACTS".equals(reason) && retrieval.personalContexts().stream()
                            .anyMatch(c -> "PROFILE".equals(c.contextType()) || "HEALTH_SUMMARY".equals(c.contextType())))
                        || retrieval.personalContexts().stream().allMatch(c -> c.status() == PersonalContextStatus.UNSUPPORTED)
                            && !retrieval.personalContexts().isEmpty();
                answer = legacy ? legacyAnswer(originalQuestion, resolution, history, retrieval)
                        : preparedAnswer(prepared);
            }
            finalAnswer = answer.content();
            references = answer.references();
        } catch (IntentClarificationRequiredException ambiguity) {
            finalAnswer = clarification(originalQuestion, history);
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
        if (decision.medicalFallback()) return new Answer(report ? formatting.medicalFallbackWithResults(context)
                : formatting.medicalFallback(context), report ? refs : List.of());
        if (personal) {
            var numeric = numericValidation.validate(decision.content(), context);
            if (!numeric.accepted()) return new Answer(formatting.numericFallback(context), refs);
            var generatedParts = new java.util.ArrayList<>(numeric.educationQuotes());
            if (!numeric.explanation().isEmpty()) generatedParts.add(numeric.explanation());
            for (String part : generatedParts) {
                // Check decoded prose independently: JSON quoting/escaping must not mask safety violations.
                if (safety.validateGeneratedResponse(part).medicalFallback())
                    return new Answer(report ? formatting.medicalFallbackWithResults(context)
                            : formatting.medicalFallback(context), report ? refs : List.of());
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
