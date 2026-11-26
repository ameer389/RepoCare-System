# Google Health Integration — Design (M3)

**Date:** 2026-11-12
**Owner:** Abdullah (Devices / Google Health integration). Shared contract changes are coordinated with the Backend owner.
**Status:** APPROVED (2026-11-12); **IMPLEMENTED** on `feature/google-health-integration` (M4–M6). On 2026-11-21 the
storage and OAuth details in this document were updated to match the code; §16 holds the implementation notes.
Remaining items in §14 belong to later milestones or other owners.
**Branch:** `feature/google-health-integration`
**Related:** `docs/ARCHITECTURE.md`, `docs/FIREBASE_STRUCTURE.md`, `docs/DEPLOYMENT.md`,
`shared/api-contracts/devices.md`, `shared/api-contracts/sensor-readings.md`, `shared/domain/sensor-readings.md`

---

## 1. Goal and scope

Connect a user's Google Health account to RepoCare through the backend, synchronize their health data into
Firestore, and expose it to Flutter through backend APIs.

In scope (implemented in M4–M6):

- Secure server-side OAuth with encrypted refresh-token storage, bound to the Firebase UID.
- Synchronization of the useful read-only metrics the API offers, preserving measurement history.
- Storage that respects Firestore limits, supports efficient range reads, and does not slow existing features.
- Minimal backend endpoints for connect, callback, status, sync, read, disconnect, and data deletion.

Out of scope:

- Writing data back to Google Health (no `.writeonly` scopes).
- RepoCare Band BLE and Medtronic backend integrations (the storage design accommodates them; see §11).
- Changes to AI/RAG, Health Summary, Trends, Alerts, or the Dashboard. Existing APIs keep their current behavior.

---

## 2. Decision summary

| ID | Decision | State |
|----|----------|-------|
| G1 | Use the **Google Health API v4** (`https://health.googleapis.com/v4`). The Fitbit Web API was turned off on 2026-11-02. | Agreed |
| G2 | **Backend-only OAuth** (web-server authorization code flow). Tokens never reach Flutter; Flutter opens a backend-generated URL and receives a result deep link. | Agreed |
| G3 | v1 scopes: the **three core read-only scopes** — `activity_and_fitness.readonly`, `health_metrics_and_measurements.readonly`, `sleep.readonly`. Others only later, through incremental consent. | **Decided** |
| G4 | Refresh tokens encrypted with **AES-256-GCM**; key from **Render environment secrets** for development. Production key custody (Render secret vs. Cloud KMS) is decided before production rollout. | **Decided (dev)** |
| G5 | **Google Health is an integration provider, not a device type.** The provider connection lives in `providerConnections`. No new `deviceType` value is added in v1; physical wearables are reported as provider metadata. Any `devices` contract change is coordinated with the Backend owner. | **Decided** |
| G6 | **Keep full useful history in plain, readable bucket documents**: one document per user, data type, and time bucket, with parallel numeric arrays, a hard size guard, and pre-computed summaries. No custom binary encoding. | **Decided** |
| G7 | Daily values → `healthDailyMetrics`; sleep and exercise → `healthSessions`. Both are provider-agnostic for RepoCare Band and Medtronic. | Agreed |
| G8 | **Wearable-first provenance:** request `dataSourceFamily = google-wearables` wherever the API supports it; store provenance on every document; never mix manual or phone data into wearable vitals silently. | **Decided** |
| G9 | `sensorReadings` gets at most **one "latest" document per reading type per user** (overwritten, never accumulated), behind a feature flag that is **off by default**. While off, Google Health data is not written to `sensorReadings`, so the Dashboard and AI context are unchanged and receive no Google Health data. | **Decided** |
| G10 | **Metrics are catalog-driven.** A backend catalog maps API data types to method, scope, source family, storage target, unit, and bucket size. Adding a metric is a catalog entry. | Agreed |
| G11 | **On-demand synchronization** (after connect, "Sync now", throttled app-open). The sync service is trigger-agnostic so a scheduler or webhooks can call it later. | **Decided** |
| G12 | **Configurable initial backfill:** 30 days for daily data and sessions, 7 days for samples. | **Decided** |
| G13 | Idempotent writes: deterministic document IDs plus a re-fetch lookback window for late uploads and edits. | Agreed |
| G14 | Unset or empty API values are **never stored as zero**; availability is tracked per metric. | Agreed |
| G15 | **Disconnect and data deletion are separate user actions.** Disconnect stops access and keeps history; deletion removes RepoCare's copy of Google Health data and is offered at disconnect and any time after. | **Decided** |
| G16 | **No Google Health data in AI context by default.** Sharing stays disabled until Google's data policies (Limited Use), user consent, and the existing AI integration are reviewed with the AI owner. Google Health data is stored and served only through the dedicated read APIs (§10) for the Devices UI. | **Decided** |

---

## 3. Existing architecture facts this design depends on

Verified in the repository on 2026-11-12:

1. **`sensorReadings` reads are in-memory.** `FirestoreSensorReadingReadRepository` queries `whereEqualTo("uid", uid)`,
   loads every reading for the user, then filters and sorts in Java. `/sensor-readings`, `/sensor-readings/latest`,
   the Dashboard, and `PersonalContextRetrievalService` (AI) all go through it. Its cost grows with the number of
   documents a user has. → G6, G9.
2. **Unknown reading types leak into the Dashboard.** `/latest` returns every stored type; Flutter's Latest Readings
   shows unknown types with raw labels. `SensorReadingService` accepts only `heartRate, spo2, stressLevel, glucose`
   as filters (the contract also lists `bodyTemperature`). → G9.
3. **Devices are read-only today.** `DeviceController` exposes only `GET`; `POST /devices/register` and
   `DELETE /devices/{deviceId}` are contracted but not implemented. Health Summary and AI context read `devices`. → G5.
4. **Deployment baseline:** one Render Web Service; `DEPLOYMENT.md` says not to add Worker, Cron, Redis, or Key Value
   services unless a feature requires them. This is the current baseline, not a permanent limit. → G11.
5. **Trends** expects "processed daily points" on Asia/Riyadh days (`shared/domain/sensor-readings.md`) →
   `healthDailyMetrics` can supply them later.
6. **Missing pieces:** no encryption utility, no scheduler, no outbound OAuth client, no Firestore index or rules files
   in the repo (indexes are managed in the console), and no deep-link scheme in the Android app.
7. **Conventions:** Spring Boot 3.5 / Java 17; `@ConfigurationProperties`; Firestore access only through
   `firebase/repository/*` interfaces with `Firestore*` implementations; camelCase collection names; every user-owned
   document carries `uid`; `RepoCareTime.BUSINESS_ZONE = Asia/Riyadh`.
8. **Ownership:** device management and sensor normalization belong to the Backend team (`TEAM_OWNERSHIP.md`).

---

## 4. Architecture and data flow

```text
Flutter (features/devices)                Backend (Spring Boot)                       Google
──────────────────────────                ─────────────────────                       ──────
1. POST /devices/google-health/connect ─▶ GoogleHealthOAuthService
   (Firebase ID token)                     • single-use state + PKCE verifier
                                           • oauthStates/{sha256(state)}
   ◀── { authorizationUrl } ───────────────┘
2. open URL in system browser ──────────────────────────────────────────────────▶ consent screen
3.                                         GET /devices/google-health/callback ◀─ ?code&state
                                           • validate + consume state (transaction)
                                           • exchange code (+verifier) ───────────▶ oauth2.googleapis.com/token
                                           • GET /v4/users/me/identity ───────────▶ healthUserId
                                           • encrypt + store refresh token (providerConnections)
                                           • start bounded initial backfill
   ◀── 302 repocare://devices/google-health?result=connected ──┘
4. GET  /devices/google-health/status ───▶ connection, paired wearables, per-metric availability
5. POST /devices/google-health/sync ─────▶ GoogleHealthSyncService (lease, time budget, checkpoints)
                                           • refresh access token
                                           • per catalog metric: list/reconcile/dailyRollUp
                                             (dataSourceFamily=google-wearables where supported) ─▶ /v4/users/me/dataTypes/…
                                           • write healthSamples / healthDailyMetrics / healthSessions
                                           • overwrite latest docs in sensorReadings (if enabled)
6. GET /sensor-readings/{daily,samples,sessions} ─▶ indexed range reads
7. DELETE /devices/google-health/connection ─▶ revoke + delete tokens (history kept)
8. DELETE /devices/google-health/data ───────▶ delete RepoCare's copy of Google Health data (separate, explicit)
```

