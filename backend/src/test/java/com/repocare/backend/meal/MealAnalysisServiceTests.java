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
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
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
            "image", "meal.bin", "application/octet-stream", MealTestImages.WEBP_LOSSLESS);

    private final MealStore store = mock(MealStore.class);

    @Test
    void defaultAnalysisCallsVisionOnceAndSavesOwnedMeal() throws Exception {
        List<String> prompts = new ArrayList<>();
        VisionProvider vision = (system, user, bytes, type) -> {
            prompts.add(system);
            assertThat(user).contains("Lunch", "Homemade");
            // The provider gets the decoded, re-encoded JPEG copy; the store keeps the original WebP.
            assertThat(type).isEqualTo("image/jpeg");
            assertThat(bytes).startsWith((byte) 0xFF, (byte) 0xD8, (byte) 0xFF);
            return COMPLETED;
        };
        MealAnalysisResponse result = service(vision, false)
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
        service(vision, true)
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
        MealAnalysisResponse result = service(vision, true)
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
        MealAnalysisService service = service(vision, false);
        assertThatThrownBy(() -> service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH))
                .isInstanceOf(AiProviderException.class);
        verifyNoInteractions(store);
    }

    @Test
    void deleteRemovesImageBeforeDocument() {
        String path = "users/uid/meal-images/meal/original";
        when(store.find("uid", "meal")).thenReturn(Optional.of(new MealStore.OwnedMeal(null, path)));
        service((system, user, bytes, type) -> COMPLETED, false).delete("uid", "meal");
        var ordered = inOrder(store);
        ordered.verify(store).deleteImage(path);
        ordered.verify(store).delete("meal");
    }

    @Test
    void unsuccessfulDocumentWriteCleansUpImage() {
        var failure = new IllegalStateException("Write failed.");
        doThrow(failure).when(store).save(any(), any(), any());
        MealAnalysisService service = service((system, user, bytes, type) -> COMPLETED, false);
        assertThatThrownBy(() -> service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH))
                .isSameAs(failure);
        var ordered = inOrder(store);
        ordered.verify(store).save(any(), any(), any());
        ordered.verify(store).deleteImage(any());
    }

    @Test
    void corruptImageWithAValidSignatureIsRejectedBeforeAnyAiCallOrLimitUse() {
        AtomicInteger calls = new AtomicInteger();
        MealAnalysisRateLimiter limiter = new MealAnalysisRateLimiter(1, 1, FIXED_CLOCK);
        MealAnalysisService service = new MealAnalysisService(store, (system, user, bytes, type) -> {
            calls.incrementAndGet();
            return COMPLETED;
        }, new MealImagePreparer(), limiter, false);
        byte[] corrupt = java.util.Arrays.copyOf(MealTestImages.png(64, 64), 60);

        assertThatThrownBy(() -> service.analyze("uid", List.of(new MockMultipartFile("image", corrupt)),
                null, null, InsightLanguage.ENGLISH))
                .isInstanceOfSatisfying(MealRequestException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(400);
                    assertThat(exception.getMessage()).isEqualTo("Meal image could not be read.");
                });

        assertThat(calls).hasValue(0);
        verifyNoInteractions(store);
        // The rejected upload did not use the single allowed analysis.
        service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);
        assertThat(calls).hasValue(1);
    }

    @Test
    void rateLimitIsCheckedBeforeTheAiCall() {
        AtomicInteger calls = new AtomicInteger();
        MealAnalysisService service = new MealAnalysisService(store, (system, user, bytes, type) -> {
            calls.incrementAndGet();
            return COMPLETED;
        }, new MealImagePreparer(), new MealAnalysisRateLimiter(1, 50, FIXED_CLOCK), false);

        service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH);
        assertThatThrownBy(() -> service.analyze("uid", List.of(IMAGE), null, null, InsightLanguage.ENGLISH))
                .isInstanceOf(MealRateLimitException.class);

        assertThat(calls).hasValue(1);
    }

    @Test
    void largeUploadIsSentDownscaledButStoredAsUploaded() {
        byte[] upload = MealTestImages.noisePng(1250, 1250, 7);
        List<byte[]> sent = new ArrayList<>();
        service((system, user, bytes, type) -> {
            sent.add(bytes);
            return COMPLETED;
        }, false).analyze("uid", List.of(new MockMultipartFile("image", upload)), null, null, InsightLanguage.ENGLISH);

        assertThat(sent).singleElement().satisfies(bytes -> {
            assertThat(bytes.length).isLessThanOrEqualTo(MealImagePreparer.MAX_PROVIDER_BYTES);
            assertThat(java.util.Base64.getEncoder().encodeToString(bytes).length()).isLessThanOrEqualTo(5_000_000);
        });
        verify(store).storeImage(any(), org.mockito.ArgumentMatchers.eq(upload),
                org.mockito.ArgumentMatchers.eq("image/png"));
    }

    @Test
    void storageFailureLogsTheMealIdOnly(org.springframework.boot.test.system.CapturedOutput output) {
        doThrow(new MealStorageException(new RuntimeException("SENTINEL storage detail")))
                .when(store).storeImage(any(), any(), any());
        MealAnalysisService service = service((system, user, bytes, type) -> COMPLETED, false);

        assertThatThrownBy(() -> service.analyze("uid", List.of(IMAGE), "SENTINEL-NAME", null,
                InsightLanguage.ENGLISH)).isInstanceOf(MealStorageException.class);

        assertThat(output.getOut()).containsPattern(
                "WARN .*Meal image upload failed mealId=[0-9a-f-]{36}: com.repocare.backend.meal.MealStorageException");
        assertThat(output.getAll()).doesNotContain("SENTINEL");
    }

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-26T08:00:00Z"), ZoneOffset.UTC);

    private MealAnalysisService service(VisionProvider vision, boolean review) {
        return new MealAnalysisService(store, vision, new MealImagePreparer(),
                new MealAnalysisRateLimiter(1000, 1000, FIXED_CLOCK), review);
    }
}
