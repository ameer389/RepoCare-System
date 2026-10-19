
package com.repocare.backend.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.meal.MealAiAnalyzer;
import com.repocare.backend.ai.meal.MealAiResult;
import com.repocare.backend.ai.meal.ReviewedMealAiAnalyzer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "RUN_MEAL_LIVE", matches = "true")
class MealAiLiveTest {

    @Test
    void analyzesRealMealImage() throws Exception {
        String apiKey = System.getenv("ANTHROPIC_API_KEY");
        String imagePath = System.getenv("MEAL_TEST_IMAGE");
        String model = System.getenv("MEAL_AI_MODEL");
        String mode = System.getenv("MEAL_TEST_MODE");

        if (mode == null || mode.isBlank()) {
            mode = "SINGLE";
        }

        mode = mode.strip().toUpperCase(Locale.ROOT);

        assertTrue(
                mode.equals("SINGLE")
                        || mode.equals("REVIEWED")
                        || mode.equals("BOTH"),
                "MEAL_TEST_MODE must be SINGLE, REVIEWED, or BOTH");

        assertNotNull(apiKey, "ANTHROPIC_API_KEY is required");
        assertFalse(apiKey.isBlank(), "API key must not be blank");
        assertNotNull(imagePath, "MEAL_TEST_IMAGE is required");
        assertNotNull(model, "MEAL_AI_MODEL is required");

        Path path = Path.of(imagePath);
        assertTrue(Files.isRegularFile(path), "Image file was not found");
        assertTrue(Files.size(path) <= 5L * 1024 * 1024,
                "Image must be at most 5 MiB");

        String filename = path.getFileName().toString()
                .toLowerCase(Locale.ROOT);
        String mediaType;

        if (filename.endsWith(".jpg") || filename.endsWith(".jpeg")) {
            mediaType = "image/jpeg";
        } else if (filename.endsWith(".png")) {
            mediaType = "image/png";
        } else {
            throw new IllegalArgumentException("Use a JPG or PNG image");
        }

        byte[] imageBytes = Files.readAllBytes(path);

        VisionProvider provider = new AnthropicVisionConfiguration()
                .visionProvider(RestClient.builder(), apiKey, model);

        ObjectMapper mapper = new ObjectMapper();

        System.out.println("Meal AI model: " + model);
        System.out.println("Image: " + path.getFileName());
        System.out.println("Test mode: " + mode);

        if (mode.equals("SINGLE") || mode.equals("BOTH")) {
            long started = System.nanoTime();

            MealAiResult result = new MealAiAnalyzer(provider)
                    .analyze(imageBytes, mediaType);

            double seconds =
                    (System.nanoTime() - started) / 1_000_000_000.0;

            System.out.println("\n===== SINGLE-PASS =====");
            System.out.printf("Elapsed seconds: %.2f%n", seconds);
            System.out.println(mapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(result));

            assertNotNull(result);
        }

        if (mode.equals("REVIEWED") || mode.equals("BOTH")) {
            long started = System.nanoTime();

            MealAiResult result = new ReviewedMealAiAnalyzer(provider)
                    .analyze(imageBytes, mediaType);

            double seconds =
                    (System.nanoTime() - started) / 1_000_000_000.0;

            System.out.println("\n===== TWO-PASS =====");
            System.out.printf("Elapsed seconds: %.2f%n", seconds);
            System.out.println(mapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(result));

            assertNotNull(result);
        }
    }
}
