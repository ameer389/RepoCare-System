# CareLink Bridge — Internal API Contract

> **SUPERSEDED (2026-11-30).** The reverse-engineered Medtronic CareLink integration was removed in Glucose
> Intelligence Phase 1 (see `docs/GLUCOSE_INTELLIGENCE_PHASE1.md`). The `carelink-bridge/` service and its backend caller were deleted. This document is kept only as a
> historical record and is not an active contract. Glucose already stored with `source = MEDTRONIC` stays readable
> through the provider-agnostic health data read endpoints (`shared/api-contracts/google-health.md`).

## Implementation status

- `POST /carelink/authorize-url`, `/exchange`, `/sync`, `/refresh`, `GET /healthz`: `IMPLEMENTED` (Milestone 1, `carelink-bridge/`).
- Spring Boot caller (`backend/.../sensor/medtronic/`): `NOT STARTED` (Milestone 2).
- Emulator onboarding adapter: `NOT STARTED` (Milestone 7).

## Overview

The CareLink Bridge is an **internal** Node.js service. Its **only** caller is the RepoCare Spring Boot backend. Flutter
never calls it, and no user-facing route exists.

```text
Flutter → Spring Boot (/api/v1/devices/medtronic/*, Firebase auth) → CareLink Bridge (this contract) → Medtronic CareLink
```

The bridge is **stateless**. It does not store sessions, usernames, readings, OAuth state or PKCE verifiers. Spring sends
what each call needs and persists whatever comes back.

| Owned by Spring Boot | Owned by the bridge |
|---|---|
| Firebase identity / `uid` | CareLink protocol |
| OAuth `state` + PKCE verifier/challenge: generation, storage, single-use validation | Authorize-URL construction from the caller's `state` + `challenge` |
| The encrypted CareLink session at rest (`providerConnections/{uid}_MEDTRONIC`) | Code exchange with the caller's `verifier` |
| The CareLink username | Token refresh |
| Firestore `healthSamples` writes, merge, checkpoints | Glucose retrieval and normalization |
| Background sync, lease, connection status | Error classification |

---

# Authentication

Every `/carelink/*` request must include:

```text
X-Bridge-Token: <shared secret>
Content-Type: application/json
```

- Bridge env `CARELINK_BRIDGE_SECRET` = backend env `REPOCARE_MEDTRONIC_BRIDGE_TOKEN` (32+ characters, never committed).
- The bridge compares secrets in constant time and checks them **before** reading the body.
- Firebase ID tokens are **not** accepted. Never forward the user's `Authorization` header.

Base URL: backend env `REPOCARE_MEDTRONIC_BRIDGE_URL` (local default `http://127.0.0.1:4100`).

---

# Common response rules

- Every response is JSON with `Cache-Control: no-store`.
- Success is HTTP `200`. The body has no envelope (this is an internal API, not the public `{success, data}` format).
- The bridge does not log request or response bodies. Spring must not log them either.

## Error body

```json
{
  "error": {
    "code": "CARELINK_REAUTH_REQUIRED",
    "message": "CareLink sign-in is no longer valid; reconnect Medtronic",
    "retryable": false,
    "requiresReauth": true
  },
  "sessionRefreshed": false,
  "session": null
}
```

`retryable`, `requiresReauth`, `sessionRefreshed` and `session` appear only on CareLink errors (`502`/`500`). Bridge-level
errors (`4xx`) carry only `code`, `message` and (for validation) `issues`.

> **Important:** a CareLink error can still include a non-null `session` (`sessionRefreshed: true`). This happens when the
> token refresh worked but the data call then failed. CareLink may rotate refresh tokens, so **Spring must persist that
> session even though the call failed.** Otherwise the stored refresh token can become invalid.

## Bridge-level errors

| HTTP | `code` | Meaning |
|---|---|---|
| 400 | `BRIDGE_MALFORMED_JSON` | Body is not valid JSON |
| 400 | `BRIDGE_INVALID_REQUEST` | Schema violation; `issues[]` names the fields only (never their values) |
| 401 | `BRIDGE_UNAUTHORIZED` | `X-Bridge-Token` missing or wrong |
| 404 | `BRIDGE_NOT_FOUND` | Unknown path |
| 405 | `BRIDGE_METHOD_NOT_ALLOWED` | Anything except `POST` on `/carelink/*` |
| 413 | `BRIDGE_PAYLOAD_TOO_LARGE` | Body larger than `CARELINK_BRIDGE_MAX_BODY_BYTES` (default 32 KiB) |
| 415 | `BRIDGE_UNSUPPORTED_MEDIA_TYPE` | `Content-Type` is not `application/json` |
| 500 | `BRIDGE_INTERNAL_ERROR` | Unexpected bridge fault |

