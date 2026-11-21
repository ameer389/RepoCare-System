# Medtronic API Contract

## Implementation status

- Connect, status, and disconnect: `IMPLEMENTED` (Milestone 2).
- Completing an authorization: implemented in the service. Over HTTP it is available only through the local-demo route
  `POST .../connect/complete`, which is off by default. The emulator capture that calls it server-side arrives in
  Milestone 6.
- Manual sync into `healthSamples`, latest reading, and history with statistics: `IMPLEMENTED` (Milestone 3).
- Background sync: `NOT STARTED` (Milestone 4).
- Everything is behind `REPOCARE_MEDTRONIC_ENABLED` (default `false`). When it is off, none of these routes exist.
- Backend ↔ bridge contract: `shared/api-contracts/carelink-bridge.md`.

## Overview

RepoCare connects to a user's Medtronic CareLink account through the backend only. The backend talks to CareLink
through the internal CareLink Bridge. Flutter never receives CareLink tokens, PKCE verifiers or authorization codes, and
never gets the CareLink username back. **No password is ever requested or accepted.** The user signs in on Medtronic's
own page.

Medtronic data is not shared with the AI context or the Dashboard.

---

# Authentication

Every endpoint requires `Authorization: Bearer <Firebase ID Token>`. The uid always comes from the verified token. A
`uid` sent in a request body is ignored.

# Base Path

```text
/api/v1/devices/medtronic
```

---

# Endpoints

## POST /api/v1/devices/medtronic/connect

Starts a first connection or a reconnect. You can call it in any state. **The existing connection is not changed until
an authorization completes successfully.** An attempt that is abandoned, expires, is rejected or fails leaves the
previous session and status as they were.

Request:

```json
{ "careLinkUsername": "<1–254 chars, no control characters or surrounding spaces>", "region": "EU", "countryCode": "sa" }
```

`region` (`EU` | `US`) and `countryCode` (lowercase ISO alpha-2) are optional. A `password` field is refused with `422`.

Response `200` (`Cache-Control: no-store`):

```json
{
  "success": true,
  "message": "Medtronic authorization started.",
  "data": {
    "authorizationUrl": "https://carelink-login.minimed.eu/authorize?...&state=...",
    "redirectScheme": "com.medtronic.carepartner",
    "expiresAt": "2026-11-21T10:10:00Z"
  },
  "errors": null,
  "timestamp": "2026-11-21T10:00:00Z"
}
```

The login redirects to Medtronic's native scheme (`redirectScheme`). An ordinary phone browser cannot hand that
redirect back to RepoCare. See "Onboarding limitation" below.

## POST /api/v1/devices/medtronic/connect/complete — local demo only

This route exists only when **both** `REPOCARE_MEDTRONIC_ENABLED=true` and
`REPOCARE_MEDTRONIC_MANUAL_COMPLETION_ENABLED=true` are set. The second flag defaults to `false`. Keep it off in any
shared deployment.

Request: `{ "state": "<from the captured redirect>", "code": "<from the captured redirect>" }`. Both go in the body,
never the query string.

The `state` must have been issued by `/connect` **for the same uid**. It must be unexpired (10 minutes) and unused. Each
state is single-use. The code is exchanged with the PKCE verifier that only the backend holds.

Response `200`: the status object (below), normally with `CONNECTED`.

## GET /api/v1/devices/medtronic/status

Response `200`:

```json
{ "status": "CONNECTED", "statusReason": null, "connectedAt": "...", "disconnectedAt": null, "lastSyncAt": null, "lastSyncResult": null }
```

`status` is one of `NOT_CONNECTED`, `CONNECTED`, `NEEDS_REAUTH` or `DISCONNECTED`. The response never contains tokens or
the CareLink username.

## DELETE /api/v1/devices/medtronic/connection

Deletes the stored CareLink session and sets `DISCONNECTED`. **Stored glucose history is kept.** Calling it again is
harmless.

## POST /api/v1/devices/medtronic/sync

