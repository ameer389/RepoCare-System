# Nightscout API Contract

## Implementation status

- Connect, status, Sync Now, disconnect, glucose history, coverage: `IMPLEMENTED` (Glucose Intelligence Phase 3).
- Background synchronization: `IMPLEMENTED`, behind `REPOCARE_NIGHTSCOUT_SCHEDULER_ENABLED` (default `false`).
- Stored-data deletion endpoint: `NOT IMPLEMENTED` (see `docs/GLUCOSE_INTELLIGENCE_PHASE3.md`, data lifecycle).
- Since Phase 4 the app draws its chart from the source-aware `GET /api/v1/glucose/history`
  (`shared/api-contracts/glucose.md`), which includes Nightscout data. `GET .../nightscout/glucose` is unchanged.

## Overview

RepoCare reads glucose readings and treatments from the user's existing Nightscout site, read-only. The user supplies
the site URL and a Nightscout access key (a subject token with the `readable` role). RepoCare never asks for
Medtronic, Dexcom or Nightscout API-secret credentials.

The backend alone talks to Nightscout. Flutter never receives the access key, a Nightscout JWT or any upstream URL
containing a token. Canonical data is stored in `glucoseReadings`, `glucoseTreatments` and `glucoseSources`
(`docs/GLUCOSE_INTELLIGENCE_PHASE2.md`); the sealed credentials and sync lease live on `providerConnections`.

# Authentication

Every endpoint requires `Authorization: Bearer <Firebase ID token>`. Every operation is scoped to that user.

# Base Path

```text
/api/v1/devices/nightscout
```

All routes exist only when `repocare.nightscout.enabled=true`; otherwise they return `404`, which Flutter shows as
"not available".

# Error format

The standard envelope. When a code applies it is in `errors[0].message`, with `errors[0].field = "nightscout"`:

```json
{ "success": false, "message": "Human-readable text.", "data": null,
  "errors": [ { "field": "nightscout", "message": "SITE_NOT_ALLOWED" } ], "timestamp": "..." }
```

# Endpoints

## POST /api/v1/devices/nightscout/connect

Connects, or replaces an existing connection (new URL and/or key). Validates the site and key with Nightscout before
storing anything, then starts the initial synchronization in the background.

Request:

```json
{ "siteUrl": "https://example.nightscoutpro.com", "accessKey": "repocare-0123456789abcdef" }
```

- `siteUrl`: `https`, no user info, no query or fragment, no path (a trailing `/` is allowed), port 443 or none, and
  a host on the configured trusted list (default: `nightscoutpro.com` and its subdomains). IP literals are refused.
- `accessKey`: the subject token, 8–180 characters of `A–Z a–z 0–9 _ -`. Never the API secret.

Response `200`: the status object below (`state` is `SYNCING` while the initial synchronization runs).

