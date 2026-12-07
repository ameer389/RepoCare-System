# RepoCare - AI-Powered Health Insight Platform

RepoCare is an AI-powered health insight platform designed for a graduation capstone project.

It helps users understand health information from medical reports, biomarkers, meal analysis, sensor readings, health alerts, health summaries, trends, and AI-assisted explanations.

RepoCare separates Flutter presentation code, Spring Boot backend business logic, AI processing, Firebase infrastructure, and hardware integration.

RepoCare is informational only.

It does not diagnose diseases, prescribe treatment, replace licensed medical professionals, provide emergency medical services, or provide clinical-grade monitoring.

---

# Repository Layout

```text
RepoCare-System/
├── mobile-app/   # Flutter mobile client
├── backend/      # Spring Boot API and processing services
├── hardware/     # RepoCare Band firmware and dashboard, BLE protocol, Raspberry Pi and gateway notes
├── docs/         # Architecture and engineering documentation
├── shared/       # Cross-team API contracts and shared specs
└── README.md
```

---

# Architecture Overview

RepoCare follows layered architecture with strict boundaries.

The main rule is:

```text
Flutter displays and sends requests.
Spring Boot owns business logic and data access.
Firebase is infrastructure.
AI and Hardware work through backend-controlled boundaries.
```

---

## Presentation Layer

The Presentation Layer is the Flutter mobile application.

It owns:

- Screens
- Widgets
- Navigation
- UI state
- User interaction
- Visualization
- Calling backend APIs

The Flutter app is an API consumer.

Flutter must not contain:

- Report analysis
- Biomarker classification
- Direct Firestore access
- Direct Firebase Storage access
- OCR processing
- Health score calculation
- Health alert generation
- Sensor reading normalization as the source of truth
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
- Report insight generation
- Health summary generation
- Health alert generation
- Meal analysis workflows
- Device management
- Sensor reading processing
- Hardware ingestion
- AI orchestration
- Trends aggregation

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

Hardware must never write directly to Firestore.

AI modules must never read raw Firestore documents directly.

---

## AI Layer

The AI Layer works through backend-controlled services.

It may support:

- AI Chat
- Report insights
- Meal analysis explanation
- RAG-based health context retrieval

Trends v1 uses deterministic backend summaries and does not require AI.

AI modules consume processed backend-approved context only.

AI modules must not receive:

- Raw Firestore documents
- Firebase Storage paths
- Gateway tokens
- Device secrets
- Firebase service account credentials
- External API secrets

---

## Hardware Layer

The Hardware Layer covers the RepoCare Band, BLE, optional Raspberry Pi/gateway alternatives, and external data source integration.

The primary hardware path is `RepoCare Band / sensor -> BLE -> Flutter -> authenticated backend API -> backend validation/normalization -> processed storage`. The legacy diagram below is retained only as an optional/future gateway alternative:

```text
Sensor / Device
    ↓
Raspberry Pi / Gateway
    ↓
Spring Boot Hardware Ingestion API
    ↓
Backend validation and normalization
    ↓
Firestore sensorReadings
    ↓
Health Summary / Alerts / Trends / AI Context
```

The current selected hardware is XIAO nRF52840 Sense with MAX30102 heart-rate/SpO2, AS6221 wrist temperature, and DRV2605L plus a 3V vibration motor for haptic capability. Raspberry Pi/gateway ingestion remains optional/future.

The RepoCare Band firmware, its Web Bluetooth test dashboard and its BLE protocol live in [`hardware/repocare-band/`](hardware/repocare-band/README.md).

Hardware must not write directly to Firestore.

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

- Apache PDFBox native extraction first for PDFs
- Google Document AI OCR for images and PDF fallback

## AI

- Generic AI provider
- RAG architecture
- Backend-controlled prompting and retrieval
- Provider adapters behind backend boundaries

## Hardware

- BLE sensors
- RepoCare Band wearable components
- Optional Raspberry Pi / Gateway integration
- External API source support
- Documented sensor ingestion contracts

## Tooling

- GitHub
- Java 17
- Spring Boot
- Maven / Maven Wrapper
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
6. Use `docs/API_STRUCTURE.md` before creating or changing endpoints.
7. Use `docs/FIREBASE_STRUCTURE.md` before creating or changing Firestore collections.
8. Use `shared/` contracts before writing backend or Flutter feature code.

---

# Development Methodology

RepoCare follows:

- Foundation First Development
- Contract First Development

The `shared/` directory is the single source of truth before implementation.

It stores:

- API contracts
- DTO specifications
- Domain designs
- Cross-team agreements
- Feature boundaries
- Safety rules

The rule is:

```text
Contract first.
Code second.
```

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

RepoCare currently includes contracts for:

- Authentication
- Profile
- Medical Reports
- Report Insights
- Health Summary
- Health Alerts
- Meal Analysis
- Devices
- Sensor Readings
- Hardware Ingestion
- AI Chat
- Trends