Fetches recent CareLink readings (about the last 24 h) and **merges** them into stored history. You can call it once
per `REPOCARE_MEDTRONIC_MANUAL_SYNC_MIN_INTERVAL` (default 60 s). Calls in between, including after a failed attempt,
get `429` with `Retry-After`. Requires `CONNECTED`; otherwise the response is `409`.

Response `200` (`Cache-Control: no-store`):

```json
{ "result": "SUCCESS", "received": 288, "accepted": 288, "rejected": 0, "added": 12, "updated": 0, "unchanged": 276,
  "staleSkipped": 0, "newestReadingAt": "2026-11-21T09:55:00Z", "syncedAt": "2026-11-21T10:00:00Z" }
```

`staleSkipped` counts readings this sync did not overwrite, because the stored value came from a sync that started
later. See "Ordering guarantee" below.

`result` is one of:

- `SUCCESS`: new or corrected readings were stored.
- `NO_NEW_DATA`: every reading was already stored, so nothing was written.
- `NO_DATA`: CareLink returned no usable reading.
- `UPSTREAM_STALE`: CareLink's data is older than 20 minutes.

`rejected` counts readings that failed validation. Rejected readings are dropped; they are never repaired.

## GET /api/v1/devices/medtronic/glucose/latest

Returns the newest stored reading from the last 7 days. It still works after disconnect, because history is kept.

```json
{ "source": "MEDTRONIC",
  "reading": { "recordedAt": "2026-11-21T09:55:00Z", "value": 120.0, "unit": "mg/dL", "direction": "Flat" },
  "stale": false, "ageMinutes": 5, "lastSyncAt": "2026-11-21T10:00:00Z" }
```

- `reading` is `null` when no reading exists. In that case `stale` is `true`.
- `stale` is `true` when the newest reading is older than 15 minutes.
- `direction` is CareLink's reported trend (`TripleUp`, `DoubleUp`, `SingleUp`, `FortyFiveUp`, `Flat`, `FortyFiveDown`,
  `SingleDown`, `DoubleDown`, `TripleDown`) **for exactly this reading**. Otherwise it is `null`; it is never inferred.

## GET /api/v1/devices/medtronic/glucose?period=3h|6h|12h|24h

The default period is `24h`. Any other value returns `422`.

```json
{ "source": "MEDTRONIC", "period": "3h", "from": "…", "to": "…", "unit": "mg/dL",
  "readings": [ { "recordedAt": "…", "value": 110.0, "unit": "mg/dL", "direction": null } ],
  "statistics": { "count": 36, "min": 95.0, "max": 160.0, "average": 121.4, "standardDeviation": 14.2,
                  "belowRangePercent": 0.0, "inRangePercent": 100.0, "aboveRangePercent": 0.0,
                  "rangeLowMgDl": 70, "rangeHighMgDl": 180, "coveragePercent": 100.0,
                  "first": { "…": "reading" }, "last": { "…": "reading" } } }
```

- `readings` are sorted ascending and contain only stored values. Nothing is interpolated, smoothed or filled.
- Statistics are computed from those stored readings only.
- Range percentages are percentages of readings, using the consensus target range of 70–180 mg/dL.
- `coveragePercent` compares the readings present with the 5-minute CGM cadence, capped at 100.
- With no readings, `count` is 0 and every statistic is `null`, except `coveragePercent`, which is `0.0`.

These read routes depend only on `REPOCARE_MEDTRONIC_ENABLED`. They work whatever the Google Health flag is set to.

---

# Errors

| HTTP | `errors[0].message` | Meaning |
|---|---|---|
| 400 | `INVALID_STATE` | The state is unknown, expired, already used, or belongs to another user. Start `/connect` again. |
| 400 | `CODE_REJECTED` | CareLink refused the code: it expired after about 60 s, was already used, or failed the PKCE check. Start `/connect` again. |
| 401 | — | The Firebase token is missing or invalid. |
| 409 | `NOT_CONNECTED` / `NEEDS_REAUTH` / `SESSION_UNREADABLE` | Reconnect is required. |
| 422 | field errors | Validation failed. This includes a `password` field being sent, or an unsupported `period`. |
| 429 | — | A manual sync was requested again within the minimum interval. See `Retry-After`. |
| 502 | — | CareLink or bridge failure. The message is safe to show. |
| 503 | — | The bridge is unreachable or timed out. Retry later. |