| Status | Code | Meaning |
|---|---|---|
| 422 | (validation) | Missing or over-long field (the repository's standard validation response) |
| 422 | `INVALID_SITE_URL` | Not an HTTPS site origin (credentials, path, query, port, IP literal) |
| 422 | `SITE_NOT_ALLOWED` | Valid HTTPS URL, but the host is not on the trusted list |
| 422 | `INVALID_ACCESS_KEY` | The key is not in subject-token format |
| 422 | `ACCESS_KEY_REJECTED` | Nightscout rejected the key (unknown, revoked or expired) |
| 422 | `ACCESS_KEY_NOT_READ_ONLY` | The key can also change data; create a key with only the `readable` role |
| 422 | `PERMISSION_MISSING` | The key cannot read entries or treatments |
| 422 | `UNSUPPORTED_SERVER` | The site does not offer Nightscout API v3 |
| 429 | `RATE_LIMITED` | Nightscout asked RepoCare to slow down |
| 502 | `UPSTREAM_UNAVAILABLE` | Nightscout unreachable, timed out, or answered unexpectedly |
| 503 | `TEMPORARILY_UNAVAILABLE` | Credential encryption is not configured on the server |

## GET /api/v1/devices/nightscout/status

Response `200`:

```json
{
  "success": true,
  "message": "Nightscout status retrieved successfully.",
  "data": {
    "state": "SYNCED",
    "siteHost": "example.nightscoutpro.com",
    "connectedAt": "2026-12-01T08:00:00Z",
    "lastSyncAt": "2026-12-01T09:55:10Z",
    "lastAttemptAt": "2026-12-01T09:55:02Z",
    "lastSyncResult": "SUCCESS",
    "latestReading": { "recordedAt": "2026-12-01T09:50:00Z", "valueMgDl": 128.0, "trend": "FLAT" },
    "latestReadingAgeMinutes": 6,
    "automaticSync": true,
    "nextSyncAt": "2026-12-01T10:00:10Z"
  },
  "errors": null,
  "timestamp": "2026-12-01T09:56:00Z"
}
```

| `state` | Meaning |
|---|---|
| `NOT_CONNECTED` | No connection was ever made |
| `CONNECTED` | Connected; no synchronization has finished yet |
| `SYNCING` | A synchronization is running now |
| `SYNCED` | The last synchronization succeeded and the latest reading is recent |
| `NO_DATA` | Synchronization succeeded, but Nightscout has no glucose readings for this site |
| `STALE` | Synchronization works, but the newest reading is older than 15 minutes |
| `AUTH_FAILED` | Nightscout no longer accepts the key (revoked or changed). Reconnect with a new key; data is kept |
| `UPSTREAM_ERROR` | The last synchronization failed temporarily (Nightscout unavailable or rate limited); retried automatically |
| `DISCONNECTED` | The user disconnected; credentials were deleted, data was kept |

- `latestReading` is the newest stored, countable reading (`trend` is a canonical name such as `FLAT`, or `null`);
  `null` when there is none. Its time is the measurement time, separate from `lastSyncAt`.
- `lastSyncAt` is when the last successful synchronization finished; `lastAttemptAt` when the last one started.
- `lastSyncResult`: `SUCCESS`, `NO_NEW_DATA`, `PARTIAL`, `FAILED_AUTH`, `FAILED_UPSTREAM`, `FAILED_RATE_LIMITED`,
  `FAILED_STORAGE`, or `null` before the first one.
- `automaticSync` is `true` when background synchronization is enabled on the server.

## POST /api/v1/devices/nightscout/sync

Synchronizes now, within a bounded time budget. Initial history is fetched by the first synchronizations after
connecting (up to 30 days where Nightscout still has it); later ones are incremental.

Response `200`:

```json
{
  "success": true,
  "message": "Nightscout synchronized.",
  "data": {
    "result": "SUCCESS",
    "readings": { "received": 12, "accepted": 2, "updated": 0, "duplicate": 10, "stale": 0, "conflicting": 0,
                  "rejected": 0, "failed": 0, "complete": true },
    "treatments": { "received": 1, "accepted": 1, "updated": 0, "duplicate": 0, "stale": 0, "conflicting": 0,
                    "rejected": 0, "failed": 0, "complete": true },
    "unsupportedTreatments": 0,
    "deletedAtSource": 0,
    "status": { "state": "SYNCED", "...": "the status object" }
  },
  "errors": null,
  "timestamp": "2026-12-01T09:55:10Z"
}
```

| `result` | Meaning |
|---|---|
| `SUCCESS` | Everything fetched was stored; checkpoints advanced |
| `NO_NEW_DATA` | Nothing changed upstream since the last synchronization |
| `PARTIAL` | Time budget or page limit reached, or some records could not be stored; checkpoints did not advance past the gap; the next synchronization continues |

`complete = false` means that collection's checkpoint did not advance. `rejected` counts records RepoCare refused
(invalid values, capacity); `unsupportedTreatments` counts treatment types RepoCare does not import (for example
temporary basal rates, which are rates, not delivered insulin); `deletedAtSource` counts records Nightscout marked
deleted (kept in RepoCare as history, no longer counted).

| Status | Code | Meaning |
|---|---|---|
| 409 | `NOT_CONNECTED` | No active connection |
| 409 | `AUTH_FAILED` | The key is no longer accepted; reconnect |
| 409 | `SYNC_IN_PROGRESS` | Another synchronization is running |
| 409 | `SYNC_INTERRUPTED` | This synchronization lost its lease (expired or taken over) and stopped; what it stored is kept, its checkpoint did not move, the next run continues |
| 429 | `THROTTLED` | Requested less than 60 seconds after the previous attempt; `Retry-After` header in seconds |
| 502 | `UPSTREAM_UNAVAILABLE` | Nightscout unavailable; retried automatically |
| 503 | `TEMPORARILY_UNAVAILABLE` | Credentials cannot be decrypted with the configured keys |

## DELETE /api/v1/devices/nightscout/connection

Disconnects: deletes the stored credentials and stops synchronization. **Stored glucose data is kept.** A
synchronization already running cannot restore the credentials or advance checkpoints afterwards.

Response `200` with the status object (`DISCONNECTED`, or `NOT_CONNECTED` if there was no connection).

## GET /api/v1/devices/nightscout/glucose

Stored glucose history of the current Nightscout source, for display. Only records RepoCare counts are returned
(duplicates, conflicts, superseded revisions and records deleted at the source are left out). No statistics.

Query: `from`, `to` (ISO-8601 instants; default the last 24 hours; at most 31 days; `from < to`).

Response `200`:

```json
{
  "success": true,
  "message": "Nightscout glucose retrieved successfully.",
  "data": {
    "from": "2026-11-30T10:00:00Z",
    "to": "2026-12-01T10:00:00Z",
    "readings": [ { "recordedAt": "2026-12-01T09:50:00Z", "value": 128.0, "unit": "mg/dL", "direction": "FLAT" } ],
    "treatments": [ { "occurredAt": "2026-12-01T07:30:00Z", "type": "MEAL_BOLUS", "carbsGrams": 45.0,
                      "insulinUnits": 4.5, "insulinMeasure": "DELIVERED", "bolusInitiation": "UNKNOWN" } ]
  },
  "errors": null,
  "timestamp": "2026-12-01T10:00:00Z"
}
```

`readings` are chronological; `direction` is a canonical trend name or `null`. Treatment amounts are `null` when
absent (never `0` for missing). `bolusInitiation` is `AUTOMATIC` only with explicit evidence, otherwise `UNKNOWN`
(never inferred `MANUAL`), and `null` for events without insulin.

| Status | Code | Meaning |
|---|---|---|
| 400 | `INVALID_RANGE` | Unordered range or longer than 31 days |
| 409 | `NOT_CONNECTED` | No Nightscout source was ever connected |

## GET /api/v1/devices/nightscout/coverage

What RepoCare actually holds, and how the last synchronization of each collection went.

```json
{
  "success": true,
  "message": "Nightscout coverage retrieved successfully.",
  "data": {
    "initialHistoryDays": 30,
    "availableHistoryDays": 1.2,
    "readings": { "coverageFrom": "2026-11-30T05:10:00Z", "coverageTo": "2026-12-01T09:50:00Z",
                  "lastSuccessAt": "2026-12-01T09:55:10Z",
                  "lastRun": { "at": "2026-12-01T09:55:02Z", "status": "SUCCEEDED", "received": 12, "accepted": 2,
                               "rejected": 0, "failed": 0 } },
    "treatments": { "coverageFrom": null, "coverageTo": null, "lastSuccessAt": null, "lastRun": null }
  },
  "errors": null,
  "timestamp": "2026-12-01T10:00:00Z"
}
```

`availableHistoryDays` is the span RepoCare actually received (`null` without readings). It can be far below
`initialHistoryDays`: Nightscout keeps only what its uploader sent.

# Security Rules

- HTTPS only; trusted hosts only; redirects are never followed; every resolved address must be public (DNS-rebinding
  safe: the connection uses the addresses that were checked).
- The access key is stored encrypted (AES-256-GCM, separate key set) and never logged or returned.
- Keys that can write are refused at connect time.
