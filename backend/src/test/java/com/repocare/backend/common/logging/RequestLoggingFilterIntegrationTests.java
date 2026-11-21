package com.repocare.backend.common.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.ai.retrieval.RetrievalMode;
import com.repocare.backend.ai.retrieval.RetrievalResult;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class RequestLoggingFilterIntegrationTests {

    private static final Pattern UUID_PATTERN =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final String TOKEN = "tok-Zq81-distinctive-firebase-token";
    private static final String CHAT_SENTINEL = "PURPLE-ARMADILLO-7731 my hemoglobin was 87.65";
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

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify(TOKEN))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-log-1", "user@example.com", "User", true));
    }

    @Test
    void completedRequestLogsMethodPathStatusDurationAndRequestId(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/test/logging/ok?secretQuery=abc").header("Authorization", "Bearer " + TOKEN)
                        .header(RequestLoggingFilter.REQUEST_ID_HEADER, "req-line-0001"))
                .andExpect(status().isOk());

        assertThat(output.getOut()).containsPattern(
                "INFO .*\\[req-line-0001,uid-log-1\\] .*GET /test/logging/ok -> 200 \\(\\d+ ms\\)");
        assertThat(output.getOut()).doesNotContain("secretQuery");
    }

    @Test
    void actuatorRequestsAreNotLoggedAndCarryNoRequestId(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(RequestLoggingFilter.REQUEST_ID_HEADER));

        assertThat(output.getOut()).doesNotContain("/actuator/health ->");
    }

    @Test
    void validIncomingRequestIdIsReused() throws Exception {
        mockMvc.perform(get("/test/logging/ok").header("Authorization", "Bearer " + TOKEN)
                        .header(RequestLoggingFilter.REQUEST_ID_HEADER, "Client-Req-42"))
                .andExpect(header().string(RequestLoggingFilter.REQUEST_ID_HEADER, "Client-Req-42"));
    }

    @Test
    void invalidIncomingRequestIdIsReplacedWithUuid(CapturedOutput output) throws Exception {
        for (String invalid : List.of("bad id!", "a".repeat(65), "x;rm -rf", "")) {
            String returned = mockMvc.perform(get("/test/logging/ok").header("Authorization", "Bearer " + TOKEN)
                            .header(RequestLoggingFilter.REQUEST_ID_HEADER, invalid))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getHeader(RequestLoggingFilter.REQUEST_ID_HEADER);
            assertThat(returned).isNotEqualTo(invalid).matches(UUID_PATTERN);
        }
        assertThat(output.getOut()).doesNotContain("bad id!", "x;rm -rf");
    }

    @Test
    void missingRequestIdIsGenerated() throws Exception {
        String returned = mockMvc.perform(get("/test/logging/ok").header("Authorization", "Bearer " + TOKEN))
                .andReturn().getResponse().getHeader(RequestLoggingFilter.REQUEST_ID_HEADER);
        assertThat(returned).matches(UUID_PATTERN);
    }

    @Test
    void unauthenticatedRequestIsLoggedWith401AndStillCarriesRequestId(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/test/logging/ok").header(RequestLoggingFilter.REQUEST_ID_HEADER, "req-unauth-1"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(RequestLoggingFilter.REQUEST_ID_HEADER, "req-unauth-1"));

        assertThat(output.getOut()).containsPattern("\\[req-unauth-1,\\] .*GET /test/logging/ok -> 401 \\(\\d+ ms\\)");
    }

    @Test
    void unhandledExceptionIsLoggedOnceAtErrorAndPropagatesUnchanged(CapturedOutput output) {
        assertThatThrownBy(() -> mockMvc.perform(get("/test/logging/boom")
                        .header("Authorization", "Bearer " + TOKEN)
                        .header(RequestLoggingFilter.REQUEST_ID_HEADER, "req-boom-1")))
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("logging-test-boom");

        String out = output.getOut();
        assertThat(out).containsPattern("ERROR .*\\[req-boom-1,uid-log-1\\] .*Unhandled exception for GET /test/logging/boom");
        assertThat(count(out, "Unhandled exception for GET /test/logging/boom")).isEqualTo(1);
        assertThat(out).containsPattern("\\[req-boom-1,uid-log-1\\] .*GET /test/logging/boom -> 500 \\(\\d+ ms\\)");
    }

    @Test
    void aiFailureDoesNotLeakTokenOrChatMessage(CapturedOutput output) throws Exception {
        when(chatSessionRepository.findByUidAndSessionId("uid-log-1", "session-1")).thenReturn(Optional.of(
                new ChatSessionDocument("session-1", "uid-log-1", "session-1", "Chat", Instant.EPOCH, Instant.EPOCH,
                        List.of(), List.of())));
        // D2 requires approved evidence for medical generation; keep this test on the provider-failure path.
        when(retrievalManager.retrieve(any())).thenReturn(new RetrievalResult(RetrievalMode.MAYO_ONLY, List.of(), List.of(
                new MayoKnowledgeSearchResult("synthetic-chunk", "MAYO", MayoSourceDocument.STANDARD, "v1", "HGB",
                        "Hemoglobin", "Interpretation", 1, 1, 1, "HGB", "CBC", "Synthetic hemoglobin reference.", "hash", 0.5))));
        when(aiProvider.generateText(any(), any())).thenThrow(new AiProviderException(
                AiProviderException.Reason.TEMPORARY_FAILURE, "The AI provider is temporarily unavailable."));

        mockMvc.perform(post("/api/v1/ai-chat/sessions/session-1/messages")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"" + CHAT_SENTINEL + "\"}"))
                .andExpect(status().isInternalServerError());

        String out = output.getAll();
        assertThat(out).contains("Request failed with 500: com.repocare.backend.ai.AiProviderException "
                + "reason=TEMPORARY_FAILURE");
        assertThat(out).containsPattern("POST /api/v1/ai-chat/sessions/session-1/messages -> 500");
        assertThat(out).doesNotContain(TOKEN, "PURPLE-ARMADILLO", "87.65", "Bearer");
        verify(aiProvider).generateText(any(), any());
        verify(chatSessionRepository, never()).appendExchange(any(), any(), any(), any());
    }

    @Test
    void validationFailureOnChatMessageDoesNotLeakContent(CapturedOutput output) throws Exception {
        String overlong = "TANGERINE-OCELOT-5519-".repeat(200);

        mockMvc.perform(post("/api/v1/ai-chat/sessions/session-1/messages")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"" + overlong + "\"}"))
                .andExpect(status().isUnprocessableEntity());

        String out = output.getAll();
        assertThat(out).containsPattern("WARN .*Request rejected with 422: \\S+Exception");
        assertThat(out).doesNotContain("TANGERINE-OCELOT", TOKEN);
    }

    private static int count(String text, String needle) {
        int count = 0;
        for (int index = text.indexOf(needle); index >= 0; index = text.indexOf(needle, index + 1)) {
            count++;
        }
        return count;
    }

    @TestConfiguration
    static class TestEndpointsConfig {

        @Bean
        LoggingTestEndpoints loggingTestEndpoints() {
            return new LoggingTestEndpoints();
        }
    }

    @RestController
    static class LoggingTestEndpoints {

        @GetMapping("/test/logging/ok")
        String ok() {
            return "ok";
        }

        @GetMapping("/test/logging/boom")
        String boom() {
            throw new IllegalStateException("logging-test-boom");
        }
    }
}
