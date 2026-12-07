# Google Health API Contract

## Implementation status

- Connect, OAuth callback, status, disconnect: `IMPLEMENTED`.
- Sync, stored-data deletion, and health-data reads (`/sensor-readings/daily|samples|sessions`): `IMPLEMENTED`.
- Everything is behind `REPOCARE_GOOGLE_HEALTH_ENABLED` (default `false`); when off, none of these routes exist.
- Design: `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md`.

## Overview

RepoCare connects to a user's Google Health account (Fitbit and other Google wearables) through the backend only.
Flutter never receives Google tokens, authorization codes, or Google account identifiers.

Google Health is an **integration provider**, not a device type: it does not create `devices` records and does not
change `GET /api/v1/devices`.

Google Health data is informational only and is not shared with AI context or the Dashboard by default.

---

# Authentication

Every endpoint requires `Authorization: Bearer <Firebase ID Token>` except `GET .../callback`, which Google calls in the
user's browser. The callback is protected by a single-use OAuth `state` that lives at most 10 minutes (a hard cap) and
is bound to the user who started the flow; only its SHA-256 hash is stored. Known limitation: completion is not yet
bound to the app session that started the flow (see `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md` §17).

When the feature flag is off, these routes do not exist.

---

# Base Path

```text
/api/v1/devices/google-health
```

---

# Endpoints

## POST /api/v1/devices/google-health/connect

Starts authorization. Flutter opens `authorizationUrl` in the system browser (Custom Tab / SFSafariViewController),
never in a WebView.

Response `200` (`Cache-Control: no-store`):

```json
{
  "success": true,
  "message": "Google Health authorization started.",
  "data": {
    "authorizationUrl": "https://accounts.google.com/o/oauth2/v2/auth?client_id=...&state=...",
    "expiresAt": "2026-11-12T10:10:00Z"
  },
  "errors": null,
  "timestamp": "2026-11-12T10:00:00Z"
}
```

The URL requests offline access and the three read-only scopes:
`googlehealth.activity_and_fitness.readonly`, `googlehealth.health_metrics_and_measurements.readonly`,
`googlehealth.sleep.readonly`, with PKCE (S256).

| Status | Meaning |
|---|---|
| 401 | Authentication required |
| 409 | Google Health is already connected |

---

## GET /api/v1/devices/google-health/callback

Google's OAuth redirect target (public). Always answers `302` to the app return link:

```text
repocare://devices/google-health?result=<code>
```

| `result` | Meaning |
|---|---|
| `connected` | Connected; Flutter should call `GET /status` |
| `denied` | The user declined consent |
| `account_not_linked` | The Google account is not set up for Google Health |
| `already_linked` | This Google Health account is connected to another RepoCare user |
| `insufficient_scope` | None of the requested health scopes was granted |
| `invalid_state` | Unknown, expired, or reused authorization request; start again |
| `error` | Any other failure; start again |

No tokens, codes, or identifiers are ever placed in the redirect. Flutter must confirm the result with `GET /status`.

---

## GET /api/v1/devices/google-health/status

Response `200`:

```json
{
  "success": true,
  "message": "Google Health status retrieved successfully.",
  "data": {
    "status": "CONNECTED",
    "statusReason": null,
    "connectedAt": "2026-11-12T10:01:00Z",
    "lastSyncAt": "2026-11-12T10:05:00Z",
    "lastSyncResult": "SUCCESS",
    "grantedScopes": ["activity_and_fitness.readonly", "health_metrics_and_measurements.readonly", "sleep.readonly"],
    "pairedWearables": [
      { "displayName": "Charge 6", "deviceType": "TRACKER", "batteryLevel": 64, "lastSyncTime": "2026-11-12T09:30:00Z" }
    ],
    "metrics": [
      { "metric": "steps", "availability": "HAS_DATA", "syncedThrough": "2026-11-12T10:05:00Z", "lastSuccessAt": "2026-11-12T10:05:00Z" }
    ],
    "dataDeletion": { "status": "NONE", "requestedAt": null, "completedAt": null, "deletedDocuments": null }
  },
  "errors": null,
  "timestamp": "2026-11-12T10:06:00Z"
}
```

| Field | Values |
|---|---|
| `status` | `NOT_CONNECTED`, `CONNECTED`, `NEEDS_REAUTH` (reconnect required; for example a revoked or expired grant), `DISCONNECTED` |
| `metrics[].availability` | `UNKNOWN`, `HAS_DATA`, `NO_DATA`, `NOT_GRANTED`, `UNSUPPORTED`, `ERROR` |
| `dataDeletion.status` | `NONE`, `RUNNING`, `DONE`, `FAILED` |

`NO_DATA` means Google returned no data for the synchronized window; it is never reported as zero. `UNKNOWN` means
availability is not determined yet (for example, a backfill still in progress across several syncs).

---

## DELETE /api/v1/devices/google-health/connection

Disconnects: revokes the grant at Google, deletes the stored token, and stops synchronization.
**Stored health data is kept.** Deleting data is a separate, explicit action.

Response `200` with the resulting status (`DISCONNECTED`, or `NOT_CONNECTED` if there was no connection).

---

## POST /api/v1/devices/google-health/sync

Synchronizes now. Query parameter `trigger`: `manual` (default) or `app_open`.

- `app_open` within 15 minutes of the last sync returns `200` with `result = SKIPPED_RECENT` (no Google calls).
- `manual` within 60 seconds returns `429` with a `Retry-After` header (seconds).
- The first sync backfills 30 days of daily data and sessions and 7 days of samples (configurable). Later syncs resume
  from per-metric checkpoints with a lookback window for late device uploads.