Backend package layout (inside the existing `sensor` module; nothing renamed):

```text
sensor/googlehealth/
  GoogleHealthController            connect, callback, status, sync, disconnect, data deletion
  GoogleHealthProperties            @ConfigurationProperties("repocare.google-health")
  GoogleHealthOAuthService          state, authorization URL, code exchange, refresh, revoke
  GoogleHealthTokenCipher           AES-256-GCM encrypt/decrypt with key IDs
  GoogleHealthApiClient             HTTP calls (RestClient), paging, retry, per-user rate limit
  GoogleHealthSyncService           orchestration, lease, checkpoints, time budget
  GoogleHealthMetricCatalog         data type → method, scope, source family, storage, unit, bucket
  GoogleHealthDataPointMapper       API data points → RepoCare documents, provenance
  GoogleHealthDataDeletionService   deletes RepoCare's Google Health copy for a user
  dto/
sensor/repocareband/                (future; not created in M4)
```

---

## 5. Google Health API facts

Researched on 2026-11-12 from official Google documentation (sources in §15).

| Topic | Fact |
|---|---|
| Product | Google Health API, successor to the Fitbit Web API. `v4` stable; `v4beta` preview. Service `health.googleapis.com`. Launched 2026-03-24. |
| Fitbit Web API | End of support 2026-09-30; turned off 2026-11-02 (HTTP 410). Legacy tokens cannot be migrated; users consent again. |
| OAuth endpoints | Authorize `https://accounts.google.com/o/oauth2/v2/auth`; token `https://oauth2.googleapis.com/token`; revoke `https://oauth2.googleapis.com/revoke`. `access_type=offline` for refresh tokens; `include_granted_scopes=true` for incremental auth. |
| Client type | "Web application" OAuth client, External user type. |
| Scopes | Prefix `https://www.googleapis.com/auth/googlehealth.`; 18 scopes. Write-only scopes grant no reads. |
| Verification | Google Health scopes are **restricted**. Unverified apps: max **100 users**; more needs OAuth verification with a security assessment. |
| Testing mode | Test users must be listed; refresh tokens **expire after 7 days**. |
| Refresh tokens | Invalid after revocation, 6 months unused, time-based expiry, or the 100-tokens-per-account-per-client limit. |
| Redirect URIs | HTTPS (localhost exempt), exact match, no wildcards or fragments. |
| Identity | `GET /v4/users/me/identity` → `healthUserId` (stable), `legacyUserId`; `400 FAILED_PRECONDITION / ACCOUNT_NOT_LINKED` if not linked. |
| Read methods | `list` (raw, may overlap), `reconcile` (merged, de-duplicated), `rollUp` (windowed; max range 14 days for heart-rate, active-minutes, calories; 90 days otherwise), `dailyRollUp` (daily summaries). |
| Source family | `dataSourceFamily`: `all-sources`, `google-wearables`, `google-sources`, `self-sources`. Supported on `list` and `rollUp`; **not supported for sleep or food**. Support on `reconcile` and `dailyRollUp` must be verified (M5 probe). |
| Provenance | `dataSource.recordingMethod` (MANUAL, PASSIVELY_MEASURED, ACTIVELY_MEASURED, DERIVED, UNKNOWN), `device` (formFactor, manufacturer, displayName), `application`, `platform` (FITBIT, HEALTH_CONNECT, HEALTH_KIT, …). |
| Paging | `pageSize` default 1440, max 10000 (sleep/exercise max 25); `nextPageToken`; AIP-160 `filter` on interval, sample, civil time, or date. |
| Data point IDs | Present mainly for sessions and logs; often absent for samples and intervals; rollups have none. Timestamps of a record can change. |
| Incremental sync | No change feed or sync token. Push only via webhooks (UPSERT/DELETE with intervals; secret + Tink signature; no backfill; no notifications for revocation or account deletion). |
| Quotas | 300 requests/user/minute; 120k/project/minute; unverified apps ≤ 250 QPS; `429` → back off. |
| Availability | Data appears only after the wearable syncs to the Google Health app (`pairedDevices.list` → `lastSyncTime`, `batteryLevel`). Empty result = `200` with no points. Unset rollup value = no data; `0` = worn, nothing recorded. |

---

## 6. Metrics capability matrix

- **API**: supported per official docs (✅), not supported (❌), preview/unclear (⚠️).
- **Account**: verified with real data from our test account. **Nothing is verified yet** — only the identity
  endpoint was tested. The M5 capability probe (§9.6) fills this column.
- **Scope** (all core v1 scopes): A&F = `activity_and_fitness.readonly`, HM = `health_metrics_and_measurements.readonly`,
  SL = `sleep.readonly`. Metrics needing other scopes are listed as "not in v1".
- **Family**: requested `dataSourceFamily` (§6.1).

| Metric | API data type (shape) | Method | Unit stored | Storage | Family | API | Account | Scope |
|---|---|---|---|---|---|---|---|---|
| Heart rate (intraday) | `heart-rate` (sample, ≤ 1 s) | list | bpm | healthSamples (1 h) + latest `heartRate` | wearables | ✅ | ⏳ | HM |
| Resting heart rate | `daily-resting-heart-rate` | list | bpm | healthDailyMetrics | wearables | ✅ | ⏳ | HM |
| HR zones | `daily-heart-rate-zones`, `time-in-heart-rate-zone` | list / dailyRollUp | minutes | healthDailyMetrics | wearables | ✅ | ⏳ | HM / A&F |
| HRV | `heart-rate-variability`, `daily-heart-rate-variability` | list | ms (RMSSD) | healthSamples (1 d) + healthDailyMetrics | wearables | ✅ | ⏳ | HM |
| SpO₂ | `oxygen-saturation` (1 min, sparse), `daily-oxygen-saturation` | list | percent | healthSamples (1 d) + healthDailyMetrics + latest `spo2` | wearables | ✅ | ⏳ | HM |
| Respiratory rate | `respiratory-rate-sleep-summary`, `daily-respiratory-rate` | list | breaths/min | healthDailyMetrics | wearables | ✅ | ⏳ | HM |
| Sleep temperature | `daily-sleep-temperature-derivations` | list | °C | healthDailyMetrics | wearables | ✅ | ⏳ | HM |
| Core body temperature | `core-body-temperature` | list | °C | healthSamples (1 d) | all (tagged) | ✅ | ⏳ | HM |
| Granular skin temperature | `skin-temperature-sensors` | — | — | deferred | — | ⚠️ v4beta | — | HM |
| Steps | `steps` (interval, 1 min) | list + dailyRollUp | count | healthSamples (1 d) + healthDailyMetrics | wearables | ✅ | ⏳ | A&F |
| Distance | `distance` | list + dailyRollUp | meters | healthSamples (1 d) + healthDailyMetrics | wearables | ✅ | ⏳ | A&F |
| Calories | `total-calories`, `active-energy-burned`, `basal-energy-burned`, `calories-in-heart-rate-zone` | dailyRollUp | kcal | healthDailyMetrics | wearables | ✅ | ⏳ | A&F |
| Active / zone minutes | `active-minutes`, `active-zone-minutes`, `activity-level`, `sedentary-period` | dailyRollUp / list | minutes | healthDailyMetrics (+ samples for activity-level) | wearables | ✅ | ⏳ | A&F |
| Floors / elevation | `floors` (rollUp only), `altitude` | dailyRollUp | count, meters | healthDailyMetrics | wearables | ✅ | ⏳ | A&F |
| Sleep | `sleep` (session, stages) | reconcile | minutes, stages | healthSessions (SLEEP) | n/a (provenance stored) | ✅ | ⏳ | SL |
| Exercise | `exercise` (session) | list | kcal, meters, steps, bpm | healthSessions (EXERCISE) | all (tagged) | ✅ | ⏳ | A&F |
| VO₂ max | `vo2-max`, `run-vo2-max`, `daily-vo2-max` | list | ml/kg/min | healthDailyMetrics | wearables | ✅ | ⏳ | A&F |
| Weight / body fat / height | `weight`, `body-fat`, `height` | list | kg, percent, cm | healthDailyMetrics | all (tagged) | ✅ | ⏳ | HM |
| Blood glucose | `blood-glucose` | list | mg/dL | healthSamples (1 d) | all (tagged) | ✅ | ⏳ | HM |
| Paired wearables, battery | `pairedDevices.list` | list | percent, time | providerConnections | — | ✅ | ⏳ | verify in M4 |
| ECG, IRN | `electrocardiogram`, `irregular-rhythm-notification` | list | — | not in v1 | — | ✅ | — | `ecg` / `irn.readonly` (not in v1) |
| Nutrition / water | `nutrition-log`, `food`, `hydration-log` | list | — | not in v1 | — | ✅ | — | `nutrition.readonly` (not in v1) |
| Exercise GPS | location | — | — | not in v1 | — | ✅ | — | `location.readonly` (not in v1) |
| BMI | — (computed from weight and height) | — | — | not stored | — | ❌ | — | — |
| Blood pressure | — | — | — | — | — | ❌ | — | — |

