# Meal Analysis API Contract

## Status

`PROVISIONAL / NOT YET IMPLEMENTED`

Provider, model, and final workflow details remain AI-team pending. This contract locks only the backend boundary: Flutter uploads through the backend, the backend owns validation/storage/orchestration, and Flutter never calls an AI provider or Firebase Storage directly.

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

Allowed values:

| Risk Level | Description |
|------------|-------------|
| LOW | Meal appears generally low concern based on available analysis. |
| MEDIUM | Meal may need moderate attention. |
| HIGH | Meal may need higher attention based on available analysis. |
| UNKNOWN | Risk could not be confidently estimated. |

Risk level is informational only.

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
        "confidence": 0.91
      },
      {
        "name": "Rice",
        "confidence": 0.87
      }
    ],
    "estimatedCalories": 620,
    "nutritionSummary": "This meal appears to contain protein and carbohydrates. Portion size may affect the calorie estimate.",
    "riskLevel": "MEDIUM",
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
| 422 | Validation or analysis failed. |
| 500 | Unexpected server error. |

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
            "confidence": 0.91
          }
        ],
        "estimatedCalories": 620,
        "nutritionSummary": "This meal appears to contain protein and carbohydrates.",
        "riskLevel": "MEDIUM",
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
| 403 | Unauthorized access. |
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
        "confidence": 0.91
      },
      {
        "name": "Rice",
        "confidence": 0.87
      }
    ],
    "estimatedCalories": 620,
    "nutritionSummary": "This meal appears to contain protein and carbohydrates. Portion size may affect the calorie estimate.",
    "riskLevel": "MEDIUM",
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
| 403 | Unauthorized access. |
| 404 | Meal analysis not found. |
| 500 | Unexpected server error. |

---

## DELETE /api/v1/meals/{mealId}

### Purpose

Deletes a meal analysis owned by the authenticated user.

The backend deletes the Firestore record and may also delete the stored image from Firebase Storage.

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
| 403 | Unauthorized access. |
| 404 | Meal analysis not found. |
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

After a meal analysis is completed, the backend may:

- Store the result in `mealAnalyses`.
- Make the stored result available to Health Summary, which reads approved sources on its next computation (Health Summary is computed on read; Meal Analysis does not call it).
- After the future Meal Analysis alert integration is approved and implemented, invoke the catalog-ready `MEAL_HIGH_RISK` rule defined by Health Alerts. The current provisional workflow does not lock its trigger/model details.
- Make the structured result available for AI RAG context.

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
