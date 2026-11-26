package com.repocare.backend.ai.meal;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.VisionProvider;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MealAiAnalyzerTest {

    private static final String VALID = """
            {
              "status": "COMPLETED",
              "detectedFoods": [{"name": "Rice", "category": "WHITE_RICE_REFINED_GRAINS", "confidence": null}],
              "estimatedCalories": 300,
              "nutritionSummary": "Approximate calories for the visible portion."
            }
            """;

    private final MealAiResponseParser parser = new MealAiResponseParser();

    @Test
    void passesImageToProviderAndParsesResult() {
        byte[] image = {1, 2, 3};

        VisionProvider provider = (system, user, bytes, type) -> {
            assertEquals(MealAiPromptBuilder.systemPrompt(), system);
            assertEquals(MealAiPromptBuilder.userPrompt(), user);
            assertArrayEquals(image, bytes);
            assertEquals("image/jpeg", type);
            return VALID;
        };

        MealAiResult result =
                new MealAiAnalyzer(provider).analyze(image, "image/jpeg");

        assertEquals(MealAiResult.Status.COMPLETED, result.status());
        assertEquals("Rice", result.detectedFoods().get(0).name());
        assertEquals(Integer.valueOf(300), result.estimatedCalories());
    }

    @Test
    void acceptsNullCalories() {
        MealAiResult result = parser.parse(VALID.replace(
                "\"estimatedCalories\": 300",
                "\"estimatedCalories\": null"));

        assertNull(result.estimatedCalories());
    }

    @Test
    void acceptsFailedAnalysis() {
        MealAiResult result = parser.parse("""
                {
                  "status": "FAILED",
                  "detectedFoods": [],
                  "estimatedCalories": null,
                  "nutritionSummary": "No food identified. Upload a clear meal photo."
                }
                """);

        assertEquals(MealAiResult.Status.FAILED, result.status());
        assertTrue(result.detectedFoods().isEmpty());
    }

    @Test
    void rejectsInvalidModelResponses() {
        String[] responses = {
            "not json",
            VALID + "{}",
            VALID.replace("\"status\": \"COMPLETED\"",
                    "\"status\": \"COMPLETED\", \"status\": \"FAILED\""),
            VALID.replace("\"estimatedCalories\": 300",
                    "\"estimatedCalories\": \"300\""),
            VALID.replace("\"estimatedCalories\": 300",
                    "\"estimatedCalories\": -1"),
            VALID.replace("\"estimatedCalories\": 300",
                    "\"estimatedCalories\": 12.5"),
            VALID.replace("\"estimatedCalories\": 300",
                    "\"estimatedCalories\": 300, \"riskLevel\": \"HIGH\""),
            VALID.replace("\"confidence\": null", "\"confidence\": 0.99"),
            VALID.replace("\"name\": \"Rice\"", "\"name\": \" \""),
            VALID.replace("[{\"name\": \"Rice\", \"category\": \"WHITE_RICE_REFINED_GRAINS\", \"confidence\": null}]", "[]"),
            VALID.replace("\"status\": \"COMPLETED\"", "\"status\": \"FAILED\""),
            VALID.replace("\"estimatedCalories\": 300,", ""),
            VALID.replace("\"estimatedCalories\": 300",
                    "\"estimatedCalories\": 300, \"extra\": true")
        };

        for (String response : responses) {
            AiProviderException error = assertThrows(
                    AiProviderException.class,
                    () -> parser.parse(response));

            assertEquals(
                    AiProviderException.Reason.INVALID_RESPONSE,
                    error.reason());
        }
    }

    @Test
    void systemPromptSchemaMatchesTheParser() {
        for (boolean arabic : new boolean[]{false, true}) {
            String prompt = MealAiPromptBuilder.systemPrompt(arabic);
            int start = prompt.indexOf("Use exactly these fields:");
            String example = prompt.substring(prompt.indexOf('{', start), prompt.indexOf("\n}", start) + 2);

            MealAiResult parsed = parser.parse(example);

            assertEquals(FoodCategory.OTHER, parsed.detectedFoods().get(0).category());
            for (FoodCategory category : FoodCategory.values()) {
                assertTrue(prompt.contains(category.name()), category.name());
            }
            assertFalse(prompt.contains("riskLevel"));
            assertFalse(prompt.contains("%s"));
            assertTrue(prompt.contains("written in " + (arabic ? "Arabic" : "English")));
        }
    }

    @Test
    void preservesProviderFailure() {
        VisionProvider provider = (system, user, image, type) -> {
            throw new AiProviderException(
                    AiProviderException.Reason.RATE_LIMITED,
                    "Rate limit reached.");
        };

        AiProviderException error = assertThrows(
                AiProviderException.class,
                () -> new MealAiAnalyzer(provider)
                        .analyze(new byte[]{1}, "image/jpeg"));

        assertEquals(
                AiProviderException.Reason.RATE_LIMITED,
                error.reason());
    }
}