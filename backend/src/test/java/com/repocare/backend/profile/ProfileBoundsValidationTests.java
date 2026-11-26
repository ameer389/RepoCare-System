package com.repocare.backend.profile;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * AP-1/AP-2/AP-3: registration and profile update share one set of bounds (shared/dto-specs/authentication/
 * CompleteRegistrationRequest.md and shared/dto-specs/profile/UpdateProfileRequest.md). Every case runs against both
 * endpoints: a value on a bound is accepted and written, a value just past it is 422 with that field and nothing is
 * written.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileBoundsValidationTests {

    private static final String UID = "uid-bounds";
    private static final String TOKEN = "Bearer bounds-token";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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

    enum Endpoint { REGISTRATION, PROFILE_UPDATE }

    @BeforeEach
    void setUp() {
        when(tokenVerifier.verify("bounds-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal(UID, "user@example.com", "User", true));
    }

    static Stream<Arguments> acceptedValues() {
        return bothEndpoints(Stream.of(
                Arguments.of("age", 1), Arguments.of("age", 120),
                Arguments.of("heightCm", 50), Arguments.of("heightCm", 250),
                Arguments.of("weightKg", 2), Arguments.of("weightKg", 400),
                Arguments.of("fullName", "a".repeat(100)),
                Arguments.of("chronicConditions", numbered(20)),
                Arguments.of("healthGoals", List.of("g".repeat(100)))));
    }

    static Stream<Arguments> rejectedValues() {
        return bothEndpoints(Stream.of(
                Arguments.of("age", 0, "age"), Arguments.of("age", 121, "age"),
                Arguments.of("heightCm", 49.9, "heightCm"), Arguments.of("heightCm", 250.1, "heightCm"),
                Arguments.of("heightCm", 1.75, "heightCm"),
                Arguments.of("weightKg", 1.9, "weightKg"), Arguments.of("weightKg", 400.1, "weightKg"),
                Arguments.of("fullName", "a".repeat(101), "fullName"),
                Arguments.of("fullName", " ", "fullName"),
                Arguments.of("chronicConditions", numbered(21), "chronicConditions"),
                Arguments.of("chronicConditions", List.of("c".repeat(101)), "chronicConditions[0]"),
                Arguments.of("chronicConditions", Arrays.asList((String) null), "chronicConditions[0]"),
                Arguments.of("healthGoals", List.of("ok", " "), "healthGoals[1]"),
                Arguments.of("healthGoals", List.of(""), "healthGoals[0]"),
                Arguments.of("healthGoals", List.of("SAME", "SAME"), "healthGoals")));
    }

    static Stream<Arguments> profileOnlyRejectedLists() {
        return Stream.of(
                Arguments.of("allergies", Arrays.asList((String) null), "allergies[0]"),
                Arguments.of("allergies", numbered(21), "allergies"),
                Arguments.of("medications", List.of("m".repeat(101)), "medications[0]"),
                Arguments.of("medications", List.of("  "), "medications[0]"));
    }

    @ParameterizedTest(name = "{0} {1}={2}")
    @MethodSource("acceptedValues")
    void valuesOnTheBoundsAreAccepted(Endpoint endpoint, String field, Object value) throws Exception {
        stubExistingAccount(endpoint);

        mockMvc.perform(request(endpoint, body(field, value)))
                .andExpect(endpoint == Endpoint.REGISTRATION ? status().isCreated() : status().isOk());

        verifyWritten(endpoint, true);
    }

    @ParameterizedTest(name = "{0} {1}={2}")
    @MethodSource("rejectedValues")
    void valuesPastTheBoundsAreRejectedWith422AndNothingIsWritten(
            Endpoint endpoint, String field, Object value, String errorField) throws Exception {
        stubExistingAccount(endpoint);

        mockMvc.perform(request(endpoint, body(field, value)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value(errorField));

        verifyWritten(endpoint, false);
    }

    @ParameterizedTest(name = "{0}={1}")
    @MethodSource("profileOnlyRejectedLists")
    void profileOnlyListsFollowTheSameRules(String field, Object value, String errorField) throws Exception {
        stubExistingAccount(Endpoint.PROFILE_UPDATE);

        mockMvc.perform(request(Endpoint.PROFILE_UPDATE, body(field, value)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors[0].field").value(errorField));

        verifyWritten(Endpoint.PROFILE_UPDATE, false);
    }

    private static Stream<Arguments> bothEndpoints(Stream<Arguments> cases) {
        return cases.flatMap(arguments -> Stream.of(Endpoint.values()).map(endpoint -> {
            List<Object> values = new ArrayList<>();
            values.add(endpoint);
            values.addAll(Arrays.asList(arguments.get()));
            return Arguments.of(values.toArray());
        }));
    }

    private static List<String> numbered(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> "ITEM_" + i).toList();
    }

    private String body(String field, Object value) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fullName", "Bounds User");
        body.put("age", 30);
        body.put("gender", "FEMALE");
        body.put("heightCm", 165);
        body.put("weightKg", 60);
        body.put("chronicConditions", List.of("ASTHMA"));
        body.put("healthGoals", List.of("IMPROVE_SLEEP"));
        body.put(field, value);
        return objectMapper.writeValueAsString(body);
    }

    private MockHttpServletRequestBuilder request(Endpoint endpoint, String body) {
        MockHttpServletRequestBuilder builder = endpoint == Endpoint.REGISTRATION
                ? post("/api/v1/auth/complete-registration")
                : put("/api/v1/profile");
        return builder.header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private void stubExistingAccount(Endpoint endpoint) {
        clearInvocations(registrationCompletionRepository, profileUpdateRepository);
        if (endpoint == Endpoint.REGISTRATION) {
            when(userRepository.findByUid(UID)).thenReturn(Optional.empty());
            return;
        }
        Instant at = Instant.parse("2026-11-01T10:00:00Z");
        when(userRepository.findByUid(UID)).thenReturn(Optional.of(
                new UserDocument(UID, "user@example.com", "User", null, true, at, at)));
        when(healthProfileRepository.findByUid(UID)).thenReturn(Optional.of(new HealthProfileDocument(
                UID, 30, "FEMALE", 165.0, 60.0, List.of(), List.of(), List.of(), List.of(), at)));
    }

    private void verifyWritten(Endpoint endpoint, boolean written) {
        if (endpoint == Endpoint.REGISTRATION) {
            verify(registrationCompletionRepository, written ? org.mockito.Mockito.times(1) : never())
                    .completeRegistration(any(), any());
        } else {
            verify(profileUpdateRepository, written ? org.mockito.Mockito.times(1) : never())
                    .updateProfile(any(), any());
        }
    }
}
