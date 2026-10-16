# RepoCare Team Ownership

This document defines ownership boundaries for the RepoCare capstone team.

The goal is to allow Flutter, Backend, AI, Hardware, and QA work to move in parallel without mixing responsibilities or breaking architecture rules.

---

# Main Rule

```text
Flutter displays and calls APIs.
Backend owns business logic and data access.
AI works through backend-controlled boundaries.
Hardware sends data through backend ingestion APIs.
QA validates contracts, flows, and safety rules.
```

---

# Shared Responsibility Rule

All teams must follow:

```text
shared/
docs/
```

Before implementation, every team must check:

- `docs/ARCHITECTURE.md`
- `docs/API_STRUCTURE.md`
- `docs/FIREBASE_STRUCTURE.md`
- `shared/README.md`
- Related API contract
- Related DTO specs
- Related domain file if it exists

No team should invent endpoint names, DTO fields, enum values, Firestore collections, or feature rules without checking shared contracts first.

---

# Flutter Team

## Owns

The Flutter Team owns:

- `mobile-app/`
- Flutter screens
- Flutter widgets
- Navigation
- UI state
- User interaction
- Loading states
- Empty states
- Error display
- API consumption through repositories and datasources
- Firebase Authentication client flow
- Firebase ID Token retrieval
- Local screen-level validation
- User-facing visualization and charts

---

## Feature Areas

Flutter owns the UI for:

- Authentication screens
- Profile screens
- Medical report upload screen
- Report list screen
- Report details screen
- Report insight display
- Dashboard / Health Summary screen
- Health Alerts screen
- Meal Analysis screen
- Devices screen
- Pair Device screen
- Sensor Readings display
- AI Chat screen
- Trends screen

---

## Must Use

Flutter must mainly use:

```text
shared/api-contracts/
shared/dto-specs/
```

Flutter should create Dart models based on DTO specs only after the contracts are reviewed.

Recommended Flutter flow:

```text
Screen
    ->
State / Controller
    ->
Repository
    ->
Remote Datasource
    ->
Backend API
```

---

## Does Not Own

Flutter does not own:

- Backend business rules
- Firebase Admin access
- Direct Firestore access
- Direct Firebase Storage access
- OCR processing
- Medical report parsing
- Biomarker extraction
- Biomarker classification
- Health score calculation
- Health alert generation
- Report insight generation
- Trend calculation as the source of truth
- Sensor reading normalization as the source of truth
- AI prompt orchestration
- RAG context selection
- Direct AI provider calls
- Hardware ingestion processing

---

# Backend Team

## Owns

The Backend Team owns:

- `backend/`
- REST controllers
- Services
- Repositories
- Backend DTOs
- Security configuration
- Firebase Admin SDK integration
- Firestore access
- Firebase Storage access
- API validation
- Authorization
- Ownership checks
- Standard API response wrapper
- Error handling
- Integration boundaries

Backend Core owns:

- Spring Security
- Authentication and authorization
- Firebase Admin infrastructure
- Firestore boundaries
- Firebase Storage boundaries
- API contracts
- DTO contracts
- Domain contracts
- Feature ownership boundaries
- Business validation
- User ownership validation
- Feature workflow orchestration
- General backend integration boundaries
- Safe data access boundaries exposed to AI
- Final integration of AI modules into backend feature workflows

Backend Core is responsible for ensuring AI code follows RepoCare architecture and cannot bypass backend-controlled data boundaries.

---

## Feature Areas

Backend owns the implementation for:

- Authentication verification
- Profile management
- Medical report upload workflow
- OCR provider orchestration
- Biomarker extraction workflow
- Report Insights V1 (deterministic compute on read and knowledge-base content; owner: Ameer)
- Health Summary generation
- Health Alert generation
- Meal Analysis workflow
- Device management
- Sensor Reading validation and normalization
- Hardware Ingestion API
- AI Chat workflow orchestration
- AI integration boundaries
- Trends aggregation

---

## Must Use

Backend must use:

```text
shared/api-contracts/
shared/dto-specs/
shared/domain/
docs/API_STRUCTURE.md
docs/FIREBASE_STRUCTURE.md
docs/ARCHITECTURE.md
```

Backend Java DTOs should be created based on `shared/dto-specs/`.

Backend endpoints must follow `shared/api-contracts/`.

---

## Does Not Own

Backend does not own:

- Flutter screen rendering
- Flutter navigation
- Flutter UI state implementation
- Device firmware
- Physical sensor wiring
- Raw AI model behavior
- User-facing design assets

---

# AI Team

## Owns

The AI Team is a backend sub-team that owns implementation of AI-specific infrastructure and intelligence behind backend-controlled boundaries.

The AI Team owns reusable AI infrastructure under approximately:

```text
backend/.../ai/
```

This includes:

- AI provider integration
- LLM provider adapters
- RAG implementation
- RetrievalManager
- Knowledge retrieval
- Embeddings when needed
- Vector store when needed
- Chunking
- Ranking
- Prompt construction
- Context preparation
- Context selection
- AI response parsing
- AI safety and output safety
- Reusable AI utilities needed by multiple RepoCare features

