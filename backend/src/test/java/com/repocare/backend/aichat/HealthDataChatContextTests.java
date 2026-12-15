package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.healthdata.HealthDataChatService;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.FirebaseTokenVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** The full application context starts with both health-data chat flags on and wires the service into the chat. */
@SpringBootTest(properties = {"repocare.ai.health-data-chat.google-health.enabled=true",
        "repocare.ai.health-data-chat.glucose.enabled=true"})
@ActiveProfiles("test")
class HealthDataChatContextTests {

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

    @Autowired
    private ApplicationContext context;

    @Test
    void contextStartsWithTheFlagsOnAndTheChatUsesTheService() throws Exception {
        var service = context.getBean(HealthDataChatService.class);
        assertThat(service.enabled()).isTrue();
        var field = AiChatMessageService.class.getDeclaredField("healthDataChat");
        field.setAccessible(true);
        assertThat(field.get(context.getBean(AiChatMessageService.class))).isSameAs(service);
    }
}