---

# Storage (backend only)

- `providerConnections/{uid}_MEDTRONIC`, field `encryptedSession`, holds one AES-256-GCM ciphertext. It contains the
  **complete** CareLink session (access and refresh tokens, `client_id`, `token_url`, `scope`, `audience`) together with
  the CareLink username, region and country. The keys are Medtronic's own (`REPOCARE_MEDTRONIC_TOKEN_KEYS` /
  `_ACTIVE_KEY_ID`) and are independent of Google Health's. The ciphertext is bound to the uid.
- `oauthStates/{sha256(state)}` stores the sealed PKCE verifier and the sealed onboarding context (username and region).
  It is single-use and expires after 10 minutes.
- A refreshed session is persisted with compare-and-set. A refresh that finishes after a disconnect or a newer reconnect
  is discarded.
- Only CareLink's explicit reauth signal sets `NEEDS_REAUTH`. Bridge outages, timeouts and bad requests never do.

## Glucose storage

- Readings are stored in **`healthSamples`**, the same collection and shape Google Health uses for `blood-glucose`:
  `source=MEDTRONIC`, `dataType=blood-glucose`, `unit=mg/dL`, `origin=WEARABLE`, in UTC day buckets.
  - The document ID is `{uid}_MEDTRONIC_blood-glucose_{yyyyMMdd00}`. Overflow parts use `_p2…` at 4,000 points; a day
    of 5-minute data is 288 points.
  - Provenance is `MEDTRONIC_CARELINK` / device family / `CGM`.
  - A bucket may carry `latestTrend {recordedAt, direction}`, which is CareLink's reported trend for that bucket's newest
    reading.
- **Merge, never replace.** Each bucket is updated in one Firestore transaction.
  - Stored points and incoming points are combined, one point per second.
  - Every stored point is kept, so a partial or overlapping CareLink window never deletes history. New timestamps are
    always added.
  - Aggregates (`min`, `max`, `avg`, `pointCount`) are recomputed. `sum` is `null`, because glucose is not additive.
  - Re-syncing the same window changes no reading. It only advances the bucket's `syncedAt`, at most one small write
    per touched bucket.
- **Ordering guarantee.** CareLink provides no revision metadata for a reading. Each sync therefore records when its
  CareLink fetch **started**, and each bucket remembers the newest such time it has seen.
  - When two values collide at the same second, the value from the fetch that started later wins, **whatever order
    the commits land in**. A slow or concurrent sync that fetched earlier can never overwrite a newer, corrected value.
  - The trend arrow follows the same rule. A stale fetch never replaces a trend a newer fetch reported for the same
    reading.
  - The time comes from the backend clock. If several backend instances' clocks disagree, events closer together than
    that skew may be misordered. There is a single instance today.
- **Window.** The CareLink window is at most 24 hours (`last24hours`, capped at 288 entries by the bridge), so one sync
  touches at most two UTC-day buckets. Wider windows are still stored correctly, one bucket per UTC day.
- **Validation.**
  - The source must be `medtronic_carelink`.
  - The value must be finite and within 20–600 mg/dL.
  - The timestamp must be present, no more than 10 minutes in the future, and no more than 30 days old.
  - Sub-second timestamps are truncated to the second.
- Other providers' documents are never read or written. The source is part of every document ID and every query.
- Medtronic readings are **not** written to `sensorReadings`, so they do not reach the Dashboard or AI.
- Sync checkpoints are kept on `providerConnections/{uid}_MEDTRONIC`: `metrics.blood-glucose` (availability,
  `syncedThrough`, `lastAttemptAt`, `lastSuccessAt`, `lastError`, `lastPointCount`), plus `lastSyncAt` and
  `lastSyncResult`.

# Onboarding limitation

CareLink redirects to `com.medtronic.carepartner:/sso`. The only proven way to capture it is Chrome DevTools Protocol in
an Android Emulator running on the same machine as the backend and bridge (Milestone 6, demo only). Arbitrary physical
phones are not supported.
