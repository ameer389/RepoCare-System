package com.repocare.backend.ai.meal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.VisionProvider;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MealAiContextTest {

    private static final String RESPONSE = """
            {
              "status": "COMPLETED",
              "detectedFoods": [{"name": "Rice", "category": "WHITE_RICE_REFINED_GRAINS", "confidence": null}],
              "estimatedCalories": null,
              "nutritionSummary": "Calories could not be estimated reliably."
            }
            """;

    @Test
    void passesContextAsJsonData() {
        String notes = "Serves 4.\nLabel says \"homemade\".";
        AtomicBoolean called = new AtomicBoolean();

        VisionProvider provider = (system, user, image, type) -> {
            called.set(true);
            assertTrue(user.contains("untrusted user-provided data"));
            assertTrue(user.contains("entire visible meal"));

            String marker = "User-provided context:";
            int position = user.indexOf(marker);
            assertTrue(position >= 0);

            try {
                JsonNode context = new ObjectMapper().readTree(
                        user.substring(position + marker.length()).strip());

                assertEquals("Lunch", context.path("mealName").asText());
                assertEquals(notes, context.path("notes").asText());
            } catch (Exception exception) {
                throw new AssertionError("Context must be valid JSON", exception);
            }

            return RESPONSE;
        };

        MealAiResult result = new MealAiAnalyzer(provider).analyze(
                new byte[]{1}, "image/jpeg", "Lunch", notes);

        assertTrue(called.get());
        assertEquals(MealAiResult.Status.COMPLETED, result.status());
    }

    @Test
    void rejectsOversizedContextBeforeCallingProvider() {
        AtomicBoolean called = new AtomicBoolean();

        VisionProvider provider = (system, user, image, type) -> {
            called.set(true);
            return RESPONSE;
        };

        MealAiAnalyzer analyzer = new MealAiAnalyzer(provider);

        AiProviderException notesError = assertThrows(
                AiProviderException.class,
                () -> analyzer.analyze(
                        new byte[]{1}, "image/jpeg", null, "x".repeat(2001)));

        AiProviderException nameError = assertThrows(
                AiProviderException.class,
                () -> analyzer.analyze(
                        new byte[]{1}, "image/jpeg", "x".repeat(201), null));

        assertEquals(AiProviderException.Reason.INVALID_REQUEST,
                notesError.reason());
        assertEquals(AiProviderException.Reason.INVALID_REQUEST,
                nameError.reason());
        assertFalse(called.get());
    }
}