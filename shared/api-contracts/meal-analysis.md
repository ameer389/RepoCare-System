# Meal Analysis API Contract


## Overview

The Meal Analysis module allows authenticated users to upload a meal image and receive an informational nutrition analysis.

Meal analysis may include detected foods with a food category, estimated calories, a nutrition summary, meal notes linked to the user's own report results, and an informational `riskLevel` that says whether the meal has notes.

The AI only identifies the foods and assigns each one a category from a fixed list. The backend decides the meal notes deterministically from the approved table in `shared/domain/meal-notes.md` and the user's flagged report biomarkers. The AI never writes health advice.

Flutter uploads the meal image through backend APIs only.

Flutter must never upload directly to Firebase Storage.

The backend owns image validation, storage, AI analysis orchestration, result storage, and response generation.

Meal Analysis is informational only.

It does not diagnose diseases, prescribe treatment, replace healthcare professionals, or provide medical dietary decisions.

---

# Authentication

Every Meal Analysis endpoint requires authentication.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

The Spring Boot backend validates the Firebase ID Token using Firebase Admin SDK before executing any business logic.

Users may only access meal analyses that belong to their own Firebase UID.

---

# Base Path

All endpoints in this contract use:

```text
/api/v1
```

---

# Meal Analysis Rules

The following rules apply to every Meal Analysis endpoint:

- Every meal analysis belongs to exactly one authenticated user.
- Users may only access their own meal analyses.
- Flutter uploads meal images only through backend APIs.
- Flutter must never upload directly to Firebase Storage.
- Flutter must never access Firebase Storage paths directly.
- Flutter must never call AI providers directly.
- Backend validates the uploaded image.
- Backend stores the original image in Firebase Storage.
- Backend stores structured analysis results in Firestore.
- AI provider details must not be exposed in the API contract.
- Meal results are informational and non-diagnostic.

---

# Meal Analysis Status Values

Allowed API-visible values:

| Status | Description |
|--------|-------------|
| COMPLETED | Meal image was analyzed successfully. |
| FAILED | Meal analysis failed. |

For the current prototype, meal analysis is treated as a direct request-response workflow.

If future analysis becomes long-running, a `PROCESSING` state may be added later.

---

# Food Categories

Every detected food has exactly one `category` from this fixed list. The AI picks it; an unknown, invalid or missing value from the AI is stored as `OTHER`. No grams, macros or portion sizes are returned.

| Category | Examples (Saudi/Gulf meals) |
|----------|-----------------------------|
| `SUGARY_DRINK` | Soft drinks, sweetened juice, sweetened tea or coffee, energy drinks |
| `SWEETS_DESSERT` | Kunafa, luqaimat, basbousa, cake, chocolate, ice cream |
| `DATES` | Dates, date paste |
| `FRIED_FOOD` | Samosa, falafel, french fries, fried chicken, fried fish |
| `PROCESSED_MEAT` | Sausages, mortadella, salami, burger patties from processed meat |
| `RED_MEAT` | Lamb, camel, beef (kabsa meat, mandi meat, grilled meat) |
| `POULTRY` | Chicken, turkey (not fried) |
| `FISH_SEAFOOD` | Grilled or baked fish, shrimp (not fried) |
| `EGGS` | Boiled, scrambled or fried eggs, shakshuka |
| `DAIRY` | Laban, yoghurt, milk, cheese |
| `WHITE_RICE_REFINED_GRAINS` | White rice (kabsa, mandi, biryani rice), white pasta, jareesh with white flour |
| `WHOLE_GRAINS` | Brown rice, oats, whole-wheat (burr) bread, freekeh |
| `BREAD` | Tamees, samoli, pita, white bread, when the grain type is not visible |
| `LEGUMES` | Foul, lentils, chickpeas, hummus, beans |
| `VEGETABLES` | Salad, cooked vegetables, vegetable stew (not potatoes) |
| `FRUIT` | Fresh fruit, unsweetened fruit pieces |
| `NUTS_SEEDS` | Almonds, pistachios, walnuts, sesame (tahini) |
| `SALTY_SNACKS` | Chips, salted crackers, salted nuts |
| `FAST_FOOD` | Burgers, pizza, shawarma sandwiches, fast-food meals |
| `UNSWEETENED_DRINK` | Water, unsweetened tea or coffee, Arabic coffee |
| `OTHER` | Anything else, or a food whose category is unclear |

The category describes the food as seen; it is not a nutrition or health judgement.

---

# Meal Notes

