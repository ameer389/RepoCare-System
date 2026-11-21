package com.repocare.backend.ai.meal;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.VisionProvider;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MealAiAnalyzerTest {

    private static final String VALID = """
            {
              "status": "COMPLETED",
              "detectedFoods": [{"name": "Rice", "confidence": null}],
              "estimatedCalories": 300,
              "nutritionSummary": "Approximate calories for the visible portion.",
              "riskLevel": "UNKNOWN"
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
                  "nutritionSummary": "No food identified. Upload a clear meal photo.",
                  "riskLevel": "UNKNOWN"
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
            VALID.replace("\"riskLevel\": \"UNKNOWN\"",
                    "\"riskLevel\": \"HIGH\""),
            VALID.replace("\"confidence\": null", "\"confidence\": 0.99"),
            VALID.replace("\"name\": \"Rice\"", "\"name\": \" \""),
            VALID.replace("[{\"name\": \"Rice\", \"confidence\": null}]", "[]"),
            VALID.replace("\"status\": \"COMPLETED\"", "\"status\": \"FAILED\""),
            VALID.replace("\"estimatedCalories\": 300,", ""),
            VALID.replace("\"riskLevel\": \"UNKNOWN\"",
                    "\"riskLevel\": \"UNKNOWN\", \"extra\": true")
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