# RepoCare Firebase Structure

Firebase is infrastructure, not the architecture boundary. Backend services own Firestore and Storage access through Firebase Admin SDK.

## Authentication

- Android signs users in with Firebase Authentication.
- Android sends Firebase ID tokens to backend APIs.
- Backend verifies ID tokens before accessing user-owned data.

## Firestore Collections

Suggested collections:

- `users`
- `healthProfiles`
- `reports`
- `reportInsights`
- `chatSessions`
- `mealAnalyses`
- `reminders`
- `sensorReadings`

## Storage Organization

Suggested paths:

- `users/{userId}/reports/{reportId}/original`
- `users/{userId}/reports/{reportId}/ocr`
- `users/{userId}/meal-images/{mealId}`

## Rules

- Do not commit Firebase service account files.
- Do not call Firestore directly from Activities or Fragments.
- Prefer backend-owned data validation and access control.

