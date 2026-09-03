package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.aichat.dto.CreateChatSessionRequest;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AiChatSessionServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final AiChatSessionService service = new AiChatSessionService(repository);

    @Test
    void createSessionUsesAuthenticatedUidAndCreatesEmptySession() {
        when(repository.create(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> {
                    ChatSessionDocument requested = invocation.getArgument(0);
                    return new ChatSessionDocument(
                            "generated-session-id",
                            requested.uid(),
                            "generated-session-id",
                            requested.title(),
                            requested.createdAt(),
                            requested.updatedAt(),
                            requested.messages(),
                            requested.contextReferences());
                });

        var response = service.createSession(PRINCIPAL, new CreateChatSessionRequest(" Ask about reports "));

        assertThat(response.sessionId()).isEqualTo("generated-session-id");
        assertThat(response.title()).isEqualTo("Ask about reports");
        assertThat(response.messages()).isEmpty();
        assertThat(response.contextReferences()).isEmpty();
        assertThat(response.createdAt()).isNotNull();
        assertThat(response.updatedAt()).isNotNull();

        ArgumentCaptor<ChatSessionDocument> captor = ArgumentCaptor.forClass(ChatSessionDocument.class);
        verify(repository).create(captor.capture());
        ChatSessionDocument saved = captor.getValue();
        assertThat(saved.uid()).isEqualTo("uid-123");
        assertThat(saved.sessionId()).isNull();
        assertThat(saved.messages()).isEmpty();
        assertThat(saved.contextReferences()).isEmpty();
    }

    @Test
    void createSessionDefaultsBlankTitle() {
        when(repository.create(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> {
                    ChatSessionDocument requested = invocation.getArgument(0);
                    return new ChatSessionDocument(
                            "generated-session-id",
                            requested.uid(),
                            "generated-session-id",
                            requested.title(),
                            requested.createdAt(),
                            requested.updatedAt(),
                            requested.messages(),
                            requested.contextReferences());
                });

        var response = service.createSession(PRINCIPAL, new CreateChatSessionRequest("   "));

        assertThat(response.title()).isEqualTo("New chat");
    }

    @Test
    void getSessionsPassesAuthenticatedUidAndMapsSummaries() {
        when(repository.findByUidOrderByUpdatedAtDesc("uid-123")).thenReturn(List.of(
                sessionWithMessages("new", "Second answer", "2026-07-04T12:30:00Z"),
                sessionWithMessages("old", "First answer", "2026-07-04T12:00:00Z")));

        var response = service.getSessions(PRINCIPAL);

        assertThat(response.sessions()).hasSize(2);
        assertThat(response.sessions()).extracting("sessionId").containsExactly("new", "old");
        assertThat(response.sessions().get(0).lastMessagePreview()).isEqualTo("Second answer");
        verify(repository).findByUidOrderByUpdatedAtDesc("uid-123");
    }

    @Test
    void getSessionsReturnsNullLastMessagePreviewForEmptySession() {
        when(repository.findByUidOrderByUpdatedAtDesc("uid-123"))
                .thenReturn(List.of(emptySession("empty", "2026-07-04T12:00:00Z")));

        var response = service.getSessions(PRINCIPAL);

        assertThat(response.sessions().get(0).lastMessagePreview()).isNull();
    }

    @Test
    void getSessionReturnsOwnedSession() {
        when(repository.findByUidAndSessionId("uid-123", "session-1"))
                .thenReturn(Optional.of(sessionWithMessages("session-1", "Hello", "2026-07-04T12:30:00Z")));

        var response = service.getSession(PRINCIPAL, "session-1");

        assertThat(response.sessionId()).isEqualTo("session-1");
        assertThat(response.messages()).hasSize(1);
        assertThat(response.contextReferences()).hasSize(1);
        verify(repository).findByUidAndSessionId("uid-123", "session-1");
    }

    @Test
    void getSessionReturnsNotFoundForMissingOrUnownedSession() {
        when(repository.findByUidAndSessionId("uid-123", "other-session")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getSession(PRINCIPAL, "other-session"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Chat session not found.");
    }

    @Test
    void deleteSessionDeletesOwnedSession() {
        ChatSessionDocument session = emptySession("session-1", "2026-07-04T12:00:00Z");
        when(repository.findByUidAndSessionId("uid-123", "session-1")).thenReturn(Optional.of(session));

        service.deleteSession(PRINCIPAL, "session-1");

        verify(repository).findByUidAndSessionId("uid-123", "session-1");
        verify(repository).delete(session);
    }

    @Test
    void deleteSessionReturnsNotFoundForMissingOrUnownedSession() {
        when(repository.findByUidAndSessionId("uid-123", "other-session")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deleteSession(PRINCIPAL, "other-session"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Chat session not found.");
    }

    private ChatSessionDocument emptySession(String sessionId, String updatedAt) {
        Instant createdAt = Instant.parse("2026-07-04T12:00:00Z");
        return new ChatSessionDocument(
                sessionId,
                "uid-123",
                sessionId,
                "Chat title",
                createdAt,
                Instant.parse(updatedAt),
                List.of(),
                List.of());
    }

    private ChatSessionDocument sessionWithMessages(String sessionId, String messageContent, String updatedAt) {
        Instant messageCreatedAt = Instant.parse(updatedAt);
        ContextReferenceDocument reference = new ContextReferenceDocument(
                "MEDICAL_REPORT",
                "rep-1",
                "Latest report");
        ChatMessageDocument message = new ChatMessageDocument(
                "msg-1",
                "ASSISTANT",
                messageContent,
                List.of(reference),
                messageCreatedAt);
        return new ChatSessionDocument(
                sessionId,
                "uid-123",
                sessionId,
                "Chat title",
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse(updatedAt),
                List.of(message),
                List.of(reference));
    }
}
