# RepoCare Current Project State

Last updated: 2026-09-20

This is a status dashboard, not a contract. `shared/` remains the cross-team source of truth.

## Team activity

| Team / area | Current state | Safety note |
| --- | --- | --- |
| Backend / Medical Reports | `IMPLEMENTED / LOCKED` on `main` | Preserve accepted v1 behavior. |
| Flutter / Auth, Profile, Dashboard | Active implementation exists on `main` | Preserve current public Auth/Profile/Health Summary shapes; track model drift separately. |
| AI Chat / RAG | Active work exists on `origin/feature/ai-provider-foundation` | AI-owned implementation requires coordinated integration; do not copy or redesign it from main. |
| Hardware | Purchased RepoCare Band components and BLE path are documented; ingestion implementation is not present | BLE through Flutter is primary; gateway remains optional/future. |
| Trends | `CONTRACTED / NOT YET IMPLEMENTED` | Shared contract is ready for implementation using processed source data. |
| Health Alerts | Phase 1B Medical Report producer integration implemented | GET/status, generic persisted creation/deduplication, Medical Report final-state generation, retry reconciliation, and delete cleanup are implemented. Registration and FCM remain Phase 1C. |

## Feature matrix

| Feature | Status | Current meaning |
| --- | --- | --- |
| Authentication | `IMPLEMENTED` | Firebase Auth token flow plus backend `/auth/me` and `/complete-registration`. |
| Profile | `IMPLEMENTED` | `GET` and `PUT /api/v1/profile`; `/profile/summary` is future/not implemented. |
| Medical Reports | `IMPLEMENTED / LOCKED` | PDF/image upload, PDFBox native extraction first, Google Document AI fallback, accepted panels/lifecycle/comparator semantics. |
| Report Insights | `READ API IMPLEMENTED`; generation incomplete | Existing read shape is retained; target removal of `riskLevel` needs coordinated code migration. |
| Health Summary | `READ API IMPLEMENTED`; aggregation/history incomplete | Public dashboard response exists. Comparator propagation and bounded daily score history remain implementation work. |
| Health Alerts | `READ + STATUS + MEDICAL REPORT PRODUCER IMPLEMENTED`; delivery contracted | Generic persisted create-if-absent, Medical Report generation/reconciliation, retry cleanup, and deletion cleanup are implemented. FCM, registration, future source triggers, Health Summary cache synchronization, and Flutter UI remain. |
| Notification Registration | `CONTRACTED / NOT YET IMPLEMENTED` | Authenticated PUT/DELETE API will manage a bounded embedded list in `users/{uid}`; no new collection. |
| Devices | `READ API IMPLEMENTED`; registration/unlink incomplete | RepoCare Band over Flutter BLE is the primary prototype boundary. |
| Sensor Readings | `READ API IMPLEMENTED`; submission/normalization/daily processing incomplete | Backend owns quality and processed downstream data. |
| Hardware gateway ingestion | `FUTURE / OPTIONAL` | Contract retained as an alternative; it is not the primary prototype path. |
| AI Chat / RAG | `ACTIVE FEATURE BRANCH / NOT ON MAIN` | Provider, retrieval, and session work is AI-team owned. Comparator propagation is a known coordination item. |
| Meal Analysis | `PROVISIONAL / NOT YET IMPLEMENTED` | Backend boundary is defined; provider/model/workflow details remain AI-team pending. |
| Trends | `CONTRACTED / NOT YET IMPLEMENTED` | Deterministic, non-AI, read-only computed feature; no Trends collection. |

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
- Preserve nullable Health Summary, Alert, Device, and Sensor fields in Flutter instead of flattening them to empty strings.
- Update Flutter dashboard fixtures whose status, comparator, quality, or LocalDate examples drift from shared contracts.
- Coordinate AI personal-context propagation of Medical Report and Health Summary `valueComparator`.
- Coordinate removal of Report Insight `riskLevel` across backend, Flutter, Firestore compatibility, and AI consumers.
- Enforce Report Insight eligibility for `COMPLETED` reports and restrict `abnormalFindings` to accepted `LOW`/`HIGH` Medical Report flags; the current read service maps stored data without these checks.
- Implement best-effort MEDIUM/HIGH FCM delivery and invalid-token cleanup on top of the completed Health Alert read/status and Medical Report producer core.
- Implement authenticated notification registration upsert/delete with merge-safe `users/{uid}` writes and invalid-token cleanup.
- Implement Sensor Reading submission/validation/normalization and processed daily points.
- Implement bounded Health Score daily history inside the existing Health Summary model/document.

## Deferred implementation details

- Health Score formula.
- Sensor validation thresholds and daily aggregation method.
- Trend tolerance registry or evidence research beyond the conservative fallback.
- Profile completeness rule, Device lifecycle alert hooks, Sensor stale duration/trigger, and Meal Analysis alert trigger.
- Meal Analysis provider/model/workflow.
- Gateway authentication/ingestion implementation.
- Haptic command or alert-to-band vibration behavior.
- Firestore indexes until final query patterns require them.