Rules for every metric:

- A `200` with no data points means **no data for that window**, never "zero". Unset rollup values are not stored.
- A metric is `NOT_GRANTED` if its scope was not granted and `UNSUPPORTED` if the API rejects the data type for that
  method; it is skipped until the next consent or catalog change.
- Webhook coverage per data type must be re-verified before webhooks are used (sources disagree for some types).

### 6.1 Source family and provenance (G8)

| Category | Family requested | Why |
|---|---|---|
| Wearable vitals and activity (heart rate, HRV, SpO₂, respiratory rate, temperature derivations, steps, distance, calories, AZM, floors, VO₂ max) | `google-wearables` | Count only measurements from Google/Fitbit wearables; exclude phone-step counters, third-party apps, and manual entries |
| Measurements that are normally manual or from non-wearable devices (weight, body fat, height, blood glucose, core temperature, exercise) | `all-sources`, each document tagged with origin | These are rarely wearable-measured; dropping them would lose valid user data. Origin is stored so consumers can filter |
| Sleep | not supported by the API | Use `reconcile`; store `recordingMethod`, `platform`, and device per session |

Every stored document records an **`origin`** derived from provenance:

| `origin` | Rule |
|---|---|
| `WEARABLE` | family `google-wearables`, or `device.formFactor` is a wearable and `recordingMethod` is `PASSIVELY_MEASURED` / `ACTIVELY_MEASURED` |
| `PHONE` | `device.formFactor` is a phone |
| `MANUAL` | `recordingMethod = MANUAL` |
| `DERIVED` | `recordingMethod = DERIVED` |
| `OTHER` | anything else, including `UNKNOWN` |

- The `sensorReadings` latest documents (§8.6) are written **only from `WEARABLE` origin data**.
- Read APIs accept `origin` as an optional filter.
- The M5 probe compares `google-wearables` with `all-sources` per metric to confirm the family is accepted on each
  method (`reconcile` / `dailyRollUp` support is not documented) and records the result in this matrix. Where a
  method rejects the family, the catalog uses `list` with the family instead, or tags origin per point.

---

## 7. OAuth and security design

### 7.1 Scopes (v1, decided)

| Scope (prefix `https://www.googleapis.com/auth/googlehealth.`) | v1 |
|---|---|
| `activity_and_fitness.readonly` | ✅ |
| `health_metrics_and_measurements.readonly` | ✅ |
| `sleep.readonly` | ✅ |
| `ecg.readonly`, `irn.readonly`, `nutrition.readonly`, `profile.readonly`, `settings.readonly` | Later, incremental consent, separate review |
| `location.readonly`, any `.writeonly` | Not requested |

Granted scopes are read from the token response and stored per connection; metrics whose scope was deselected on the
consent screen are marked `NOT_GRANTED`.

### 7.2 Authorization flow

1. **Connect** — `POST /api/v1/devices/google-health/connect` (Firebase-authenticated).
   - `state` = 32 random bytes (base64url); PKCE `code_verifier` + S256 `code_challenge` (confirm acceptance by the
     web client in M4).
   - Store `oauthStates/{sha256(state)}`: `uid`, encrypted `codeVerifier` (associated data `uid:GOOGLE_HEALTH:pkce`), `createdAt`, `expiresAt` (+10 min).
     Only the hash of `state` is stored.
   - Return `authorizationUrl` with `client_id`, `redirect_uri`, `response_type=code`, the three scopes,
     `access_type=offline`, `include_granted_scopes=true`, `prompt=consent`, `state`, `code_challenge`.
