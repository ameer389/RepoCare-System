package com.repocare.backend.aichat;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.embedding.EmbeddingProviderException;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.ai.retrieval.RetrievalMode;
import com.repocare.backend.ai.retrieval.RetrievalResult;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AiChatSessionControllerIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean(name = "aiChatProvider")
    private AiProvider aiProvider;

    @MockitoBean
    private RetrievalManager retrievalManager;

    @MockitoBean
    private FirebaseTokenVerifier tokenVerifier;

    @MockitoBean
    private Firestore firestore;

    @MockitoBean
    private ReportFileStorage reportFileStorage;

    @MockitoBean
    private ChatSessionRepository chatSessionRepository;

    @Test
    void createSessionWithoutAuthenticationReturns401() throws Exception {
        mockMvc.perform(postSession(validCreateJson()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()));
    }

    @Test
    void createSessionReturnsCreatedEnvelopeAndUsesAuthenticatedUid() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true));
        when(chatSessionRepository.create(any()))
                .thenAnswer(invocation -> {
                    ChatSessionDocument requested = invocation.getArgument(0);
                    return new ChatSessionDocument(
                            "session-1",
                            requested.uid(),
                            "session-1",
                            requested.title(),
                            requested.createdAt(),
                            requested.updatedAt(),
                            requested.messages(),
                            requested.contextReferences());
                });

        mockMvc.perform(postSession(validCreateJson()).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Chat session created successfully."))
                .andExpect(jsonPath("$.data.sessionId").value("session-1"))
                .andExpect(jsonPath("$.data.title").value("Ask about my latest report"))
                .andExpect(jsonPath("$.data.messages").isArray())
                .andExpect(jsonPath("$.data.messages").isEmpty())
                .andExpect(jsonPath("$.data.contextReferences").isArray())
                .andExpect(jsonPath("$.data.contextReferences").isEmpty())
                .andExpect(jsonPath("$.data.uid").doesNotExist())
                .andExpect(jsonPath("$.data.firestoreDocumentId").doesNotExist())
                .andExpect(jsonPath("$.errors", nullValue()))
                .andExpect(jsonPath("$.timestamp").exists());

        ArgumentCaptor<ChatSessionDocument> captor = ArgumentCaptor.forClass(ChatSessionDocument.class);
        verify(chatSessionRepository).create(captor.capture());
        ChatSessionDocument saved = captor.getValue();
        org.assertj.core.api.Assertions.assertThat(saved.uid()).isEqualTo("uid-123");
        org.assertj.core.api.Assertions.assertThat(saved.messages()).isEmpty();
        org.assertj.core.api.Assertions.assertThat(saved.contextReferences()).isEmpty();
    }

    @Test
    void createSessionRejectsTooLongTitle() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true));

        String invalidBody = """
                {
                  "title": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                }
                """;

        mockMvc.perform(postSession(invalidBody).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors").isArray());

        verify(chatSessionRepository, never()).create(any());
    }

    @Test
    void getSessionsReturnsOnlyRepositorySessionsForAuthenticatedUid() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true));
        when(chatSessionRepository.findByUidOrderByUpdatedAtDesc("uid-123"))
                .thenReturn(List.of(session("new-session", "2026-07-04T12:30:00Z")));

        mockMvc.perform(get("/api/v1/ai-chat/sessions").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Chat sessions retrieved successfully."))
                .andExpect(jsonPath("$.data.sessions[0].sessionId").value("new-session"))
                .andExpect(jsonPath("$.data.sessions[0].lastMessagePreview", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()));

        verify(chatSessionRepository).findByUidOrderByUpdatedAtDesc("uid-123");
    }

    @Test
    void getSessionReturnsOwnedSession() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true));
        when(chatSessionRepository.findByUidAndSessionId("uid-123", "session-1"))
                .thenReturn(Optional.of(session("session-1", "2026-07-04T12:30:00Z")));

        mockMvc.perform(get("/api/v1/ai-chat/sessions/session-1").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Chat session retrieved successfully."))
                .andExpect(jsonPath("$.data.sessionId").value("session-1"))
                .andExpect(jsonPath("$.data.messages").isArray())
                .andExpect(jsonPath("$.data.contextReferences").isArray());
    }

    @Test
    void getSessionReturns404ForMissingOrUnownedSession() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true));
        when(chatSessionRepository.findByUidAndSessionId("uid-123", "other-session"))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/ai-chat/sessions/other-session").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Chat session not found."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()));
    }

    @Test
    void deleteSessionDeletesOwnedSession() throws Exception {
        ChatSessionDocument session = session("session-1", "2026-07-04T12:30:00Z");
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true));
        when(chatSessionRepository.findByUidAndSessionId("uid-123", "session-1"))
                .thenReturn(Optional.of(session));

        mockMvc.perform(delete("/api/v1/ai-chat/sessions/session-1").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Chat session deleted successfully."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()));

        verify(chatSessionRepository).delete(session);
    }

    @Test
    void deleteSessionReturns404ForMissingOrUnownedSession() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true));
        when(chatSessionRepository.findByUidAndSessionId("uid-123", "other-session"))
                .thenReturn(Optional.empty());

        mockMvc.perform(delete("/api/v1/ai-chat/sessions/other-session").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Chat session not found."));

        verify(chatSessionRepository, never()).delete(any());
    }

    private MockHttpServletRequestBuilder postSession(String body) {
        return post("/api/v1/ai-chat/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private String validCreateJson() {
        return """
                {
                  "title": "Ask about my latest report"
                }
                """;
    }

    private ChatSessionDocument session(String sessionId, String updatedAt) {
        return new ChatSessionDocument(
                sessionId,
                "uid-123",
                sessionId,
                "Chat title",
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse(updatedAt),
                List.of(),
                List.of());
    }
    @Test
    void sendMessageAuthenticatedSuccessHasOnlyPublicEnvelopeFields() throws Exception {
        prepareMessageSuccess();
        mockMvc.perform(postMessage("{\"content\":\"  Hello  \"}").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Assistant response generated successfully."))
                .andExpect(jsonPath("$.data.userMessage.content").value("Hello"))
                .andExpect(jsonPath("$.data.userMessage.role").value("USER"))
                .andExpect(jsonPath("$.data.userMessage.messageId").exists())
                .andExpect(jsonPath("$.data.userMessage.contextReferences").isEmpty())
                .andExpect(jsonPath("$.data.assistantMessage.content").value("Hello from the assistant."))
                .andExpect(jsonPath("$.data.assistantMessage.role").value("ASSISTANT"))
                .andExpect(jsonPath("$.data.assistantMessage.createdAt").exists())
                .andExpect(jsonPath("$.data.assistantMessage.contextReferences").isEmpty())
                .andExpect(jsonPath("$.data.session.sessionId").value("session-1"))
                .andExpect(jsonPath("$.data.session.title").value("Persisted title"))
                .andExpect(jsonPath("$.data.session.updatedAt").exists())
                .andExpect(jsonPath("$.data.session.uid").doesNotExist())
                .andExpect(jsonPath("$.data.session.firestoreDocumentId").doesNotExist())
                .andExpect(jsonPath("$.data.assistantMessage.provider").doesNotExist())
                .andExpect(jsonPath("$.data.assistantMessage.retrievalQuestion").doesNotExist())
                .andExpect(jsonPath("$.errors", nullValue()));
    }

    @Test
    void sendMessageRequiresFirebaseAuthentication() throws Exception {
        mockMvc.perform(postMessage("{\"content\":\"Hello\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required."));
        org.mockito.Mockito.verifyNoInteractions(aiProvider, retrievalManager, chatSessionRepository);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "{\"content\":\" \"}", "{\"content\":null}",
            "{\"content\":\"Hello\",\"contextType\":\"medical_report\",\"contextId\":\"rep\"}",
            "{\"content\":\"Hello\",\"contextId\":\"rep\"}",
            "{\"content\":\"Hello\",\"contextType\":\"SENSOR_READING\",\"contextId\":\"sensor\"}",
            "{\"content\":\"Hello\",\"contextType\":\"MEDICAL_REPORT\"}"})
    void sendMessageInvalidInputReturns422(String body) throws Exception {
        authenticateMessage();
        mockMvc.perform(postMessage(body).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.errors[0].field").exists())
                .andExpect(jsonPath("$.errors[0].message").exists());
        org.mockito.Mockito.verifyNoInteractions(chatSessionRepository, aiProvider, retrievalManager);
    }

    @Test
    void sendMessageOverlongContentReturns422() throws Exception {
        authenticateMessage();
        mockMvc.perform(postMessage("{\"content\":\"" + "a".repeat(4001) + "\"}")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field").value("content"));
    }

    @Test
    void sendMessageMissingOrUnownedReturns404() throws Exception {
        authenticateMessage();
        when(chatSessionRepository.findByUidAndSessionId("uid-123", "session-1")).thenReturn(Optional.empty());
        mockMvc.perform(postMessage("{\"content\":\"Hello\"}").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Chat session not found."));
        org.mockito.Mockito.verifyNoInteractions(aiProvider, retrievalManager);
    }

    @Test
    void providerFailureReturnsSanitized500() throws Exception {
        prepareMessageSuccess();
        when(aiProvider.generateText(any(), any())).thenThrow(new AiProviderException(
                AiProviderException.Reason.AUTHENTICATION, "Claude Anthropic private upstream body"));
        mockMvc.perform(postMessage("{\"content\":\"Hello\"}").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Unable to generate a response. Please try again later."))
                .andExpect(jsonPath("$.data", nullValue())).andExpect(jsonPath("$.errors", nullValue()));
        verify(chatSessionRepository, never()).appendExchange(any(), any(), any(), any());
    }

    @Test
    void embeddingFailureReturnsSanitized500() throws Exception {
        prepareMessageSuccess();
        when(retrievalManager.retrieve(any())).thenThrow(new EmbeddingProviderException(
                EmbeddingProviderException.Reason.AUTHENTICATION, "Gemini private upstream body"));
        mockMvc.perform(postMessage("{\"content\":\"Hello\"}").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Unable to generate a response. Please try again later."));
        verify(chatSessionRepository, never()).appendExchange(any(), any(), any(), any());
        org.mockito.Mockito.verifyNoInteractions(aiProvider);
    }

    private void authenticateMessage() {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true));
    }

    private void prepareMessageSuccess() {
        authenticateMessage();
        when(chatSessionRepository.findByUidAndSessionId("uid-123", "session-1"))
                .thenReturn(Optional.of(session("session-1", "2026-07-04T12:30:00Z")));
        when(retrievalManager.retrieve(any())).thenReturn(new RetrievalResult(
                RetrievalMode.NONE, List.of(), List.of()));
        when(aiProvider.generateText(any(), any())).thenReturn("Hello from the assistant.");
        when(chatSessionRepository.appendExchange(any(), any(), any(), any())).thenAnswer(call -> {
            ChatMessageDocument user = call.getArgument(2);
            ChatMessageDocument assistant = call.getArgument(3);
            return new ChatSessionDocument("internal-document-id", "uid-123", "session-1", "Persisted title",
                    Instant.EPOCH, assistant.createdAt(), List.of(user, assistant), assistant.contextReferences());
        });
    }

    private MockHttpServletRequestBuilder postMessage(String body) {
        return post("/api/v1/ai-chat/sessions/session-1/messages").contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
