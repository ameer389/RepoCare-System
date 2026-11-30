# Medtronic API Contract

> **SUPERSEDED (2026-11-30).** The reverse-engineered Medtronic CareLink integration was removed in Glucose
> Intelligence Phase 1 (see `docs/GLUCOSE_INTELLIGENCE_PHASE1.md`). None of the `/api/v1/devices/medtronic/...` routes below exist any more. This document is kept only as a
> historical record and is not an active contract. Glucose already stored with `source = MEDTRONIC` stays readable
> through the provider-agnostic health data read endpoints (`shared/api-contracts/google-health.md`).

## Implementation status

- Connect, status, and disconnect: `IMPLEMENTED` (Milestone 2).
- Completing an authorization: implemented in the service. Over HTTP it is available only through the local-demo route
  `POST .../connect/complete`, which is off by default. The server-side emulator capture (Milestone 6, local demo
  only) is behind `REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_ENABLED`, which also defaults to `false`.
- Manual sync into `healthSamples`, latest reading, and history with statistics: `IMPLEMENTED` (Milestone 3).
- Server-owned background sync: `IMPLEMENTED` (Milestone 4). It is behind `REPOCARE_MEDTRONIC_SCHEDULER_ENABLED`, which
  defaults to `false`.
- Account binding (`X-RepoCare-Expected-Uid`) on every route: `IMPLEMENTED` (Milestone 6).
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

## Account binding (`X-RepoCare-Expected-Uid`) — required

Every Medtronic request, read or write, must also carry:

```text
X-RepoCare-Expected-Uid: <uid of the account the user's action started for>
```

The client captures this uid when the action starts, not when the request is sent. The backend compares it with the uid
of the **verified** Firebase principal before the controller runs, so a rejected request gets no body binding, no
service call, no bridge or CareLink call, and no Firestore read or write:

- Missing, empty, longer than 128 characters, or containing whitespace, control or non-ASCII characters → `400
  EXPECTED_UID_REQUIRED`.
- Different from the token's uid → `409 ACCOUNT_MISMATCH`. The request was started for another account; the user
  switched accounts while it was in flight. Nothing was done. Neither uid is logged or returned.

The header is **not** authorization. It can only make a request fail; every operation still acts on the token's uid. A
client claiming another uid gets `409`, never that account's data.

The app also enforces this before sending: it refuses any Medtronic request whose attached token's `sub`/`user_id` is
not the expected uid. A request meant for account A therefore cannot run against account B, even with B's valid token.

