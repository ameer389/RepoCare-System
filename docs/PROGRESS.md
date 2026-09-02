# RepoCare Current Project State Dashboard

Last Updated: 2026-08-24

Current Main Checkpoint: Local Development + Render Shared Dev Backend completed and verified before first feature implementation.

Current Phase: Backend Foundation and Thin Read APIs are complete. The shared development setup is completed and verified. The Render Shared Dev Backend is deployed and available for Flutter, QA, AI, and integration testing before beginning the first real feature.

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
| Backend | Foundation complete; Shared Dev Backend deployed and verified | Spring Boot / Java 17 / Maven foundation; common API response/error handling; security; Firebase Admin; Firebase ID Token authentication; Firestore persistence; Authentication/Profile APIs; Thin Read APIs; Local/Render deployment preparation; first Render Shared Dev Backend deployment verification | Ready to begin the first real feature | Medical Reports real feature after the pre-feature checkpoint is committed | No current pre-feature deployment blocker documented |
| Flutter | Implementation progress not documented in current repository evidence | Firebase Authentication client responsibility and backend API boundaries are documented | Use backend APIs for application data and Firebase Authentication for token retrieval | Integrate with Shared Dev Backend URL after verification where appropriate | Detailed current Flutter implementation state is not documented here |
| AI | Shared provider foundation exists; AI Chat + RAG Phase 0 architecture/design documented | AI architecture boundaries, shared `AiProvider`, backend-controlled context rules, and Hybrid RAG direction documented | Prepare Phase 1 AI Chat session foundation without changing public contracts | Begin AI Chat implementation only after Phase 0 documentation checkpoint is reviewed | No AI Chat session workflow, Mayo ingestion, Gemini embedding integration, vector search, or RetrievalManager implementation exists yet |
| Hardware | Implementation progress not documented in current repository evidence | Hardware ownership boundaries and ingestion expectations are documented | Follow backend ingestion boundaries; no direct Firestore writes | Implement hardware ingestion only when that feature starts | Detailed current Hardware implementation state is not documented here |
| QA / Integration | Shared Dev Backend baseline verified | Contract, authentication, ownership, and boundary validation responsibilities are documented; deployed health check and protected API behavior verified | Use the Shared Dev Backend for integration validation | Continue validating feature behavior as real features are implemented | No current shared backend availability blocker documented |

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
| AI Chat | ARCHITECTURE DOCUMENTED | Phase 0 AI Chat + RAG architecture/design is documented. No chat session workflow, deterministic retrieval, Mayo ingestion, Gemini embedding integration, vector search, safety workflow, or end-to-end implementation has started. | Phase 1 - AI Chat session foundation. |
| Trends | NOT STARTED | Shared contracts exist, but no current backend controller or feature workflow evidence is documented. | Start when trend aggregation and explanation requirements are approved. |

---

# Current Integration Notes

- Flutter must use backend APIs for application data.
- Flutter uses Firebase Authentication directly only for authentication and Firebase ID Token retrieval.
- The backend verifies Firebase ID Tokens with Firebase Admin SDK.
- Firebase Dev currently contains deterministic seeded health data used by Thin Read APIs.
- The nine Thin Read endpoints have already been manually verified against Firebase Dev.
- The Shared Dev Backend is deployed on Render as `repocare-dev-backend`.
- Shared Dev Backend URL: `https://repocare-dev-backend.onrender.com`.
- Render service configuration: branch `main`, Docker runtime, Frankfurt region, health check `/actuator/health`.
- Render Auto Deploy is enabled on commits to `main`.
- The first Render deployment succeeded.
- `/actuator/health` was verified `UP`.
- Protected `/api/v1/auth/me` was verified to return `401` without a token and success with a real Firebase ID Token.
- `/api/v1/health-summary` was verified successfully against real Firebase Dev Firestore data.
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

The Medical Reports upload endpoint inconsistency has been resolved in documentation.

The synchronized contract is:

```text
POST /api/v1/reports
```

Production upload implementation should follow `shared/api-contracts/medical-reports.md`.
