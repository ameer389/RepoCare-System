package com.repocare.backend.meal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.VisionProvider;
import com.repocare.backend.ai.meal.MealAiResult;
import com.repocare.backend.insight.InsightLanguage;
import com.repocare.backend.meal.dto.MealAnalysisResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class MealAnalysisServiceTests {

    static final String COMPLETED = """
            {"status":"COMPLETED","detectedFoods":[{"name":"Rice","confidence":null}],
            "estimatedCalories":210,"nutritionSummary":"Visible rice.","riskLevel":"UNKNOWN"}
            """;
    static final String FAILED = """
            {"status":"FAILED","detectedFoods":[],"estimatedCalories":null,
            "nutritionSummary":"Please upload a clearer image.","riskLevel":"UNKNOWN"}
            """;
    private static final MockMultipartFile IMAGE = new MockMultipartFile(
            "image", "meal.bin", "application/octet-stream", "RIFF0000WEBP".getBytes(StandardCharsets.US_ASCII));

    private final MealStore store = mock(MealStore.class);

    @Test
    void defaultAnalysisCallsVisionOnceAndSavesOwnedMeal() throws Exception {
        List<String> prompts = new ArrayList<>();
        VisionProvider vision = (system, user, bytes, type) -> {
            prompts.add(system);
            assertThat(user).contains("Lunch", "Homemade");
            assertThat(type).isEqualTo("image/webp");
            return COMPLETED;
        };
        MealAnalysisResponse result = new MealAnalysisService(store, vision, false)
                .analyze("uid", List.of(IMAGE), "Lunch", "Homemade", InsightLanguage.ARABIC);

        assertThat(prompts).singleElement().asString().contains("written in Arabic");
        assertThat(result.status()).isEqualTo(MealAiResult.Status.COMPLETED);
        String path = "users/uid/meal-images/" + result.mealId() + "/original";
        var ordered = inOrder(store);
        ordered.verify(store).storeImage(path, IMAGE.getBytes(), "image/webp");
        ordered.verify(store).save("uid", path, result);
    }

    @Test
    void reviewUsesTheRequestedLanguageForBothCalls() {
        List<String> prompts = new ArrayList<>();
        VisionProvider vision = (system, user, bytes, type) -> {
            prompts.add(system);
            return COMPLETED;
        };
        new MealAnalysisService(store, vision, true)
                .analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ARABIC);
        assertThat(prompts).hasSize(2).allSatisfy(prompt -> assertThat(prompt).contains("written in Arabic"));
    }

    @Test
    void failedResultIsPersistedAndSkipsReview() {
        List<String> prompts = new ArrayList<>();
        VisionProvider vision = (system, user, bytes, type) -> {
            prompts.add(system);
            return FAILED;
        };
        MealAnalysisResponse result = new MealAnalysisService(store, vision, true)
                .analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);
        assertThat(prompts).singleElement().asString().contains("written in English");
        assertThat(result.status()).isEqualTo(MealAiResult.Status.FAILED);
        verify(store).save("uid", "users/uid/meal-images/" + result.mealId() + "/original", result);
    }

    @Test
    void providerExceptionsPropagateWithoutPersisting() {
        VisionProvider vision = (system, user, bytes, type) -> {
            throw new AiProviderException(AiProviderException.Reason.INVALID_RESPONSE, "Provider failed.");
        };
        MealAnalysisService service = new MealAnalysisService(store, vision, false);
        assertThatThrownBy(() -> service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH))
                .isInstanceOf(AiProviderException.class);
        verifyNoInteractions(store);
    }

    @Test
    void deleteRemovesImageBeforeDocument() {
        String path = "users/uid/meal-images/meal/original";
        when(store.find("uid", "meal")).thenReturn(Optional.of(new MealStore.OwnedMeal(null, path)));
        new MealAnalysisService(store, (system, user, bytes, type) -> COMPLETED, false).delete("uid", "meal");
        var ordered = inOrder(store);
        ordered.verify(store).deleteImage(path);
        ordered.verify(store).delete("meal");
    }

    @Test
    void unsuccessfulDocumentWriteCleansUpImage() {
        var failure = new IllegalStateException("Write failed.");
        doThrow(failure).when(store).save(any(), any(), any());
        MealAnalysisService service = new MealAnalysisService(store, (system, user, bytes, type) -> COMPLETED, false);
        assertThatThrownBy(() -> service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH))
                .isSameAs(failure);
        var ordered = inOrder(store);
        ordered.verify(store).save(any(), any(), any());
        ordered.verify(store).deleteImage(any());
    }
}
