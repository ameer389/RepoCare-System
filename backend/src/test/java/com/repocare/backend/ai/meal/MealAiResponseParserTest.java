package com.repocare.backend.ai.meal;

import com.repocare.backend.ai.AiProviderException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MealAiResponseParserTest {

    private final MealAiResponseParser parser = new MealAiResponseParser();

    private static final String VALID = """
            {
              "status": "COMPLETED",
              "detectedFoods": [{"name": "Rice", "category": "WHITE_RICE_REFINED_GRAINS", "confidence": null}],
              "estimatedCalories": 300,
              "nutritionSummary": "Approximate calories for the visible meal."
            }
            """;

    private void assertDiagnostic(String response, String code) {
        AiProviderException error = assertThrows(
                AiProviderException.class,
                () -> parser.parse(response));

        assertEquals(
                AiProviderException.Reason.INVALID_RESPONSE,
                error.reason());

        assertTrue(error.getMessage().contains("[" + code + "]"));
    }

    @Test
    void identifiesInvalidJson() {
        assertDiagnostic("not json", "INVALID_JSON");
    }

    @Test
    void identifiesInvalidFields() {
        assertDiagnostic(
                VALID.replace(
                        "\"estimatedCalories\": 300",
                        "\"estimatedCalories\": 300, \"extra\": true"),
                "INVALID_FIELDS");
    }

    @Test
    void identifiesInvalidConfidence() {
        assertDiagnostic(
                VALID.replace("\"confidence\": null", "\"confidence\": 0.9"),
                "INVALID_CONFIDENCE");
    }

    @Test
    void riskLevelIsNoLongerPartOfTheModelReply() {
        // The backend decides riskLevel from the meal notes; the model reply may not carry it.
        assertDiagnostic(
                VALID.replace("\"estimatedCalories\": 300",
                        "\"estimatedCalories\": 300, \"riskLevel\": \"UNKNOWN\""),
                "INVALID_FIELDS");
    }

    @Test
    void validCategoryIsKept() {
        MealAiResult result = parser.parse(VALID);

        assertEquals(FoodCategory.WHITE_RICE_REFINED_GRAINS, result.detectedFoods().get(0).category());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "\"category\": \"PIZZA\"", "\"category\": \"\"", "\"category\": null", "\"category\": 7",
            "\"category\": \"HIGH_RISK_FOOD\"", "\"category\": [\"POULTRY\"]"})
    void unknownOrInvalidCategoryBecomesOther(String category) {
        MealAiResult result = parser.parse(VALID.replace(
                "\"category\": \"WHITE_RICE_REFINED_GRAINS\"", category));

        assertEquals(FoodCategory.OTHER, result.detectedFoods().get(0).category());
        assertEquals(MealAiResult.Status.COMPLETED, result.status());
    }

    @Test
    void missingCategoryBecomesOther() {
        MealAiResult result = parser.parse(VALID.replace(
                "\"category\": \"WHITE_RICE_REFINED_GRAINS\", ", ""));

        assertEquals(FoodCategory.OTHER, result.detectedFoods().get(0).category());
    }

    @Test
    void categoryCaseIsIgnored() {
        MealAiResult result = parser.parse(VALID.replace("WHITE_RICE_REFINED_GRAINS", "poultry"));

        assertEquals(FoodCategory.POULTRY, result.detectedFoods().get(0).category());
    }

    @Test
    void foodWithAnExtraFieldIsStillRejected() {
        assertDiagnostic(
                VALID.replace("\"confidence\": null", "\"confidence\": null, \"grams\": 200"),
                "INVALID_FIELDS");
    }

    @Test
    void everyCategoryNameParses() {
        for (FoodCategory category : FoodCategory.values()) {
            MealAiResult result = parser.parse(VALID.replace("WHITE_RICE_REFINED_GRAINS", category.name()));
            assertEquals(category, result.detectedFoods().get(0).category());
        }
    }

    @Test
    void identifiesInvalidCalories() {
        assertDiagnostic(
                VALID.replace("\"estimatedCalories\": 300",
                        "\"estimatedCalories\": \"300\""),
                "INVALID_CALORIES");
    }

    @Test
    void acceptsValidResponse() {
        MealAiResult result = parser.parse(VALID);

        assertEquals(MealAiResult.Status.COMPLETED, result.status());
        assertEquals(Integer.valueOf(300), result.estimatedCalories());
    }

    @Test
    void implausibleCalorieEstimateIsStoredAsNull() {
        MealAiResult atCeiling = parser.parse(VALID.replace("300", "10000"));
        MealAiResult aboveCeiling = parser.parse(VALID.replace("300", "10001"));
        MealAiResult maxInt = parser.parse(VALID.replace("300", "2147483647"));

        assertEquals(10000, atCeiling.estimatedCalories());
        assertNull(aboveCeiling.estimatedCalories());
        assertNull(maxInt.estimatedCalories());
        assertEquals(MealAiResult.Status.COMPLETED, aboveCeiling.status());
    }
}