Feature contracts should be completed and reviewed before implementation.

---

# Current Endpoint Groups

The current backend endpoint groups are:

```text
/api/v1/auth
/api/v1/profile
/api/v1/reports
/api/v1/health-summary
/api/v1/alerts
/api/v1/meals
/api/v1/devices
/api/v1/sensor-readings
/api/v1/hardware/readings
/api/v1/ai-chat
/api/v1/trends
```

---

# Current Firestore Collections

Official Firestore collections are:

```text
users
healthProfiles
medicalReports
reportInsights
mealAnalyses
devices
gateways
sensorReadings
healthAlerts
chatSessions
mayoKnowledgeChunks
healthSummary
```

`gateways` is reserved for optional/future gateway support. Trends is computed and has no v1 Firestore collection.

Rules:

- Use camelCase collection names.
- Do not use snake_case collection names.
- `mayoKnowledgeChunks` is system-owned shared Mayo knowledge for backend RAG retrieval, not user-owned health data.
- Do not expose Firestore document structures through public APIs.
- Flutter must never access Firestore directly.
- Hardware must never write directly to Firestore.
- AI must never consume raw Firestore documents directly.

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
- Hardware never writes directly to Firestore.
- Firebase service account files must never be committed to GitHub.

---

# Hardware Authentication Rules

Hardware ingestion endpoints do not use Firebase user authentication.

Raspberry Pi, gateways, and trusted hardware bridges use backend-controlled gateway authentication.

Recommended header:

```text
X-Gateway-Token: <Gateway Token>
```

Rules:

- Gateway tokens are issued and managed by the backend.
- Gateway tokens must never be stored in Flutter.
- Gateway tokens must never be committed to GitHub.
- Hardware must never receive Firebase service account credentials.
- Hardware must communicate only through backend ingestion APIs.
- Backend maps gateway and device identifiers to the correct user.

---

# Important Flutter Rules

Flutter screens and widgets render UI, collect user actions, and call backend APIs.

Flutter must not:

- Access Firestore directly.
- Access Firebase Storage directly.
- Call AI providers directly.
- Build AI prompts.
- Select raw RAG context.
- Parse medical reports.
- Run OCR.
- Extract biomarkers.
- Calculate health scores.
- Generate health alerts.
- Normalize sensor readings as the source of truth.
- Contain backend business workflows.

Recommended Flutter flow:

```text
Screen
    ↓
State / Controller
    ↓
Repository
    ↓
Remote Datasource
    ↓
Backend API
```

---

# Important Backend Rules

Spring Boot backend owns:

- REST APIs
- Business validation
- Authorization
- Firebase ID Token verification
- Firestore access
- Firebase Storage access
- OCR processing
- Biomarker extraction
- Report insight generation
- AI orchestration
- Health summary generation
- Health alert generation
- Meal analysis workflow
- Device management
- Sensor reading validation and normalization
- Hardware ingestion
- Trends aggregation
- RAG context preparation

Backend must not expose:

- Raw Firestore structures
- Firebase Storage paths
- Gateway tokens
- Device secrets
- Firebase service account credentials
- AI provider secrets

---

# AI Safety Rules

RepoCare AI features are informational only.

AI responses must not:

- Diagnose diseases.
- Prescribe treatment.
- Recommend insulin dosing.
- Replace healthcare professionals.
- Provide emergency medical instructions as a substitute for medical care.
- Present uncertain interpretations as facts.
- Claim clinical-grade accuracy.
- Claim real-time emergency monitoring.

AI modules must consume processed context through backend retrieval boundaries.

AI modules must not directly consume:

- Raw Firestore documents
- Firebase Storage paths
- Raw OCR text by default
- Raw hardware packets
- Gateway tokens
- Device secrets
- Credentials
- Internal processing metadata

---

# Medical Report Safety Rules

Medical report processing is informational only.

Biomarker flags such as:

```text
LOW
NORMAL
HIGH
```

are not diagnoses.

They are used only to help users understand report indicators and support non-diagnostic explanations.

Supported report processing flow:

```text
Upload Report
    ↓
Store Original Report
    ↓
PDFBox native extraction for PDFs, then Google Document AI OCR when needed
    ↓
Normalize OCR Output
    ↓
Validate Report Type
    ↓
Extract Biomarkers
    ↓
Validate Biomarkers
    ↓
Store Structured Data
    ↓
Generate Insight
    ↓
Update Health Summary / Alerts / AI Context
```

---

# Sensor and Hardware Safety Rules

Sensor readings are informational only.

Sensor data must not be treated as:

- Clinical-grade monitoring
- Emergency detection
- Medical diagnosis
- Medication decision support
- Insulin dosing support

Supported reading types include:

```text
heartRate
spo2
bodyTemperature
stressLevel
glucose
```

The RepoCare Band currently backs `heartRate`, `spo2`, and `bodyTemperature` (normalized as Celsius). `stressLevel` is optional/future hardware scope; `glucose` is an optional external source and must not drive insulin decisions.

