# RepoCare Flutter App

Flutter client for RepoCare.

## Architecture boundary

- Firebase Authentication is used to register/sign in and obtain an ID token.
- The ID token is attached to Spring Boot API requests.
- Application data and operations go through the backend.
- Flutter does not read Firestore or Firebase Storage directly.
- Flutter does not run OCR, calculate Health Score or Trends as the source of truth, generate Health Alerts, normalize sensor readings as the source of truth, or call AI providers.

Recommended flow:

```text
Screen -> controller/state -> repository -> remote data source -> backend API
```

## Current repository status

Auth/onboarding, Profile, and Dashboard foundations exist on `main`. Other screens and data flows must follow `shared/api-contracts/` and `shared/dto-specs/`; a documented endpoint marked future or not implemented must not be treated as live.

The primary hardware route is RepoCare Band BLE through Flutter, followed by authenticated submission to the backend. Backend Sensor Readings owns validation, normalization, quality, and persistence.

## Setup

Use the Flutter SDK version supported by the checked-in project metadata and dependencies, then run the usual Flutter dependency and test commands from this directory. Backend base URL and Firebase client configuration belong in the existing app configuration mechanisms; never commit service-account credentials or backend/provider secrets.
