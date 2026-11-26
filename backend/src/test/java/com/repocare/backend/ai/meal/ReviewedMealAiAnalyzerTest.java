package com.repocare.backend.ai.meal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.VisionProvider;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReviewedMealAiAnalyzerTest {

    private static final String DRAFT = """
            {
              "status": "COMPLETED",
              "detectedFoods": [{"name": "Rice", "category": "WHITE_RICE_REFINED_GRAINS", "confidence": null}],
              "estimatedCalories": 1800,
              "nutritionSummary": "Approximate calories for the entire platter."
            }
            """;

    private static final String FAILED = """
            {
              "status": "FAILED",
              "detectedFoods": [],
              "estimatedCalories": null,
              "nutritionSummary": "No food identified."
            }
            """;

    @Test
    void reviewsSameImageWithDraftAndContext() {
        AtomicInteger calls = new AtomicInteger();
        byte[] image = {1, 2, 3};

        VisionProvider provider = (system, user, bytes, type) -> {
            assertArrayEquals(image, bytes);
            assertEquals("image/jpeg", type);

            if (calls.incrementAndGet() == 1) {
                return DRAFT;
            }

            String marker = "Untrusted review data:";
            int position = user.indexOf(marker);
            assertTrue(position >= 0);

            try {
                JsonNode data = new ObjectMapper().readTree(
                        user.substring(position + marker.length()).strip());

                assertEquals("Lunch", data.path("mealName").asText());
                assertEquals("Serves 4", data.path("notes").asText());
                assertEquals(1800,
                        data.path("draft").path("estimatedCalories").intValue());
                assertEquals("WHITE_RICE_REFINED_GRAINS",
                        data.path("draft").path("detectedFoods").path(0).path("category").asText());
                assertTrue(user.contains("category from the fixed list"));
                assertFalse(user.contains("riskLevel"));
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }

            return DRAFT.replace("\"estimatedCalories\": 1800",
                    "\"estimatedCalories\": null").replace("WHITE_RICE_REFINED_GRAINS", "WHOLE_GRAINS");
        };

        MealAiResult result = new ReviewedMealAiAnalyzer(provider)
                .analyze(image, "image/jpeg", "Lunch", "Serves 4");

        assertEquals(2, calls.get());
        assertNull(result.estimatedCalories());
        // The reviewed reply, not the draft, decides the category.
        assertEquals(FoodCategory.WHOLE_GRAINS, result.detectedFoods().get(0).category());
    }

    @Test
    void injectedFirstPassAnalyzerIsUsed() {
        AtomicInteger calls = new AtomicInteger();
        VisionProvider provider = (system, user, image, type) -> {
            calls.incrementAndGet();
            return FAILED;
        };

        MealAiResult result = new ReviewedMealAiAnalyzer(provider, new MealAiAnalyzer(provider))
                .analyze(new byte[]{1}, "image/jpeg");

        assertEquals(1, calls.get());
        assertEquals(MealAiResult.Status.FAILED, result.status());
    }

    @Test
    void skipsReviewWhenInitialAnalysisFails() {
        AtomicInteger calls = new AtomicInteger();

        VisionProvider provider = (system, user, image, type) -> {
            calls.incrementAndGet();
            return FAILED;
        };

        MealAiResult result = new ReviewedMealAiAnalyzer(provider)
                .analyze(new byte[]{1}, "image/jpeg");

        assertEquals(1, calls.get());
        assertEquals(MealAiResult.Status.FAILED, result.status());
    }

    @Test
    void rejectsInvalidReviewInsteadOfReturningDraft() {
        AtomicInteger calls = new AtomicInteger();

        VisionProvider provider = (system, user, image, type) ->
                calls.incrementAndGet() == 1 ? DRAFT : "invalid JSON";

        AiProviderException error = assertThrows(
                AiProviderException.class,
                () -> new ReviewedMealAiAnalyzer(provider)
                        .analyze(new byte[]{1}, "image/jpeg"));

        assertEquals(2, calls.get());
        assertEquals(AiProviderException.Reason.INVALID_RESPONSE,
                error.reason());
    }

    @Test
    void propagatesReviewProviderFailure() {
        AtomicInteger calls = new AtomicInteger();

        VisionProvider provider = (system, user, image, type) -> {
            if (calls.incrementAndGet() == 1) {
                return DRAFT;
            }

            throw new AiProviderException(
                    AiProviderException.Reason.RATE_LIMITED,
                    "Rate limit reached.");
        };

        AiProviderException error = assertThrows(
                AiProviderException.class,
                () -> new ReviewedMealAiAnalyzer(provider)
                        .analyze(new byte[]{1}, "image/jpeg"));

        assertEquals(AiProviderException.Reason.RATE_LIMITED,
                error.reason());
    }
}