---

# Feature Summary

## Authentication

Handles user login, registration, password reset, and Firebase ID Token retrieval.

Flutter uses Firebase Authentication directly.

Backend verifies Firebase ID Tokens using Firebase Admin SDK.

---

## Profile

Stores user profile and health profile information.

Backend owns validation and persistence.

Flutter accesses profile data only through backend APIs.

---

## Medical Reports

`IMPLEMENTED / LOCKED`

Allows users to upload medical reports.

Backend stores the report, runs OCR, extracts biomarkers, classifies biomarker flags, and stores structured data.

---

## Report Insights

`V1 IMPLEMENTED`: computed on read from the completed report (English and Arabic); nothing is stored. See `docs/API_STRUCTURE.md`.

Provides backend-generated non-diagnostic explanations for processed medical reports.

Flutter reads insights only through backend APIs.

---

## Health Summary

Read endpoint implemented; aggregation and score-history work remains.

Provides dashboard-ready health summary information such as health score, latest biomarkers, active alerts, connected devices, and last sensor sync.

Backend generates and updates Health Summary.

Flutter only displays it.

---

## Health Alerts

`GET`, `PATCH` status, generation from Medical Reports and MEDIUM/HIGH push notifications are implemented; the Flutter Alerts screen is not built yet.

Provides backend-generated health alerts and notification-like messages.

Flutter may read alerts, mark them as read, or dismiss them through backend APIs.

Flutter does not create alerts.

---

## Meal Analysis

Backend implemented (`POST /api/v1/meals/analyze`, history, details, delete); the Flutter meal screen is not built yet.

Allows users to submit meal images for analysis.

Backend stores the image, analyzes it, returns detected foods, estimated calories, nutrition summary, and informational risk level.

---

## Devices

List, detail, and register (`POST /api/v1/devices/register`) implemented; unlink (`DELETE /api/v1/devices/{deviceId}`) is contracted/not yet implemented.

Manages connected devices and external data sources.

Devices may represent BLE sensors, gateway-linked sensors, or optional external API sources.

---

## Sensor Readings

Read endpoints and reading submission (`POST /api/v1/sensor-readings`) implemented.

Provides latest and historical sensor readings.

Backend validates, normalizes, stores, and evaluates reading quality.

Flutter displays readings only.

---

## Hardware Ingestion

`FUTURE / OPTIONAL`

Allows Raspberry Pi or gateway devices to submit sensor readings to the backend.

Hardware uses gateway authentication and does not use Firebase user authentication.

---

## AI Chat

Active AI-team feature branch; not yet on `main`.

Allows users to ask questions about their available RepoCare data.

AI Chat uses backend-approved processed RAG context.

It is informational and non-diagnostic.

---

## Trends

`BIOMARKER` and `SENSOR` trends implemented; `HEALTH_SCORE` (`healthScoreTrend`) is not yet implemented.

Shows time-based health patterns such as biomarker trends, sensor trends, and health score trends.

Trends are computed read-only by backend services from processed data and displayed by Flutter. V1 uses deterministic nested `TrendSummary` output, no AI, and no Trends Firestore collection.

---

# Shared Contracts

Shared contracts are located in:

```text
shared/
```

Important folders:

```text
shared/api-contracts/
shared/domain/
shared/dto-specs/
shared/constants/
```

Before implementing a feature, teams must check:

1. Related domain file.
2. Related API contract.
3. Related DTO specs.
4. Global docs in `docs/`.

---

# Team Ownership

Team ownership boundaries are documented in:

```text
docs/TEAM_OWNERSHIP.md
```

Short version:

- Flutter Team owns mobile UI and API consumption.
- Backend Team owns APIs, business rules, security, Firebase Admin access, persistence, processing workflows, and integration boundaries.
- AI Team owns AI infrastructure and intelligence implementation inside backend-controlled boundaries.
- Hardware Team owns sensor concepts, gateway integration notes, BLE notes, payload format, and hardware integration plans.
- QA Team validates endpoints, DTOs, ownership rules, empty states, and safety boundaries.

---

# Implementation Readiness Checklist

Before coding any feature, confirm:

- API contract exists.
- DTO specs exist.
- Domain design exists for complex features.
- Firebase structure is defined if the feature stores data.
- Authentication rules are clear.
- Ownership rules are clear.
- Flutter responsibilities are clear.
- Backend responsibilities are clear.
- Safety rules are clear.
- Error responses are defined.
- No feature depends on direct Flutter access to Firestore or Firebase Storage.

---

# Future Scalability Path

Future improvements may include:

- Additional report types.
- More advanced health trends.
- More sensor integrations.
- Better AI response validation.
- Provider-specific AI adapters behind generic interfaces.
- More advanced RAG retrieval.
- OpenAPI-generated contracts after DTOs stabilize.
- Automated architecture checks to block forbidden dependencies.
- More detailed analytics and dashboard summaries.
