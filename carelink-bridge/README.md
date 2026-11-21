# RepoCare CareLink Bridge

This is an internal Node.js/TypeScript service that talks to Medtronic CareLink for RepoCare. It is called **only** by the
Spring Boot backend. It is never called by Flutter and is never exposed publicly.

```text
Flutter → Spring Boot → CareLink Bridge → Medtronic CareLink
```

**It is stateless.** It does not use a database, does not write files, does not depend on Firebase or Firestore, and does
not keep anything between requests. Spring sends the session and CareLink username with each call, and the bridge returns
readings plus any refreshed session.

The internal API contract is in [`shared/api-contracts/carelink-bridge.md`](../shared/api-contracts/carelink-bridge.md).

## Status

Milestone 1 of 8 (bridge only). It is not deployed. The Spring caller is Milestone 2. Emulator onboarding is Milestone 7.

## Provenance

The CareLink protocol code is reused from the verified standalone **RepoCare-Medtronic**
(`feature/medtronic-standalone` @ `472a4f2b`). That code was verified against a real account: emulator login, code
exchange, and 288 readings matching the official app.

| Bridge file | Origin |
|---|---|
| `src/vendor/**` | Vendored MIT client (`NovaLux12/carelink-bridge` @ `ca5e381`). See [`src/vendor/NOTICE.md`](src/vendor/NOTICE.md) and [`src/vendor/LICENSE`](src/vendor/LICENSE) |
| `src/carelink/oauth.ts` | Standalone `carelink-oauth.ts`. PKCE and state generation were removed because Spring owns them. Timeouts and classified errors were added |
| `src/carelink/mapper.ts` | Standalone `carelink-mapper.ts` (unchanged logic) |
| `src/carelink/errors.ts` | Standalone `errors.ts`, plus `AUTH_CODE_REJECTED`, timeout and payload classification |
| `src/carelink/token-persistence.ts` | Standalone contract (unchanged) |
| `src/carelink/service.ts` | Standalone `carelink-client.ts` adapter, with the session passed in per call instead of loaded from a store |
| `src/carelink/request-scoped-persistence.ts`, `src/api/*`, `src/config/*`, `src/server.ts` | New for the bridge |

The following were deliberately **not** copied: the dashboard, SQLite, the file session store, the Firebase verifier and
auth middleware, the `/api/me/*` routes, the sync worker and scheduler, the onboarding service and transaction store, the
puppeteer/Windows Chrome transport, and the CLI login.

## Requirements

- Node.js **22+** (`node --version`)
- npm 10+

## Local startup (Windows, PowerShell)

```powershell
cd carelink-bridge
npm ci
npm run build

# Generate a random 48-byte secret for this shell session only (never commit it)
$env:CARELINK_BRIDGE_SECRET = [Convert]::ToBase64String((1..48 | ForEach-Object { Get-Random -Maximum 256 }))
# Optional overrides
$env:CARELINK_BRIDGE_PORT = "4100"
$env:CARELINK_COUNTRY_CODE = "sa"

npm start
```

You should see one JSON log line: `{"event":"listening","host":"127.0.0.1","port":4100}`. Check it with:

```powershell
Invoke-RestMethod http://127.0.0.1:4100/healthz
```

Git Bash equivalent:

```bash
export CARELINK_BRIDGE_SECRET="$(node -e "console.log(require('crypto').randomBytes(48).toString('base64url'))")"
npm start
```

The backend must use the same secret in `REPOCARE_MEDTRONIC_BRIDGE_TOKEN` and set `REPOCARE_MEDTRONIC_BRIDGE_URL`
(Milestone 2).

## Tests

```powershell
npm test      # builds, then runs all suites with node:test
```

The tests are fully offline. A mock axios adapter replaces the network, and any request it does not recognise fails the
test. No real account, token, username or glucose value is used. All fixtures are synthetic.

| Suite | Covers |
|---|---|
| `tests/security.test.ts` | Fail-closed config, shared secret (missing/wrong/constant-time/checked before parsing), malformed JSON, content type, size limits, routes and methods, strict schemas, safe errors, no sensitive output |
| `tests/carelink.test.ts` | Authorize URL and PKCE forwarding, code exchange, refresh, refreshed session returned (also on failure), username handling, timestamps across time zones, trends, gaps, mmol/L, stale/empty/malformed payloads, stable IDs, concurrent users |
| `tests/units.test.ts` | Redirect parsing, request-scoped persistence, error classification, mapper, token-URL allow-list, static boundary checks (no Firebase/Firestore/fs/DB; license present) |

## Environment variables

Names and defaults only. Never commit values. See [`.env.example`](.env.example).

