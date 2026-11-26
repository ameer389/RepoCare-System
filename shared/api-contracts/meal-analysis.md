# Meal Analysis API Contract


## Overview

The Meal Analysis module allows authenticated users to upload a meal image and receive an informational nutrition analysis.

Meal analysis may include detected foods, estimated calories, nutrition summary, and an informational risk level.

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

# Risk Level Values

The current API always returns `UNKNOWN`. Detected food confidence is always `null`.

It is not a medical diagnosis.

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

The backend writes `nutritionSummary` in Arabic when the preferred `Accept-Language` language is Arabic. It uses English otherwise. History and details return the stored summary.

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

Response:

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
  },
  "errors": null,
  "timestamp": "2026-07-04T12:15:00Z"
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
| 400 | Invalid request. |
| 401 | Authentication required. |
| 413 | Uploaded image is too large. |
| 415 | Unsupported image type. |
| 422 | The analysis completed with status FAILED. The image and result are retained. |
| 429 | Meal analysis limit reached for this user. Retry after the `Retry-After` seconds. |
| 500 | Unexpected server error. |

---

### Analysis Failure Response

An image that the analyzer cannot identify as a meal produces `422 Unprocessable Entity` with `success: false`, `message: "Meal analysis failed."`, and `errors: null`. The `data` field contains a `MealAnalysisResponse` with `status: "FAILED"`, an empty `detectedFoods` list, `estimatedCalories: null`, an informational `nutritionSummary`, and `riskLevel: "UNKNOWN"`. Use `mealId` to retrieve or delete the failed result.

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

Meal analyses are returned as a simple list sorted by `createdAt` descending.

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
            "confidence": null
          }
        ],
        "estimatedCalories": 620,
        "nutritionSummary": "This meal appears to contain protein and carbohydrates.",
        "riskLevel": "UNKNOWN",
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

---

# Related DTO Specifications

```text
shared/dto-specs/Meal-Analysis/AnalyzeMealRequest.md
shared/dto-specs/Meal-Analysis/DetectedFoodResponse.md
shared/dto-specs/Meal-Analysis/MealAnalysisResponse.md
shared/dto-specs/Meal-Analysis/GetMealAnalysesResponse.md
```

---

# Related Documents

```text
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/domain/health-summary.md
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
