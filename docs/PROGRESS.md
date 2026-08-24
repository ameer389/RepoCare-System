# RepoCare Current Project State Dashboard

Last Updated: 2026-08-24

Current Main Checkpoint: Local Development + Render Shared Dev Backend preparation before first feature implementation.

Current Phase: Backend Foundation and Thin Read APIs are complete. The project is completing shared development setup before beginning the first real feature. The Render Shared Dev Backend is prepared for first deployment, but it has not been deployed and verified yet.

This document is not a changelog, commit history, daily journal, or source of truth for contracts.

Contract sources of truth remain:

- `shared/domain/`
- `shared/api-contracts/`
- `shared/dto-specs/`

Update this dashboard only when there is a meaningful change in feature state, team state, integration checkpoint, or significant blocker.

---

# Team Status

| Team | Current Status | Completed | Current Work | Next | Blocker |
|------|----------------|-----------|--------------|------|---------|
| Backend | Foundation complete; shared development setup prepared | Spring Boot / Java 17 / Maven foundation; common API response/error handling; security; Firebase Admin; Firebase ID Token authentication; Firestore persistence; Authentication/Profile APIs; Thin Read APIs; Local/Render deployment preparation | First Shared Dev Backend deployment verification | Medical Reports real feature after the three pre-feature tasks are closed | No code blocker documented; first Render deployment still pending verification |
| Flutter | Implementation progress not documented in current repository evidence | Firebase Authentication client responsibility and backend API boundaries are documented | Use backend APIs for application data and Firebase Authentication for token retrieval | Integrate with Shared Dev Backend URL after verification where appropriate | Detailed current Flutter implementation state is not documented here |
| AI | Ownership boundaries documented/prepared; implementation not started in repository evidence | AI architecture boundaries and backend-controlled context rules documented | Prepare to implement AI infrastructure and intelligence behind backend boundaries | Begin AI work only when a feature requires approved AI integration | No AI provider, RAG, retrieval, or AI Chat implementation exists yet |
| Hardware | Implementation progress not documented in current repository evidence | Hardware ownership boundaries and ingestion expectations are documented | Follow backend ingestion boundaries; no direct Firestore writes | Implement hardware ingestion only when that feature starts | Detailed current Hardware implementation state is not documented here |
| QA / Integration | Ready to validate shared backend once deployed | Contract, authentication, ownership, and boundary validation responsibilities are documented | Prepare first Shared Dev Backend verification | Validate deployed backend health and authenticated API behavior | Shared Dev Backend is not yet deployed and verified |

---

# Feature Matrix

`READ API READY` means authenticated read endpoints and DTO mapping exist against deterministic seeded Firebase Dev data. It does not mean the full feature workflow, write flow, processing pipeline, or final business behavior is finished.

| Feature | Status | Current Meaning | Next |
|---------|--------|-----------------|------|
| Authentication | DONE | Firebase ID Token authentication and current-user API foundation are implemented and verified. | Continue protecting feature APIs through existing backend security rules. |
| Profile | DONE | Profile persistence and API foundation are implemented and verified. | Reuse profile ownership checks in later features. |
| Medical Reports | READ API READY | Thin read endpoints exist for seeded report data, but upload, OCR, parsing, storage workflow, and biomarker processing are not implemented as the real feature yet. | Start as the first real feature after pre-feature setup closes. |
| Report Insights | READ API READY | Thin read endpoint exists for seeded report insight data, but AI explanation generation and feature workflow are not implemented yet. | Implement after Medical Reports produces approved structured outputs. |
| Health Summary | READ API READY | Thin read endpoint exists for seeded summary data, but final generation/update workflow is not implemented yet. | Finalize when feature workflow requirements are known. |
| Health Alerts | READ API READY | Thin read endpoint exists for seeded alert data, but final alert generation/status workflow is not implemented yet. | Finalize when feature workflow requirements are known. |
| Meal Analysis | NOT STARTED | No current implementation evidence for the real Meal Analysis workflow. | Start when this feature is prioritized and contracts are reviewed. |
| Devices | READ API READY | Thin read endpoints exist for seeded device data, but device registration and management workflow are not implemented yet. | Finalize when Devices feature implementation starts. |
| Sensor Readings | READ API READY | Thin read endpoints exist for seeded sensor reading data, but final ingestion, normalization, and latest-reading semantics are not implemented yet. | Confirm `sensor-readings/latest` semantics during Sensor Readings implementation. |
| Hardware Ingestion | NOT STARTED | No current implementation evidence for gateway ingestion workflow. | Start only through backend ingestion boundaries. |
| AI Chat | NOT STARTED | No current implementation evidence for chat sessions, AI provider integration, retrieval, or persistence. | Start after AI backend boundaries and feature contract are deliberately activated. |
| Trends | NOT STARTED | Shared contracts exist, but no current backend controller or feature workflow evidence is documented. | Start when trend aggregation and explanation requirements are approved. |

---

# Current Integration Notes

- Flutter must use backend APIs for application data.
- Flutter uses Firebase Authentication directly only for authentication and Firebase ID Token retrieval.
- The backend verifies Firebase ID Tokens with Firebase Admin SDK.
- Firebase Dev currently contains deterministic seeded health data used by Thin Read APIs.
- The nine Thin Read endpoints have already been manually verified against Firebase Dev.
- The Shared Dev Backend target is Render.
- Render deployment is prepared, but the first deployment is still pending verification.
- Backend and AI developers work locally first.
- Flutter and QA do not receive Firebase Admin credentials.
- AI uses processed backend-approved context.
- Hardware uses backend ingestion boundaries and does not write Firestore directly.

---

# Deferred Technical Work

## Firestore Composite Indexes

Current Thin Read APIs use UID-scoped Firestore queries and temporary Java-side sorting/filtering.

Final Firestore queries and composite indexes will be reviewed per feature once final query requirements are known.

## `sensor-readings/latest` Semantics

Confirm and finalize latest-reading semantics during the Sensor Readings feature implementation.

## CORS

CORS is not currently required for native Flutter Android development.

Review CORS if Flutter Web or another browser-based client becomes part of the actual integration scope.

## Firebase Storage Feature Integration

Firebase Storage feature integration is deferred until a feature such as Medical Reports or Meal Analysis actually requires it.

This is not a blocker for the current Thin Read APIs.

---

# Known Contract Consistency Note

Before implementing Medical Reports upload, resolve the current endpoint inconsistency between:

- `docs/API_STRUCTURE.md`: `POST /api/v1/reports/upload`
- `shared/api-contracts/medical-reports.md`: `POST /api/v1/reports`

Do not implement upload until this is deliberately resolved.

The shared feature contract remains the stronger implementation reference until the inconsistency is deliberately resolved.
