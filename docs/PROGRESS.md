# RepoCare Current Project State

Last updated: 2026-10-17

This is a status dashboard, not a contract. `shared/` remains the cross-team source of truth.

## Team activity

| Team / area | Current state | Safety note |
| --- | --- | --- |
| Backend / Medical Reports | `IMPLEMENTED / LOCKED` on `main` | Preserve accepted v1 behavior. |
| Flutter / Auth, Profile, Dashboard | Active implementation exists on `main` | Preserve current public Auth/Profile/Health Summary shapes; track model drift separately. |
| AI Chat / RAG | Integrated into `main` (Phase 9 closed) | AI-owned implementation; do not redesign closed Phase 9 work. Intent understanding stays OFF by default (`REPOCARE_AI_INTENT_ENABLED=false`); production Mayo collection is selected by `REPOCARE_MAYO_COLLECTION`: production uses `mayoKnowledgeChunks_r2` (parser v2) by default since 2026-10-10; `mayoKnowledgeChunks` remains as rollback (`REPOCARE_MAYO_COLLECTION=PRODUCTION`). |
| Hardware | Purchased RepoCare Band components and BLE path are documented; ingestion implementation is not present | BLE through Flutter is primary; gateway remains optional/future. |
| Trends | `BIOMARKER V1 IMPLEMENTED / CLOSED`; `SENSOR IMPLEMENTED` | Deterministic backend aggregation is implemented; SENSOR trends use compute-on-read daily averages of `VALID` heartRate, spo2, and bodyTemperature readings, and `healthScoreTrend` remains null until Trends reads the Health Summary score history. |
| Health Alerts | Phase 1C-B backend delivery implemented | GET/status, Medical Report producer integration, authenticated registration persistence, and best-effort MEDIUM/HIGH FCM delivery are implemented. Flutter notification-client integration remains. |

## Feature matrix

| Feature | Status | Current meaning |
| --- | --- | --- |
| Authentication | `IMPLEMENTED` | Firebase Auth token flow plus backend `/auth/me` and `/complete-registration`. |
| Profile | `IMPLEMENTED` | `GET` and `PUT /api/v1/profile`; `/profile/summary` is future/not implemented. |
| Medical Reports | `IMPLEMENTED / LOCKED` | PDF/image upload, PDFBox native extraction first, Google Document AI fallback, accepted panels/lifecycle/comparator semantics. |
| Report Insights | `V1 IMPLEMENTED` (2026-10-17) | `GET /api/v1/reports/{reportId}/insight` computes the insight on read from the `COMPLETED` report and the reviewed bilingual knowledge base (`RC_INSIGHTS_V1`, 61 biomarkers): per-biomarker `about`/`meaning`, abnormal findings, template summary, follow-up, MedlinePlus attribution; English or Arabic via `Accept-Language`. No AI, nothing stored, no `riskLevel`; the legacy `reportInsights` collection is not read or written. Backend-owned (Ameer). Flutter display update pending. |
| Health Summary | `IMPLEMENTED` (compute on read) | `GET /api/v1/health-summary` calls `HealthSummaryGenerationService.rebuild(uid)`: Heart Health Score V1 with `scoreBasis`, Overall Status with `attentionItems`, the 24-month evidence window, deterministic `latestSummary`, active alerts (`UNREAD`/`READ`), and versioned daily score history, persisted in one write. Failure returns the last persisted snapshot or the empty state. `connectedDevices` and `lastSensorSync` come from the `devices` collection; sensor-derived summaries stay empty/null until their source exists. |
| Health Alerts | `READ + STATUS + MEDICAL REPORT PRODUCER + BACKEND FCM IMPLEMENTED` | Generic persisted create-if-absent, Medical Report lifecycle integration, and best-effort MEDIUM/HIGH FCM delivery are implemented; LOW remains in-app only. Future source triggers and Flutter notification UI remain. Health Summary reads active alerts on each computation, so no cache synchronization is needed. |
| Notification Registration | `IMPLEMENTED` | Authenticated PUT/DELETE manages a bounded embedded list in `users/{uid}`; definitive FCM `UNREGISTERED` triggers conditional cleanup. Ambiguous failures retain registrations; no new collection. |
| Devices | `READ + REGISTER API IMPLEMENTED`; unlink incomplete | RepoCare Band over Flutter BLE is the primary prototype boundary. Registration rejects duplicate type+source with 409. |
| Sensor Readings | `READ + SUBMIT API IMPLEMENTED`; daily averages for Trends implemented (compute on read) | `POST` validates, normalizes, assigns backend quality, and updates the device sync state. Backend owns quality and processed downstream data. |
| Hardware gateway ingestion | `FUTURE / OPTIONAL` | Contract retained as an alternative; it is not the primary prototype path. |
| AI Chat / RAG | `BACKEND INTEGRATED INTO MAIN`; live end-to-end verification done; Flutter AI Chat UI not built | Backend AI Chat + RAG (provider, hybrid retrieval, sessions) is merged into `main` and AI-team owned. Live end-to-end verification was done locally and on Render on 2026-10-08; the Mayo r2 cutover was verified on 2026-10-10 (see `docs/AI_CHAT_LIVE_INTEGRATION_FINDINGS.md`). The Flutter AI Chat UI has not been built. Health Summary and Medical Reports `valueComparator` values are propagated into AI context; a missing comparator stays null, never EQ. |
| Meal Analysis | Backend implemented; Flutter UI not built | Upload, analysis, history, details and delete per `shared/api-contracts/meal-analysis.md`, with a per-user rate limit. The Flutter meal screen is not built yet. |
| Trends | `BIOMARKER V1 IMPLEMENTED / CLOSED`; `SENSOR IMPLEMENTED` | Deterministic, non-AI, read-only backend aggregation; SENSOR trends come from Sensor Readings' compute-on-read daily averages, and `healthScoreTrend` remains null until Trends reads the Health Summary score history. No Trends collection. |

