package com.repocare.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.UserDocument;
import com.repocare.backend.firebase.repository.RegistrationCompletionRepository;
import com.repocare.backend.firebase.repository.UserRepository;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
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
class AuthControllerIntegrationTests {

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
    private UserRepository userRepository;

    @MockitoBean
    private RegistrationCompletionRepository registrationCompletionRepository;

    @BeforeEach
    void resetMocks() {
        reset(registrationCompletionRepository);
    }

    @Test
    void meWithoutAuthenticationReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()));
    }

    @Test
    void meUsesAuthenticatedPrincipalUid() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "principal-uid",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("principal-uid"))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uid").value("principal-uid"));

        verify(userRepository).findByUid("principal-uid");
    }

    @Test
    void meReturnsExistingUserDocumentThroughApiDto() throws Exception {
        UserDocument userDocument = new UserDocument(
                "uid-123",
                "stored@example.com",
                "Stored User",
                "https://example.com/photo.png",
                true,
                Instant.parse("2026-08-21T10:15:30Z"),
                Instant.parse("2026-08-21T10:20:30Z"));

        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("uid-123"))
                .thenReturn(Optional.of(userDocument));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Authenticated successfully."))
                .andExpect(jsonPath("$.data.uid").value("uid-123"))
                .andExpect(jsonPath("$.data.email").value("stored@example.com"))
                .andExpect(jsonPath("$.data.displayName").value("Stored User"))
                .andExpect(jsonPath("$.data.profileCompleted").value(true))
                .andExpect(jsonPath("$.data.photoUrl").doesNotExist())
                .andExpect(jsonPath("$.data.createdAt").doesNotExist())
                .andExpect(jsonPath("$.data.updatedAt").doesNotExist())
                .andExpect(jsonPath("$.errors", nullValue()))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void meReturnsProfileIncompleteWhenUserDocumentDoesNotExist() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "new-firebase-uid",
                        "new@example.com",
                        "New User",
                        true));
        when(userRepository.findByUid("new-firebase-uid"))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Authenticated successfully."))
                .andExpect(jsonPath("$.data.uid").value("new-firebase-uid"))
                .andExpect(jsonPath("$.data.email").value("new@example.com"))
                .andExpect(jsonPath("$.data.displayName").value("New User"))
                .andExpect(jsonPath("$.data.profileCompleted").value(false));
    }

    @Test
    void meFallsBackToPrincipalForPartialNotificationOnlyUserDocument() throws Exception {
        UserDocument partialUser = new UserDocument(
                "uid-123", null, null, null, null, null, null);
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123", "principal@example.com", "Principal User", true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(partialUser));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uid").value("uid-123"))
                .andExpect(jsonPath("$.data.email").value("principal@example.com"))
                .andExpect(jsonPath("$.data.displayName").value("Principal User"))
                .andExpect(jsonPath("$.data.profileCompleted").value(false));
    }

    @Test
    void meFallsBackToPrincipalForBlankStoredIdentityAndExplicitFalseCompletion() throws Exception {
        UserDocument partialUser = new UserDocument(
                "uid-123", "  ", "\t", null, false, null, null);
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123", "principal@example.com", "Principal User", true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(partialUser));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uid").value("uid-123"))
                .andExpect(jsonPath("$.data.email").value("principal@example.com"))
                .andExpect(jsonPath("$.data.displayName").value("Principal User"))
                .andExpect(jsonPath("$.data.profileCompleted").value(false));
    }

    @Test
    void meDoesNotExposeFirestoreDocumentFields() throws Exception {
        UserDocument userDocument = new UserDocument(
                "uid-123",
                "stored@example.com",
                "Stored User",
                "https://example.com/photo.png",
                false,
                Instant.parse("2026-08-21T10:15:30Z"),
                Instant.parse("2026-08-21T10:20:30Z"));

        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("uid-123"))
                .thenReturn(Optional.of(userDocument));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uid").value("uid-123"))
                .andExpect(jsonPath("$.data.email").value("stored@example.com"))
                .andExpect(jsonPath("$.data.displayName").value("Stored User"))
                .andExpect(jsonPath("$.data.profileCompleted").value(false))
                .andExpect(jsonPath("$.data.photoUrl").doesNotExist())
                .andExpect(jsonPath("$.data.createdAt").doesNotExist())
                .andExpect(jsonPath("$.data.updatedAt").doesNotExist());
    }

    @Test
    void completeRegistrationWithoutAuthenticationReturns401() throws Exception {
        mockMvc.perform(postCompleteRegistration(validRegistrationJson()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()));
    }

    @Test
    void completeRegistrationUsesAuthenticatedPrincipalUidInsteadOfRequestBody() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "principal-uid",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("principal-uid"))
                .thenReturn(Optional.empty());

        String body = """
                {
                  "uid": "body-uid",
                  "fullName": "Ahmed Ali",
                  "age": 22,
                  "gender": "MALE",
                  "heightCm": 175,
                  "weightKg": 70,
                  "chronicConditions": [],
                  "healthGoals": []
                }
                """;

        mockMvc.perform(postCompleteRegistration(body).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.profileCompleted").value(true));

        ArgumentCaptor<UserDocument> userCaptor = ArgumentCaptor.forClass(UserDocument.class);
        ArgumentCaptor<HealthProfileDocument> profileCaptor = ArgumentCaptor.forClass(HealthProfileDocument.class);
        verify(registrationCompletionRepository).completeRegistration(userCaptor.capture(), profileCaptor.capture());
        assertThat(userCaptor.getValue().getUid()).isEqualTo("principal-uid");
        assertThat(profileCaptor.getValue().getUid()).isEqualTo("principal-uid");
    }

    @Test
    void completeRegistrationWritesCorrectUserAndHealthProfileData() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "firebase@example.com",
                        "Firebase Name",
                        true));
        when(userRepository.findByUid("uid-123"))
                .thenReturn(Optional.empty());

        mockMvc.perform(postCompleteRegistration(validRegistrationJson()).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Registration completed successfully."))
                .andExpect(jsonPath("$.data.profileCompleted").value(true))
                .andExpect(jsonPath("$.data.uid").doesNotExist())
                .andExpect(jsonPath("$.data.createdAt").doesNotExist())
                .andExpect(jsonPath("$.errors", nullValue()))
                .andExpect(jsonPath("$.timestamp").exists());

        ArgumentCaptor<UserDocument> userCaptor = ArgumentCaptor.forClass(UserDocument.class);
        ArgumentCaptor<HealthProfileDocument> profileCaptor = ArgumentCaptor.forClass(HealthProfileDocument.class);
        verify(registrationCompletionRepository).completeRegistration(userCaptor.capture(), profileCaptor.capture());

        UserDocument userDocument = userCaptor.getValue();
        assertThat(userDocument.getUid()).isEqualTo("uid-123");
        assertThat(userDocument.getEmail()).isEqualTo("firebase@example.com");
        assertThat(userDocument.getDisplayName()).isEqualTo("Ahmed Ali");
        assertThat(userDocument.getProfileCompleted()).isTrue();
        assertThat(userDocument.getCreatedAt()).isNotNull();
        assertThat(userDocument.getUpdatedAt()).isNotNull();

        HealthProfileDocument healthProfileDocument = profileCaptor.getValue();
        assertThat(healthProfileDocument.getUid()).isEqualTo("uid-123");
        assertThat(healthProfileDocument.getAge()).isEqualTo(22);
        assertThat(healthProfileDocument.getGender()).isEqualTo("MALE");
        assertThat(healthProfileDocument.getHeightCm()).isEqualTo(175.0);
        assertThat(healthProfileDocument.getWeightKg()).isEqualTo(70.0);
        assertThat(healthProfileDocument.getChronicConditions()).containsExactly("HYPERTENSION");
        assertThat(healthProfileDocument.getHealthGoals())
                .containsExactly("MONITOR_VITAL_SIGNS", "UNDERSTAND_MEDICAL_REPORTS");
        assertThat(healthProfileDocument.getAllergies()).isEmpty();
        assertThat(healthProfileDocument.getMedications()).isEmpty();
        assertThat(healthProfileDocument.getUpdatedAt()).isNotNull();
    }

    @Test
    void completeRegistrationCanCompletePartialNotificationOnlyUserAndInitializeCreatedAt() throws Exception {
        UserDocument partialUser = new UserDocument(
                "uid-123", null, null, null, null, null, null);
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123", "firebase@example.com", "Firebase Name", true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(partialUser));
        Instant before = Instant.now();

        mockMvc.perform(postCompleteRegistration(validRegistrationJson()).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.profileCompleted").value(true));

        Instant after = Instant.now();
        ArgumentCaptor<UserDocument> userCaptor = ArgumentCaptor.forClass(UserDocument.class);
        verify(registrationCompletionRepository).completeRegistration(userCaptor.capture(), any());
        UserDocument completedUser = userCaptor.getValue();
        assertThat(completedUser.getUid()).isEqualTo("uid-123");
        assertThat(completedUser.getEmail()).isEqualTo("firebase@example.com");
        assertThat(completedUser.getDisplayName()).isEqualTo("Ahmed Ali");
        assertThat(completedUser.getProfileCompleted()).isTrue();
        assertThat(completedUser.getCreatedAt()).isBetween(before, after);
        assertThat(completedUser.getUpdatedAt()).isEqualTo(completedUser.getCreatedAt());
    }

    @Test
    void completeRegistrationPreservesExistingPartialUserCreatedAt() throws Exception {
        Instant createdAt = Instant.parse("2026-08-20T10:15:30Z");
        UserDocument partialUser = new UserDocument(
                "uid-123", null, null, null, false, createdAt, createdAt);
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123", "firebase@example.com", "Firebase Name", true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(partialUser));

        mockMvc.perform(postCompleteRegistration(validRegistrationJson()).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.profileCompleted").value(true));

        ArgumentCaptor<UserDocument> userCaptor = ArgumentCaptor.forClass(UserDocument.class);
        verify(registrationCompletionRepository).completeRegistration(userCaptor.capture(), any());
        assertThat(userCaptor.getValue().getCreatedAt()).isEqualTo(createdAt);
    }

    @Test
    void completeRegistrationRejectsInvalidRequest() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "firebase@example.com",
                        "Firebase Name",
                        true));

        String invalidBody = """
                {
                  "fullName": "",
                  "age": 0,
                  "gender": "OTHER",
                  "heightCm": 30,
                  "weightKg": 1
                }
                """;

        mockMvc.perform(postCompleteRegistration(invalidBody).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors").isArray());

        verify(registrationCompletionRepository, never()).completeRegistration(
                any(),
                any());
    }

    @Test
    void completeRegistrationDoesNotWriteWhenAlreadyComplete() throws Exception {
        Instant createdAt = Instant.parse("2026-08-20T10:15:30Z");
        UserDocument existingUser = new UserDocument(
                "uid-123",
                "old@example.com",
                "Old Name",
                "https://example.com/photo.png",
                true,
                createdAt,
                Instant.parse("2026-08-20T10:20:30Z"));

        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "firebase@example.com",
                        "Firebase Name",
                        true));
        when(userRepository.findByUid("uid-123"))
                .thenReturn(Optional.of(existingUser));

        mockMvc.perform(postCompleteRegistration(validRegistrationJson()).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.profileCompleted").value(true));

        verify(registrationCompletionRepository, never()).completeRegistration(
                any(),
                any());
    }

    private MockHttpServletRequestBuilder postCompleteRegistration(
            String body
    ) {
        return post("/api/v1/auth/complete-registration")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private String validRegistrationJson() {
        return """
                {
                  "fullName": "Ahmed Ali",
                  "age": 22,
                  "gender": "MALE",
                  "heightCm": 175,
                  "weightKg": 70,
                  "chronicConditions": [
                    "HYPERTENSION"
                  ],
                  "healthGoals": [
                    "MONITOR_VITAL_SIGNS",
                    "UNDERSTAND_MEDICAL_REPORTS"
                  ]
                }
                """;
    }
}
