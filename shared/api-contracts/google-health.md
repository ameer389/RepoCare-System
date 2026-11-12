# Google Health API Contract

## Implementation status

- Connect, OAuth callback, status, disconnect: `IMPLEMENTED` (behind `REPOCARE_GOOGLE_HEALTH_ENABLED`, default `false`).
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
user's browser. The callback is protected by a single-use, 10-minute OAuth `state`; only its SHA-256 hash is stored.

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

`NO_DATA` means Google returned no data for the synchronized window; it is never reported as zero.

---

## DELETE /api/v1/devices/google-health/connection

Disconnects: revokes the grant at Google, deletes the stored token, and stops synchronization.
**Stored health data is kept.** Deleting data is a separate, explicit action.

Response `200` with the resulting status (`DISCONNECTED`, or `NOT_CONNECTED` if there was no connection).

---

# Security Rules

- Tokens are encrypted with AES-256-GCM (key from environment secrets), bound to the user, and never returned or logged.
- One Google Health account can be connected to only one RepoCare user.
- The backend requests read-only scopes; it never writes to Google Health.
- Google Health data is not sent to AI context or written to `sensorReadings` unless
  `REPOCARE_GOOGLE_HEALTH_LATEST_READINGS_ENABLED` is enabled after a data-policy review.