## CareLink errors (HTTP 502, or 500 for `CARELINK_INTERNAL_ERROR`)

| `code` | `retryable` | `requiresReauth` | What Spring should do |
|---|---|---|---|
| `CARELINK_REAUTH_REQUIRED` | false | true | Set `NEEDS_REAUTH`. Do **not** retry. Keep the history. |
| `CARELINK_SESSION_MISSING` | false | true | Same as above. The bridge does not emit this today; it is reserved. |
| `CARELINK_AUTH_CODE_REJECTED` | false | false | Exchange only. The code expired, was reused, or the verifier did not match. The user must sign in again. The existing connection is unchanged. |
| `CARELINK_RATE_LIMITED` | true | false | Back off for longer (about 2×). |
| `CARELINK_TEMPORARY_ERROR` | true | false | Retry with backoff. |
| `CARELINK_NETWORK_ERROR` | true | false | Retry with backoff. Also returned when the bridge's upstream deadline expires. |
| `CARELINK_BAD_RESPONSE` | true | false | Retry with backoff. If it keeps happening, the protocol may have changed. |
| `CARELINK_INTERNAL_ERROR` | true | false | Retry with backoff. |

Reauth is detected conservatively. Only `401`/`403` or an OAuth `invalid_grant`/`invalid_client` counts. A plain `400` is
not treated as reauth, because CareLink login attempts are limited.

---

# Shared object: `session`

This is the **complete** CareLink session. Spring must encrypt and store the whole object. Every field is required for a
refresh.

```json
{
  "access_token": "<JWT>",
  "refresh_token": "<opaque>",
  "client_id": "<string>",
  "token_url": "https://carelink-login.minimed.eu/oauth/token",
  "scope": "<string, optional>",
  "audience": "<string, optional>"
}
```

Validation:

- `access_token`, `refresh_token`: required, non-empty, at most 16 KiB each.
- `client_id`: required, at most 256 characters.
- `token_url`: required, must use `https`, and its host must equal or end with one of `CARELINK_TOKEN_HOST_SUFFIXES`
  (default `minimed.eu,minimed.com`). URLs containing credentials are rejected. This stops the bridge from posting a
  refresh token to an arbitrary host.
- No other keys are allowed.

# Shared object: `reading`

```json
{
  "source": "medtronic_carelink",
  "sgv": 120,
  "direction": "SingleUp",
  "recordedAt": "2026-11-21T09:55:00.000Z",
  "sourceRecordId": "sg-1795168500000"
}
```

| Field | Notes |
|---|---|
| `source` | Always `medtronic_carelink`. Spring maps it to Firestore `source = MEDTRONIC`. |
| `sgv` | Whole mg/dL. mmol/L payloads are converted. Sensor gaps (`sg = 0`) are dropped. |
| `direction` | Present only on the newest reading: `TripleUp`, `DoubleUp`, `SingleUp`, `Flat`, `SingleDown`, `DoubleDown`, `TripleDown`. Otherwise `null`. It is never inferred. |
| `recordedAt` | UTC ISO-8601. Converted from pump-local time using the pump/server clock offset, rounded to 15 minutes. |
| `sourceRecordId` | `sg-<epoch ms of recordedAt>`. Stable across syncs, so Spring can use it (or `recordedAt`) as the merge key. |

Readings are sorted **newest first**.

---

# Endpoints

## POST /carelink/authorize-url

Builds the Medtronic login URL from **Spring's** PKCE challenge and OAuth state. The bridge does not generate or remember
either value.

Request:

```json
{ "challenge": "<base64url S256, exactly 43 chars>", "state": "<[A-Za-z0-9_-], 22–256 chars>", "region": "EU" }
```

`region` is optional (`EU` | `US`, default `CARELINK_REGION`).

Response `200`:

```json
{ "authorizeUrl": "https://carelink-login.minimed.eu/authorize?client_id=…&code_challenge=…&code_challenge_method=S256&state=…", "redirectScheme": "com.medtronic.carepartner" }
```

- The URL contains `state`. Do not log it.
- The redirect target is Medtronic's native scheme (`com.medtronic.carepartner:/sso`). An ordinary browser or WebView
  cannot receive it. Capturing it requires the co-located emulator Chrome/CDP adapter (Milestone 7). See
  "Onboarding limitation" below.

## POST /carelink/exchange

Exchanges an authorization code for the complete session, using **Spring's** stored verifier. Spring must first validate
and consume the `state` (single use, bound to the user, unexpired). The bridge does not check `state`.