The AI Team also owns AI-specific intelligence used by features:

- AI Chat intelligence
- Use of computed Report Insight texts as AI Chat context (Report Insights V1 is backend-owned and deterministic; the AI Team does not generate insights)
- Meal AI

Trends v1 is not AI-owned. Backend Trends generates deterministic `TrendSummary` output.

When AI personal context consumes Medical Report or Health Summary biomarkers, the AI team must preserve `valueComparator`; implementation changes require coordination with the AI feature branch.

The AI Team may choose:

- AI provider
- LLM
- RAG technique
- Retrieval implementation
- Embeddings approach
- Vector storage approach
- Ranking strategy

These choices must stay within RepoCare architecture, existing contracts, and backend-controlled data boundaries.

For Faisal's AI Chat + RAG work, the agreed v1 direction is Hybrid RAG: deterministic backend retrieval for personal RepoCare data and semantic vector retrieval for Mayo Clinic Laboratories knowledge. Faisal owns `RetrievalManager`, context selection, Mayo RAG, bounded conversation history, and AI Chat context references. The shared `AiProvider` and provider infrastructure remain Osama-owned/shared and must be reused rather than duplicated.

Phase 0 Firebase/RAG documentation additions were agreed with Amir for Faisal's feature branch. They do not alter public API endpoints, request DTOs, response DTOs, public enum values, existing ContextType values, Medical Reports contracts, or current API behavior.

---

## AI Chat Package Boundary

The AI Chat package:

```text
backend/.../aichat/
```

Owns AI Chat feature workflow concerns:

- Chat sessions
- Messages
- Chat controllers
- Chat services and workflow
- Chat persistence
- Chat-specific DTO mapping

Reusable RAG, provider, retrieval, prompt, context, and AI safety infrastructure belongs under `backend/.../ai/`, not inside `aichat`.

---

## Main Files

The AI Team should mainly use:

```text
shared/domain/ai-chat.md
shared/api-contracts/ai-chat.md
shared/api-contracts/report-insights.md
shared/api-contracts/meal-analysis.md
shared/domain/medical-reports.md
shared/domain/health-summary.md
shared/dto-specs/AI-Chat/
shared/dto-specs/Report-Insights/
shared/dto-specs/Meal-Analysis/
```

---

## Does Not Own

AI Team does not own:

- Direct Firestore access
- Direct Firebase Storage access
- Firebase Admin credentials
- Gateway tokens
- Device secrets
- External API secrets unless they are required for an approved AI provider integration
- Flutter UI implementation
- Hardware transport protocols
- Raw hardware packets
- Raw extracted text by default
- Public API contract changes without coordination
- Clinical diagnosis
- Treatment decisions
- Emergency decisions

Authorized AI developers may receive Firebase Dev service-account credentials only when they need to run the complete Spring Boot backend locally through normal backend infrastructure.

AI modules, AI provider adapters, RAG code, retrieval code, and prompt code must never receive or use Firebase Admin credentials.

AI code must not use Firebase Admin SDK directly.

AI modules must not bypass backend repositories or services.

AI provider calls must not be placed in Flutter.

AI modules must consume backend-approved processed context through controlled boundaries such as `RetrievalManager` or equivalent backend abstractions.

---

# OCR / Report Processing Work

OCR infrastructure and medical report processing workflow remain Backend Core / Medical Reports feature responsibilities.

The AI Team may consume approved structured outputs from report processing and may implement AI explanations from those outputs.

## Owns

This work owns:

- Document extraction
- OCR/native text cleaning
- Report type detection
- Report-specific parsing
- Biomarker extraction
- Unit normalization
- Reference range handling
- Biomarker flag classification
- Confidence scoring concepts
- Insight input preparation

Do not assign OCR provider orchestration, report parsing, biomarker extraction, unit normalization, or biomarker validation to the AI Team.

---

## Main Files

Use:

```text
shared/domain/medical-reports.md
shared/api-contracts/medical-reports.md
shared/api-contracts/report-insights.md
shared/dto-specs/Medical-Reports/
shared/dto-specs/Report-Insights/
docs/FIREBASE_STRUCTURE.md
```

---

## Does Not Own

OCR / Report Processing does not own:

- Flutter report UI
- Direct Flutter file parsing
- Exposing raw extracted text to Flutter
- Exposing Firebase Storage paths
- Diagnosis
- Treatment recommendations

---

# Hardware Team

## Owns

The Hardware Team owns:

- `hardware/`
- RepoCare Band documentation (XIAO nRF52840 Sense, MAX30102, AS6221, and haptic components)
- Sensor concepts
- BLE notes
- Optional Raspberry Pi / Gateway integration notes
- Sensor payload structure
- Hardware reading metadata
- Sync batch behavior
- Offline buffering concepts
- Hardware-side testing scripts or notes
- Device connection documentation

---

## Feature Areas

Hardware Team works with:

- Devices
- Sensor Readings
- Primary Flutter BLE flow
- Optional/future Hardware Ingestion and gateway authentication concepts
- Optional external glucose API source concepts

