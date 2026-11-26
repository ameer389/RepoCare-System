# GetMealAnalysesResponse DTO

## Purpose

Represents the list of meal analyses returned for the authenticated user.

This DTO may be used by Flutter to display meal analysis history, recent meal results, or support dashboard and AI context features.

---

# Returned By

```text
GET /api/v1/meals
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| meals | List<MealAnalysisResponse> | No | List of meal analysis results owned by the authenticated user. |

---

# Sorting

Default sorting:

```text
createdAt descending
```

This means newest meal analyses appear first.

---

# Example

```json
{
  "meals": [
    {
      "mealId": "meal_001",
      "mealName": "Lunch",
      "status": "COMPLETED",
      "detectedFoods": [
        {
          "name": "Grilled chicken",
          "category": "POULTRY",
          "confidence": null
        }
      ],
      "estimatedCalories": 620,
      "nutritionSummary": "This meal appears to contain protein and carbohydrates.",
      "mealNotes": [],
      "riskLevel": "NO_ATTENTION",
      "createdAt": "2026-07-04T12:15:00Z",
      "updatedAt": "2026-07-04T12:15:00Z"
    }
  ]
}
```

---

# Empty Example

```json
{
  "meals": []
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Meal analyses retrieved successfully.",
  "data": {
    "meals": [
      {
        "mealId": "meal_001",
        "mealName": "Lunch",
        "status": "COMPLETED",
        "detectedFoods": [
          {
            "name": "Grilled chicken",
            "category": "POULTRY",
            "confidence": null
          }
        ],
        "estimatedCalories": 620,
        "nutritionSummary": "This meal appears to contain protein and carbohydrates.",
        "mealNotes": [],
        "riskLevel": "NO_ATTENTION",
        "createdAt": "2026-07-04T12:15:00Z",
        "updatedAt": "2026-07-04T12:15:00Z"
      }
    ]
  },
  "errors": null,
  "timestamp": "2026-07-04T12:20:00Z"
}
```

---

# Notes

- This DTO returns meal analyses that belong to the authenticated user only.
- Flutter must not read the `mealAnalyses` Firestore collection directly.
- Flutter must not access meal image storage paths.
- Flutter must not call AI providers directly.
- Backend owns meal analysis and ownership validation.
- Each item carries its stored `mealNotes`; note `text` and `source` follow the request's `Accept-Language`.