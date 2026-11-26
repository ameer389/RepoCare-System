package com.repocare.backend.meal;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.VisionProvider;
import com.repocare.backend.ai.meal.ImageRejectedByProviderException;
import com.repocare.backend.common.exception.GlobalExceptionHandler;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.meal.notes.MealNotesService;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import com.repocare.backend.security.FirebaseAuthenticationFilter;
import com.repocare.backend.security.FirebaseTokenVerifier;
import com.repocare.backend.security.RepoCareAccessDeniedHandler;
import com.repocare.backend.security.RepoCareAuthenticationEntryPoint;
import com.repocare.backend.security.SecurityConfig;
import com.repocare.backend.firebase.document.ReferenceSource;
import java.util.List;
import java.util.Optional;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MealAnalysisController.class)
@Import({MealAnalysisService.class, MealImagePreparer.class, MealAiConfiguration.class, MealNotesService.class,
        SecurityConfig.class, FirebaseAuthenticationFilter.class,
        RepoCareAuthenticationEntryPoint.class, RepoCareAccessDeniedHandler.class, GlobalExceptionHandler.class})
class MealAnalysisHttpTests {

    private static final String ANALYZE = "/api/v1/meals/analyze";
    private static final String TOKEN = "Bearer owner-token";
    private static final byte[] JPEG = MealTestImages.jpeg(64, 48);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private FirebaseTokenVerifier tokenVerifier;

    @MockitoBean
    private MealStore store;

    @MockitoBean
    private VisionProvider vision;

    @MockitoBean
    private MealAnalysisRateLimiter rateLimiter;

    @MockitoBean
    private MedicalReportReadRepository reports;

    @BeforeEach
    void authenticateOwner() {
        when(tokenVerifier.verify("owner-token"))
                .thenReturn(new AuthenticatedFirebasePrincipal("owner", "owner@example.com", "Owner", true));
    }

    @Test
    void allEndpointsRequireAuthentication() throws Exception {
        mvc.perform(multipart(ANALYZE).file("image", JPEG)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/meals")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/meals/one")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/meals/one")).andExpect(status().isUnauthorized());
        verifyNoInteractions(vision, store);
    }