---

## Main Files

The Hardware Team should mainly use:

```text
shared/domain/sensor-readings.md
shared/api-contracts/devices.md
shared/api-contracts/sensor-readings.md
shared/api-contracts/hardware-ingestion.md
shared/dto-specs/Devices/
shared/dto-specs/Sensor-Readings/
shared/dto-specs/Hardware-Ingestion/
docs/FIREBASE_STRUCTURE.md
```

---

## Does Not Own

Hardware Team does not own:

- Medical interpretation
- Report insights
- Health score calculation
- Health alert rules
- AI response generation
- Flutter business logic
- Direct Firestore writes
- Firebase service account credentials

Hardware must send readings to backend ingestion APIs only.

---

# QA / Testing Team

## Owns

The QA / Testing Team owns validation of:

- API contracts
- DTO consistency
- Authentication behavior
- Authorization behavior
- User ownership rules
- Required field validation
- Invalid enum handling
- Empty state behavior
- Error response format
- Safety wording
- No forbidden architecture violations

---

## Main Files

QA should mainly use:

```text
shared/api-contracts/
shared/dto-specs/
shared/domain/
docs/API_STRUCTURE.md
docs/FIREBASE_STRUCTURE.md
docs/ARCHITECTURE.md
docs/CODE_CONVENTIONS.md
```

---

## QA Must Check

QA should verify that:

- Flutter does not access Firestore directly.
- Flutter does not access Firebase Storage directly.
- Flutter does not call AI providers directly.
- Flutter does not calculate health score.
- Flutter does not generate health alerts.
- Flutter does not run OCR.
- Backend endpoints require authentication when needed.
- Users cannot access other users' data.
- API responses follow the standard wrapper.
- DTO fields use camelCase.
- Firestore collections use camelCase.
- Health outputs remain informational and non-diagnostic.
- AI responses do not diagnose.
- AI responses do not prescribe treatment.
- Sensor readings are not presented as clinical-grade monitoring.
- Gateway tokens are never exposed to Flutter.

---

# Feature Ownership Matrix

| Feature | Flutter | Backend | AI | Hardware | QA |
| --- | --- | --- | --- | --- | --- |
| Authentication | UI + Firebase Auth client | Token verification + user sync | No | No | Yes |
| Profile | UI + API calls | Validation + persistence | Optional context only | No | Yes |
| Medical Reports | Upload UI + display | Upload, OCR orchestration, storage, parsing, biomarkers | Report explanation intelligence from approved structured outputs | No | Yes |
| Report Insights | Display only | Owner (Ameer): deterministic compute on read + knowledge-base content | Uses computed texts as chat context only; no generation | No | Yes |
| Health Summary | Display only | Generate + update + return | Optional explanation context | No | Yes |
| Health Alerts | Read/read-status/dismiss UI | Generate + status updates | Optional explanation context | No | Yes |
| Meal Analysis | Image submit UI + display | Workflow + storage boundary | Meal AI intelligence | No | Yes |
| Devices | Device UI + API calls | Register + validate + store | No | Device concepts | Yes |
| Sensor Readings | Display only | Validate + normalize + store + return | Optional context | Sensor payload concepts | Yes |
| Hardware Ingestion | No | Optional future ingestion API + gateway validation | No | Optional gateway sends payloads | Yes |
| AI Chat | Chat UI + API calls | Chat workflow + final integration | Reusable AI infrastructure + chat intelligence | No | Yes |
| Trends | Charts + display ordering | Aggregate + direction + deterministic TrendSummary + API | No AI dependency in v1 | Processed source support | Yes |

---

# Forbidden Ownership Mixing

Reject work that introduces:

- Flutter owning backend business logic.
- Flutter reading Firestore directly.
- Flutter uploading directly to Firebase Storage.
- Flutter calling AI providers directly.
- Flutter building AI prompts.
- Flutter calculating health score.
- Flutter generating health alerts.
- Flutter generating report insights.
- Flutter calculating trends as the source of truth.
- Backend controllers owning large workflow logic.
- AI modules reading Firestore directly.
- Hardware writing directly to Firestore.
- Gateway tokens stored inside Flutter.
- Firebase service account files committed to GitHub.
- One team silently changing shared contracts without informing affected teams.

---

# Change Coordination

Before changing a contract:

1. Identify affected teams.
2. Update the related API contract.
3. Update the related DTO specs.
4. Update the related domain file if needed.
5. Update global docs if the change affects architecture or Firebase.
6. Inform affected teams before implementation changes.

Do not silently change DTO fields, endpoint paths, enum values, or collection names after implementation starts.

---

# Summary

RepoCare teams should work with clear boundaries:

- Flutter builds the mobile experience.
- Backend builds APIs, workflows, security, persistence, contracts, validation, and integration boundaries.
- AI implements AI infrastructure and intelligence inside backend-controlled boundaries.
- Hardware defines RepoCare Band/BLE details and optional gateway integration notes.
- QA validates contracts, architecture boundaries, and safety rules.