Request:

```json
{ "code": "<visible ASCII, 1–2048 chars>", "verifier": "<RFC 7636, 43–128 chars>", "region": "EU" }
```

Response `200`:

```json
{ "session": { "access_token": "…", "refresh_token": "…", "client_id": "…", "token_url": "…", "scope": "…", "audience": "…" } }
```

Codes are valid for about 60 seconds. Call this endpoint immediately after capturing the code.

## POST /carelink/sync

Fetches recent glucose with an existing session. If the access token has expired, or CareLink rejects it early with
`401`/`403`, the bridge refreshes it first. **The bridge never attempts a password login.**

Request:

```json
{
  "username": "<CareLink username, 1–254 chars, no control characters or surrounding spaces>",
  "session": { "…": "complete session" },
  "region": "EU",
  "countryCode": "sa",
  "lang": "en",
  "sgvLimit": 288
}
```

`username` and `session` are required. CareLink requires the username in every data request. If `/users/me` reports a
username, CareLink's own value is used instead (verified behaviour). The optional fields default to
`CARELINK_REGION` / `CARELINK_COUNTRY_CODE` / `CARELINK_LANG` / `CARELINK_SGV_LIMIT`. `sgvLimit` is an integer from 1 to 288.

Response `200`:

```json
{
  "readings": [ { "…": "reading" } ],
  "readingCount": 1,
  "session": null,
  "sessionRefreshed": false,
  "deviceFamily": "NGP_BLE",
  "sensorState": "NO_ERROR_MESSAGE",
  "lastDeviceUpdateAt": "2026-11-21T09:59:00.000Z",
  "upstreamStale": false,
  "fetchedAt": "2026-11-21T10:00:01.234Z"
}
```

- `sessionRefreshed: true` means `session` holds the new complete session. **Persist it (encrypted) before writing
  readings.** When `false`, `session` is `null` and the stored session is still current.
- `upstreamStale: true` means CareLink's data is older than 20 minutes. `readings` is then empty. Do **not** present that
  as "fresh, no data".
- An empty `readings` with `upstreamStale: false` is a valid result. It must never delete stored history.
- `deviceFamily` and `sensorState` are for diagnostics only.

## POST /carelink/refresh

Refreshes the session unconditionally. `/sync` already refreshes when needed, so this endpoint is optional. It is useful
for proactive refresh or a "test connection" check.

Request: `{ "session": { "…": "complete session" } }`

Response `200`: `{ "session": { "…": "updated complete session" } }`. If CareLink does not send a new `refresh_token`, the
old one is kept. `client_id`, `token_url`, `scope` and `audience` are preserved.

## GET /healthz

No authentication. It returns only `{"status":"ok"}`. Use it for liveness checks.

---

# Timeouts and limits

| Limit | Value |
|---|---|
| Each CareLink HTTP call | 15 s, no redirects followed (refresh, discovery, exchange); the vendored data client uses 15 s and its own retry policy |
| Retries inside one `/sync` | At most 3 attempts. Status-aware: 401/403 forces a refresh; 429 honours `Retry-After` (capped at 30 s); 5xx and transport errors use jittered backoff; other 4xx fail fast |
| Bridge upstream deadline | `CARELINK_BRIDGE_UPSTREAM_DEADLINE_MS` (default 90 s). After it, the bridge returns `CARELINK_NETWORK_ERROR` and includes any session it has already refreshed |
| Request body | `CARELINK_BRIDGE_MAX_BODY_BYTES` (default 32 KiB) |
| **Spring client read timeout** | **Must be longer than the bridge deadline** (recommended ≥ 100 s), so Spring does not give up before the bridge can return a refreshed session |

---

# Transport security

- The bridge listens on `127.0.0.1` by default. It refuses to start on any other address unless
  `CARELINK_BRIDGE_ALLOW_NON_LOOPBACK=true` is set.
- **Loopback HTTP is a local-development boundary only.** If the bridge is ever deployed on a private network, that
  deployment must add encrypted transport (TLS or mTLS) and network-level isolation as well as the shared secret. That is
  not part of Milestone 1.

---

# Onboarding limitation

The bridge can build the login URL and exchange a code. It **cannot** capture the code from a user's phone. The redirect
uses Medtronic's native scheme, and the only proven capture method is Chrome DevTools Protocol in an Android Emulator on
the same machine (RepoCare-Medtronic `emulator-onboarding-transport.ts`). That is a graduation-demo mechanism. It does not
support arbitrary physical phones. Milestone 7 adds it to the bridge as a separate, feature-flagged adapter that reuses
`parseRedirect` and `/exchange`.
