package com.repocare.backend.common.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.repository.ProfileUpdateRepository;
import com.repocare.backend.firebase.repository.RegistrationCompletionRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * CC-1: a request value that the framework rejects (a health value in a wrong-type JSON field or query parameter) must
 * never reach a log line. The response stays the standard 400 body.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class RequestValueLoggingTests {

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
    private ProfileUpdateRepository profileUpdateRepository;

    @MockitoBean
    private RegistrationCompletionRepository registrationCompletionRepository;

    @BeforeEach
    void setUp() {
        when(tokenVerifier.verify("log-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("uid-log", "user@example.com", "User", true));
    }

    @Test
    void wrongTypeWeightInProfileUpdateIsNotLogged(CapturedOutput output) throws Exception {
        String body = """
                {"fullName":"Log User","age":30,"gender":"MALE","heightCm":175,"weightKg":"85kg"}
                """;

        mockMvc.perform(put("/api/v1/profile").header("Authorization", "Bearer log-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Bad request."))
                .andExpect(jsonPath("$.errors").doesNotExist());

        assertThat(output.getAll()).doesNotContain("85kg");
        assertThat(output.getOut()).containsPattern(
                "WARN .*Request rejected with 400: org.springframework.http.converter.HttpMessageNotReadableException "
                        + "path=/api/v1/profile");
        verify(profileUpdateRepository, never()).updateProfile(any(), any());
    }

    @Test
    void malformedRegistrationJsonIsNotLogged(CapturedOutput output) throws Exception {
        mockMvc.perform(post("/api/v1/auth/complete-registration").header("Authorization", "Bearer log-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"heightCm\": 175cm-SENTINEL}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Bad request."));

        assertThat(output.getAll()).doesNotContain("175cm-SENTINEL");
        verify(registrationCompletionRepository, never()).completeRegistration(any(), any());
    }

    @Test
    void wrongTypeQueryParameterIsNotLogged(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/api/v1/sensor-readings").param("limit", "85kg")
                        .header("Authorization", "Bearer log-token"))
                .andExpect(status().isBadRequest());

        assertThat(output.getAll()).doesNotContain("85kg");
    }
}
