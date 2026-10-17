package com.repocare.backend.aichat;

import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.AiChatPromptBuilder;
import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.chat.PersonalizedGroundingComposer;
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
    private final PersonalizedGroundingComposer groundingComposer = new PersonalizedGroundingComposer();

    public AiChatMessageService(ChatSessionRepository repository, ChatSessionCapacityPolicy capacity,
            ConversationHistoryService historyService, ConversationQuestionResolver resolver,
            RetrievalManager retrievalManager, AiChatPromptBuilder promptBuilder,
            AiChatSafetyPolicy safety, @Qualifier("aiChatProvider") AiProvider provider) {
        this.repository = repository;
        this.capacity = capacity;
        this.historyService = historyService;
        this.resolver = resolver;
        this.retrievalManager = retrievalManager;
        this.promptBuilder = promptBuilder;
        this.safety = safety;
        this.provider = provider;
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
        if (resolution.requiresClarification()) {
            finalAnswer = AiChatSafetyPolicy.CLARIFICATION;
        } else {
            String retrievalQuestion = resolution.retrievalQuestion();
            try {
                RetrievalResult retrieval = retrievalManager.retrieve(new RetrievalRequest(principal, retrievalQuestion,
                        validated.contextType(), validated.contextId()));
                String deterministic = unavailableResponse(retrieval);
                if (deterministic != null) {
                    finalAnswer = deterministic;
                } else {
                    boolean personal = retrieval.personalContexts().stream()
                            .anyMatch(c -> c.status() == PersonalContextStatus.AVAILABLE);
                    var grounding = personal ? groundingComposer.compose(originalQuestion, resolution.resolvedTopic(),
                            retrieval.personalContexts(), com.repocare.backend.ai.chat.ChatBiomarkerLexicon.match(retrievalQuestion).codes()) : null;
                    if (personal && retrieval.mode() == RetrievalMode.HYBRID
                            && retrieval.mayoKnowledge().isEmpty()) {
                        finalAnswer = grounding.deterministicFacts() + "\n\n" + AiChatSafetyPolicy.REFERENCE_UNAVAILABLE;
                        references = grounding.references();
                    } else {
                        var prompt = personal
                                ? promptBuilder.buildGeneralExplanation(grounding.safeTopic(), retrieval.mayoKnowledge())
                                : promptBuilder.build(originalQuestion, resolution.resolvedTopic(), history, retrieval);
                        // Provider retries are provider-owned. No repair/title calls, and no generation in the transaction.
                        var decision = safety.validateGeneratedResponse(
                                provider.generateText(safety.systemPrompt(), prompt.userPrompt()));
                        finalAnswer = decision.content();
                        if (!decision.medicalFallback() && grounding != null) {
                            finalAnswer = grounding.deterministicFacts()
                                    + "\n\nGeneral educational information:\n" + finalAnswer;
                            references = grounding.references();
                        }
                    }
                }
            } catch (IntentClarificationRequiredException ambiguity) {
                finalAnswer = AiChatSafetyPolicy.CLARIFICATION;
            }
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