The check covers every Medtronic route: connect, `connect/complete`, disconnect, sync, status, latest and history.
Server-side OAuth completion (emulator capture) has no HTTP request. It is bound instead to the uid stored with the
single-use OAuth state.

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
{ "status": "CONNECTED", "statusReason": null, "connectedAt": "...", "disconnectedAt": null, "lastSyncAt": null, "lastSyncResult": null, "automaticSync": true }
```

`status` is one of `NOT_CONNECTED`, `CONNECTED`, `NEEDS_REAUTH` or `DISCONNECTED`. The response never contains tokens or
the CareLink username.

`automaticSync` (Milestone 6) is `true` when this backend runs the background scheduler
(`REPOCARE_MEDTRONIC_SCHEDULER_ENABLED`). Connected accounts are then synced about every 5 minutes, and a new
connection is synced on the next scheduler tick (within about a minute). When it is `false`, stored readings change only
when the user requests a manual sync. It is reported in every state, including `NOT_CONNECTED`.

`lastSyncAt` is when the last successful sync started. `lastSyncResult` is `SUCCESS`, `NO_NEW_DATA`, `NO_DATA`,
`UPSTREAM_STALE` or `FAILED_<code>`. Both are written together, only when a sync has finished and after its readings are
stored, never when it starts. A `CONNECTED` account with `lastSyncResult: null` has not finished its first sync yet.
A reconnect keeps the previous `lastSyncAt` and `lastSyncResult`.

Reading times come from the pump's clock, converted to UTC. The conversion removes the time zone but keeps the pump's
own clock drift (up to a few minutes), so a reading can be stamped slightly after `lastSyncAt` or even after the current
time. Clients should treat a small future time as "just now", not as an error.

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
| 400 | `EXPECTED_UID_REQUIRED` | `X-RepoCare-Expected-Uid` is missing or malformed. Nothing was done. |
| 401 | — | The Firebase token is missing or invalid. |
| 409 | `ACCOUNT_MISMATCH` | `X-RepoCare-Expected-Uid` differs from the token's uid (account switched in flight). Nothing was done. |
| 409 | `NOT_CONNECTED` / `NEEDS_REAUTH` / `SESSION_UNREADABLE` | Reconnect is required. |
| 422 | field errors | Validation failed. This includes a `password` field being sent, or an unsupported `period`. |
| 429 | — | A manual or scheduled sync started within the minimum interval. See `Retry-After`. |
| 409 | `SYNC_IN_PROGRESS` | Another sync for this user holds the lease. It may be a background run. |
| 409 | `SYNC_SUPERSEDED` | The connection changed (disconnect, reconnect, or the lease was taken over) during the sync. Nothing was stored; try again. |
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

# Background synchronization (backend only)

The Spring Boot backend syncs every `CONNECTED` user about every 5 minutes, **whether or not any app is open**. Flutter
and the bridge never schedule anything.

- **Flags:** the scheduler runs only when both `REPOCARE_MEDTRONIC_ENABLED=true` and
  `REPOCARE_MEDTRONIC_SCHEDULER_ENABLED=true` are set.
- **Settings and defaults:**

  | Variable | Default |
  |---|---|
  | `…_SCHEDULER_TICK_INTERVAL` | `60s` |
  | `…_SCHEDULER_SYNC_INTERVAL` | `5m` (±10% jitter) |
  | `…_SCHEDULER_BATCH_SIZE` | `25` |
  | `…_SCHEDULER_CONCURRENCY` | `4` |
  | `…_SCHEDULER_LEASE_DURATION` | `3m` |
  | `…_SCHEDULER_MAX_BACKOFF` | `60m` |
  | `…_SCHEDULER_RUN_BUDGET` | `4m` |

  Unsafe values are refused at startup, for example a lease shorter than the bridge read timeout plus 30 s.
- **Picking users:** each tick runs one query for due users: `provider == MEDTRONIC`, `status == CONNECTED`,
  `nextSyncAt <= now`, ordered by `nextSyncAt`, limited to the batch size, and returning `uid` only.
  - **This needs a Firestore composite index** on `providerConnections`: `provider` ASC, `status` ASC, `nextSyncAt` ASC.
    It is created in the console, like the other indexes. Without it the tick logs `QUERY_FAILED` and syncs nobody.
- **Per-user lease.** Manual and scheduled syncs share one lease, so they never run together for the same user, even
  across several backend instances.
  - It is acquired in a Firestore transaction that, in one step, checks the user is `CONNECTED` with a session, checks
    no other unexpired lease exists, enforces the 60 s gap since the last attempt, and issues a strictly increasing
    **fencing token**.
  - No transaction is held open during the CareLink call.
  - Before writing, the lease is renewed. This extends it and lets a lost lease stop early, but it is **not** the
    guarantee on its own.
  - **Each glucose bucket merge re-checks the lease inside its own Firestore transaction.** That transaction reads
    `providerConnections/{uid}_MEDTRONIC` and commits only if the same owner still holds the same token, the lease is
    unexpired, and the connection is `CONNECTED` with a session.
    - Firestore tracks that read, so a concurrent disconnect, reconnect, reauth or lease takeover forces a retry, and
      the retry rejects.
    - A stale worker therefore cannot write readings, even when it loses the lease after its renew.
  - The outcome is then recorded and the lease released in one transaction, only by the same owner with the same
    token. A stale worker writes no outcome either.
  - **Session rotation is fenced by the session, not by the lease.** A refreshed CareLink session is saved with
    compare-and-set before readings, as in M2:
    - it commits only while the stored session is still exactly the one the worker used, and the connection is still
      `CONNECTED`;
    - so it can never overwrite a newer session or bring back a disconnected connection;
    - it *is* kept when nothing newer exists, even after the worker's lease expired, because CareLink has already
      rotated the refresh token, and discarding the new one could force the user to reauthenticate.
- **Backoff.** After a success the next sync is one interval later. After a failure the delay is the interval × 2ⁿ⁻¹,
  capped at the maximum, with jitter:
  - rate limiting (`429`) waits twice as long;
  - permanent errors (bridge rejected our secret or request, unreadable session) wait the maximum straight away;
  - CareLink's reauth signal sets `NEEDS_REAUTH`, which stops scheduling until the user reconnects. There is no retry
    loop.

  Connecting or reconnecting makes the user due immediately and resets backoff. All this state is stored in Firestore
  (`nextSyncAt`, `syncFailureCount`, `lastSyncAttemptAt`, `syncLease`, `syncLeaseSequence`), so a restart resumes where
  it stopped.
- **Hosting limitation.** Background sync runs only while the backend process runs. A host that sleeps or stops, such
  as a Render free instance that spins down when idle, does not sync until it is woken. The bridge must be running too.

# Onboarding (local emulator demo only)

CareLink redirects to `com.medtronic.carepartner:/sso`, a scheme only Medtronic's own app can receive. The only proven
way to capture it is the Chrome DevTools Protocol (CDP) in an **Android Emulator running on the same machine as the
backend and bridge**.

Flow, with `REPOCARE_MEDTRONIC_ENABLED=true` and `REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_ENABLED=true`:

1. The RepoCare app (running in the emulator) calls `POST /connect` with the username only.
2. The backend starts the authorization as usual (state and PKCE verifier stay in the backend) and starts watching the
   emulator's Chrome for that user and that state: `adb forward tcp:<port> localabstract:chrome_devtools_remote`
   (loopback only), then CDP on `ws://127.0.0.1:<port>/devtools/page/*`.
