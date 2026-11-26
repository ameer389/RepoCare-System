# MealAnalysisResponse DTO

## Purpose

Represents a completed or failed meal analysis result returned to Flutter.

This DTO is used to display detected foods with their category, estimated calories, nutrition summary, meal notes linked to the user's report results, and the informational `riskLevel`.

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
| detectedFoods | List<DetectedFoodResponse> | No | Foods detected from the meal image, each with a `category`. |
| estimatedCalories | Integer | Yes | Estimated total calories. |
| nutritionSummary | String | No | User-facing nutrition summary (AI-written, informational, stored in the language of the analysis request). |
| mealNotes | List<MealNoteResponse> | No | Meal notes from the approved table (`shared/domain/meal-notes.md`), stored at analysis time; text in the request language. Empty when there are none. |
| riskLevel | String | No | `ATTENTION`, `NO_ATTENTION` or `UNKNOWN` (see below). |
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

| Value | Meaning |
|-------|---------|
| `ATTENTION` | `COMPLETED` and at least one `LIMIT` meal note. |
| `NO_ATTENTION` | `COMPLETED` and no `LIMIT` meal note (`POSITIVE` notes may still be present and shown), including meals analyzed before meal notes existed. |
| `UNKNOWN` | `FAILED`, or the notes could not be evaluated when the meal was analyzed. |

`riskLevel` only says whether the meal has a `LIMIT` note. It is not a health risk or a diagnosis.

Display label: `ATTENTION` is shown as "انتباه" / "Attention". Never show "خطر" or "Risk".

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
      "category": "POULTRY",
      "confidence": null
    },
    {
      "name": "Soft drink",
      "category": "SUGARY_DRINK",
      "confidence": null
    }
  ],
  "estimatedCalories": 620,
  "nutritionSummary": "This meal appears to contain grilled chicken and a soft drink. Portion size may affect the calorie estimate.",
  "mealNotes": [
    {
      "key": "SUGARY_DRINK_SUGARS",
      "kind": "LIMIT",
      "text": "Your report from 2026-06-20 shows HbA1c above the reference range. WHO advises limiting free sugars to less than 10% of daily energy; sugary drinks are a main source. You may want to discuss your diet with your doctor.",
      "biomarker": "HBA1C",
      "reportDate": "2026-06-20",
      "source": "WHO Healthy diet fact sheet"
    }
  ],
  "riskLevel": "ATTENTION",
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
  "mealNotes": [],
  "riskLevel": "UNKNOWN",
  "createdAt": "2026-07-04T18:10:00Z",
  "updatedAt": "2026-07-04T18:10:00Z"
}
```

---

# Notes

- Flutter must not calculate calories.
- Flutter must not generate nutrition summaries.
- Flutter must not assign risk levels or create meal notes; it shows `mealNotes[].text` as returned.
- Flutter must not call AI providers directly.
- Backend owns meal analysis and result generation.
- This DTO must not expose Firebase Storage paths.
- This DTO must not expose internal AI provider details.
- Meal analysis is informational and non-diagnostic.