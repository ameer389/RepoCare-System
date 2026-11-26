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

    static final int MAX_PLAUSIBLE_CALORIES = 10_000;

    private static final int MAX_RESPONSE_LENGTH = 16000;

    private final ObjectMapper mapper = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    public MealAiResult parse(String response) {
        if (response == null || response.isBlank()
                || response.length() > MAX_RESPONSE_LENGTH) {
            throw invalidResponse("INVALID_LENGTH");
        }

        final JsonNode root;
        try {
            root = mapper.readTree(response);
        } catch (JsonProcessingException exception) {
            throw invalidResponse("INVALID_JSON");
        }

        requireFields(root, Set.of(
                "status", "detectedFoods", "estimatedCalories",
                "nutritionSummary", "riskLevel"));

        MealAiResult.Status status;
        String statusText = requireText(root.get("status"), 20, "INVALID_STATUS");

        try {
            status = MealAiResult.Status.valueOf(statusText);
        } catch (IllegalArgumentException exception) {
            throw invalidResponse("INVALID_STATUS");
        }

        String summary = requireText(
                root.get("nutritionSummary"), 2000, "INVALID_SUMMARY");

        String risk = requireText(
                root.get("riskLevel"), 20, "INVALID_RISK_LEVEL");

        if (!"UNKNOWN".equals(risk)) {
            throw invalidResponse("INVALID_RISK_LEVEL");
        }

        JsonNode caloriesNode = root.get("estimatedCalories");
        Integer calories = null;

        if (!caloriesNode.isNull()) {
            if (!caloriesNode.isIntegralNumber()
                    || !caloriesNode.canConvertToInt()
                    || caloriesNode.intValue() < 0) {
                throw invalidResponse("INVALID_CALORIES");
            }
            // MA-5: no single meal photo plausibly shows more than this; an estimate above it is dropped, not shown.
            calories = caloriesNode.intValue() <= MAX_PLAUSIBLE_CALORIES ? caloriesNode.intValue() : null;
        }

        JsonNode foodsNode = root.get("detectedFoods");

        if (!foodsNode.isArray() || foodsNode.size() > 30) {
            throw invalidResponse("INVALID_FOODS");
        }

        List<MealAiResult.DetectedFood> foods = new ArrayList<>();

        for (JsonNode food : foodsNode) {
            requireFields(food, Set.of("name", "confidence"));

            String name = requireText(
                    food.get("name"), 200, "INVALID_FOOD_NAME");

            if (!food.get("confidence").isNull()) {
                throw invalidResponse("INVALID_CONFIDENCE");
            }

            foods.add(new MealAiResult.DetectedFood(name, null));
        }

        if (status == MealAiResult.Status.COMPLETED && foods.isEmpty()) {
            throw invalidResponse("INVALID_RESULT");
        }

        try {
            return new MealAiResult(
                    status,
                    foods,
                    calories,
                    summary,
                    MealAiResult.RiskLevel.UNKNOWN);
        } catch (IllegalArgumentException exception) {
            throw invalidResponse("INVALID_RESULT");
        }
    }

    private void requireFields(JsonNode node, Set<String> expected) {
        if (node == null || !node.isObject()) {
            throw invalidResponse("INVALID_FIELDS");
        }

        Set<String> actual = new HashSet<>();
        node.fieldNames().forEachRemaining(actual::add);

        if (!actual.equals(expected)) {
            throw invalidResponse("INVALID_FIELDS");
        }
    }

    private String requireText(JsonNode node, int maxLength, String code) {
        if (node == null || !node.isTextual()
                || node.textValue().isBlank()
                || node.textValue().length() > maxLength) {
            throw invalidResponse(code);
        }

        return node.textValue().strip();
    }

    private AiProviderException invalidResponse(String code) {
        return new AiProviderException(
                AiProviderException.Reason.INVALID_RESPONSE,
                "The meal AI returned an invalid analysis. [" + code + "]");
    }
}