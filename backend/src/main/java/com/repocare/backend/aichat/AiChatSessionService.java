package com.repocare.backend.aichat;

import com.repocare.backend.aichat.dto.ChatMessageResponse;
import com.repocare.backend.aichat.dto.ChatSessionResponse;
import com.repocare.backend.aichat.dto.ChatSessionSummaryResponse;
import com.repocare.backend.aichat.dto.ContextReferenceResponse;
import com.repocare.backend.aichat.dto.CreateChatSessionRequest;
import com.repocare.backend.aichat.dto.GetChatSessionsResponse;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class AiChatSessionService {

    private static final String DEFAULT_TITLE = "New chat";
    private static final int LAST_MESSAGE_PREVIEW_MAX_LENGTH = 80;

    private final ChatSessionRepository chatSessionRepository;

    public AiChatSessionService(ChatSessionRepository chatSessionRepository) {
        this.chatSessionRepository = chatSessionRepository;
    }

    public ChatSessionResponse createSession(
            AuthenticatedFirebasePrincipal principal,
            CreateChatSessionRequest request
    ) {
        Instant now = Instant.now();
        ChatSessionDocument document = new ChatSessionDocument(
                null,
                principal.uid(),
                null,
                normalizeTitle(request == null ? null : request.title()),
                now,
                now,
                List.of(),
                List.of());

        return toSessionResponse(chatSessionRepository.create(document));
    }

    public GetChatSessionsResponse getSessions(AuthenticatedFirebasePrincipal principal) {
        List<ChatSessionSummaryResponse> sessions = chatSessionRepository
                .findByUidOrderByUpdatedAtDesc(principal.uid())
                .stream()
                .map(this::toSummaryResponse)
                .toList();
        return new GetChatSessionsResponse(sessions);
    }

    public ChatSessionResponse getSession(AuthenticatedFirebasePrincipal principal, String sessionId) {
        return chatSessionRepository.findByUidAndSessionId(principal.uid(), sessionId)
                .map(this::toSessionResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Chat session not found."));
    }

    public void deleteSession(AuthenticatedFirebasePrincipal principal, String sessionId) {
        ChatSessionDocument session = chatSessionRepository.findByUidAndSessionId(principal.uid(), sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Chat session not found."));
        chatSessionRepository.delete(session);
    }

    private ChatSessionResponse toSessionResponse(ChatSessionDocument session) {
        return new ChatSessionResponse(
                session.sessionId(),
                session.title(),
                emptyIfNull(session.messages()).stream()
                        .map(this::toMessageResponse)
                        .toList(),
                emptyIfNull(session.contextReferences()).stream()
                        .map(this::toContextReferenceResponse)
                        .toList(),
                session.createdAt(),
                session.updatedAt());
    }

    private ChatSessionSummaryResponse toSummaryResponse(ChatSessionDocument session) {
        return new ChatSessionSummaryResponse(
                session.sessionId(),
                session.title(),
                lastMessagePreview(session),
                session.createdAt(),
                session.updatedAt());
    }

    private ChatMessageResponse toMessageResponse(ChatMessageDocument message) {
        return new ChatMessageResponse(
                message.messageId(),
                message.role(),
                message.content(),
                emptyIfNull(message.contextReferences()).stream()
                        .map(this::toContextReferenceResponse)
                        .toList(),
                message.createdAt());
    }

    private ContextReferenceResponse toContextReferenceResponse(ContextReferenceDocument reference) {
        return new ContextReferenceResponse(
                reference.contextType(),
                reference.contextId(),
                reference.label());
    }

    private String lastMessagePreview(ChatSessionDocument session) {
        return emptyIfNull(session.messages()).stream()
                .reduce((first, second) -> second)
                .map(ChatMessageDocument::content)
                .map(String::trim)
                .filter(content -> !content.isBlank())
                .map(this::truncatePreview)
                .orElse(null);
    }

    private String truncatePreview(String content) {
        if (content.length() <= LAST_MESSAGE_PREVIEW_MAX_LENGTH) {
            return content;
        }
        return content.substring(0, LAST_MESSAGE_PREVIEW_MAX_LENGTH);
    }

    private String normalizeTitle(String title) {
        if (title == null || title.isBlank()) {
            return DEFAULT_TITLE;
        }
        return title.trim();
    }

    private <T> List<T> emptyIfNull(List<T> values) {
        return values == null ? List.of() : values;
    }
}
