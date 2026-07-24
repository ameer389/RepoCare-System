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

---

## Feature Areas

Backend owns the implementation for:

- Authentication verification
- Profile management
- Medical report upload workflow
- Google Vision OCR orchestration
- Biomarker extraction workflow
- Report insight generation
- Health Summary generation
- Health Alert generation
- Meal Analysis workflow
- Device management
- Sensor Reading validation and normalization
- Hardware Ingestion API
- AI Chat orchestration
- RAG context preparation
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

The AI Team owns AI-related concepts inside backend boundaries.

The AI Team owns:

- AI Chat strategy
- RAG retrieval strategy
- Prompting strategy
- AI response safety rules
- Context reference design
- Report insight generation concepts
- Meal analysis explanation concepts
- Trend explanation concepts
- Non-diagnostic response style
- Response validation concepts

---

## Main Files

The AI Team should mainly use:

```text
shared/domain/ai-chat.md
shared/api-contracts/ai-chat.md
shared/api-contracts/report-insights.md
shared/api-contracts/meal-analysis.md
shared/domain/trends.md
shared/api-contracts/trends.md
shared/domain/medical-reports.md
shared/domain/health-summary.md
shared/dto-specs/AI-Chat/
shared/dto-specs/Report-Insights/
shared/dto-specs/Meal-Analysis/
shared/dto-specs/Trends/
```

---

## Does Not Own

AI Team does not own:

- Direct Firestore access
- Direct Firebase Storage access
- Firebase Admin credentials
- Gateway tokens
- Device secrets
- Flutter UI implementation
- Hardware transport protocols
- Clinical diagnosis
- Treatment decisions
- Emergency decisions

AI modules must consume processed backend-approved context only.

---

# OCR / Report Processing Work

OCR and report processing may be handled by Backend and AI members together.

## Owns

This work owns:

- OCR extraction
- OCR output cleaning
- Report type detection
- Report-specific parsing
- Biomarker extraction
- Unit normalization
- Reference range handling
- Biomarker flag classification
- Confidence scoring concepts
- Insight input preparation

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
- Exposing raw OCR text to Flutter
- Exposing Firebase Storage paths
- Diagnosis
- Treatment recommendations

---

# Hardware Team

## Owns

The Hardware Team owns:

- `hardware/`
- Sensor concepts
- BLE notes
- Raspberry Pi / Gateway integration notes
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
- Hardware Ingestion
- Gateway authentication concepts
- Optional Flutter BLE flow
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
|--------|---------|---------|----|----------|----|
| Authentication | UI + Firebase Auth client | Token verification + user sync | No | No | Yes |
| Profile | UI + API calls | Validation + persistence | Optional context only | No | Yes |
| Medical Reports | Upload UI + display | Upload, OCR orchestration, storage, biomarkers | Extraction concepts + explanation support | No | Yes |
| Report Insights | Display only | Generate + store + return | Insight strategy | No | Yes |
| Health Summary | Display only | Generate + update + return | Optional explanation context | No | Yes |
| Health Alerts | Read/read-status/dismiss UI | Generate + status updates | Optional explanation context | No | Yes |
| Meal Analysis | Image submit UI + display | Store + analyze + return | Explanation concept | No | Yes |
| Devices | Device UI + API calls | Register + validate + store | No | Device concepts | Yes |
| Sensor Readings | Display only | Validate + normalize + store + return | Optional context | Sensor payload concepts | Yes |
| Hardware Ingestion | No | Ingestion API + gateway validation | No | Gateway sends payloads | Yes |
| AI Chat | Chat UI + API calls | Session, RAG, provider adapter, storage | Prompting + retrieval strategy | No | Yes |
| Trends | Charts + display | Aggregate + direction + insights | Trend explanation concept | Data source support | Yes |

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
- Backend builds APIs, workflows, security, and persistence.
- AI designs safe assistant and explanation behavior inside backend boundaries.
- Hardware defines sensor and gateway integration details.
- QA validates contracts, architecture boundaries, and safety rules.