Response `200`:

```json
{
  "success": true,
  "message": "Google Health synchronized.",
  "data": {
    "result": "PARTIAL",
    "lastSyncAt": "2026-11-12T10:05:00Z",
    "syncedMetrics": ["steps", "sleep_sessions"],
    "pendingMetrics": ["heart_rate_samples"],
    "failedMetrics": [],
    "storedRecords": 42
  },
  "errors": null,
  "timestamp": "2026-11-12T10:05:00Z"
}
```

| `result` | Meaning |
|---|---|
| `SUCCESS` | All metrics synchronized |
| `PARTIAL` | Time/request budget reached, some metrics failed, or another operation (for example a data deletion) took over the sync lease; the next sync continues from checkpoints |
| `SKIPPED_RECENT` | App-open sync skipped because the last sync was recent |

| Status | Meaning |
|---|---|
| 409 | `NOT_CONNECTED`, `NEEDS_REAUTH` (reconnect required), or `SYNC_IN_PROGRESS` (in `errors[0].message`) |
| 429 | Manual sync requested too soon (`Retry-After`) |
| 502 | Google Health temporarily unavailable. Also any token-endpoint error other than `invalid_grant` (for example `invalid_client`): the connection stays `CONNECTED` and its token is kept. |
| 503 | Google Health temporarily unavailable: the stored token cannot be decrypted with the configured keys. The connection stays `CONNECTED` and its token is kept; it works again once the key is restored. |

Only Google's `invalid_grant` (revoked or expired grant) moves the connection to `NEEDS_REAUTH`, which deletes the
stored token and returns `409 NEEDS_REAUTH`. `502` and `503` use the standard error body with the message
`Google Health is temporarily unavailable. Please try again later.` and `data = null`.

---

## DELETE /api/v1/devices/google-health/data

Deletes RepoCare's stored copy of the user's Google Health data (samples, daily metrics, sessions, and any latest
readings). **Separate from disconnect**, available while connected or after disconnecting, and never automatic.
Data held by Google is not affected.

Request body (required):

```json
{ "confirm": true }
```

- `200` with `dataDeletion.status = DONE` when finished.
- `202` with `status = RUNNING` when more remains; call again to continue (idempotent).
- `422` without `"confirm": true`; `409 SYNC_IN_PROGRESS` while a sync runs.

If the user is still connected, the next sync re-imports only the backfill window.

---

# Health Data Read Endpoints

Provider-agnostic reads under `/api/v1/sensor-readings` (existing `/sensor-readings` and `/sensor-readings/latest`
are unchanged). Every query is limited to the authenticated user.

Common optional parameters: `source` (`GOOGLE_HEALTH` default, `REPOCARE_BAND`, `MEDTRONIC` — historical data only;
the Medtronic integration was removed and no longer writes) and
`origin` (`WEARABLE`, `PHONE`, `MANUAL`, `DERIVED`, `OTHER`).

## GET /api/v1/sensor-readings/daily

`metric` (required), `from`, `to` (ISO dates, inclusive; default last 30 days; max 366 days).

Metric keys: `steps`, `distance` (m), `floors`, `elevation_gain` (m), `total_calories`, `active_calories` (kcal),
`active_zone_minutes`, `active_minutes`, `resting_heart_rate` (bpm), `hrv` (ms), `spo2` (percent),
`respiratory_rate` (breaths/min), `sleep_temperature` (°C), `vo2_max` (ml/kg/min), `weight` (kg), `body_fat` (percent),
`height` (cm).

```json
{ "metrics": [ { "metric": "steps", "date": "2026-11-11", "value": 9100, "unit": "count",
                 "values": {}, "labels": {}, "source": "GOOGLE_HEALTH", "origin": "WEARABLE" } ] }
```

Days without data are absent (never reported as zero).

## GET /api/v1/sensor-readings/samples

`dataType` (required: `heart-rate`, `heart-rate-variability`, `oxygen-saturation`, `steps`, `distance`,
`core-body-temperature`, `blood-glucose`), `from`, `to` (ISO date-times), `resolution`:

- `raw` (default, max 24 h): `samples[] { time, value, durationSeconds, origin }`
- `summary` (max 31 days): `summaries[] { start, end, count, min, max, avg, sum, origin }` — one entry per stored
  bucket (1 hour for heart rate, 1 day otherwise)

## GET /api/v1/sensor-readings/sessions

`type` (required: `SLEEP` or `EXERCISE`), `from`, `to` (ISO date-times; default last 30 days; max 92 days).

```json
{ "sessions": [ { "sessionType": "SLEEP", "startTime": "2026-11-11T21:00:00Z", "endTime": "2026-11-12T05:00:00Z",
                  "durationMinutes": 480, "summary": { "minutesAsleep": 430, "stage_deep_minutes": 80 },
                  "labels": { "mainSleep": "true" }, "stages": [ { "stage": "LIGHT", "startOffsetSeconds": 600,
                  "durationSeconds": 3000 } ], "source": "GOOGLE_HEALTH", "origin": "WEARABLE" } ] }
```

| Status | Meaning |
|---|---|
| 401 | Authentication required |
| 422 | Missing or invalid filter, or range too large |

---

# Security Rules

- Tokens are encrypted with AES-256-GCM (key from environment secrets), bound to the user, and never returned or logged.
- One Google Health account can be connected to only one RepoCare user.
- The backend requests read-only scopes; it never writes to Google Health.
- Google Health data is not sent to AI context or written to `sensorReadings` unless
  `REPOCARE_GOOGLE_HEALTH_LATEST_READINGS_ENABLED` is enabled after a data-policy review.