A meal note links a food category in this meal to one of the user's own flagged report results. Notes come only from the approved table in `shared/domain/meal-notes.md` (one note per table row at most, in table order). The text is the approved table wording in the response language; no note text is written by the AI.

Inputs used when the meal is analyzed:

- The categories of the detected foods.
- For each biomarker the table uses, the value from the user's newest `COMPLETED` medical report that holds a value for it (among the user's 20 newest `COMPLETED` reports inside the 24-month evidence window, in Health Summary evidence order). Only that newest value's `flag` is used; an older flagged value never replaces a newer normal one.
- The evidence window is the Health Summary one: a report whose effective date (report date, else upload date in Asia/Riyadh) is more than 24 months before today, or unknown, is never used for a note.
- Band and sensor readings are never used.

A user with no `COMPLETED` report, or whose newest values are not flagged in the way a matching row needs, gets no notes. Notes are decided once, when the meal is analyzed, and stored with the meal (categories, note keys, the biomarker, its flag, the report date and the table version). `GET` returns what was stored; a newer report does not change an earlier meal's notes. The note text is rendered from the stored note key in the language of each request.

Meal notes never create Health Alerts.

Each table row has a `kind`: `LIMIT` (the meal has a food the source advises limiting) or `POSITIVE` (the meal has a food the source lists as part of a healthy diet). Both kinds are returned in `mealNotes`; only `LIMIT` notes affect `riskLevel`.

