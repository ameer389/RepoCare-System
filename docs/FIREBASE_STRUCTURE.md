# RepoCare Firebase Structure

This document defines the official Firebase structure for RepoCare.

Firebase is considered infrastructure only. All Firestore, Storage, and Authentication access must go through the Spring Boot backend using Firebase Admin SDK.

---

# Authentication

Authentication is handled by Firebase Authentication.

Flow:

```
Flutter
    │
    ▼
Firebase Authentication
    │
Firebase ID Token
    │
    ▼
Spring Boot Backend
    │
Firebase Admin SDK
    │
    ▼
Firestore
```

Rules

- Flutter authenticates users using Firebase Authentication.
- Flutter sends the Firebase ID Token with every protected request.
- Backend verifies every token before accessing user data.
- Flutter never accesses Firestore directly.

---

# Firestore Collections

## users

Stores account-related information.

Example fields:

```
uid
email
displayName
profileCompleted
createdAt
updatedAt
```

---

## healthProfiles

Stores the user's health profile and personalization settings.

Example fields:

```
uid
age
gender
heightCm
weightKg
chronicConditions
healthGoals
allergies
medications
updatedAt
```

---

## medicalReports

Stores uploaded medical report metadata.

---

## reportInsights

Stores extracted biomarkers and report analysis results.

---

## sensorReadings

Stores raw readings received from hardware devices.

---

## mealAnalyses

Stores meal image analysis and nutrition information.

---

## reminders

Stores medication and health reminders.

---

## chatSessions

Stores AI conversation history.

---

## healthSummary

Stores AI-generated summaries and aggregated health information.

Example fields:

```
uid
overallHealthScore
activeAlerts
latestSummary
importantBiomarkers
latestRecommendations
lastAnalyzedReportId
lastUpdated
```

This document is generated and updated by backend services.

It serves as a lightweight context source for AI services and dashboards without scanning all historical user data.

---

# Firebase Storage

## Medical Reports

```
users/{uid}/reports/{reportId}/original
```

Original uploaded report.

```
users/{uid}/reports/{reportId}/ocr
```

OCR output.

---

## Meal Images

```
users/{uid}/meal-images/{mealId}
```

Uploaded meal images.

---

# General Rules

- Never access Firestore directly from Flutter.
- Never expose Firestore document structures through public APIs.
- Always communicate using backend DTOs.
- Every document must contain timestamps where applicable.
- Every collection must use the user's Firebase UID as the owner reference.
- Business validation must always be performed by the backend.