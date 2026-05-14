# RepoCare - AI-Powered Health Insight Platform

RepoCare is a professional starter foundation for a scalable health insight platform. It is designed for a graduation capstone project that separates Android presentation code, backend business logic, AI processing, Firebase infrastructure, and hardware integration.

RepoCare helps users understand health information such as medical reports, CBC results, meal context, reminders, trends, and sensor data. It does not diagnose conditions, prescribe treatment, or replace licensed medical professionals.

## Repository Layout

```text
RepoCare-System/
├── mobile-app/   # Native Android Java client
├── backend/      # Spring Boot API and processing services
├── hardware/     # BLE, wearable, Arduino, and Raspberry Pi integration notes
├── docs/         # Architecture and engineering documentation
├── shared/       # Cross-platform API contracts and shared specs
└── README.md
```

## Architecture Overview

RepoCare follows layered architecture with strict boundaries:

- Presentation Layer: Android screens, ViewModels, UI state, navigation, and visualization.
- Application Layer: backend services for orchestration, report workflows, AI, OCR, reminders, and health insights.
- Data Layer: backend repositories and Firebase Admin integrations.
- Hardware Layer: BLE and external sensor communication through Android and backend ingestion APIs.

The Android app is an API consumer. It should not contain report analysis, biomarker classification, direct Firestore access, OCR processing, or AI prompt orchestration.

## Tech Stack

- Mobile: Native Android, Java, XML layouts, MVVM, AndroidX, Retrofit, Firebase Auth.
- Backend: Java, Spring Boot, REST APIs, Spring Security, Firebase Admin SDK.
- Cloud: Firebase Authentication, Firestore, Firebase Storage.
- Hardware: BLE, wearable devices, Arduino and Raspberry Pi compatibility.
- Tooling: Gradle, GitHub, Android Studio, VS Code.

## Suggested Libraries

- Android: AndroidX AppCompat, Lifecycle ViewModel and LiveData, Navigation Component, Retrofit, OkHttp, Material Components, MPAndroidChart, Firebase Auth.
- Backend: Spring Boot Web, Spring Security, Bean Validation, Firebase Admin SDK, SpringDoc OpenAPI.
- Hardware: Android BLE APIs, documented serial/BLE protocols, backend ingestion DTOs.

## Setup Overview

1. Open `mobile-app/` in Android Studio for Android development.
2. Open `backend/` in VS Code, IntelliJ IDEA, or another Java IDE for backend development.
3. Configure Firebase credentials locally. Do not commit service account files.
4. Use `docs/ARCHITECTURE.md` before adding new features.

## Important Rule

Activities and Fragments render UI, observe ViewModels, and forward user events. They must not access Firebase, call AI providers, parse medical reports, calculate health scores, or contain business workflows.

Team ownership boundaries are documented in `docs/TEAM_OWNERSHIP.md`.

## Future Scalability Path

- Add feature modules only after the starter boundaries are stable.
- Introduce real Firebase Admin configuration in the backend, not in Android UI.
- Replace placeholder OCR and AI services with provider adapters behind backend interfaces.
- Add OpenAPI-generated contracts once request and response DTOs stabilize.
- Add automated architecture checks to block forbidden dependencies.
