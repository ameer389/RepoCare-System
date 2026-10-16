package com.repocare.backend.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.meal.ReviewedMealAiAnalyzer;
import com.repocare.backend.ai.meal.MealAiResult;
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

        assertNotNull(apiKey, "ANTHROPIC_API_KEY is required");
        assertFalse(apiKey.isBlank(), "API key must not be blank");
        assertNotNull(imagePath, "MEAL_TEST_IMAGE is required");
        assertNotNull(model, "MEAL_AI_MODEL is required");

        Path path = Path.of(imagePath);
        assertTrue(Files.isRegularFile(path), "Image file was not found");
        assertTrue(Files.size(path) <= 5L * 1024 * 1024,
                "Image must be at most 5 MiB");

        String filename = path.getFileName().toString().toLowerCase(Locale.ROOT);
        String mediaType;

        if (filename.endsWith(".jpg") || filename.endsWith(".jpeg")) {
            mediaType = "image/jpeg";
        } else if (filename.endsWith(".png")) {
            mediaType = "image/png";
        } else {
            throw new IllegalArgumentException("Use a JPG or PNG image");
        }

        VisionProvider provider = new AnthropicVisionConfiguration()
                .visionProvider(RestClient.builder(), apiKey, model);

        long started = System.nanoTime();

        MealAiResult result = new ReviewedMealAiAnalyzer(provider)
                .analyze(Files.readAllBytes(path), mediaType);

        double seconds = (System.nanoTime() - started) / 1_000_000_000.0;

        System.out.println("Meal AI model: " + model);
        System.out.printf("Elapsed seconds: %.2f%n", seconds);
        System.out.println(new ObjectMapper()
                .writerWithDefaultPrettyPrinter()
                .writeValueAsString(result));

        assertNotNull(result);
    }
}