3. The app opens the returned sign-in page in a Chrome Custom Tab (the real browser, inside RepoCare's own task; never
   an embedded WebView, and the external browser when Custom Tabs are unavailable). The user signs in on Medtronic's
   page (password, CAPTCHA and MFA are handled by Medtronic; nothing is typed, read or automated by RepoCare).
4. The redirect is read from `Network.responseReceivedExtraInfo` (`location` of the 3xx), with
   `Network.requestWillBeSent`/`responseReceived` as fallbacks. Only a redirect whose `state` equals this flow's state is
   accepted. The backend then calls `completeAuthorization(uid, state, code)` in-process, which checks that the state
   belongs to this uid, is unexpired and unused, and exchanges the code with the PKCE verifier. The code never crosses an
   HTTP request and is never logged, stored or returned.
5. Return to the app. While the page is open, the app checks `GET /status` (status only) every 2 s. As soon as it
   reports `CONNECTED` with a `connectedAt` different from before the sign-in (so an old connection never counts), the
   app shows the connected screen and brings itself to the front once, closing the Custom Tab it opened. It never
   returns before the backend confirms, never reopens the browser, and stops watching when the user comes back on their
   own, when the signed-in account changes, or when the sign-in expires (then: "not completed, nothing changed").
   Failed, cancelled, superseded or another account's attempts never produce `CONNECTED` for this account, so they
   never trigger a return. If Android refuses the return (background launch limits), the user closes the Medtronic
   page and lands on the same screen.

A new `/connect` replaces the user's pending watch. A watch ends on completion, on state expiry
(`REPOCARE_MEDTRONIC_STATE_TTL`) or on shutdown. An `error` redirect (sign-in cancelled or denied) ends it without
connecting.

Settings (all `REPOCARE_MEDTRONIC_EMULATOR_CAPTURE_*`): `ENABLED` (default `false`), `ADB_PATH` (`adb`), `ADB_SERIAL`
(empty = the only device), `CDP_PORT` (`9222`), `OPEN_IN_EMULATOR` (`false`; set `true` only when the app does not run
in the emulator, so the backend opens the page itself), `CHROME_PACKAGE` (`com.android.chrome`).

Limitations:

- **Demo only.** It needs adb access to an emulator on the backend's machine. It cannot work on a cloud host (such as
  Render) or with physical phones; never enable it on a shared deployment.
- One emulator means one person signing in at a time. Concurrent flows are separated by state, but they share one
  Chrome.
- Automatic return works where completion works, so today only in this emulator demo. **Verified with a real
  CareLink sign-in on the Android 13 emulator:** the sign-in opened as a Chrome Custom Tab inside RepoCare's task, the
  backend completed the connection, RepoCare came back to the Medtronic screen about 2 s later with no user action,
  and the Custom Tab was dismissed (removed from the task, not just hidden). The manual fallback (closing the tab with
  ✕ or Back) returns to the same screen; verified with a synthetic redirect.
- **Android 14 and later are not verified yet.** Their background activity limits may refuse the automatic return;
  the manual close still works.
- **Real-device CareLink onboarding remains unsupported:** the redirect capture is emulator-only, so on a physical
  phone the sign-in cannot complete and there is nothing to return from.
- The app needs the `android.support.customtabs.action.CustomTabsService` query in its manifest (Android 11+ package
  visibility); without it, it falls back to the external browser, which the return cannot close.
- On a physical phone with Medtronic's own app installed, Chrome may hand the redirect to that app instead. RepoCare
  never registers Medtronic's scheme.
- Fast redirects: besides polling for tabs, the backend holds a browser-level DevTools session with
  `Target.setAutoAttach` (`waitForDebuggerOnStart`), so Chrome pauses each new tab until its network is observed. A tab
  that redirects the moment it opens (for example a silent CareLink sign-in from an existing Chrome session) is
  captured too. Verified on the emulator with a synthetic redirect only; not yet with real CareLink.
