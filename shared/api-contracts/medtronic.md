# Medtronic API Contract

## Implementation status

- Connect, status, and disconnect: `IMPLEMENTED` (Milestone 2).
- Completing an authorization: implemented in the service. Over HTTP it is available only through the local-demo route
  `POST .../connect/complete`, which is off by default. The emulator capture that calls it server-side arrives in
  Milestone 6.
- Glucose storage (`healthSamples`): `NOT STARTED` (Milestone 3). Background sync: `NOT STARTED` (Milestone 4).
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

---

# Errors

| HTTP | `errors[0].message` | Meaning |
|---|---|---|
| 400 | `INVALID_STATE` | The state is unknown, expired, already used, or belongs to another user. Start `/connect` again. |
| 400 | `CODE_REJECTED` | CareLink refused the code: it expired after about 60 s, was already used, or failed the PKCE check. Start `/connect` again. |
| 401 | — | The Firebase token is missing or invalid. |
| 409 | `NOT_CONNECTED` / `NEEDS_REAUTH` / `SESSION_UNREADABLE` | Reconnect is required. |
| 422 | field errors | Validation failed. This includes a `password` field being sent. |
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

# Onboarding limitation

CareLink redirects to `com.medtronic.carepartner:/sso`. The only proven way to capture it is Chrome DevTools Protocol in
an Android Emulator running on the same machine as the backend and bridge (Milestone 6, demo only). Arbitrary physical
phones are not supported.
