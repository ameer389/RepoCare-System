package com.repocare.backend.notification;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.repository.NotificationRegistrationRepository;
import com.repocare.backend.notification.dto.RegisterNotificationRequest;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationRegistrationHttpBoundaryTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);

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
    private NotificationRegistrationRepository repository;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
    }

    @Test
    void authenticatedPutReturnsNoTokenOrRegistrationData() throws Exception {
        String token = "very-private-fcm-token";

        String response = mockMvc.perform(put("/api/v1/notifications/registration")
                        .header("Authorization", "Bearer valid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"installationId\":\"installation-1\",\"fcmToken\":\"" + token
                                + "\",\"platform\":\"ANDROID\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()))
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(response).doesNotContain(token, "fcmToken");
        verify(repository).upsert(org.mockito.ArgumentMatchers.eq("uid-123"),
                org.mockito.ArgumentMatchers.eq("installation-1"),
                org.mockito.ArgumentMatchers.eq(token),
                org.mockito.ArgumentMatchers.eq("ANDROID"), any());
    }

    @Test
    void authenticatedDeleteReturnsNullDataWithoutToken() throws Exception {
        mockMvc.perform(delete("/api/v1/notifications/registration/installation-1")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));

        verify(repository).delete("uid-123", "installation-1");
    }

    @Test
    void unauthenticatedRegistrationRequestsReturnUnauthorized() throws Exception {
        mockMvc.perform(put("/api/v1/notifications/registration")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"installationId\":\"a\",\"fcmToken\":\"secret\",\"platform\":\"ANDROID\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/notifications/registration/a"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(repository);
    }

    @Test
    void blankFieldsReturnUnprocessableEntityWithoutLeakingToken() throws Exception {
        for (String body : new String[]{
                "{}",
                "{\"installationId\":\"  \",\"fcmToken\":\"secret\",\"platform\":\"ANDROID\"}",
                "{\"installationId\":\"a\",\"fcmToken\":\"  \",\"platform\":\"ANDROID\"}",
                "{\"installationId\":\"a\",\"fcmToken\":\"secret\",\"platform\":\"  \"}"}) {
            String response = mockMvc.perform(put("/api/v1/notifications/registration")
                            .header("Authorization", "Bearer valid-token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.message").value("Validation failed."))
                    .andReturn().getResponse().getContentAsString();
            org.assertj.core.api.Assertions.assertThat(response).doesNotContain("secret");
        }
        verifyNoInteractions(repository);
    }
}
