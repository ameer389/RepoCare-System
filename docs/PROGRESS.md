# RepoCare Current Project State

Last updated: 2026-09-29

This is a status dashboard, not a contract. `shared/` remains the cross-team source of truth.

## Team activity

| Team / area | Current state | Safety note |
| --- | --- | --- |
| Backend / Medical Reports | `IMPLEMENTED / LOCKED` on `main` | Preserve accepted v1 behavior. |
| Flutter / Auth, Profile, Dashboard | Active implementation exists on `main` | Preserve current public Auth/Profile/Health Summary shapes; track model drift separately. |
| AI Chat / RAG | Integrated into `main` (Phase 9 closed) | AI-owned implementation; do not redesign closed Phase 9 work. Intent understanding stays OFF by default (`REPOCARE_AI_INTENT_ENABLED=false`); production Mayo collection is selected by `REPOCARE_MAYO_COLLECTION`: production uses `mayoKnowledgeChunks_r2` (parser v2) by default since 2026-10-10; `mayoKnowledgeChunks` remains as rollback (`REPOCARE_MAYO_COLLECTION=PRODUCTION`). |
| Hardware | Purchased RepoCare Band components and BLE path are documented; ingestion implementation is not present | BLE through Flutter is primary; gateway remains optional/future. |
| Trends | `BIOMARKER V1 IMPLEMENTED / CLOSED` | Deterministic backend aggregation is implemented; SENSOR output awaits processed daily source data, and `healthScoreTrend` remains null until Health Summary score history exists. |
| Health Alerts | Phase 1C-B backend delivery implemented | GET/status, Medical Report producer integration, authenticated registration persistence, and best-effort MEDIUM/HIGH FCM delivery are implemented. Flutter notification-client integration remains. |

## Feature matrix

| Feature | Status | Current meaning |
| --- | --- | --- |
| Authentication | `IMPLEMENTED` | Firebase Auth token flow plus backend `/auth/me` and `/complete-registration`. |
| Profile | `IMPLEMENTED` | `GET` and `PUT /api/v1/profile`; `/profile/summary` is future/not implemented. |
| Medical Reports | `IMPLEMENTED / LOCKED` | PDF/image upload, PDFBox native extraction first, Google Document AI fallback, accepted panels/lifecycle/comparator semantics. |
| Report Insights | `READ API IMPLEMENTED`; generation incomplete | Existing read shape is retained; target removal of `riskLevel` needs coordinated code migration. |
| Health Summary | `READ API IMPLEMENTED`; V1 design specified, generation not implemented | Public dashboard response exists. Heart Health Score V1 with `scoreBasis`, Overall Status rules with `attentionItems`, the 24-month evidence window, compute-on-read generation, empty state, and versioned score history are specified in `shared/domain/health-summary.md` (design updated 2026-10-10). Implementation starts after the AI branch is integrated into `main`. |
| Health Alerts | `READ + STATUS + MEDICAL REPORT PRODUCER + BACKEND FCM IMPLEMENTED` | Generic persisted create-if-absent, Medical Report lifecycle integration, and best-effort MEDIUM/HIGH FCM delivery are implemented; LOW remains in-app only. Future source triggers and Flutter notification UI remain. Health Summary reads active alerts on each computation, so no cache synchronization is needed. |
| Notification Registration | `IMPLEMENTED` | Authenticated PUT/DELETE manages a bounded embedded list in `users/{uid}`; definitive FCM `UNREGISTERED` triggers conditional cleanup. Ambiguous failures retain registrations; no new collection. |
| Devices | `READ API IMPLEMENTED`; registration/unlink incomplete | RepoCare Band over Flutter BLE is the primary prototype boundary. |
| Sensor Readings | `READ API IMPLEMENTED`; submission/normalization/daily processing incomplete | Backend owns quality and processed downstream data. |
| Hardware gateway ingestion | `FUTURE / OPTIONAL` | Contract retained as an alternative; it is not the primary prototype path. |
| AI Chat / RAG | `BACKEND INTEGRATED INTO MAIN`; live end-to-end verification done; Flutter AI Chat UI not built | Backend AI Chat + RAG (provider, hybrid retrieval, sessions) is merged into `main` and AI-team owned. Live end-to-end verification was done locally and on Render on 2026-10-08; the Mayo r2 cutover was verified on 2026-10-10 (see `docs/AI_CHAT_LIVE_INTEGRATION_FINDINGS.md`). The Flutter AI Chat UI has not been built. Health Summary `valueComparator` propagation into AI waits for the Health Summary implementation. |
| Meal Analysis | `PROVISIONAL / NOT YET IMPLEMENTED` | Backend boundary is defined; provider/model/workflow details remain AI-team pending. |
| Trends | `BIOMARKER V1 IMPLEMENTED / CLOSED` | Deterministic, non-AI, read-only backend aggregation; SENSOR output remains empty until its source producer exists, and `healthScoreTrend` remains null until Health Summary score history exists. No Trends collection. |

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

- Add `valueComparator` to backend Health Summary persistence/response mapping.
- Remove the synthetic `alert_incomplete_profile` empty-state alert and return `lastUpdated = null` when no snapshot exists.
- Implement compute-on-read `HealthSummaryGenerationService.rebuild(uid)`, called by `GET /api/v1/health-summary` and the AI context path, with Heart Health Score V1, `scoreBasis`, the 24-month evidence window, Overall Status rules, `attentionItems`, deterministic `latestSummary`, and failure isolation (return the last persisted snapshot).
- Update Flutter Health Summary handling so `healthScore == null` is not treated as `INCOMPLETE` and `lastUpdated` stays nullable.
- Preserve nullable Health Summary, Alert, Device, and Sensor fields in Flutter instead of flattening them to empty strings.
- Update Flutter dashboard fixtures whose status, comparator, quality, or LocalDate examples drift from shared contracts.
- AI personal-context `valueComparator` propagation: the Medical Reports part is done (AI context now carries the real `BiomarkerResponse.valueComparator`; missing stays null, never EQ). The Health Summary part remains and lands with the Health Summary implementation, together with ensuring AI does not treat `healthScore == null` as `INCOMPLETE`.
- Coordinate removal of Report Insight `riskLevel` across backend, Flutter, Firestore compatibility, and AI consumers.
- Enforce Report Insight eligibility for `COMPLETED` reports and restrict `abnormalFindings` to accepted `LOW`/`HIGH` Medical Report flags; the current read service maps stored data without these checks.
- Integrate the Flutter notification client, permission handling, and navigation before claiming end-to-end device notification UX.
- Implement Sensor Reading submission/validation/normalization and processed daily points.
- Implement bounded, versioned (`scoreVersion`) Health Score daily history inside the existing Health Summary model/document, written on days when the summary is computed.
- Medical Reports: validate reportDate against the Asia/Riyadh calendar date (currently UTC); introduce a shared Asia/Riyadh zone constant reused by Health Summary.

## Deferred implementation details

- Sensor validation thresholds and daily aggregation method.
- Trend tolerance registry or evidence research beyond the conservative fallback.
- Profile completeness rule, Device lifecycle alert hooks, Sensor stale duration/trigger, and Meal Analysis alert trigger.
- Meal Analysis provider/model/workflow.
- Gateway authentication/ingestion implementation.
- Haptic command or alert-to-band vibration behavior.
- Firestore indexes until final query patterns require them.
