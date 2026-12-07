package com.repocare.backend.glucose.meals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.glucose.meals.MealDtos.CreateLogRequest;
import com.repocare.backend.glucose.meals.MealDtos.CreatedLogResponse;
import com.repocare.backend.glucose.meals.MealDtos.LogView;
import com.repocare.backend.glucose.meals.MealDtos.MealView;
import com.repocare.backend.glucose.meals.MealDtos.PromptsResponse;
import com.repocare.backend.glucose.meals.MealIntelligenceService.MealRequestException;
import com.repocare.backend.report.ReportFileStorage;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseTokenVerifier;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** HTTP boundary of the meal endpoints with the feature enabled (service MOCKED). Synthetic values only. */
@SpringBootTest(properties = "repocare.glucose.meals.enabled=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class MealHttpBoundaryTests {

    private static final String BASE = "/api/v1/glucose/meals";
    private static final String TOKEN = "Bearer valid-token";
    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final LogView LOG = new LogView("request-0001", "meal-000000001", "Synthetic Meal", false,
            Instant.parse("2026-03-10T12:00:00Z"), 60.0, "USER_ENTERED", "synthetic note", "MANUAL", null, null,
            null, null, null, Instant.parse("2026-03-10T12:01:00Z"));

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
    private MealIntelligenceService service;

    @BeforeEach
    void authenticate() {
        when(tokenVerifier.verify("valid-token")).thenReturn(PRINCIPAL);
    }

    @Test
    void everyRouteRequiresAFirebaseToken() throws Exception {
        mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE + "/logs")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE + "/prompts")).andExpect(status().isUnauthorized());
        mockMvc.perform(post(BASE + "/logs").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(BASE + "/logs/request-0001")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void theTokensUidIsUsedAndResponsesAreNeverCached(CapturedOutput output) throws Exception {
        when(service.createLog(eq("uid-123"), any())).thenReturn(new CreatedLogResponse(LOG, false));
        mockMvc.perform(post(BASE + "/logs").header("Authorization", TOKEN).param("uid", "someone-else")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestId\":\"request-0001\",\"mealId\":\"meal-000000001\","
                                + "\"eatenAt\":\"2026-03-10T12:00:00Z\",\"carbsGrams\":60,"
                                + "\"note\":\"synthetic note\",\"uid\":\"someone-else\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.log.logId").value("request-0001"))
                .andExpect(jsonPath("$.data.replayed").value(false));
        ArgumentCaptor<CreateLogRequest> request = ArgumentCaptor.forClass(CreateLogRequest.class);
        verify(service).createLog(eq("uid-123"), request.capture());
        assertThat(request.getValue().carbsGrams()).isEqualTo(60.0);

        when(service.createLog(eq("uid-123"), any())).thenReturn(new CreatedLogResponse(LOG, true));
        mockMvc.perform(post(BASE + "/logs").header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestId\":\"request-0001\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.replayed").value(true));

        when(service.prompts("uid-123")).thenReturn(new PromptsResponse(true, List.of(), null));
        mockMvc.perform(get(BASE + "/prompts").header("Authorization", TOKEN))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
        // Meal names, notes and values are never logged.
        assertThat(output.getAll()).doesNotContain("Synthetic Meal").doesNotContain("synthetic note")
                .doesNotContain("someone-else");
    }

    @Test
    void rejectionsCarryOnlyACodeAndAnId() throws Exception {
        when(service.createMeal("uid-123", "Synthetic Meal"))
                .thenThrow(new MealRequestException(409, "MEAL_NAME_EXISTS", "meal-000000001"));
        mockMvc.perform(post(BASE).header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Synthetic Meal\"}"))
                .andExpect(status().isConflict())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errors[0].field").value("meals"))
                .andExpect(jsonPath("$.errors[0].message").value("MEAL_NAME_EXISTS"))
                .andExpect(jsonPath("$.errors[1].message").value("meal-000000001"));

        when(service.response("uid-123", "request-0001")).thenThrow(new MealRequestException(404,
                "LOG_NOT_FOUND"));
        mockMvc.perform(get(BASE + "/logs/request-0001/response").header("Authorization", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errors[0].message").value("LOG_NOT_FOUND"));

        mockMvc.perform(post(BASE + "/logs").header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eatenAt\":\"yesterday\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("INVALID_BODY"));

        mockMvc.perform(get(BASE + "/logs").header("Authorization", TOKEN).param("from", "not-a-time"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("INVALID_RANGE"));
    }

    @Test
    void theOtherRoutesReachTheServiceWithTheTokensUid() throws Exception {
        when(service.createMeal(anyString(), anyString())).thenReturn(new MealView("meal-000000001",
                "Synthetic Meal", false, Instant.parse("2026-03-10T12:00:00Z")));
        mockMvc.perform(post(BASE).header("Authorization", TOKEN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Synthetic Meal\"}")).andExpect(status().isCreated());
        mockMvc.perform(delete(BASE + "/logs/request-0001").header("Authorization", TOKEN))
                .andExpect(status().isOk());
        mockMvc.perform(post(BASE + "/suggestions/dG9rZW4/decision").header("Authorization", TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"SKIPPED\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put(BASE + "/preferences").header("Authorization", TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content("{\"promptsEnabled\":false}"))
                .andExpect(status().isOk());
        mockMvc.perform(post(BASE + "/logs/request-0001/question/skip").header("Authorization", TOKEN))
                .andExpect(status().isOk());
        verify(service).createMeal("uid-123", "Synthetic Meal");
        verify(service).deleteLog("uid-123", "request-0001");
        verify(service).decide("uid-123", "dG9rZW4", "SKIPPED");
        verify(service).savePreferences("uid-123", false);
        verify(service).skipQuestion("uid-123", "request-0001");
    }
}
