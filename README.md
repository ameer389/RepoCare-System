# RepoCare - AI-Powered Health Insight Platform

RepoCare is a professional starter foundation for a scalable health insight platform.

It is designed for a graduation capstone project that separates Flutter presentation code, Spring Boot backend business logic, AI processing, Firebase infrastructure, and hardware integration.

RepoCare helps users understand health information such as medical reports, CBC results, meal context, reminders, trends, and sensor data.

RepoCare does not diagnose conditions, prescribe treatment, replace licensed medical professionals, or provide emergency medical services.

---

# Repository Layout

```text
RepoCare-System/
├── mobile-app/   # Flutter mobile client
├── backend/      # Spring Boot API and processing services
├── hardware/     # BLE, wearable, Arduino, and Raspberry Pi integration notes
├── docs/         # Architecture and engineering documentation
├── shared/       # Cross-platform API contracts and shared specs
└── README.md
```

---

# Architecture Overview

RepoCare follows layered architecture with strict boundaries.

## Presentation Layer

The Presentation Layer is the Flutter mobile application.

It owns:

- Screens
- Widgets
- Navigation
- UI state
- User interaction
- Visualization

The Flutter app is an API consumer.

It must not contain:

- Report analysis
- Biomarker classification
- Direct Firestore access
- Direct Firebase Storage access
- OCR processing
- Health score calculation
- AI prompt orchestration
- Backend business workflows

---

## Application Layer

The Application Layer is handled by the Spring Boot backend.

It owns workflows such as:

- Authentication verification
- Authorization
- Profile management
- Medical report processing
- OCR orchestration
- Biomarker extraction
- Health summary generation
- AI orchestration
- Reminder workflows
- Meal analysis workflows
- Sensor data processing

---

## Data Layer

The Data Layer is owned by backend services and repositories.

It includes:

- Firebase Admin SDK
- Cloud Firestore
- Firebase Storage
- External API clients
- Repository classes
- Persistence boundaries

Flutter must never access Firestore or Firebase Storage directly.

---

## Hardware Layer

The Hardware Layer covers BLE sensors, wearable integrations, Arduino, Raspberry Pi, and gateway concepts.

Event-driven concepts are limited to hardware and sensor communication only.

The core backend remains API-driven and service-oriented.

---

# Tech Stack

## Mobile

- Flutter
- Dart
- Firebase Auth client SDK
- HTTP or Dio API client
- Flutter state management package
- Flutter charting package
- Secure storage package

## Backend

- Java
- Spring Boot
- REST APIs
- Spring Security
- Bean Validation
- Firebase Admin SDK
- SpringDoc OpenAPI

## Cloud

- Firebase Authentication
- Cloud Firestore
- Firebase Storage

## OCR

- Google Vision OCR

## AI

- Generic AI provider
- RAG architecture
- Backend-controlled prompting and retrieval

## Hardware

- BLE sensors
- Wearable devices
- Arduino compatibility
- Raspberry Pi compatibility
- Documented sensor ingestion contracts

## Tooling

- GitHub
- Gradle
- Android Studio
- VS Code
- IntelliJ IDEA

---

# Setup Overview

1. Open `mobile-app/` in Android Studio or VS Code for Flutter development.
2. Open `backend/` in VS Code, IntelliJ IDEA, or another Java IDE for backend development.
3. Configure Firebase credentials locally.
4. Do not commit Firebase service account files.
5. Use `docs/ARCHITECTURE.md` before adding new features.
6. Use `shared/` contracts before writing backend or Flutter feature code.

---

# Important Rules

Flutter screens and widgets render UI, collect user actions, and call application state or repository layers.

Flutter must not:

- Access Firestore directly.
- Access Firebase Storage directly.
- Call AI providers directly.
- Parse medical reports.
- Run OCR.
- Extract biomarkers.
- Calculate health scores.
- Contain backend business workflows.

Spring Boot backend owns:

- Business validation
- Authorization
- Firestore access
- Firebase Storage access
- OCR processing
- AI orchestration
- Health summary generation
- Medical report workflows

---

# Development Methodology

RepoCare follows:

- Foundation First Development
- Contract First Development

The `shared/` directory is the single source of truth before implementation.

It stores:

- API contracts
- DTO specifications
- Domain notes
- Firebase design notes
- Constants
- Cross-team agreements

Flutter, Backend, AI, and Hardware teams must follow shared contracts before writing feature code.

---

# Documentation Depth

Documentation depth depends on feature complexity.

## Simple Feature

Required documents:

- API Contract
- DTO Specifications

## Medium Feature

Required documents:

- Firebase Design
- API Contract
- DTO Specifications

## Complex Feature

Required documents:

- Domain Design
- Firebase Design
- API Contract
- DTO Specifications

---

# Current Core Features

RepoCare foundation currently focuses on:

- Authentication
- Profile
- Medical Reports
- Health Summary
- Meal Analysis
- Sensor Readings
- Reminders
- AI Chat

Feature contracts should be completed before implementation.

---

# Firebase Rules

Firebase is infrastructure only.

Rules:

- Flutter uses Firebase Authentication for login, registration, password reset, and Firebase ID Token retrieval.
- Flutter sends Firebase ID Tokens to backend APIs.
- Spring Boot verifies Firebase ID Tokens using Firebase Admin SDK.
- Spring Boot accesses Firestore.
- Spring Boot accesses Firebase Storage.
- Flutter never accesses Firestore directly.
- Flutter never accesses Firebase Storage directly.
- Firebase service account files must never be committed to GitHub.

---

# AI Safety Rules

RepoCare AI features are informational only.

AI responses must not:

- Diagnose diseases.
- Prescribe treatment.
- Replace healthcare professionals.
- Provide emergency medical instructions as a substitute for medical care.
- Present uncertain interpretations as facts.

AI modules must consume processed context through backend retrieval boundaries.

AI modules must not directly consume:

- Raw Firestore documents
- Firebase Storage paths
- Credentials
- Internal processing metadata

---

# Medical Report Safety Rules

Medical report processing is informational only.

Biomarker flags such as `LOW`, `NORMAL`, and `HIGH` are not diagnoses.

They are used only to help users understand report indicators and support non-diagnostic explanations.

---

# Team Ownership

Team ownership boundaries are documented in:

```text
docs/TEAM_OWNERSHIP.md
```

Short version:

- Flutter Team owns mobile UI and API consumption.
- Backend Team owns APIs, business rules, security, Firebase Admin access, and persistence.
- AI Team owns AI orchestration, retrieval, prompting, OCR concepts, and extraction concepts inside backend boundaries.
- Hardware Team owns BLE notes, gateway concepts, sensor payloads, and hardware integration plans.

---

# Future Scalability Path

Future improvements may include:

- Additional feature modules after foundation stabilization.
- Real OCR provider adapters behind backend interfaces.
- AI provider adapters behind generic AI interfaces.
- OpenAPI-generated contracts after DTOs stabilize.
- Automated architecture checks to block forbidden dependencies.
- Additional report types.
- Improved health trends and dashboard analytics.
- More sensor integrations.