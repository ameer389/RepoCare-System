package com.repocare.backend.ai.meal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProviderException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class MealAiResponseParser {

    private static final int MAX_RESPONSE_LENGTH = 16000;

    private final ObjectMapper mapper = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    public MealAiResult parse(String response) {
        if (response == null || response.isBlank()
                || response.length() > MAX_RESPONSE_LENGTH) {
            throw invalidResponse();
        }

        try {
            JsonNode root = mapper.readTree(response);

            requireFields(root, Set.of(
                    "status", "detectedFoods", "estimatedCalories",
                    "nutritionSummary", "riskLevel"));

            MealAiResult.Status status = MealAiResult.Status.valueOf(
                    requireText(root.get("status"), 20));

            String summary = requireText(root.get("nutritionSummary"), 2000);

            String risk = requireText(root.get("riskLevel"), 20);
            if (!"UNKNOWN".equals(risk)) {
                throw invalidResponse();
            }

            JsonNode caloriesNode = root.get("estimatedCalories");
            Integer calories = null;

            if (!caloriesNode.isNull()) {
                if (!caloriesNode.isIntegralNumber()
                        || !caloriesNode.canConvertToInt()
                        || caloriesNode.intValue() < 0) {
                    throw invalidResponse();
                }
                calories = caloriesNode.intValue();
            }

            JsonNode foodsNode = root.get("detectedFoods");
            if (!foodsNode.isArray() || foodsNode.size() > 30) {
                throw invalidResponse();
            }

            List<MealAiResult.DetectedFood> foods = new ArrayList<>();

            for (JsonNode food : foodsNode) {
                requireFields(food, Set.of("name", "confidence"));

                String name = requireText(food.get("name"), 200);

                // This version does not produce calibrated confidence scores.
                if (!food.get("confidence").isNull()) {
                    throw invalidResponse();
                }

                foods.add(new MealAiResult.DetectedFood(name, null));
            }

            if (status == MealAiResult.Status.COMPLETED && foods.isEmpty()) {
                throw invalidResponse();
            }

            return new MealAiResult(
                    status,
                    foods,
                    calories,
                    summary,
                    MealAiResult.RiskLevel.UNKNOWN);

        } catch (JsonProcessingException | IllegalArgumentException exception) {
            // Never include the raw model response in errors.
            throw invalidResponse();
        }
    }

    private void requireFields(JsonNode node, Set<String> expected) {
        if (node == null || !node.isObject()) {
            throw invalidResponse();
        }

        Set<String> actual = new HashSet<>();
        node.fieldNames().forEachRemaining(actual::add);

        if (!actual.equals(expected)) {
            throw invalidResponse();
        }
    }

    private String requireText(JsonNode node, int maxLength) {
        if (node == null || !node.isTextual()
                || node.textValue().isBlank()
                || node.textValue().length() > maxLength) {
            throw invalidResponse();
        }

        return node.textValue().strip();
    }

    private AiProviderException invalidResponse() {
        return new AiProviderException(
                AiProviderException.Reason.INVALID_RESPONSE,
                "The meal AI returned an invalid analysis.");
    }
}