2. **Consent** — Flutter opens the URL in the system browser (Custom Tab / SFSafariViewController), never a WebView.
3. **Callback** — `GET /api/v1/devices/google-health/callback` (public route).
   - Reject if `sha256(state)` is missing, expired, or consumed; delete the document in the same transaction (single use; consumed states are not kept).
   - If Google returned `error` (user denied) → redirect with `result=denied`.
   - Exchange the code with `code_verifier`; require a `refresh_token`.
   - `GET /v4/users/me/identity`; on `ACCOUNT_NOT_LINKED` store nothing and redirect with `result=account_not_linked`.
   - One Google Health account per RepoCare user and vice versa: `providerAccountLinks/GOOGLE_HEALTH_{providerUserId}`
     is created in a transaction; if it belongs to another `uid`, revoke the new token and redirect with
     `result=already_linked`.
   - Encrypt and store the refresh token, granted scopes, and `providerUserId` (Google's `healthUserId`) in `providerConnections`.
   - Start the bounded initial backfill (§9.2) and redirect `302` to `repocare://devices/google-health?result=connected`.
   - **No tokens, codes, or identifiers in the redirect URL.**
4. Flutter confirms with `GET /status`; it never trusts the deep link alone.

The callback is the only new unauthenticated route. It is protected by the single-use, short-lived, hashed state;
it is rate-limited and logs neither the code nor the state.

### 7.3 Callback and redirect URIs

| Purpose | Value | Registered in |
|---|---|---|
| Google redirect (dev backend) | `https://repocare-dev-backend.onrender.com/api/v1/devices/google-health/callback` | Existing Google Cloud OAuth client → Authorized redirect URIs (exact match) |
| Google redirect (local) | `http://localhost:8080/api/v1/devices/google-health/callback` | Same client |
| App return link | `repocare://devices/google-health` | Flutter Android intent filter / iOS URL type (M6) |

The existing Google Cloud OAuth client is reused; no cloud settings are changed by this work.

### 7.4 Token storage and lifecycle

- **Refresh token:** AES-256-GCM (random 12-byte IV, 128-bit tag); associated data `uid:GOOGLE_HEALTH:refresh-token` so a
  ciphertext cannot be moved to another user; stored with `keyId`.
- **Keys (development, decided):** Render environment secrets — `REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS`
  (`keyId:base64(32 bytes)` entries) and `REPOCARE_GOOGLE_HEALTH_TOKEN_ACTIVE_KEY_ID`. Rotation: add a key, switch the
  active ID, re-encrypt on next refresh, remove the old key later. Losing the key forces users to reconnect.
- **Undecryptable token (GH-4, 2026-11-26):** a stored token whose key id is missing from the key set, has no key id,
  or does not decrypt under its key id is a configuration problem, not the user's grant. The sync returns `503`
  ("temporarily unavailable"), logs `category=TOKEN_KEY_UNAVAILABLE` with the key id only, keeps the token, and never
  moves the connection to `NEEDS_REAUTH`; restoring the key recovers every user. A key id listed twice in
  `REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS` keeps the previous behaviour (the last entry is used; startup does not fail) and
  logs one `ERROR` naming the key id, never key material.
- **Access token:** obtained by refresh at the start of each sync, held in memory for the request only.
- **Refresh failures:** only `invalid_grant` (revoked, expired, evicted, 7-day Testing-mode expiry) → connection
  `NEEDS_REAUTH`, tokens deleted, Flutter shows "Reconnect". Any other error from the token endpoint (for example
  `401 invalid_client` after a wrong or rotated `REPOCARE_GOOGLE_HEALTH_CLIENT_SECRET`) keeps the token and the
  `CONNECTED` status, returns `502`, and is logged with its HTTP status and error code only (GH-1, 2026-11-26).
- **Health API `401` (GH-7, as implemented):** not retried. The access token is refreshed at the start of every
  sync, so a `401` inside the 20-second budget is unlikely; when it happens the metric is recorded as `ERROR` with the
  reason code and is retried from its checkpoint on the next sync.
- **Rotated refresh token (GH-5):** written only while the connection is still `CONNECTED` (one transaction), so a
  disconnect during a sync is never undone.
- **Logging:** never log tokens, codes, state, or health values. Google Health logs only the Firebase `uid` (through
  MDC, as the rest of the backend does), the error class, HTTP status, reason, and counts. It never logs
  `providerUserId` or Google's `healthUserId`, hashed or not.

### 7.5 Disconnect and data deletion (G15)

| | Disconnect | Delete Google Health data |
|---|---|---|
| Endpoint | `DELETE /devices/google-health/connection` | `DELETE /devices/google-health/data` (body `{ "confirm": true }`) |
| Effect at Google | Token revoked (`oauth2.googleapis.com/revoke`) | None (data at Google is the user's; managed in their Google account) |
| Effect in RepoCare | Encrypted token and account link deleted; connection `DISCONNECTED`; sync stops | All `source = GOOGLE_HEALTH` documents for the user deleted from `healthSamples`, `healthDailyMetrics`, `healthSessions`, and the latest docs in `sensorReadings`; per-metric checkpoints reset |
| History | Kept | Removed |
| Requires connection | Yes | No — available while connected or after disconnect |
| Flutter UX | Disconnect dialog offers a separate, unchecked "Also delete my Google Health data from RepoCare" option | Also reachable later from the Google Health screen |

- Deletion runs in batches (≤ 500 operations) and is resumable; the API returns `202` with a status the screen can poll.
- If the user deletes data while still connected, the next sync re-imports only from the backfill window, and the
  screen says so before confirming.
- **Policy:** health data from restricted scopes is subject to the Google API Services User Data Policy (Limited
  Use) and applicable privacy law (including Saudi PDPL). Users must be able to stop access and request deletion; this
  design provides both. Account deletion in RepoCare must also delete this data (coordinate with the account-deletion
  owner). Use of Google Health data in AI context is an open compliance item (§13, §14).

### 7.6 Environment variables

| Variable | Default | Purpose |
|---|---|---|
| `REPOCARE_GOOGLE_HEALTH_ENABLED` | `false` | Feature flag; endpoints unavailable when off, so `main` deploys are unaffected |
| `REPOCARE_GOOGLE_HEALTH_CLIENT_ID` | — | Existing OAuth client ID |
| `REPOCARE_GOOGLE_HEALTH_CLIENT_SECRET` | — (secret) | Existing OAuth client secret |
| `REPOCARE_GOOGLE_HEALTH_REDIRECT_URI` | — | Exact backend callback URI (§7.3) |
| `REPOCARE_GOOGLE_HEALTH_APP_REDIRECT_URI` | `repocare://devices/google-health` | App return link |
| `REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS` | — (secret) | `keyId:base64Key` entries |
| `REPOCARE_GOOGLE_HEALTH_TOKEN_ACTIVE_KEY_ID` | — | Active key ID |
| `REPOCARE_GOOGLE_HEALTH_BACKFILL_DAYS` | `30` | Initial backfill for daily data and sessions |
| `REPOCARE_GOOGLE_HEALTH_SAMPLE_BACKFILL_DAYS` | `7` | Initial backfill for samples |
| `REPOCARE_GOOGLE_HEALTH_SYNC_MIN_INTERVAL` | `15m` | Throttle for app-open sync |
| `REPOCARE_GOOGLE_HEALTH_SYNC_TIME_BUDGET` | `20s` | Max time per synchronous sync |
| `REPOCARE_GOOGLE_HEALTH_LATEST_READINGS_ENABLED` | `false` | Write latest docs to `sensorReadings`. Off until the AI/data-policy review (G16); enabling it makes Google Health data visible to the Dashboard **and** AI context |

---

## 8. Firestore design

All new collections are **backend-only** (Flutter never reads Firestore), carry `uid`, use camelCase names, and are
listed in `FIREBASE_STRUCTURE.md` and `CODE_CONVENTIONS.md` once approved. Existing collections keep their fields.

### 8.1 `providerConnections` (new, backend-only) — doc `{uid}_GOOGLE_HEALTH`

```text
uid, provider = GOOGLE_HEALTH, status (CONNECTED | NEEDS_REAUTH | DISCONNECTED), statusReason
providerUserId (Google's healthUserId), legacyUserId, grantedScopes[]
encryptedRefreshToken { keyId, iv, ciphertext }      // never returned by any API
pairedWearables[] { displayName, deviceType, batteryLevel, lastSyncTime }   // provider metadata, not devices records
metrics { <metricKey>: { availability, sourceFamily, syncedThrough, reconciledThrough, lastAttemptAt, lastSuccessAt,
                        lastError, lastPointCount } }
syncLease { owner, expiresAt }
dataDeletion { status (NONE | RUNNING | DONE | FAILED), requestedAt, completedAt, deletedDocuments }
lastSyncAt, lastSyncResult, connectedAt, disconnectedAt, createdAt, updatedAt
```

Stored connection `status` values are `CONNECTED`, `NEEDS_REAUTH`, and `DISCONNECTED`. The status API returns
`NOT_CONNECTED` when no connection document exists or its status is empty; that value is never stored. `ERROR` is not a
connection status. It appears only as a metric availability value.

`availability`: `UNKNOWN`, `HAS_DATA`, `NO_DATA`, `NOT_GRANTED`, `UNSUPPORTED`, `ERROR`.
`providerAccountLinks/GOOGLE_HEALTH_{providerUserId}` → `{ uid, provider, providerUserId, createdAt }` enforces one account per user (transactional create;
deleted on disconnect). The same two collections serve Medtronic later (`provider = MEDTRONIC`).

**Relation to `devices` (G5):** v1 creates **no `devices` record** for Google Health and adds no device type, so the
Devices contract, Health Summary, and AI device context are unchanged. Flutter shows Google Health status from
`GET /devices/google-health/status`. Whether paired wearables should later appear as `devices` records (for Health
Summary's connected devices) is a Backend-owner decision (§14).

### 8.2 `oauthStates` (new, backend-only, short-lived)

`{sha256(state)}` → `uid, provider, encryptedCodeVerifier, createdAt, expiresAt`. The PKCE verifier is encrypted with
associated data `uid:GOOGLE_HEALTH:pkce`.
A consumed state is deleted in the same transaction that validates it, so no `consumedAt` field is stored. Expired
states that were never used are not deleted by application code. Their cleanup relies on a Firestore TTL policy on
`expiresAt`, a console setting owned by the backend owner and listed in the deployment checklist (`docs/DEPLOYMENT.md`).

### 8.3 `healthSamples` (new) — full-resolution history in readable buckets (G6)

One document holds the samples of one data type, for one user, source, and time bucket, as **parallel numeric
arrays** — plain Firestore types, readable in the console, decoded with no custom codec.

```text
doc ID: {uid}_{source}_{dataType}_{bucketStartUtc yyyyMMddHH}[_p{n}]
uid, source (GOOGLE_HEALTH | REPOCARE_BAND | MEDTRONIC), dataType, unit,
origin (WEARABLE | PHONE | MANUAL | DERIVED | OTHER, or MIXED when points in one bucket have different origins)
bucketStart, bucketEnd (UTC Timestamps), bucketSize (PT1H | P1D), utcOffset
t[]   offset in seconds from bucketStart (int)
v[]   value (number)
d[]   duration in seconds (interval types only, e.g. steps per minute)
o[]   origin of each point (present only when the bucket's origin is MIXED)
pointCount, min, max, avg, sum (sum for additive types)     // summaries for range views
provenance[] { platform, deviceDisplayName, recordingMethod }
part (1..n), syncedAt, schemaVersion
```

**Bucket sizes and limits**

| Data type | Native rate | Bucket | Max points/doc | Approx. size |
|---|---|---|---|---|
| `heart-rate` | up to 1/s | 1 hour | 3,600 | ≈ 60–70 KB |
| steps, distance, SpO₂, HRV, activity-level, glucose, core temperature | ≤ 1/min or sparse | 1 day | 1,440 | ≈ 25–40 KB |

- **Document-size guard:** the mapper caps each document at **4,000 points**; an unexpectedly dense bucket is split
  into `_p2`, `_p3` documents with the same bucket fields. This keeps every document far below Firestore's 1 MiB
  limit even if a data type is denser than documented.
- **Index entries:** each array element creates an index entry. A full heart-rate bucket has ~7,200–10,800 entries,
  under Firestore's 40,000-per-document limit, but they are useless for queries and add write latency. Recommended:
  single-field index **exemptions** for `t`, `v`, `d`, `o`, `provenance` on `healthSamples` (console setting, owner
  action). The design is correct without them.
- **Idempotency:** each sync rebuilds a bucket from the API response for that window and overwrites the document(s);
  edits and deletions inside the window are reflected, and re-running a sync yields the same documents.
- **Retention:** full resolution kept by default (G6). A later optional compaction can roll heart-rate buckets older
  than a configured age into 1-minute daily buckets (summaries, not deletion) if storage grows.

**Efficient retrieval**

| Request range | How it is served | Reads |
|---|---|---|
| ≤ 24 h, full resolution | Query `uid`, `dataType`, `bucketStart` range; return arrays | ≤ 24 docs |
| ≤ 31 days, chart | Same query with a **field mask** (`bucketStart`, `min`, `max`, `avg`, `sum`, `pointCount`) — hourly/daily points without transferring arrays | ≤ 744 docs (hourly HR) or ≤ 31 (daily) |
| > 31 days | `healthDailyMetrics` | 1 doc/day |

### 8.4 `healthDailyMetrics` (new)

```text
doc ID: {uid}_{source}_{metric}_{yyyy-MM-dd}
uid, source, metric (catalog key), date (provider civil date), utcOffset, origin
value, unit, values { avg?, min?, max?, … }, labels { … }   // labels: short string annotations
isFinal (true once date < today − lookback), syncedAt, schemaVersion
```

`date` is the user's local day as reported by the provider; Trends applies its Asia/Riyadh rule when it reads.

### 8.5 `healthSessions` (new) — sleep and exercise in v1

```text
doc ID: {uid}_{source}_{sessionType}_{externalId or startTimeEpochSeconds}
uid, source, sessionType (SLEEP | EXERCISE), externalId, origin
startTime, endTime, utcOffset, durationMinutes, providerUpdatedAt
summary { sleep: totalMinutes, stages{deep, light, rem, awake}, efficiency, isMainSleep, isNap
          exercise: activityType, calories, distanceMeters, steps, avgHeartRate }
labels { … }                                             // short string annotations
stages[] { stage, startOffsetSeconds, durationSeconds }   // bounded by one night
provenance { platform, deviceDisplayName, recordingMethod }
syncedAt, schemaVersion
```

`sessionType` is open for `ECG` and `IRN` when those scopes are approved later.

External ids are sanitized before use in the document ID: any character other than a letter, digit, `_`, or `-` becomes
`_`. When the provider gives no external id, the start time in epoch seconds is used.

### 8.6 `sensorReadings` (existing) — constant-size "latest" documents (G9)

Each user gets **at most one document per reading type from Google Health, overwritten on every sync**:

| readingType | Value | Doc ID (fixed) |
|---|---|---|
| `heartRate` | most recent wearable heart-rate sample | `gh_{uid}_heartRate` |
| `spo2` | most recent wearable daily SpO₂ average | `gh_{uid}_spo2` |

- Total Google Health contribution: **≤ 2 documents per user, forever**, so the existing in-memory read path does not
  grow over time. History lives in `healthSamples` / `healthDailyMetrics`, never in `sensorReadings`.
- Only contract-supported reading types are written; new metrics never reach the Dashboard's Latest Readings.
- `source = EXTERNAL_API`; `quality = VALID` after range validation, otherwise `SUSPECT`; `metadata` records
  `provider = GOOGLE_HEALTH`, `origin = WEARABLE`, and the aggregation used; `recordedAt` is the measurement time.
- `GET /sensor-readings` (history) therefore shows only the latest Google Health point; full history is served by the
  new read endpoints (§10). This is intentional and keeps the existing endpoint's cost flat.
- Blood glucose from Google Health is **not** bridged (it is usually manual, and Medtronic will own glucose).
- Writing these documents is controlled by `REPOCARE_GOOGLE_HEALTH_LATEST_READINGS_ENABLED`, **default `false`** (G16).
  While it is off, nothing from Google Health is written to `sensorReadings`; the Dashboard and AI context behave
  exactly as today. Enabling it requires the AI/data-policy review, because `PersonalContextRetrievalService` reads
  `sensorReadings` and sends it to the AI provider.
- Independently, moving `FirestoreSensorReadingReadRepository` to indexed, limited queries is recommended to the
  Backend owner; this design does not depend on it.

### 8.7 Indexes (console settings, owner action in M5)

| Collection | Composite index |
|---|---|
| `healthSamples` | `uid` ASC, `source` ASC, `dataType` ASC, `bucketStart` ASC |
| `healthDailyMetrics` | `uid` ASC, `source` ASC, `metric` ASC, `date` ASC |
| `healthSessions` | `uid` ASC, `source` ASC, `sessionType` ASC, `startTime` DESC (reads) |
| `healthSessions` | `uid` ASC, `source` ASC, `sessionType` ASC, `startTime` ASC (sync replacement) |

Plus the `healthSamples` single-field exemptions (§8.3). Every read is equality on owner and type plus a time range,
so cost is proportional to the result, not to the user's history.

### 8.8 Cost estimate (per active user, rough)

| Item | Estimate |
|---|---|
| Writes per sync | ~2–6 heart-rate buckets + ~8 day-bucket docs + ~15 daily metrics (changed days only) + 0–3 sessions + ≤ 2 latest docs ≈ 30–35 |
| Writes per day (≈ 4 syncs) | ~130 |
| Storage | ~10–40k heart-rate samples/day ≈ 0.2–0.7 MB/day ≈ 70–250 MB/year |
| 100 users (unverified cap) | ~13k writes/day; ~7–25 GB/year |

Within Firestore's normal pricing at this scale; optional compaction (§8.3) is the lever if needed.

---

## 9. Synchronization

### 9.1 Triggers (on demand — decided)

| Trigger | When |
|---|---|
| Initial backfill | Right after connect; bounded by the configured windows (30 days daily/sessions, 7 days samples) |
| Manual | `POST /devices/google-health/sync` ("Sync now", pull-to-refresh) |
| App open | Flutter calls sync when the Devices or Dashboard screen opens; skipped if `lastSyncAt` < 15 min |
| Later (not v1) | Scheduler or webhooks, calling the same `GoogleHealthSyncService` when infrastructure is approved |

### 9.2 Algorithm (per user)

1. **Lease** `syncLease` in a transaction (expires after 2 min); if held, return `SYNC_IN_PROGRESS`.
2. **Token:** refresh the access token (§7.4).
3. **Paired wearables:** `pairedDevices.list` → battery and `lastSyncTime`; if no wearable synced since our last run
   and no metric is behind, return `NO_NEW_DEVICE_DATA`.
4. **Per catalog metric** (granted and not `UNSUPPORTED`):
   - Window `[syncedThrough − lookback, now]`; lookback 3 days for daily data and sessions, 1 day for samples. First
     run uses the backfill window. Large windows are chunked within API limits (14 days for heart-rate rollups).
   - Fetch with the catalog method and family, following `nextPageToken`.
   - Map, tag `origin`, and write with batched writes (≤ 500 operations per batch).
   - Update `metrics.<key>` (`availability`, `syncedThrough`, `lastSuccessAt`).
5. **Latest docs:** overwrite the ≤ 2 `sensorReadings` documents (if enabled).
6. **Connection:** update `lastSyncAt`, `pairedWearables`, `lastSyncResult`.
7. **Time budget:** stop starting new metrics after 20 s; unfinished metrics resume from their own checkpoint on the
   next sync, so large backfills progress over several syncs.
8. **Lease fencing (GH-3, 2026-11-26):** the sync renews its lease before every chunk (a transaction that succeeds
   only while this sync still owns it) and stops for good, writing nothing more, once another owner holds it.
   Inside a chunk no page or retry starts after 60 s (`CHUNK_TIME_LIMIT`), and no write starts with less than 30 s of
   lease left (`LEASE_WRITE_MARGIN`). One call in flight is bounded by the 5 s connect and 20 s read timeouts, so a
   chunk ends within 60 + 25 + 30 = 115 s of its renewal, inside the 2-minute lease. A data deletion takes the lease
   only after it expired or was released, so it always wins over an older sync: that sync's next renewal or write
   fails and it returns `PARTIAL` without touching the deleted data, checkpoints or sync summary.

### 9.3 Duplicate prevention

- Deterministic document IDs (§8) make every write an upsert.
- Buckets and daily documents are rebuilt from the API response for their whole window — samples are never appended.
- Sessions use the API `name` when present, otherwise `startTime`; sessions in the window that the API no longer
  returns are deleted (handles edits that move timestamps).

### 9.4 Errors and retries

| Condition | Action |
|---|---|
| `429`, `5xx`, timeout | Exponential backoff with jitter (1 s, 2 s, 4 s; max 3 tries), honoring `Retry-After`; then stop that metric for this run. No retry or wait that would end after the chunk's 60-second limit (GH-3). |
| `401` from the Health API | Not retried (GH-7): metric `ERROR` with the reason; retried from its checkpoint on the next sync |
| `invalid_grant` from the token endpoint | `NEEDS_REAUTH`, token deleted, stop |
| Any other token-endpoint error (for example `401 invalid_client`) | Token and `CONNECTED` kept; `502`; status and error code logged (GH-1) |
| Stored token cannot be decrypted | Token and `CONNECTED` kept; `503`; key id logged (GH-4) |
| Paired-devices response unreadable | Previous `pairedWearables` kept; sync continues (GH-6) |
| `403` on a data type | `NOT_GRANTED`, continue |
| `400 INVALID_ARGUMENT` (type/method/family) | Retry once without the family if the family was the cause, else `UNSUPPORTED`; continue |
| `400 ACCOUNT_NOT_LINKED` | `NEEDS_REAUTH` with that reason |

A client-side limiter keeps each user under 300 requests per minute.

### 9.5 Time zones and units

Instants are UTC Timestamps with the API's `utcOffset` kept; daily data uses the provider's civil date. Units are
normalized at mapping time (distance mm → m, height mm → cm, weight g → kg, °C, percent, ms, kcal) and stored on
every document.

### 9.6 Capability probe (fills the "Account" column)

M5 adds a developer-only check (a test or protected admin action, never public) that, for the owner's connected test
account, queries each catalog data type for the last 30 days with `google-wearables` and with `all-sources`, and
records `HAS_DATA`, `NO_DATA`, `NOT_GRANTED`, `UNSUPPORTED`, or `ERROR` plus point counts per family. A `200` with
zero points is `NO_DATA`. Results update §6 and §6.1 before M6.

---

## 10. API design

All paths are under `/api/v1` with the standard `ApiResponse` envelope; all require a Firebase ID token except the
OAuth callback. Detailed contracts go to `shared/api-contracts/google-health.md` after approval.

| Method and path | Purpose | Response |
|---|---|---|
| `POST /devices/google-health/connect` | Start OAuth | `200 { authorizationUrl, expiresAt }`; `409` if already connected |
| `GET /devices/google-health/callback` | OAuth redirect target (public) | `302` → `repocare://devices/google-health?result=connected\|denied\|account_not_linked\|already_linked\|error` |
| `GET /devices/google-health/status` | Connection state | `200 { status, connectedAt, lastSyncAt, grantedScopes, pairedWearables[], metrics[{ key, availability, lastSuccessAt }], dataDeletion }` |
| `POST /devices/google-health/sync` | Sync now | `200 { result, syncedMetrics[], pendingMetrics[], lastSyncAt }`; `409 SYNC_IN_PROGRESS`; `429` + `Retry-After` when throttled |
| `DELETE /devices/google-health/connection` | Disconnect (keep history) | `200` |
| `DELETE /devices/google-health/data` | Delete RepoCare's copy (explicit) | `202 { dataDeletion }` |
| `GET /sensor-readings/daily?metric&from&to&source&origin` | Daily metrics | `200 { metrics: [{ metric, date, value, unit, values, source, origin }] }` |
| `GET /sensor-readings/samples?dataType&from&to&source&origin&resolution` | Samples | `resolution=raw` (≤ 24 h) or `summary` (≤ 31 days) per §8.3 |
| `GET /sensor-readings/sessions?type&from&to&source` | Sleep / exercise | `200 { sessions: [...] }` |
| Existing `GET /sensor-readings`, `/latest`, `GET /devices` | — | **Unchanged** |

The Google Health routes sit under `/devices/` because that is where Flutter's Devices feature lives; they do not
create device records. The three read endpoints are provider-agnostic and live in the existing `sensor` module.

---

## 11. Compatibility with RepoCare Band and Medtronic

- **RepoCare Band:** BLE readings go to `healthSamples` (`source = REPOCARE_BAND`, `origin = WEARABLE`) and the same
  constant-size latest docs (`band_{uid}_{readingType}`); its existing `devices` record (`REPOCARE_BAND`) stays the
  device of record. Code in `sensor/repocareband/`.
- **Medtronic:** glucose samples go to `healthSamples` (`dataType = blood-glucose`, `source = MEDTRONIC`) and a
  `glucose` latest doc; account linking reuses `providerConnections`, `providerAccountLinks`, `oauthStates`, and the
  token cipher with `provider = MEDTRONIC`. The provisional `GLUCOSE_API_SOURCE` device type remains as agreed.
- Read endpoints filter by `source` and `origin`, so all providers share one API surface.

---

## 12. Files for M4 and M5

### M4 — Secure OAuth, disconnect, deletion skeleton (create)

```text
backend/src/main/java/com/repocare/backend/sensor/googlehealth/
  GoogleHealthController, GoogleHealthProperties, GoogleHealthOAuthService, GoogleHealthTokenCipher,
  GoogleHealthApiClient (token, identity, revoke, pairedDevices), GoogleHealthDataDeletionService,
  dto/ConnectGoogleHealthResponse, dto/GoogleHealthStatusResponse
backend/src/main/java/com/repocare/backend/firebase/document/
  ProviderConnectionDocument, OAuthStateDocument
backend/src/main/java/com/repocare/backend/firebase/repository/
  ProviderConnectionRepository (+ Firestore impl, incl. account links), OAuthStateRepository (+ Firestore impl)
backend/src/test/java/com/repocare/backend/sensor/googlehealth/   (unit tests, mocked HTTP, no real Google calls)
shared/api-contracts/google-health.md
```

### M4 — Minimal modifications

| File | Change | Coordination |
|---|---|---|
| `security/SecurityConfig.java` | `permitAll` for `GET /api/v1/devices/google-health/callback` only | Backend owner review |
| `resources/application.yml` | `repocare.google-health.*` bound to env vars (§7.6) | — |
| `docs/FIREBASE_STRUCTURE.md`, `docs/CODE_CONVENTIONS.md` | Add `providerConnections`, `providerAccountLinks`, `oauthStates` | Backend owner |
| `docs/DEPLOYMENT.md` | New environment variables and secrets | Backend owner |

No change to `DeviceController`, `DeviceService`, or the Devices contract in v1.

### M5 — Sync, storage, reads (create)

```text
sensor/googlehealth/: GoogleHealthSyncService, GoogleHealthMetricCatalog, GoogleHealthDataPointMapper,
  dto/GoogleHealthSyncResponse
sensor/ (provider-agnostic): HealthDataReadService, dto/DailyMetricResponse, dto/HealthSampleResponse,
  dto/HealthSessionResponse
firebase/document/: HealthSampleBucketDocument, DailyMetricDocument, HealthSessionDocument
firebase/repository/: HealthSampleRepository, DailyMetricRepository, HealthSessionRepository,
  SensorReadingWriteRepository (+ Firestore implementations)
tests for each, including bucket splitting, idempotent re-sync, origin tagging, and deletion
```

### M5 — Minimal modifications

| File | Change | Coordination |
|---|---|---|
| `sensor/SensorReadingController.java` | Add `/daily`, `/samples`, `/sessions` handlers; existing handlers untouched | Backend owner |
| `shared/api-contracts/sensor-readings.md`, `shared/domain/sensor-readings.md` | New read endpoints, collections, latest-doc rule | Backend owner |
| `docs/FIREBASE_STRUCTURE.md` | `healthSamples`, `healthDailyMetrics`, `healthSessions`, indexes | Backend owner |
| This document §6 / §6.1 | Probe results | — |

Not touched in M4/M5: AI/RAG, Health Summary, Trends, Alerts, Reports, Profile, Devices endpoints, Flutter (until M6).

---

## 13. Risks and assumptions

| Risk / assumption | Impact | Mitigation |
|---|---|---|
| Consent screen in **Testing** mode | Refresh tokens expire every 7 days | Clear `NEEDS_REAUTH` UX; plan verification before wider rollout |
| Restricted scopes need verification + security assessment for > 100 users | Rollout capped at 100 users | Minimal scope set (G3); start verification early |
| **Limited Use / AI context:** latest docs in `sensorReadings` are read by `PersonalContextRetrievalService` and sent to the AI provider | Possible conflict with Google's Limited Use rules on transferring restricted-scope data | Flag off by default (G16); enable only after the Limited Use, consent, and AI-integration review with the AI owner |
| Data appears only after the wearable syncs to the Google Health app | "No data yet" | Show paired-wearable `lastSyncTime`; never show zeros |
| `dataSourceFamily` support on `reconcile` / `dailyRollUp` undocumented | Wearable filtering may need `list` instead | Probe (§9.6); per-point origin tagging as fallback |
| Data point IDs often absent | Naive dedup would duplicate samples | Bucket rebuild, deterministic IDs (§9.3) |
| No change feed; on-demand sync only | Freshness depends on app use | Lookback window; scheduler/webhooks later |
| Render restart mid-sync | Partial sync | Per-metric checkpoints + lease expiry |
| OAuth account injection (GH-2) | An attacker's flow, completed by a tricked victim, links the victim's Google data to the attacker's RepoCare account | Accepted for the prototype with mitigations; see §17 |
| Encryption key loss | All users reconnect | Keys only in Render secrets with a named backup owner |
| Unexpectedly dense samples | Large documents | 4,000-point cap with part documents (§8.3) |
| Health data sensitivity (PDPL, Limited Use) | Compliance | Read-only scopes, explicit consent, separate disconnect and deletion, no values in logs |
| Assumption: existing Cloud project has the Google Health API enabled and a Web OAuth client | M4 blocked otherwise | Owner confirms before M4 |

---

## 14. Open items

Decided in review (2026-11-12): three core read-only scopes; Render environment secrets for development keys;
on-demand sync; configurable backfill of 30 days (daily/sessions) and 7 days (samples); Google Health as a provider;
the Firestore design in §8; separate disconnect and deletion; no Google Health data in AI context or the Dashboard by
default (G16).

Still open (later milestones or other owners):

1. **AI and Dashboard sharing (G16):** review Google's Limited Use policy, user consent wording, and the existing AI
   integration with the AI owner before enabling `REPOCARE_GOOGLE_HEALTH_LATEST_READINGS_ENABLED`.
2. **Collection names (Backend owner):** `providerConnections`, `providerAccountLinks`, `oauthStates`,
   `healthSamples`, `healthDailyMetrics`, `healthSessions`.
3. **Devices later (Backend owner):** should paired wearables become `devices` records (for Health Summary's
   connected devices), and with which device type?
4. **Console settings (owner action, M5):** composite indexes (§8.7), `healthSamples` index exemptions (§8.3), and a
   TTL policy on `oauthStates.expiresAt`.
5. **Account deletion:** coordinate so RepoCare account deletion also removes Google Health data and connections.
6. **Production key custody:** Render secret vs. Cloud KMS, before production rollout.
7. **Google Cloud facts to confirm before M4:** OAuth client type, consent-screen status (Testing/Production),
   registered redirect URIs (§7.3), configured scopes, and test users.

---

## 16. Implementation notes (M4 + M5)

Implemented on branch `feature/google-health-integration` behind `REPOCARE_GOOGLE_HEALTH_ENABLED` (default `false`).
Contract: `shared/api-contracts/google-health.md`. Differences from the design text above, and items to verify live:

| Topic | Implementation |
|---|---|
| Initial backfill | Runs on the first `POST /sync` (Flutter calls it after `result=connected`), not inside the OAuth callback, so the callback stays fast. |
| Sample reads | `list` with `dataSourceFamily=google-wearables` plus de-duplication (one point per second and duration, wearable preferred), because family support on `reconcile` is undocumented. Sleep uses `reconcile`. |
| Source family fallback | If a method rejects the family (`400`, other than a filter error), that metric switches to all sources with per-point `origin` tags; recorded as `sourceFamily = all-sources`. |
| Time resolution | Sample offsets are whole seconds (the API stores heart rate at 1-second resolution). |
| `UNSUPPORTED` metrics | Retried after 7 days in case the API adds support. A `400 INVALID_DATA_POINT_FILTER` is never `UNSUPPORTED` (see §16.1). |
| Request budget | At most 200 Google calls and 20 s per sync (quota is 300/user/minute); unfinished metrics resume from checkpoints. A sample chunk is not started with less than 3 s left. |
| Fair scheduling | Round-robin, one chunk per metric per round. Order is persisted through `lastAttemptAt` (saved after every chunk): never-attempted first, then least recently attempted, then cheap kinds before samples. A metric that did not get a turn leads the next sync, so heart rate cannot starve other metrics within or across runs. |
| Chunks | Hourly-bucket samples (heart rate, ~37k points / ~24 MB of JSON per day) use 6-hour chunks; other samples whole UTC days; daily values 30 days (rollups up to the type's range); sessions one window. |
| Lookback and reconciliation | Samples: forward from `syncedThrough` (only the current partial chunk is read again) plus one bounded reconciliation read of each chunk after it settles (2 days), tracked by `reconciledThrough`. Backfill chunks read 2+ days after they ended count as settled, so history is read once and every sample chunk at most twice. Daily values and sessions (one call each) read the last 3 days again on every sync. Checkpoints written before `reconciledThrough` existed read their last 2 days once. |
| Reported availability | `NO_DATA` only after the whole planned window was read without data; an unfinished metric without data is `UNKNOWN`. `UNSUPPORTED` left by a rejected filter is reported as `UNKNOWN` until retried. |
| Daily deletions | Buckets and sessions inside the re-sync window mirror the API exactly (stale ones are deleted). Daily values are upserted only; a day the provider later deletes stays until data deletion. |
| `NO_NEW_DEVICE_DATA` shortcut | Not implemented; every sync checks each granted metric (cheap when empty). |
| Latest readings | `gh_{uid}_heartRate` and `gh_{uid}_spo2` in `sensorReadings`, written only when `REPOCARE_GOOGLE_HEALTH_LATEST_READINGS_ENABLED=true` (default `false`, G16). |
| Read endpoints | `HealthDataController` (new) serves `/sensor-readings/daily|samples|sessions`; `SensorReadingController` is unchanged. Registered only while the feature flag is on. |
| Live verification | Done on 2026-11-12 with a Fitbit Air test account; results in §16.1. |

### 16.1 Live verification (2026-11-12, Fitbit Air, read-only probes)

| Topic | Verified behavior | Implementation |
|---|---|---|
| Filter prefix | The data type in **snake_case** (`heart_rate.sample_time.physical_time`, `daily_resting_heart_rate.date`, `oxygen_saturation...`). The camelCase union field (`heartRate...`), shown in one reference example, and kebab-case are rejected with `400 INVALID_DATA_POINT_FILTER` (`..._DATA_TYPE_RESTRICTION`). Response payloads still use camelCase (`heartRate`). | `Metric.filterField()` = data type with `-` → `_`; parsing keeps `Metric.field()`. |
| Exercise filter | Only `exercise.interval.civil_start_time` (local date-time, no offset) is accepted; `start_time` / `end_time` give `..._DATA_TYPE_MEMBER`. | Filter on whole local days (window −1 / +2 days); keep sessions whose physical start is inside the window. |
| Sleep filter | `sleep.interval.end_time` works (as designed). | Unchanged. |
| `dataSourceFamily=google-wearables` | Accepted on `list` for heart rate, HRV, SpO₂, all daily records and exercise, and on `dailyRollUp`. | Unchanged. |
| Error classification | `INVALID_DATA_POINT_FILTER` is our request bug. | Recorded as `ERROR` (metric in `failedMetrics`, retried next sync); never `UNSUPPORTED`, never triggers the all-sources fallback. States written earlier after such an error (`UNSUPPORTED` / `all-sources`) are retried immediately with the wearables family. |
| Provenance | Wearable points: `platform=FITBIT`, `device.displayName="Fitbit Air"`, `recordingMethod` `PASSIVELY_MEASURED` or `DERIVED`; `device.formFactor` is often absent. Weight and height entries: `recordingMethod=MANUAL`. | `MANUAL` is always origin `MANUAL`, never `WEARABLE`. Exercise and weight/height stay on all sources and keep their own origin. |
| Paired devices | `GET /users/me/pairedDevices` exists but needs `googlehealth.settings.readonly`, which RepoCare does not request (403 `ACCESS_TOKEN_SCOPE_INSUFFICIENT`). | Kept optional and non-fatal; decision: no extra scope for now. The device name is available from each data point's provenance. |
| Indexes | Created in `repocare-dev`: the four composite indexes in §8.7, including `healthSessions` `uid`, `source`, `sessionType`, `startTime` **ASC** (used by the sync's session replacement query). | — |

### 16.2 Flutter (M6)

- `features/devices`: `GoogleHealthRepository` (status, manual sync, latest values via `/sensor-readings/daily|samples|sessions`), `GoogleHealthController`, and the connected view on the Google Health page. The Devices hub card reads `GET /devices/google-health/status` (a `404` means the integration is off and is shown as not connected).
- Latest values are requested only for metrics with `HAS_DATA`; `NO_DATA`, `UNKNOWN`, `NOT_GRANTED`, `UNSUPPORTED`, and `ERROR` are listed with their own labels and never shown as zero. `PARTIAL` is explained with a "sync again" hint.
- Each value shows its origin; `MANUAL` entries are labeled "Manual entry", distinct from wearable data.
- Sync runs only when the user taps "Sync now" (no automatic sync). `429` shows the `Retry-After` wait; `409` and `502` have specific messages.
- Connect / Disconnect (M6b): "Connect Google Health" calls `POST /connect` and opens the returned URL in the system
  browser (`url_launcher`, external application; never a WebView), only if it is an `https://accounts.google.com`
  page. The button stays disabled until the app resumes (no duplicate requests). The return link
  `repocare://devices/google-health?result=...` is registered on Android (intent filter, host `devices`, path prefix
  `/google-health`) and iOS (`CFBundleURLTypes`); go_router receives it as `/google-health` and redirects to the
  Google Health page. The result code only selects the message: success is shown only if `GET /status` confirms
  `CONNECTED`. Disconnect asks for confirmation and calls `DELETE /connection` (stored data kept; no data deletion).
  `NEEDS_REAUTH` offers Reconnect through the same flow. A `401` from the backend is shown as an expired session.
- Testing on a device requires the backend's `REPOCARE_GOOGLE_HEALTH_APP_REDIRECT_URI` to be the app link (the
  contract default); local desktop testing may point it at a web page instead.

Shared documents still to update with the Backend owner (not changed in M4/M5): `docs/FIREBASE_STRUCTURE.md`,
`docs/CODE_CONVENTIONS.md` (new collections), `docs/DEPLOYMENT.md` (environment variables),
`shared/api-contracts/sensor-readings.md` (new read endpoints).

---

## 15. Sources

- Overview and status: https://developers.google.com/health/about
- Setup and OAuth client: https://developers.google.com/health/setup
- Scopes: https://developers.google.com/health/scopes
- Data types: https://developers.google.com/health/data-types
- Endpoints and identity: https://developers.google.com/health/endpoints
- REST reference (list, reconcile, rollUp, dailyRollUp, dataSourceFamily): https://developers.google.com/health/reference/rest
- Webhooks: https://developers.google.com/health/webhooks
- Rate limits: https://developers.google.com/health/rate-limits
- Troubleshooting: https://developers.google.com/health/troubleshooting
- Migration from the Fitbit Web API: https://developers.google.com/health/migration
- Release notes: https://developers.google.com/health/release-notes
- OAuth 2.0 for web server apps: https://developers.google.com/identity/protocols/oauth2/web-server
- OAuth 2.0 token expiration: https://developers.google.com/identity/protocols/oauth2
- Google API Services User Data Policy (Limited Use): https://developers.google.com/terms/api-services-user-data-policy

---

## 17. Known limitation: OAuth completion is not bound to the app session (GH-2)

Status: **Accepted (mitigated)**, feature review 2026-11-26. Reason: the fix needs a Flutter deep-link change at code
freeze, and the attack needs social engineering and the victim's explicit consent on Google's screen.

**Attack.** The callback links the Google grant to the `uid` that started the flow (the one stored with the `state`).
Nothing checks that the same app session finishes it. An attacker calls `POST /connect` with their own RepoCare
account and sends the returned `authorizationUrl` to a victim. If the victim consents within the state lifetime, the
victim's Google Health data syncs into the attacker's RepoCare account. State and PKCE do not stop this, because both
belong to the attacker's flow.

**Mitigations in place.** The `state` is 32 random bytes, stored only as a SHA-256 hash, lives at most 10 minutes (a
hard cap in `GoogleHealthProperties`; configuration can shorten it, never lengthen it), is single use (deleted in the
same transaction that reads it, also when expired), and is bound to the `uid` that started the flow (the PKCE verifier
is encrypted with that `uid` as associated data). The consent screen names RepoCare and the scopes, and one Google
account can be linked to only one RepoCare user, so a victim who already connected cannot be linked a second time.

**Planned fix (two-step completion), for after the freeze:**

1. `GET /callback` (public) exchanges nothing yet. It consumes the `state`, stores `{ uid, encryptedCode,
   encryptedVerifier, expiresAt (2 min) }` under the SHA-256 hash of a new random 32-byte one-time **completion code**,
   and redirects to the app deep link `repocare://devices/google-health?result=pending&completion=<code>`. The Google
   authorization code never appears in the deep link.
2. Flutter receives the deep link and calls the authenticated
   `POST /api/v1/devices/google-health/connect/complete` with `{ "completion": "<code>" }`.
3. The backend consumes the completion record in a transaction **only if the caller's Firebase `uid` equals the stored
   `uid`** (the same `consumeOwned` check Medtronic already uses); otherwise it returns `404` and leaves the record for
   its owner. Then it exchanges the code, checks the identity and account link, and saves the connection exactly as
   today.
4. An unknown, expired, reused or foreign completion code returns `404`; the record expires after 2 minutes (TTL policy
   as for `oauthStates`).

Result: a grant is linked only when the RepoCare user who started the flow is signed in on the device that finishes
it. Needs a contract change (`shared/api-contracts/google-health.md`: new endpoint, new `result=pending`) and Flutter
deep-link handling, which is why it is not done at the freeze.
