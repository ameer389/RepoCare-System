package com.repocare.backend.ai.meal;

import com.repocare.backend.ai.AiProviderException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MealAiResponseParserTest {

    private final MealAiResponseParser parser = new MealAiResponseParser();

    private static final String VALID = """
            {
              "status": "COMPLETED",
              "detectedFoods": [{"name": "Rice", "confidence": null}],
              "estimatedCalories": 300,
              "nutritionSummary": "Approximate calories for the visible meal.",
              "riskLevel": "UNKNOWN"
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
                        "\"riskLevel\": \"UNKNOWN\"",
                        "\"riskLevel\": \"UNKNOWN\", \"extra\": true"),
                "INVALID_FIELDS");
    }

    @Test
    void identifiesInvalidConfidence() {
        assertDiagnostic(
                VALID.replace("\"confidence\": null", "\"confidence\": 0.9"),
                "INVALID_CONFIDENCE");
    }

    @Test
    void identifiesInvalidRiskLevel() {
        assertDiagnostic(
                VALID.replace("\"riskLevel\": \"UNKNOWN\"",
                        "\"riskLevel\": \"HIGH\""),
                "INVALID_RISK_LEVEL");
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