`MealNoteResponse` fields: `key`, `kind`, `text`, `biomarker` (canonical code, for example `HBA1C`), `reportDate` (`yyyy-MM-dd`, the report's date or, without one, its upload date in Asia/Riyadh), `source` (localized source name). See `shared/dto-specs/Meal-Analysis/MealNoteResponse.md`.

Wording rules (every note): informational only; no causation ("this meal raised your…"), no diagnosis, no treatment, and never the words "risk", "danger" or "خطر". Each note states the report finding, the approved source's general advice, and ends with "You may want to discuss your diet with your doctor." / "قد ترغب في مناقشة نظامك الغذائي مع طبيبك."

---

# Risk Level Values

`riskLevel` says only whether the meal has notes. It is not a health risk, a diagnosis or a judgement of the meal.

| Value | Meaning |
|-------|---------|
| `ATTENTION` | The analysis completed and the meal has at least one `LIMIT` meal note. |
| `NO_ATTENTION` | The analysis completed and the meal has no `LIMIT` meal note. It may still have `POSITIVE` notes, which are shown. Also used for meals analyzed before meal notes existed. |
| `UNKNOWN` | The analysis failed, or the notes could not be evaluated when the meal was analyzed (for example the report read failed). |

**Display label.** The UI label for `ATTENTION` is "انتباه" (Arabic) / "Attention" (English). Never show "خطر" or "Risk" for any value. `NO_ATTENTION` and `UNKNOWN` need no badge.

Detected food `confidence` is always `null`.

---

# Endpoints

## POST /api/v1/meals/analyze

### Purpose

Uploads a meal image and returns an informational nutrition analysis.

This endpoint is used by the Meal Analysis screen.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Content Type

```text
multipart/form-data
```

---

### Request Parts

| Part | Required | Type | Description |
|------|----------|------|-------------|
| image | Yes | File | Meal image uploaded by the user. |
| mealName | No | String | Optional user-provided meal name. |
| notes | No | String | Optional user notes about the meal. |

DTO Reference:

```text
shared/dto-specs/Meal-Analysis/AnalyzeMealRequest.md
```

---

### Validation and Language

Send exactly one non-empty image. The maximum image size is 5 MiB. The backend recognizes JPEG, PNG, and WebP by file signature. Optional `mealName` and `notes` have limits of 200 and 2000 characters respectively.

The backend decodes the image before any analysis. An image that cannot be decoded (for example a truncated or corrupt file with a valid signature), or one larger than 50 megapixels, returns `400` with `errors[0] = {field: "image", message: "Meal image could not be read."}`. The same response is returned when the analysis provider rejects the image itself. Both `413` cases (the 5 MiB image limit and the multipart request limit) return `errors[0].field = "image"`.

For analysis the backend sends a downscaled JPEG copy (long edge at most 1568 px); the stored image is the original upload.

### Rate Limit

Each user may start at most 20 analyses per rolling hour and 50 per rolling day (configurable). The limit is checked after request validation and before any analysis. Over the limit, the backend returns `429 Too Many Requests` with the standard error body (`message: "Meal analysis limit reached. Please try again later."`, `errors: null`) and a `Retry-After` header in seconds. Rejected requests are not counted.

The backend writes `nutritionSummary` and the detected food names in Arabic when the preferred `Accept-Language` language is Arabic. It uses English otherwise. History and details return the stored summary and names.

Meal note `text` and `source` follow the `Accept-Language` of each request, on `POST`, `GET /meals` and `GET /meals/{mealId}` alike (Flutter sends it on every request). Arabic note text wraps the report date in Unicode directional isolates (U+2066 … U+2069) so it reads correctly inside right-to-left text.

`mealName` and `notes` are untrusted context for the AI only. `notes` is not stored and not returned.

### Request Example

```text
POST /api/v1/meals/analyze
Content-Type: multipart/form-data

image: meal.jpg
mealName: Lunch
notes: Homemade meal
```

---

### Success Response

Status Code:

```text
201 Created
```

Response (`Accept-Language: en`; the user's newest report from 2026-06-20 shows HbA1c `HIGH` from the report's own range):

```json
{
  "success": true,
  "message": "Meal analyzed successfully.",
  "data": {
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
        "name": "White rice",
        "category": "WHITE_RICE_REFINED_GRAINS",
        "confidence": null
      },
      {
        "name": "Soft drink",
        "category": "SUGARY_DRINK",
        "confidence": null
      }
    ],
    "estimatedCalories": 820,
    "nutritionSummary": "This meal appears to contain grilled chicken, white rice and a soft drink. Portion size may affect the calorie estimate.",
    "mealNotes": [
      {
        "key": "SUGARY_DRINK_SUGARS",
        "kind": "LIMIT",
        "text": "Your report from 2026-06-20 shows HbA1c above the reference range. WHO advises limiting free sugars to less than 10% of daily energy; sugary drinks are a main source. You may want to discuss your diet with your doctor.",
        "biomarker": "HBA1C",
        "reportDate": "2026-06-20",
        "source": "WHO Healthy diet fact sheet"
      },
      {
        "key": "REFINED_GRAINS_GLUCOSE",
        "kind": "LIMIT",
        "text": "Your report from 2026-06-20 shows HbA1c above the reference range. WHO lists whole grains, such as oats, whole wheat and brown rice, as part of a healthy diet; white rice and white bread are refined grains. You may want to discuss your diet with your doctor.",
        "biomarker": "HBA1C",
        "reportDate": "2026-06-20",
        "source": "WHO Healthy diet fact sheet"
      }
    ],
    "riskLevel": "ATTENTION",
    "createdAt": "2026-07-04T12:15:00Z",
    "updatedAt": "2026-07-04T12:15:00Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:15:00Z"
}
```

The same meal with `Accept-Language: ar` (the analysis was also requested in Arabic, so the stored food names and summary are Arabic; `⁦` and `⁩` are the invisible isolates around the date):

```json
{
  "success": true,
  "message": "Meal analyzed successfully.",
  "data": {
    "mealId": "meal_001",
    "mealName": "غداء",
    "status": "COMPLETED",
    "detectedFoods": [
      { "name": "دجاج مشوي", "category": "POULTRY", "confidence": null },
      { "name": "أرز أبيض", "category": "WHITE_RICE_REFINED_GRAINS", "confidence": null },
      { "name": "مشروب غازي", "category": "SUGARY_DRINK", "confidence": null }
    ],
    "estimatedCalories": 820,
    "nutritionSummary": "تبدو الوجبة مكوّنة من دجاج مشوي وأرز أبيض ومشروب غازي. قد يختلف تقدير السعرات حسب حجم الحصة.",
    "mealNotes": [
      {
        "key": "SUGARY_DRINK_SUGARS",
        "kind": "LIMIT",
        "text": "يُظهر تقريرك بتاريخ ⁦2026-06-20⁩ أن السكر التراكمي (HbA1c) أعلى من النطاق المرجعي. توصي منظمة الصحة العالمية بأن تكون السكريات الحرة أقل من 10% من الطاقة اليومية، والمشروبات المحلّاة من أبرز مصادرها. قد ترغب في مناقشة نظامك الغذائي مع طبيبك.",
        "biomarker": "HBA1C",
        "reportDate": "2026-06-20",
        "source": "صحيفة وقائع النظام الغذائي الصحي، منظمة الصحة العالمية"
      },
      {
        "key": "REFINED_GRAINS_GLUCOSE",
        "kind": "LIMIT",
        "text": "يُظهر تقريرك بتاريخ ⁦2026-06-20⁩ أن السكر التراكمي (HbA1c) أعلى من النطاق المرجعي. تُدرج منظمة الصحة العالمية الحبوب الكاملة، مثل الشوفان والقمح الكامل والأرز البني، ضمن النظام الغذائي الصحي، أما الأرز الأبيض والخبز الأبيض فهما من الحبوب المكررة. قد ترغب في مناقشة نظامك الغذائي مع طبيبك.",
        "biomarker": "HBA1C",
        "reportDate": "2026-06-20",
        "source": "صحيفة وقائع النظام الغذائي الصحي، منظمة الصحة العالمية"
      }
    ],
    "riskLevel": "ATTENTION",
    "createdAt": "2026-07-04T12:15:00Z",
    "updatedAt": "2026-07-04T12:15:00Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:15:00Z"
}
```

A completed meal with no matching flagged result has `"mealNotes": []` and `"riskLevel": "NO_ATTENTION"`.

A meal with `POSITIVE` notes only (here lentil soup and salad; the same 2026-06-20 report shows HbA1c `HIGH`) is `NO_ATTENTION` and still returns its notes. English:

```json
"mealNotes": [
  {
    "key": "VEGETABLES_LEGUMES",
    "kind": "POSITIVE",
    "text": "Your report from 2026-06-20 shows HbA1c above the reference range. This meal includes vegetables or legumes. WHO advises eating at least 400 g of fruit and vegetables a day and lists legumes, such as lentils and beans, as part of a healthy diet. You may want to discuss your diet with your doctor.",
    "biomarker": "HBA1C",
    "reportDate": "2026-06-20",
    "source": "WHO Healthy diet fact sheet"
  }
],
"riskLevel": "NO_ATTENTION"
```

Arabic:

```json
"mealNotes": [
  {
    "key": "VEGETABLES_LEGUMES",
    "kind": "POSITIVE",
    "text": "يُظهر تقريرك بتاريخ ⁦2026-06-20⁩ أن السكر التراكمي (HbA1c) أعلى من النطاق المرجعي. تحتوي هذه الوجبة على خضروات أو بقوليات. توصي منظمة الصحة العالمية بتناول 400 غرام على الأقل من الفواكه والخضروات يوميًا، وتُدرج البقوليات، مثل العدس والفاصوليا، ضمن النظام الغذائي الصحي. قد ترغب في مناقشة نظامك الغذائي مع طبيبك.",
    "biomarker": "HBA1C",
    "reportDate": "2026-06-20",
    "source": "صحيفة وقائع النظام الغذائي الصحي، منظمة الصحة العالمية"
  }
],
"riskLevel": "NO_ATTENTION"
```

DTO Reference:

```text
shared/dto-specs/Meal-Analysis/MealAnalysisResponse.md
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 400 | Invalid request. |
| 401 | Authentication required. |
| 413 | Uploaded image is too large. |
| 415 | Unsupported image type. |
| 422 | The analysis completed with status FAILED. The image and result are retained. |
| 429 | Meal analysis limit reached for this user. Retry after the `Retry-After` seconds. |
| 500 | Unexpected server error. |

---

### Analysis Failure Response

An image that the analyzer cannot identify as a meal produces `422 Unprocessable Entity` with `success: false`, `message: "Meal analysis failed."`, and `errors: null`. The `data` field contains a `MealAnalysisResponse` with `status: "FAILED"`, an empty `detectedFoods` list, `estimatedCalories: null`, an informational `nutritionSummary`, `mealNotes: []`, and `riskLevel: "UNKNOWN"`. Use `mealId` to retrieve or delete the failed result.

A provider exception returns the standard AI error response with HTTP `500`.

---

## GET /api/v1/meals

### Purpose

Returns the authenticated user's previous meal analyses.

This endpoint is used if the app needs to show meal analysis history.

If no history screen is implemented, this endpoint may still support dashboard, AI context, and future expansion.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Query Parameters

No query parameters are required in the current prototype.

Meal analyses are returned as a simple list sorted by `createdAt` descending. Each item has the same shape as `GET /api/v1/meals/{mealId}`, including the stored `mealNotes` (text in this request's `Accept-Language`).

---

### Success Response

Status Code:

```text
200 OK
```

Response:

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

DTO Reference:

```text
shared/dto-specs/Meal-Analysis/GetMealAnalysesResponse.md
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 500 | Unexpected server error. |

---

## GET /api/v1/meals/{mealId}

### Purpose

Returns one meal analysis owned by the authenticated user.

This endpoint is used when Flutter opens a meal analysis details screen.

It returns the categories and meal notes stored when the meal was analyzed; note `text` and `source` use this request's `Accept-Language`. A meal analyzed before categories existed has `category: null` for each food, `mealNotes: []` and `riskLevel: "NO_ATTENTION"` (or `"UNKNOWN"` when its status is `FAILED`).

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Path Parameters

| Parameter | Required | Description |
|----------|----------|-------------|
| mealId | Yes | Meal analysis identifier. |

---

### Success Response

Status Code:

```text
200 OK
```

Response:

```json
{
  "success": true,
  "message": "Meal analysis retrieved successfully.",
  "data": {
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
        "name": "Lentil soup",
        "category": "LEGUMES",
        "confidence": null
      }
    ],
    "estimatedCalories": 620,
    "nutritionSummary": "This meal appears to contain protein and legumes. Portion size may affect the calorie estimate.",
    "mealNotes": [],
    "riskLevel": "NO_ATTENTION",
    "createdAt": "2026-07-04T12:15:00Z",
    "updatedAt": "2026-07-04T12:15:00Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:20:00Z"
}
```

DTO Reference:

```text
shared/dto-specs/Meal-Analysis/MealAnalysisResponse.md
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 404 | The meal does not exist or belongs to another user. |
| 500 | Unexpected server error. |

---

## DELETE /api/v1/meals/{mealId}

### Purpose

Deletes a meal analysis owned by the authenticated user.

The backend deletes the original image from Firebase Storage and the meal analysis document from Firestore.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Path Parameters

| Parameter | Required | Description |
|----------|----------|-------------|
| mealId | Yes | Meal analysis identifier. |

---

### Success Response

Status Code:

```text
200 OK
```

Response:

```json
{
  "success": true,
  "message": "Meal analysis deleted successfully.",
  "data": null,
  "errors": null,
  "timestamp": "2026-07-04T12:25:00Z"
}
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 404 | The meal does not exist or belongs to another user. |
| 500 | Unexpected server error. |

---

# Standard Response Structure

All Meal Analysis endpoints follow the standard RepoCare API response format.

Successful Response:

```json
{
  "success": true,
  "message": "Operation completed successfully.",
  "data": {},
  "errors": null,
  "timestamp": "2026-07-04T12:25:00Z"
}
```

Validation Error:

```json
{
  "success": false,
  "message": "Validation failed.",
  "data": null,
  "errors": [
    {
      "field": "image",
      "message": "Meal image is required."
    }
  ],
  "timestamp": "2026-07-04T12:25:00Z"
}
```

---

# Security Rules

The backend enforces the following rules:

- Every request requires a valid Firebase ID Token.
- Users may only access their own meal analyses.
- Flutter must never upload directly to Firebase Storage.
- Flutter must never access Firebase Storage paths directly.
- Flutter must never call AI providers directly.
- Backend validates uploaded images.
- Backend owns image storage and meal analysis orchestration.
- Storage paths are never exposed in API responses.

---

# Update Behavior

The backend stores both completed and failed analysis results in `mealAnalyses`.

A meal is written once, when it is analyzed, with its food categories, its meal note keys (with biomarker, flag, report date and report id) and the meal-notes table version. There is no edit endpoint: notes are never recomputed, so `updatedAt` equals `createdAt`. Meals stored before categories existed are returned with `category: null`, `mealNotes: []` and `riskLevel` `NO_ATTENTION` (`UNKNOWN` when `FAILED`). A stored note key that is no longer in the current table is left out of `mealNotes` (for example `IRON_FOODS_HEMOGLOBIN`, removed in table v2); a note's `kind`, `text` and `source` come from the current table, and `riskLevel` is derived from the notes still shown.

---

# Related DTO Specifications

```text
shared/dto-specs/Meal-Analysis/AnalyzeMealRequest.md
shared/dto-specs/Meal-Analysis/DetectedFoodResponse.md
shared/dto-specs/Meal-Analysis/MealNoteResponse.md
shared/dto-specs/Meal-Analysis/MealAnalysisResponse.md
shared/dto-specs/Meal-Analysis/GetMealAnalysesResponse.md
```

---

# Related Documents

```text
shared/domain/meal-notes.md
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/domain/health-summary.md
shared/domain/medical-reports.md
shared/api-contracts/alerts.md
```

---

# Future Endpoints

The following endpoints may be introduced in future releases:

```text
POST /api/v1/meals/{mealId}/reanalyze
GET /api/v1/meals/recent
```

These endpoints are not required in the current prototype.