| Variable | Default | Purpose |
|---|---|---|
| `CARELINK_BRIDGE_SECRET` | — (**required**, ≥ 32 chars) | Shared secret expected in `X-Bridge-Token` |
| `CARELINK_BRIDGE_HOST` | `127.0.0.1` | Bind address |
| `CARELINK_BRIDGE_PORT` | `4100` | Port |
| `CARELINK_BRIDGE_ALLOW_NON_LOOPBACK` | `false` | Must be `true` to bind to anything other than loopback |
| `CARELINK_BRIDGE_MAX_BODY_BYTES` | `32768` | Request body cap (1 KiB–1 MiB) |
| `CARELINK_BRIDGE_UPSTREAM_DEADLINE_MS` | `90000` | Upper time limit for one CareLink operation |
| `CARELINK_REGION` | `EU` | Default region (`EU`/`US`) |
| `CARELINK_COUNTRY_CODE` | `sa` | Default country (ISO alpha-2, lowercase) |
| `CARELINK_LANG` | `en` | Default language |
| `CARELINK_SGV_LIMIT` | `288` | Default number of readings returned (1–288; 288 = 24 h) |
| `CARELINK_TOKEN_HOST_SUFFIXES` | `minimed.eu,minimed.com` | Hosts a session's `token_url` may point at |

The bridge reads only the process environment. It does not load `.env` files itself. You can use your shell, or later a
process manager.

## Security posture

- **Loopback by default.** It refuses to start on a non-loopback address without explicit opt-in.
- **Loopback HTTP is only a local-development boundary.** A private-network deployment would need TLS or mTLS and network
  isolation as well as the shared secret. That is not provided here.
- **Shared-secret authentication** using constant-time comparison. The secret is checked before the body is read.
  Firebase tokens are not accepted.
- **Strict schemas.** Unknown fields are rejected. `password` is always refused. PKCE challenge and verifier formats
  follow RFC 7636. `token_url` must be `https` on an allow-listed CareLink host, so the bridge cannot be used to send a
  refresh token to another host.
- **Bounded behaviour.** Body size cap, per-call upstream timeouts, an overall deadline, bounded retries, no redirect
  following on OAuth calls, and socket and header timeouts.
- **No sensitive logging.** The request logger can only record route name, method, status, duration and error code.
  The vendored verbose logger, which can print patient IDs, is always off. A test runs complete flows and checks that no
  token, code, verifier, challenge, state, URL or username appears in any output.
- **No password login.** The vendored client receives an empty password, so it can only refresh tokens. It can never use
  up one of the account's limited CareLink login attempts.
- **Safe errors.** Responses contain only classified codes and fixed messages. Upstream bodies, messages and stack traces
  are never returned.
- **Failed requests change nothing.** The bridge has no persistent data to change. If a refresh succeeded before a
  failure, the refreshed session is still returned so Spring can save it.

## Android Emulator onboarding (Milestone 7, not implemented here)

The proven onboarding method is RepoCare-Medtronic `src/integrations/medtronic/emulator-onboarding-transport.ts`. It opens
the authorize URL in the emulator's Chrome and captures the `com.medtronic.carepartner:/sso?code=…&state=…` redirect over
Chrome DevTools Protocol.

**Its dependencies:**

- `adb` on the host (`node:child_process` `execFile`). It runs `adb forward tcp:<port> localabstract:chrome_devtools_remote`,
  which binds to 127.0.0.1 only, and `adb shell am start -a android.intent.action.VIEW -d '<url>' com.android.chrome`.
- Node 22's global `WebSocket` and `fetch` for raw CDP against `http://127.0.0.1:<port>/json`. It does not use puppeteer,
  because puppeteer cannot handshake with Chrome 109 on Android.
- `parseRedirect` and `CARELINK_REDIRECT_SCHEME`, which are kept in `src/carelink/oauth.ts` and unit-tested.
- The interface in `onboarding-transport.ts` (`authorize` / `cancel`, timeout and cancel errors).
- Configuration: `ADB_PATH`, `EMULATOR_CDP_PORT`, `EMULATOR_CHROME_PACKAGE`.

**How it fits this API (planned):**

1. Spring generates `state` and the verifier/challenge, stores them in `oauthStates`, and calls `/carelink/authorize-url`.
2. A new, feature-flagged, loopback-only bridge endpoint (for example `POST /carelink/emulator/capture` with
   `{authorizeUrl, timeoutMs}`) opens the URL in the emulator. It waits for a redirect whose `state` matches the URL's
   `state`, and returns `{code, state}`. It does not exchange the code or keep it.
3. Spring checks `state` against `oauthStates` (single use, bound to the user), then calls `/carelink/exchange` with its
   stored verifier.

The capture adapter must be **opt-in**, must never type or read a password, and must never interfere with CAPTCHA or MFA.
It only works when the emulator, bridge and backend run on the same machine. It does **not** support arbitrary physical
phones.

## Remaining risks

- The CareLink protocol is reverse-engineered. The discovery pin (`android/3.6`) and endpoint shapes can change without
  notice.
- If the bridge deadline expires after CareLink has rotated the refresh token, that new token is lost. Spring's read
  timeout must be longer than the bridge deadline (see the contract).
- `transform` returns no readings for data older than 20 minutes. This is reported as `upstreamStale`.
- The vendored last-alarm module writes a `console.warn` line containing an alarm code and its timestamp for "delivery
  stopped" alarms. These are device events, not identifiers or tokens. The behaviour is kept from upstream for safety.