    @Test
    void validatesFieldsAndImageBeforeCallingVision() throws Exception {
        mvc.perform(multipart(ANALYZE).header("Authorization", TOKEN))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("image"));
        mvc.perform(multipart(ANALYZE).file("image", JPEG).file("image", JPEG).header("Authorization", TOKEN))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(ANALYZE).file("image", JPEG).param("mealName", "x".repeat(201))
                        .header("Authorization", TOKEN))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("mealName"));
        mvc.perform(multipart(ANALYZE).file("image", JPEG).param("notes", "x".repeat(2001))
                        .header("Authorization", TOKEN))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("notes"));
        mvc.perform(multipart(ANALYZE).file("image", new byte[5 * 1024 * 1024 + 1]).header("Authorization", TOKEN))
                .andExpect(status().isPayloadTooLarge());
        mvc.perform(multipart(ANALYZE).file(new MockMultipartFile("image", "fake.png", "image/png", new byte[]{1}))
                        .header("Authorization", TOKEN))
                .andExpect(status().isUnsupportedMediaType());
        verifyNoInteractions(vision, store);
    }

    @Test
    void createdAndFailedResultsUseDocumentedEnvelope() throws Exception {
        when(vision.generateFromImage(any(), any(), any(), any())).thenReturn(
                MealAnalysisServiceTests.COMPLETED, MealAnalysisServiceTests.FAILED);
        mvc.perform(multipart(ANALYZE).file("image", JPEG).header("Authorization", TOKEN))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.detectedFoods[0].confidence").value(nullValue()))
                .andExpect(jsonPath("$.data.detectedFoods[0].category").value("WHITE_RICE_REFINED_GRAINS"))
                .andExpect(jsonPath("$.data.mealNotes").isEmpty())
                .andExpect(jsonPath("$.data.riskLevel").value("NO_ATTENTION"))
                .andExpect(jsonPath("$.data.imagePath").doesNotExist());
        mvc.perform(multipart(ANALYZE).file("image", JPEG).header("Authorization", TOKEN))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.mealNotes").isEmpty())
                .andExpect(jsonPath("$.data.riskLevel").value("UNKNOWN"))
                .andExpect(jsonPath("$.data.mealId").isString());
    }

    @Test
    void providerFailureKeepsTheStandard500Response() throws Exception {
        when(vision.generateFromImage(any(), any(), any(), any())).thenThrow(
                new AiProviderException(AiProviderException.Reason.TEMPORARY_FAILURE, "private provider detail"));
        mvc.perform(multipart(ANALYZE).file("image", JPEG).header("Authorization", TOKEN))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Unable to generate a response. Please try again later."));
        verifyNoInteractions(store);
    }

    @Test
    void anotherOwnerAndMissingIdsReturnTheSame404() throws Exception {
        when(store.find("owner", "other-owner-meal")).thenReturn(Optional.empty());
        when(store.find("owner", "missing")).thenReturn(Optional.empty());
        for (String id : new String[]{"other-owner-meal", "missing"}) {
            mvc.perform(get("/api/v1/meals/" + id).header("Authorization", TOKEN))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Meal analysis not found."));
            mvc.perform(delete("/api/v1/meals/" + id).header("Authorization", TOKEN))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Meal analysis not found."));
        }
        verify(store, never()).deleteImage(any());
        verify(store, never()).delete(any());
    }

    @Test
    void overTheLimitReturns429WithRetryAfterAndNoAiCall() throws Exception {
        doThrow(new MealRateLimitException(1800)).when(rateLimiter).acquire("owner");

        mvc.perform(multipart(ANALYZE).file("image", JPEG).header("Authorization", TOKEN))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "1800"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Meal analysis limit reached. Please try again later."))
                .andExpect(jsonPath("$.data", nullValue()))
                .andExpect(jsonPath("$.errors", nullValue()))
                .andExpect(jsonPath("$.timestamp").isString());
        verifyNoInteractions(vision, store);
    }

    @Test
    void corruptImageWithValidSignatureReturns400BeforeTheLimitAndAi() throws Exception {
        byte[] corrupt = java.util.Arrays.copyOf(JPEG, 40);

        mvc.perform(multipart(ANALYZE).file("image", corrupt).header("Authorization", TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed."))
                .andExpect(jsonPath("$.errors[0].field").value("image"))
                .andExpect(jsonPath("$.errors[0].message").value("Meal image could not be read."));
        verifyNoInteractions(vision, store, rateLimiter);
    }

    @Test
    void analyzeReturnsNotesFromTheFlaggedReportAndGetUsesEachRequestsLanguage() throws Exception {
        when(reports.findByUidOrderByUploadedAtDesc("owner")).thenReturn(List.of(MealAnalysisServiceTests.reportFor("owner",
                "rep-1", java.time.LocalDate.parse("2026-06-20"),
                MealAnalysisServiceTests.biomarker("HBA1C", "HIGH", ReferenceSource.REPORT))));
        when(vision.generateFromImage(any(), any(), any(), any())).thenReturn(MealAnalysisServiceTests.SODA_AND_RICE);
        var saved = ArgumentCaptor.forClass(MealRecord.class);

        mvc.perform(multipart(ANALYZE).file("image", JPEG).header("Authorization", TOKEN))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.riskLevel").value("ATTENTION"))
                .andExpect(jsonPath("$.data.mealNotes[0].key").value("SUGARY_DRINK_SUGARS"))
                .andExpect(jsonPath("$.data.mealNotes[0].kind").value("LIMIT"))
                .andExpect(jsonPath("$.data.mealNotes[0].biomarker").value("HBA1C"))
                .andExpect(jsonPath("$.data.mealNotes[0].reportDate").value("2026-06-20"))
                .andExpect(jsonPath("$.data.mealNotes[0].source").value("WHO Healthy diet fact sheet"))
                .andExpect(jsonPath("$.data.mealNotes[0].text").value(org.hamcrest.Matchers.startsWith(
                        "Your report from 2026-06-20 shows HbA1c above the reference range.")))
                .andExpect(jsonPath("$.data.mealNotes[0].reportId").doesNotExist())
                .andExpect(jsonPath("$.data.mealNotes[1].key").value("REFINED_GRAINS_GLUCOSE"));
        verify(store).save(org.mockito.ArgumentMatchers.eq("owner"), any(), saved.capture());

        when(store.find("owner", "meal-1")).thenReturn(Optional.of(new MealStore.OwnedMeal(saved.getValue(), "path")));
        when(store.list("owner")).thenReturn(List.of(saved.getValue()));
        mvc.perform(get("/api/v1/meals/meal-1").header("Authorization", TOKEN).header("Accept-Language", "ar-SA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.riskLevel").value("ATTENTION"))
                .andExpect(jsonPath("$.data.mealNotes[0].text").value(org.hamcrest.Matchers.startsWith(
                        "يُظهر تقريرك بتاريخ \u20662026-06-20\u2069 أن السكر التراكمي (HbA1c)")))
                .andExpect(jsonPath("$.data.mealNotes[0].source").value("صحيفة وقائع النظام الغذائي الصحي، منظمة الصحة العالمية"));
        mvc.perform(get("/api/v1/meals").header("Authorization", TOKEN).header("Accept-Language", "en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meals[0].mealNotes[0].text").value(org.hamcrest.Matchers.startsWith(
                        "Your report from 2026-06-20")));
        // GET returns what was stored: the report is read once, at analysis time.
        verify(reports, org.mockito.Mockito.times(1)).findByUidOrderByUploadedAtDesc("owner");
    }

    @Test
    void providerRejectingTheImageReturns400NotTheAi500() throws Exception {
        when(vision.generateFromImage(any(), any(), any(), any())).thenThrow(new ImageRejectedByProviderException());

        mvc.perform(multipart(ANALYZE).file("image", JPEG).header("Authorization", TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("image"))
                .andExpect(jsonPath("$.errors[0].message").value("Meal image could not be read."));
        verifyNoInteractions(store);
    }
}
