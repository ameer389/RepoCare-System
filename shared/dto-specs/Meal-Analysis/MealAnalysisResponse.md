# MealAnalysisResponse DTO

## Purpose

Represents a completed or failed meal analysis result returned to Flutter.

This DTO is used to display detected foods, estimated calories, nutrition summary, and informational risk level.

Meal analysis results are informational only and must not be treated as medical advice or diagnosis.

---

# Returned By

```text
POST /api/v1/meals/analyze
GET /api/v1/meals/{mealId}
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| mealId | String | No | Unique meal analysis identifier. |
| mealName | String | Yes | Optional user-provided meal name. |
| status | String | No | Meal analysis status. |
| detectedFoods | List<DetectedFoodResponse> | No | Foods detected from the meal image. |
| estimatedCalories | Integer | Yes | Estimated total calories. |
| nutritionSummary | String | No | User-facing nutrition summary. |
| riskLevel | String | No | Always UNKNOWN in the current implementation. |
| createdAt | Instant | No | Timestamp when the meal analysis was created. |
| updatedAt | Instant | No | Timestamp when the meal analysis was last updated. |

---

# Status Values

Possible values:

- COMPLETED
- FAILED

For the current prototype, meal analysis is handled as a direct request-response workflow.

---

# Risk Level Values

The current implementation always returns `UNKNOWN`.

Risk level is informational only.

It is not a medical diagnosis.

---

# Example

```json
{
  "mealId": "meal_001",
  "mealName": "Lunch",
  "status": "COMPLETED",
  "detectedFoods": [
    {
      "name": "Grilled chicken",
      "confidence": null
    },
    {
      "name": "Rice",
      "confidence": null
    }
  ],
  "estimatedCalories": 620,
  "nutritionSummary": "This meal appears to contain protein and carbohydrates. Portion size may affect the calorie estimate.",
  "riskLevel": "UNKNOWN",
  "createdAt": "2026-07-04T12:15:00Z",
  "updatedAt": "2026-07-04T12:15:00Z"
}
```

---

# Failed Example

```json
{
  "mealId": "meal_002",
  "mealName": "Dinner",
  "status": "FAILED",
  "detectedFoods": [],
  "estimatedCalories": null,
  "nutritionSummary": "Meal analysis could not be completed. Please try again with a clearer image.",
  "riskLevel": "UNKNOWN",
  "createdAt": "2026-07-04T18:10:00Z",
  "updatedAt": "2026-07-04T18:10:00Z"
}
```

---

# Notes

- Flutter must not calculate calories.
- Flutter must not generate nutrition summaries.
- Flutter must not assign risk levels.
- Flutter must not call AI providers directly.
- Backend owns meal analysis and result generation.
- This DTO must not expose Firebase Storage paths.
- This DTO must not expose internal AI provider details.
- Meal analysis is informational and non-diagnostic.