## Medical Reports v1 acceptance

Medical Reports v1 is closed. Preserve:

- PDFBox native extraction first for PDFs;
- Google Document AI OCR for images/fallback;
- CBC, LFT, KFT, LIPID_PROFILE, and BLOOD_GLUCOSE;
- `MIXED` as an upload expectation only;
- backend `detectedReportTypes` truth;
- PROCESSING / COMPLETED / UNSUPPORTED / FAILED lifecycle;
- no derived biomarkers;
- `valueComparator` values EQ/LT/LTE/GT/GTE without flattening bounded results.

## Current integration boundaries

- Flutter uses Firebase Authentication for an ID token and backend APIs for application data.
- Flutter does not read Firestore or Firebase Storage directly.
- Backend verifies Firebase ID tokens and owns business rules, persistence, validation, normalization, and orchestration.
- AI receives only processed backend-approved context.
- Hardware data ultimately enters backend-owned application data flow.
- The shared development backend is deployed on Render from `main`; deployment details are in `docs/DEPLOYMENT.md`.

## Confirmed implementation backlog

- Update Flutter Health Summary handling so `healthScore == null` is not treated as `INCOMPLETE` and `lastUpdated` stays nullable.
- Preserve nullable Health Summary, Alert, Device, and Sensor fields in Flutter instead of flattening them to empty strings.
- Update Flutter dashboard fixtures whose status, comparator, quality, or LocalDate examples drift from shared contracts.
- AI Health Summary context rendering (AI team): `scoreBasis` and `attentionItems` (Health Summary) and `panelType` and `referenceRule` (Medical Reports) are carried in the AI context records but not yet rendered; render them, and ensure AI does not treat `healthScore == null` as `INCOMPLETE` (comparator propagation is done for Medical Reports and Health Summary; missing stays null, never EQ).
- Report Insights V1 Flutter update (Abdulmalik): remove the risk badge and `riskLevel`, show `biomarkerExplanations` and `sourceAttribution`, and send `Accept-Language: ar` when the app is in Arabic.
- Integrate the Flutter notification client, permission handling, and navigation before claiming end-to-end device notification UX.
- Read the Health Summary score history in Trends to produce `healthScoreTrend` (same `scoreVersion` only).

## Deferred implementation details

- Sensor raw-reading retention and any stored daily aggregates (daily averages are currently computed on read).
- Trend tolerance registry or evidence research beyond the conservative fallback.
- Profile completeness rule, Device lifecycle alert hooks, Sensor stale duration/trigger, and Meal Analysis alert trigger.
- Meal Analysis provider/model/workflow.
- Gateway authentication/ingestion implementation.
- Haptic command or alert-to-band vibration behavior.
- Firestore indexes until final query patterns require them.
