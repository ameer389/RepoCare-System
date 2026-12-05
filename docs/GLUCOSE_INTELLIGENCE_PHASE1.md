# Glucose Intelligence — Phase 1: Legacy Medtronic Removal

Status: done on `feature/glucose-intelligence` (2026-11-30). Phase 2 has not started.

## Why

RepoCare is replacing its reverse-engineered Medtronic CareLink integration with a provider-independent Glucose
Intelligence module. Phase 1 only removes the old integration. Nightscout, CareLink CSV import, glucose analytics
and the new Glucose Insights screens come in later phases.

## What was removed

| Area | Removed |
| --- | --- |
| CareLink bridge | The whole `carelink-bridge/` Node.js service and `.github/workflows/carelink-bridge-ci.yml`. |
| Backend | `backend/.../sensor/medtronic/` (controllers, OAuth and session services, session cipher, bridge client, sync scheduler, emulator capture, DTOs, exception handler) and its tests. |
| Backend config | The `repocare.medtronic` block in `application.yml` and every `REPOCARE_MEDTRONIC_*` entry in `backend/.env.example`. |
| Flutter | Medtronic datasource, repository, models, exception, account binding, controller, providers, page, connect dialog, connected view, formatting, the `/devices/medtronic` route, the Medtronic card on Devices, and their tests. |
| Flutter l10n | All Medtronic-only strings (English and Arabic). |
| Android | The `app_foreground` method channel in `MainActivity` and the Custom Tabs `<queries>` entry; both only served the Medtronic sign-in. |

No Maven or Flutter package was Medtronic-only, so no dependency changed. `url_launcher` is still used by Google
Health and AI Chat.

## What was kept, and why

| Kept | Reason |
| --- | --- |
| `GlucoseChart` (`mobile-app/.../widgets/glucose_chart.dart`) | Reusable chart for the coming Glucose Insights screens. Now depends only on the provider-neutral files below. |
| `glucose_models.dart`, `glucose_formatting.dart` (new) | The generic glucose types and formatting moved out of the Medtronic files, unchanged. |
| `glucose*` l10n keys | The chart and trend strings, renamed from `medtronic*`, with the same text. |
| Shared Firestore code: sealed provider sessions, fenced sync lease, never-delete sample merge, `latestTrend` | Generic provider infrastructure, also useful for Nightscout incremental sync. Only comments changed. |
| `MEDTRONIC` value in `HealthDataReadService.SOURCES` | Glucose already stored under `source = MEDTRONIC` stays readable. Nothing writes it any more. |
| `GLUCOSE_API_SOURCE` device type | A shared contract value used by `DeviceService` and AI Chat; not Medtronic-specific. |

Historical records (`docs/FEATURE_REVIEW_2026-11.md`, `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md`) were not rewritten.
`shared/api-contracts/medtronic.md` and `shared/api-contracts/carelink-bridge.md` are marked **SUPERSEDED**.

## Existing data (not touched)

No Firestore document was deleted. These may exist and are now dormant:

- `providerConnections/{uid}_MEDTRONIC`: holds an encrypted CareLink session. Once the Medtronic token keys are
  removed from Render it can no longer be decrypted, which is the intended end state.
- `oauthStates` documents with `provider = MEDTRONIC`: short-lived and already expired.
- `healthSamples` with `source = MEDTRONIC`: real glucose history; kept and still readable.
- The Firestore composite index `providerConnections (provider, status, nextSyncAt)`: no longer queried after this
  phase, but **queried again from Phase 3** by the Nightscout scheduler (`findDueSyncs`). Keep it (see
  `docs/GLUCOSE_INTELLIGENCE_DEPLOYMENT.md`).

Any clean-up of these records needs a separate, owner-approved decision.

## Render changes for Amir (final deployment)

Not done from this branch: we have no access to the main Render workspace.

1. Backend service: delete these environment variables if present (the backend ignores them now):

   ```text
   REPOCARE_MEDTRONIC_ENABLED
   REPOCARE_MEDTRONIC_BRIDGE_URL
   REPOCARE_MEDTRONIC_BRIDGE_TOKEN
   REPOCARE_MEDTRONIC_TOKEN_KEYS
   REPOCARE_MEDTRONIC_TOKEN_ACTIVE_KEY_ID
   REPOCARE_MEDTRONIC_REGION
   REPOCARE_MEDTRONIC_COUNTRY_CODE
   REPOCARE_MEDTRONIC_STATE_TTL
   REPOCARE_MEDTRONIC_BRIDGE_CONNECT_TIMEOUT
   REPOCARE_MEDTRONIC_BRIDGE_READ_TIMEOUT
   REPOCARE_MEDTRONIC_MANUAL_SYNC_MIN_INTERVAL
   REPOCARE_MEDTRONIC_MANUAL_COMPLETION_ENABLED
   REPOCARE_MEDTRONIC_SCHEDULER_ENABLED
   REPOCARE_MEDTRONIC_SCHEDULER_TICK_INTERVAL
   REPOCARE_MEDTRONIC_SCHEDULER_SYNC_INTERVAL
   REPOCARE_MEDTRONIC_SCHEDULER_BATCH_SIZE
   REPOCARE_MEDTRONIC_SCHEDULER_CONCURRENCY
   REPOCARE_MEDTRONIC_SCHEDULER_LEASE_DURATION
   REPOCARE_MEDTRONIC_SCHEDULER_MAX_BACKOFF
   REPOCARE_MEDTRONIC_SCHEDULER_RUN_BUDGET
   REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_ENABLED
   REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_ADB_PATH
   REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_ADB_SERIAL
   REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_CDP_PORT
   REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_OPEN_IN_EMULATOR
   REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_CHROME_PACKAGE
   ```

2. If a separate CareLink bridge service was ever created on Render, suspend and then delete it, together with its
   variables (`CARELINK_BRIDGE_SECRET`, `CARELINK_BRIDGE_HOST`, `CARELINK_BRIDGE_PORT`,
   `CARELINK_BRIDGE_ALLOW_NON_LOOPBACK`, `CARELINK_BRIDGE_MAX_BODY_BYTES`, `CARELINK_BRIDGE_UPSTREAM_DEADLINE_MS`,
   `CARELINK_REGION`, `CARELINK_COUNTRY_CODE`, `CARELINK_LANG`, `CARELINK_SGV_LIMIT`,
   `CARELINK_TOKEN_HOST_SUFFIXES`).
3. No other setting changes: build command, start command, health check and the Google Health, Firebase, AI and
   meal variables stay as they are.
4. After deploying, check that `GET /actuator/health` is up, and that `GET /api/v1/devices/medtronic/status` with a
   valid Firebase ID token returns `404` (without a token every route returns `401`, so that alone proves nothing).
