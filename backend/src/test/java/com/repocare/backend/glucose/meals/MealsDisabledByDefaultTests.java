package com.repocare.backend.glucose.meals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Without {@code repocare.glucose.meals.enabled=true} the meal routes and service do not exist. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MealsDisabledByDefaultTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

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

    @Test
    void theMealRoutesAreNotRegistered() throws Exception {
        when(tokenVerifier.verify("valid-token")).thenReturn(
                new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true));
        assertThat(context.getBeanNamesForType(MealIntelligenceService.class)).isEmpty();
        assertThat(context.getBeanNamesForType(MealController.class)).isEmpty();
        mockMvc.perform(get("/api/v1/glucose/meals/prompts").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isNotFound());
    }
}
