package com.repocare.backend.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.firebase.document.HealthProfileDocument;
import com.repocare.backend.firebase.document.UserDocument;
import com.repocare.backend.firebase.repository.HealthProfileRepository;
import com.repocare.backend.firebase.repository.ProfileUpdateRepository;
import com.repocare.backend.firebase.repository.RegistrationCompletionRepository;
import com.repocare.backend.firebase.repository.UserRepository;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileControllerIntegrationTests {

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
    private HealthProfileRepository healthProfileRepository;

    @MockitoBean
    private RegistrationCompletionRepository registrationCompletionRepository;

    @MockitoBean
    private ProfileUpdateRepository profileUpdateRepository;

    @Test
    void profileWithoutAuthenticationReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()));
    }

    @Test
    void profileUsesAuthenticatedPrincipalUidOnly() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "principal-uid",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("principal-uid")).thenReturn(Optional.of(userDocument("principal-uid")));
        when(healthProfileRepository.findByUid("principal-uid"))
                .thenReturn(Optional.of(healthProfileDocument("principal-uid")));

        mockMvc.perform(get("/api/v1/profile?uid=body-uid").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uid").value("principal-uid"));

        verify(userRepository).findByUid("principal-uid");
        verify(healthProfileRepository).findByUid("principal-uid");
    }

    @Test
    void profileReturnsCombinedUserAndHealthProfileDto() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(userDocument("uid-123")));
        when(healthProfileRepository.findByUid("uid-123")).thenReturn(Optional.of(healthProfileDocument("uid-123")));

        mockMvc.perform(get("/api/v1/profile").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Profile retrieved successfully."))
                .andExpect(jsonPath("$.data.uid").value("uid-123"))
                .andExpect(jsonPath("$.data.email").value("stored@example.com"))
                .andExpect(jsonPath("$.data.fullName").value("Stored User"))
                .andExpect(jsonPath("$.data.age").value(22))
                .andExpect(jsonPath("$.data.gender").value("MALE"))
                .andExpect(jsonPath("$.data.heightCm").value(175.0))
                .andExpect(jsonPath("$.data.weightKg").value(70.0))
                .andExpect(jsonPath("$.data.chronicConditions[0]").value("HYPERTENSION"))
                .andExpect(jsonPath("$.data.healthGoals[0]").value("MONITOR_VITAL_SIGNS"))
                .andExpect(jsonPath("$.data.allergies[0]").value("PEANUTS"))
                .andExpect(jsonPath("$.data.medications[0]").value("AMLODIPINE"))
                .andExpect(jsonPath("$.errors", nullValue()))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void profileDoesNotExposeFirestoreInternalFields() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(userDocument("uid-123")));
        when(healthProfileRepository.findByUid("uid-123")).thenReturn(Optional.of(healthProfileDocument("uid-123")));

        mockMvc.perform(get("/api/v1/profile").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayName").doesNotExist())
                .andExpect(jsonPath("$.data.photoUrl").doesNotExist())
                .andExpect(jsonPath("$.data.profileCompleted").doesNotExist())
                .andExpect(jsonPath("$.data.createdAt").doesNotExist())
                .andExpect(jsonPath("$.data.updatedAt").doesNotExist());
    }

    @Test
    void profileReturns404WhenHealthProfileDoesNotExist() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(userDocument("uid-123")));
        when(healthProfileRepository.findByUid("uid-123")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/profile").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Profile not found."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()));
    }

    @Test
    void profileReturns404WhenRegistrationIsIncomplete() throws Exception {
        UserDocument incompleteUser = userDocument("uid-123");
        incompleteUser.setProfileCompleted(false);

        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(incompleteUser));

        mockMvc.perform(get("/api/v1/profile").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Profile not found."));
    }

    @Test
    void updateProfileWithoutAuthenticationReturns401() throws Exception {
        mockMvc.perform(putProfile(validUpdateJson()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()));
    }

    @Test
    void updateProfileUsesAuthenticatedPrincipalUidOnly() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "principal-uid",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("principal-uid")).thenReturn(Optional.of(userDocument("principal-uid")));
        when(healthProfileRepository.findByUid("principal-uid"))
                .thenReturn(Optional.of(healthProfileDocument("principal-uid")));

        String body = """
                {
                  "uid": "body-uid",
                  "fullName": "Updated User",
                  "age": 31,
                  "gender": "FEMALE",
                  "heightCm": 166,
                  "weightKg": 61,
                  "chronicConditions": [],
                  "healthGoals": [],
                  "allergies": [],
                  "medications": []
                }
                """;

        mockMvc.perform(putProfile(body).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.success").value(true));

        ArgumentCaptor<UserDocument> userCaptor = ArgumentCaptor.forClass(UserDocument.class);
        ArgumentCaptor<HealthProfileDocument> profileCaptor = ArgumentCaptor.forClass(HealthProfileDocument.class);
        verify(profileUpdateRepository).updateProfile(userCaptor.capture(), profileCaptor.capture());
        assertThat(userCaptor.getValue().getUid()).isEqualTo("principal-uid");
        assertThat(profileCaptor.getValue().getUid()).isEqualTo("principal-uid");
    }

    @Test
    void updateProfilePersistsCorrectFieldsAndPreservesUnownedFields() throws Exception {
        UserDocument existingUser = userDocument("uid-123");
        HealthProfileDocument existingProfile = healthProfileDocument("uid-123");

        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(existingUser));
        when(healthProfileRepository.findByUid("uid-123")).thenReturn(Optional.of(existingProfile));

        mockMvc.perform(putProfile(validUpdateJson()).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Profile updated successfully."))
                .andExpect(jsonPath("$.data.success").value(true))
                .andExpect(jsonPath("$.data.message").value("Profile updated successfully."))
                .andExpect(jsonPath("$.data.updatedAt").exists())
                .andExpect(jsonPath("$.data.uid").doesNotExist())
                .andExpect(jsonPath("$.data.email").doesNotExist())
                .andExpect(jsonPath("$.errors", nullValue()))
                .andExpect(jsonPath("$.timestamp").exists());

        ArgumentCaptor<UserDocument> userCaptor = ArgumentCaptor.forClass(UserDocument.class);
        ArgumentCaptor<HealthProfileDocument> profileCaptor = ArgumentCaptor.forClass(HealthProfileDocument.class);
        verify(profileUpdateRepository).updateProfile(userCaptor.capture(), profileCaptor.capture());

        UserDocument updatedUser = userCaptor.getValue();
        assertThat(updatedUser.getUid()).isEqualTo("uid-123");
        assertThat(updatedUser.getEmail()).isEqualTo("stored@example.com");
        assertThat(updatedUser.getDisplayName()).isEqualTo("Updated User");
        assertThat(updatedUser.getPhotoUrl()).isEqualTo("https://example.com/photo.png");
        assertThat(updatedUser.getProfileCompleted()).isTrue();
        assertThat(updatedUser.getCreatedAt()).isEqualTo(Instant.parse("2026-08-21T10:15:30Z"));
        assertThat(updatedUser.getUpdatedAt()).isNotNull();

        HealthProfileDocument updatedProfile = profileCaptor.getValue();
        assertThat(updatedProfile.getUid()).isEqualTo("uid-123");
        assertThat(updatedProfile.getAge()).isEqualTo(31);
        assertThat(updatedProfile.getGender()).isEqualTo("FEMALE");
        assertThat(updatedProfile.getHeightCm()).isEqualTo(166.0);
        assertThat(updatedProfile.getWeightKg()).isEqualTo(61.0);
        assertThat(updatedProfile.getChronicConditions()).containsExactly("ASTHMA");
        assertThat(updatedProfile.getHealthGoals()).containsExactly("IMPROVE_SLEEP");
        assertThat(updatedProfile.getAllergies()).containsExactly("SHELLFISH");
        assertThat(updatedProfile.getMedications()).containsExactly("VITAMIN_D");
        assertThat(updatedProfile.getUpdatedAt()).isNotNull();
    }

    @Test
    void updateProfilePreservesOptionalListsWhenTheyAreOmitted() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(userDocument("uid-123")));
        when(healthProfileRepository.findByUid("uid-123")).thenReturn(Optional.of(healthProfileDocument("uid-123")));

        String body = """
                {
                  "fullName": "Updated User",
                  "age": 31,
                  "gender": "FEMALE",
                  "heightCm": 166,
                  "weightKg": 61
                }
                """;

        mockMvc.perform(putProfile(body).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk());

        ArgumentCaptor<HealthProfileDocument> profileCaptor = ArgumentCaptor.forClass(HealthProfileDocument.class);
        verify(profileUpdateRepository).updateProfile(any(), profileCaptor.capture());

        HealthProfileDocument updatedProfile = profileCaptor.getValue();
        assertThat(updatedProfile.getChronicConditions()).containsExactly("HYPERTENSION");
        assertThat(updatedProfile.getHealthGoals()).containsExactly("MONITOR_VITAL_SIGNS");
        assertThat(updatedProfile.getAllergies()).containsExactly("PEANUTS");
        assertThat(updatedProfile.getMedications()).containsExactly("AMLODIPINE");
    }

    @Test
    void updateProfileRejectsInvalidRequest() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));

        String invalidBody = """
                {
                  "fullName": "",
                  "age": 0,
                  "gender": "OTHER",
                  "heightCm": 0,
                  "weightKg": 0,
                  "healthGoals": [
                    "IMPROVE_SLEEP",
                    "IMPROVE_SLEEP"
                  ]
                }
                """;

        mockMvc.perform(putProfile(invalidBody).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors").isArray());

        verify(profileUpdateRepository, never()).updateProfile(
                any(),
                any());
    }

    @Test
    void updateProfileReturns404WhenHealthProfileDoesNotExist() throws Exception {
        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(userDocument("uid-123")));
        when(healthProfileRepository.findByUid("uid-123")).thenReturn(Optional.empty());

        mockMvc.perform(putProfile(validUpdateJson()).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Profile not found."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()));

        verify(profileUpdateRepository, never()).updateProfile(
                any(),
                any());
    }

    @Test
    void updateProfileReturns404WhenRegistrationIsIncomplete() throws Exception {
        UserDocument incompleteUser = userDocument("uid-123");
        incompleteUser.setProfileCompleted(false);

        when(tokenVerifier.verify("valid-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(
                        "uid-123",
                        "principal@example.com",
                        "Principal User",
                        true));
        when(userRepository.findByUid("uid-123")).thenReturn(Optional.of(incompleteUser));

        mockMvc.perform(putProfile(validUpdateJson()).header("Authorization", "Bearer valid-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Profile not found."));

        verify(profileUpdateRepository, never()).updateProfile(
                any(),
                any());
    }

    private UserDocument userDocument(String uid) {
        return new UserDocument(
                uid,
                "stored@example.com",
                "Stored User",
                "https://example.com/photo.png",
                true,
                Instant.parse("2026-08-21T10:15:30Z"),
                Instant.parse("2026-08-21T10:20:30Z"));
    }

    private HealthProfileDocument healthProfileDocument(String uid) {
        return new HealthProfileDocument(
                uid,
                22,
                "MALE",
                175.0,
                70.0,
                List.of("HYPERTENSION"),
                List.of("MONITOR_VITAL_SIGNS"),
                List.of("PEANUTS"),
                List.of("AMLODIPINE"),
                Instant.parse("2026-08-21T10:20:30Z"));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder putProfile(
            String body
    ) {
        return put("/api/v1/profile")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private String validUpdateJson() {
        return """
                {
                  "fullName": "Updated User",
                  "age": 31,
                  "gender": "FEMALE",
                  "heightCm": 166,
                  "weightKg": 61,
                  "chronicConditions": [
                    "ASTHMA"
                  ],
                  "healthGoals": [
                    "IMPROVE_SLEEP"
                  ],
                  "allergies": [
                    "SHELLFISH"
                  ],
                  "medications": [
                    "VITAMIN_D"
                  ]
                }
                """;
    }
}
