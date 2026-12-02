# Glucose Intelligence — Phase 3: Nightscout Integration

Status: implemented on `feature/glucose-intelligence`. Phase 4 (CareLink CSV import, shared source-aware history)
is described in [GLUCOSE_INTELLIGENCE_PHASE4.md](GLUCOSE_INTELLIGENCE_PHASE4.md).

## Validation status

| Validation | State |
| --- | --- |
| Automated backend tests (unit, security, HTTP boundary, lease/fencing) | **Completed** — full suite passes (§9.1) |
| Local Firestore emulator tests (persistence, concurrency, recovery, performance) | **Completed** — 10/10 pass (§9.1–9.4) |
| Flutter static analysis and widget/unit tests | **Completed** — no issues, all pass (§9.1) |
| Live Nightscout Pro site (real access key, real data) with the real backend code and the LOCAL emulator | **Completed** 2026-12-02 — passed twice (§9.6) |
| Production Firestore (indexes, real lock behaviour, latency) | **Pending** — never accessed; all storage tests used the local emulator |
| Render deployment (env vars, always-on scheduler, outbound HTTPS) | **Pending** — nothing deployed (see §11) |
| Physical phone (Android/iOS, connect flow end to end) | **Pending** — only Flutter tests were run |

The pending items must be done after deployment (checklist in §11, step 6) before the feature is considered
production-validated.

## In one paragraph (for the defense)

A user who already has a Nightscout site (a service that collects readings from a CGM or pump) enters its address
and a read-only access key in RepoCare's new Glucose Insights screen. The backend checks that the site is a trusted
Nightscout Pro site, that the key really is read-only, and only then stores the key, encrypted. It then copies the
available glucose readings and carbohydrate and insulin entries into RepoCare using the Phase 2 rules, and keeps them
up to date about every five minutes, whether or not the app is open, as long as the backend and Nightscout are
running. Every copy step is safe to repeat: nothing is duplicated, a corrected record replaces the old one, a record
deleted in Nightscout is kept as history but no longer counted, and a disconnect immediately stops any copy in
progress. RepoCare never asks for Medtronic, Dexcom or Nightscout administrator passwords.

## Scope

Built: Nightscout API client (read-only), SSRF-safe transport, encrypted credentials, connect/status/Sync Now/
disconnect/history/coverage endpoints, incremental and background synchronization, the Firestore timeout fix, the
Flutter Glucose Insights card, connection screen, connected screen and setup guide.

Not built: CareLink or Dexcom CSV import (Phase 4), analytics, patterns, meal intelligence, AI, insulin advice.

## 1. Architecture

```text
Flutter (Glucose Insights)  ──Firebase ID token──>  /api/v1/devices/nightscout/*   (NightscoutController)
                                                          │
          NightscoutConnectionService  ── connect / status / disconnect / history / coverage
          NightscoutSyncService        ── one run: lease → JWT → entries → treatments → complete
          NightscoutSyncScheduler      ── every tick: due users → runs on a bounded pool
                                                          │
          NightscoutClient → ApacheNightscoutTransport ──HTTPS──> https://<site>.nightscoutpro.com
          NightscoutMapper → Phase 2 GlucoseIngestionService (normalize, merge, checkpoint) → Firestore
```

Package: `backend/src/main/java/com/repocare/backend/glucose/nightscout/`. Everything exists only when
`repocare.nightscout.enabled=true`; without it the routes return 404 and no bean, thread or HTTP client is created.

## 2. Nightscout API usage (verified against the API v3 documentation and the PoC)

| Step | Request | Notes |
| --- | --- | --- |
| API check | `GET /api/v3/version` (public) | `apiVersion` must start with `3.` |
| Token exchange | `GET /api/v2/authorization/request/{accessKey}` | Returns a short-lived JWT. The key is only in this one path, on the backend's HTTPS hop, never logged. |
| Permission check | `GET /api/v3/status` (Bearer JWT) | `apiPermissions`: entries and treatments must contain `r`; any `c`, `u` or `d` on any collection refuses the key (read-only required). |
| Sync | `GET /api/v3/{entries|treatments}/history/{lastModified}?limit=500` | Changes with `srvModified` STRICTLY greater than `lastModified` (epoch ms), oldest first, including soft-deleted documents (`isValid = false`). |

Status handling: 401/403 → key rejected; 429 → rate limited (honours `Retry-After`); 3xx is never followed (it could
point anywhere); 404/5xx/invalid JSON/oversized → upstream unavailable.

Timestamp semantics: entries use epoch `date` (with `dateString` kept as the original text); treatments use
`created_at`. `srvModified` orders revisions; documents not written through API v3 have none, and Nightscout's
history falls back to the record time for them (`date` / `created_at`), which RepoCare uses as the paging cursor.

## 3. Security and privacy

| Control | Implementation |
| --- | --- |
| Authentication | Every endpoint needs a Firebase ID token; every operation is scoped to that uid. |
| HTTPS only, trusted hosts | `NightscoutSite`: `https` only; no user info (credentials in the URL), path, query, fragment or non-443 port; no IP literals; host must equal or be a subdomain of a trusted suffix (default `nightscoutpro.com`, configurable). Only the host is kept. |
| SSRF / DNS rebinding | Apache HttpClient with a policy DNS resolver: only trusted names resolve, and only if EVERY returned address is public (no loopback, private, link-local, CGNAT, metadata, documentation, multicast, IPv6 ULA/link-local/6to4/Teredo). The connection uses exactly those vetted addresses. |
| Redirects, cookies, retries | All disabled; responses capped at 4 MB; connect 5 s, read 15 s. |
| Read-only key | Keys that can create, update or delete anything are refused at connect time. |
| Credential storage | Site host + key sealed with AES-256-GCM (`REPOCARE_NIGHTSCOUT_TOKEN_KEYS`, separate from Google Health), associated data bound to the uid, in `providerConnections.encryptedSession`. Never returned to Flutter. |
| Logging | No key, JWT, URL or health value is logged; HTTP wire/header logging is pinned `OFF`. Only counts and outcomes. |
| Stale workers | Reconnect first marks the old connection replaced (deletes its session and lease). Every glucose write and checkpoint is fenced in its own transaction by the lease token AND the exact sealed session, so a run from an old connection can neither write into nor complete on a new one. A rejected key moves the connection to re-authentication only if it is still the session the run used. |

### Data lifecycle

- Disconnect deletes the credentials and lease; stored glucose data is kept (as with Google Health).
- A key rejected by Nightscout (revoked or changed) moves to `AUTH_FAILED`; credentials are deleted, data kept.
- Records deleted in Nightscout (soft delete) are kept as history with `DELETED_AT_SOURCE` and never counted; hard
  deletes (outside API v3) are invisible to the history API and therefore not detected.
- RepoCare has no account-deletion workflow today (reviewed: none exists in the backend or app). Stored glucose data
  can be removed per user by deleting `glucoseReadings`/`glucoseTreatments`/`glucoseSources` documents whose `uid`
  matches; a user-facing deletion endpoint is not part of this phase. No production record was touched during
  development (all tests used fakes, in-memory stores or the local emulator).

## 4. Synchronization

- **Connect** validates everything with Nightscout, stores the sealed credentials, makes the user due now and starts
  the initial run in the background (even when the background scheduler is off).
- **Initial history:** the first run asks for 30 days (`/history/{now − 30 days}`); Nightscout returns only what it
  still has. The real span is reported by `GET /coverage` (`availableHistoryDays`); nothing assumes 30 days exist.
- **Incremental:** each collection (readings, treatments) has its own checkpoint (`glucoseSources`). Later runs start
  90 minutes before it (late uploads whose time fell behind it); every 72nd checkpoint uses a 26-hour deep lookback.
- **Paging:** 500 per page, at most 40 pages per collection per run. When a full page ends, the next request starts
  1 ms before the last row's time, so rows sharing that time are re-read rather than skipped; a full page of one
  single time cannot be advanced through (`PAGINATION_STALLED`).
- **Checkpoints** move only when paging finished AND every bucket was stored AND the compare-and-set succeeded.
  Otherwise everything read is still stored, the checkpoint stays, and the next run re-reads the window (idempotent).
- **Revisions and deletions** go through Phase 2: newer `srvModified` → `UPDATED`; time moved to another 6-hour
  window → old copy becomes history; `isValid = false` → kept, flagged, not counted. The Phase 2 cross-window lookup
  is NOT skipped for any record.
- **Capacity:** records refused because a 6-hour bucket is full are counted and reported (`PARTIAL`), never silent.
- **Leases and limits:** fenced per-user lease (3 min); Sync Now at most once per 60 s (`429` with `Retry-After`);
  paging budgets 45 s (Sync Now) and 2 min (background), measured per collection so a long readings ingestion never
  starves treatments; failures back off 10, 20, 40, 60 min.
- **Lease renewal during long ingestion (`LeaseKeeper`):** the run renews its lease every `lease / 3` (60 s) between
  pages AND between bucket writes, so a long first synchronization keeps its lease. The configuration is refused at
  startup unless one renewal interval plus two of the slowest bounded steps (a Firestore call, 20 s) still fits inside
  the lease, so a renewal can never come too late. Every write re-reads the lease inside its own transaction: a run
  whose lease expired, was taken over or was cleared by a disconnect writes nothing more and never moves a
  checkpoint; Sync Now then answers `409 SYNC_INTERRUPTED` (still connected) or `NOT_CONNECTED` (disconnected).
  A hard ceiling (`maxRunDuration`, 10 min) ends any run; what was stored stays, the checkpoint stays, and the next
  run continues (`PARTIAL`, reason `RUN_DEADLINE`).
- **Scheduler:** fixed-delay tick (60 s), at most 25 due users per tick on 4 workers (bounded queue). Real-time
  delivery is not promised: readings arrive on the first run after Nightscout has them (Nightscout Pro documents a
  typical 5–20 minute Medtronic delay).
- **Unsupported events** (temporary basal rates, notes, site changes, sensor events, calibrations) are counted, not
  stored. A temporary basal rate is never converted into an insulin amount.

## 5. Firestore timeout fix (Phase 2 limitation resolved)

- `FirestoreValues.await(future, timeout, message)` (new overload; the existing method is unchanged) cancels and
  fails with `FirestoreTimeoutException` after the deadline.
- All glucose repositories use it (`REPOCARE_GLUCOSE_FIRESTORE_TIMEOUT`, default 20 s).
- Calls to the shared `providerConnections` repository (leases, completion) run through `BoundedCalls`: the caller
  stops waiting after 20 s, a stuck call occupies one thread of a bounded pool. The shared repository was not changed.
- A call that times out locally may still commit remotely: merges are idempotent and checkpoints compare-and-set, so a
  retry is always safe.

## 6. API contract

`shared/api-contracts/nightscout.md`: paths, DTOs, status values, error codes and examples. Status states:
`NOT_CONNECTED`, `CONNECTED`, `SYNCING`, `SYNCED`, `NO_DATA`, `STALE` (newest reading > 15 min old), `AUTH_FAILED`,
`UPSTREAM_ERROR`, `DISCONNECTED`. The latest reading time and the last successful synchronization time are separate
fields.

## 7. Flutter

- Devices page: a third card, **Glucose Insights**, after Google Health and RepoCare Band (unchanged).
- Connection screen: Nightscout URL, Access Key (masked, show/hide), a one-line read-only note, Connect, and below it
  the small link **How to set up Nightscout?**. All error codes have English and Arabic messages.
- Connected screen: status, latest reading with its own time and age ("not current" when stale), last successful
  sync shown separately, the Phase 1 glucose chart (3/6/12/24 h), Sync Now, Disconnect (with confirmation; data kept).
  No statistics.
- Setup guide (secondary): A. general Nightscout Pro setup and a read-only key via Admin Tools; B. Medtronic via
  CareLink + Pro Connect with a Care Partner follower account; C. Dexcom Share via Pro Connect (documented, not tested
  by RepoCare); D. existing site. Bilingual, external links, a screenshot slot per section (no screenshots yet).

## 8. Important files (simple explanations)

| File | What it does |
| --- | --- |
| `glucose/nightscout/NightscoutSite.java` | Checks the site address the user typed and keeps only a safe, trusted host. |
| `glucose/nightscout/ApacheNightscoutTransport.java` | Makes the HTTPS calls, refusing private network addresses and redirects. |
| `glucose/nightscout/PublicAddresses.java` | Decides whether an internet address is public (protects internal servers). |
| `glucose/nightscout/NightscoutClient.java` | Talks to the Nightscout API: key check, permissions, history pages. |
| `glucose/nightscout/NightscoutMapper.java` | Translates Nightscout records into RepoCare's standard glucose and treatment records. |
| `glucose/nightscout/NightscoutCredentials.java` | Encrypts and decrypts the user's site address and access key. |
| `glucose/nightscout/NightscoutConnectionService.java` | Connect, status, disconnect, history and coverage for the app. |
| `glucose/nightscout/NightscoutSyncService.java` | One safe synchronization run for one user. |
| `glucose/nightscout/NightscoutSyncScheduler.java` | Runs synchronizations in the background every few minutes. |
| `glucose/nightscout/BoundedCalls.java` | Makes sure a slow database call cannot freeze synchronization. |
| `firebase/repository/GlucoseWriteFence.java` | Stops an old or disconnected synchronization from writing data. |
| `mobile-app/.../pages/glucose_insights_page.dart` | The Glucose Insights screen (connect or connected view). |
| `mobile-app/.../pages/nightscout_setup_guide_page.dart` | The bilingual setup guide. |

## 9. Tests executed

All results below were actually executed on 2026-12-01 on the development laptop (Windows 11, Java 17, local
Firestore emulator `demo-repocare-glucose`, synthetic data only). Nothing touched production Firestore, Render or a
live Nightscout site.

### 9.1 Regression suites

| Suite | Command | Result |
| --- | --- | --- |
| Backend, full, clean build | `./mvnw -B clean test` | 6,167 run, 0 failures, 0 errors, 2 skipped (the existing live-AI tests that need real API keys), BUILD SUCCESS, 3 min 14 s |
| Firestore emulator ITs | `FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 ./mvnw -B test -Dtest='FirestoreGlucoseEmulatorIT,NightscoutSyncEmulatorIT'` | 10 / 10 passed (398 s + 490 s), BUILD SUCCESS |
| Flutter static analysis | `flutter analyze` (SDK 3.44.4) | No issues found |
| Flutter, full | `flutter test` | 446 / 446 passed |

New backend tests in this phase: `NightscoutSyncServiceTests` (28, including the nested lease-during-ingestion group),
`NightscoutSecurityTests`, `NightscoutClientAndMapperTests`, `NightscoutHttpBoundaryTests`,
`NightscoutDisabledByDefaultTests`, `FirestoreBoundedWaitTests`; emulator: `NightscoutSyncEmulatorIT` and the
extended `FirestoreGlucoseEmulatorIT`. Diagnostic-only emulator classes (`FirestoreGlucoseContentionDiagnosticIT`,
`FirestoreLookupContentionMatrixIT`) are kept for re-running the investigation; like every emulator IT they are
skipped unless `FIRESTORE_EMULATOR_HOST` is set.

### 9.2 Lease renewal, expiry, takeover and disconnect (unit, controllable clock)

| Scenario | Expected and verified |
| --- | --- |
| Ingestion longer than the lease (9 bucket writes of 40 s each = 6 min simulated, lease 3 min) | Lease renewed exactly 4 times; longest gap between renewals below 3 min; all 576 readings stored; run completes; checkpoint advances. |
| Another worker takes the lease mid-ingestion | Next bucket write is rejected inside its transaction; no later write; checkpoint unchanged; Sync Now → `409 SYNC_INTERRUPTED`. |
| Lease expires (renewal blocked) | Same as above: writes stop, checkpoint unchanged, `SYNC_INTERRUPTED`. |
| User disconnects mid-ingestion | Writes stop, checkpoint unchanged, credentials gone, Sync Now → `NOT_CONNECTED`. |
| Run exceeds `maxRunDuration` | Stored data kept, checkpoint held, `PARTIAL` / `RUN_DEADLINE`; the next run finishes the remainder (576 records) with no duplicates. |
| Emulator: fenced write after disconnect, or after reconnect with new credentials | Rejected by real Firestore transactions (`aFencedWriteFailsAfterADisconnectOrAReconnectWithNewCredentials`). |

### 9.3 Performance (emulator, synthetic Nightscout, final run)

| Measurement | Result |
| --- | --- |
| Initial 30-day sync (8,640 CGM readings + 120 treatments) | 489 s (earlier run: 522 s); lease 180 s, kept alive by renewal |
| Incremental sync, 1 new reading (3 runs) | 168, 115, 123 ms |
| Incremental sync, no change (re-reads the 90-minute overlap) | 48 ms |

The initial sync is dominated by the per-bucket transaction (bucket read + cross-window lookup query + write) on the
single-threaded emulator. Before the lease-renewal fix the same test failed at about 10 minutes because the lease
expired mid-ingestion (see 9.5).

### 9.4 Concurrency: 4, 8 and 16 users, 5 repetitions each (`FirestoreLookupContentionMatrixIT`)

Each run executes the exact transaction shape of a bucket merge for N different users at once, then retries every
failure sequentially and asserts that each user's bucket holds exactly its one record (no loss, no duplicate).

| Lookup variant | 4 users | 8 users | 16 users |
| --- | --- | --- | --- |
| None (no lookup query) | 0/20 failed, avg 118 ms | 0/40, 39 ms | 0/80, 84 ms |
| Current (`array-contains-any` on uid-prefixed tokens) | 0/20, 4,073 ms | 0/40, 5,923 ms | 7/80, 11,027 ms |
| Narrowed by uid (`uid ==` + the same `array-contains-any`) | 0/20, 3,334 ms | 0/40, 3,749 ms | 26/80, 16,476 ms |

All failures were recovered by the retry with nothing lost or duplicated. Narrowing the query by uid did not reduce
contention (worse at 16 users), so it was NOT adopted: the cost comes from the emulator serializing any transaction
that contains a query, not from the query matching other users' documents (tokens are already uid-prefixed).
At the production default of 4 concurrent workers there were 0 failures in 20 attempts.

Recovery at the service level (final emulator run, real `GlucoseIngestionService`):

| Test | Observed | Verified |
| --- | --- | --- |
| 8 users × 100 readings concurrently, with checkpoint | 8/8 users had a transient failure; at most 3 attempts needed (10 s backoff) | Checkpoint version stayed 0 while any bucket failed; finally exactly 100 readings per user, each at version 1, no duplicates. |
| 16 concurrent merges into ONE bucket | 7/16 first attempts failed explicitly (`FAILED`, never silent) | After retry exactly 16 records, all countable, no duplicates. |
| 6 concurrent revisions moving one record to different 6-hour windows | 0/6 transient failures this run (failures are allowed and re-ingested) | Exactly one active copy, the newest revision (106); older copies kept as history. |
| Two checkpoint advances from the same version | — | Exactly one wins (compare-and-set). |

### 9.5 Root causes found during validation

1. **16-hour run with `PARTIAL_FAILURE`:** the laptop went to sleep during the run (confirmed by the user); a clean
   rerun passed. Not a code defect.
2. **`Transaction lock timeout` under concurrency:** reproduced with the diagnostics above. One bucket, 16 concurrent
   writers WITHOUT the lookup query: 0 failures; WITH the query: failures and 3× slower; 16 writers sequentially
   (the real sync shape: one run per user writes its buckets one after another): 0 failures, 26–67 ms each. Cause:
   the emulator serializes query-bearing transactions. Storage design kept; tests now assert safe recovery instead
   of zero failures.
3. **Lease expiry during a long first sync (real defect, fixed):** the lease was renewed only per fetched page, but a
   collection is fetched first and then written bucket by bucket; writing 30 days (about 120 buckets) took minutes
   with no renewal, so the 3-minute lease expired and every later write was (correctly) rejected. Fixed by `LeaseKeeper` (renewal every 60 s between bucket writes, bounded
   by configuration validation, plus `maxRunDuration`).
4. **Treatments skipped after a long readings ingestion (real defect, fixed):** the paging budget was measured from
   the start of the run; it is now per collection.
5. **`NightscoutProperties` startup NPE (fixed):** a validation helper read a field before it was assigned.

### 9.6 Live Nightscout verification (2026-12-02)

`NightscoutLiveVerificationIT` (opt-in; needs `FIRESTORE_EMULATOR_HOST`, `NIGHTSCOUT_LIVE_SITE`,
`NIGHTSCOUT_LIVE_KEY_FILE`) ran the REAL implementation — `ApacheNightscoutTransport` (SSRF policy),
`NightscoutClient`, `NightscoutMapper`, `NightscoutConnectionService`, `NightscoutSyncService` with lease and fences,
the Phase 2 `GlucoseIngestionService` and the Firestore repositories — against the project owner's own Nightscout Pro
site, with storage on the LOCAL Firestore emulator only (in memory, discarded afterwards). No production Firebase,
no Render. The read-only access key was typed by the owner into a local file outside the repository (hidden input,
owner-only permissions), never printed, and deleted after the test; a count-only search found it in no log, test
report or tracked file. HttpClient logging was forced off for the run. Only aggregates are recorded here.

Two complete runs, both passed (215 s and 198 s, including waiting for a new upstream reading). Second run:

| Check | Result |
| --- | --- |
| Connect | Trusted host, API v3, token exchange and read-only permission check accepted → `CONNECTED`; key stored only sealed. |
| Wrong key for the same site | Refused: `ACCESS_KEY_REJECTED`. |
| Initial sync (30 days requested) | `SUCCESS` in 27 s: 1,320 readings and 356 supported treatments received, all accepted, 0 rejected, 0 failed, 0 capacity-rejected. |
| Persisted | 1,320 readings and 356 treatments, all countable; source ids and record keys all distinct. |
| Actual coverage | 4.6 days available (readings span 109.9 h, treatments 109.6 h) — Nightscout holds less than the 30 days requested, and the coverage endpoint reports the real span. |
| Latest reading | `SYNCED`; newest stored reading equals Nightscout's newest entry; 4 minutes old; last successful sync recorded. |
| Treatment classification | 346 `CORRECTION_BOLUS` (all `AUTOMATIC`, evidence `carelink.activationType=AUTOCORRECTION`), 8 `MEAL_BOLUS` + 1 `BOLUS` (`UNKNOWN` initiation, evidence `RECOMMENDED`: not treated as manual), 1 `CARBOHYDRATE`; 355 insulin amounts `DELIVERED` (the source gives the programmed amount explicitly); 9 with carbs, 8 with both. |
| Not stored (by design) | 570 Temp Basal (a rate, never converted to an amount), 28 Sensor Start, 1 Note — counted as unsupported. 0 deleted at source. |
| Repeat sync | `NO_NEW_DATA`: the overlap re-read 19 readings and 5 treatments, all `DUPLICATE`; stored counts unchanged. |
| Incremental sync | A new reading arrived after about 3 minutes: 1 new reading and 1 new treatment accepted, the rest of the overlap `DUPLICATE`; newest reading advanced by 5 minutes. Immediate replay: 0 accepted, 1,321 → 1,321 stored. |
| Disconnect | `DISCONNECTED`; credentials removed; a following sync refused with `NOT_CONNECTED`; stored data kept (1,321 readings, 357 treatments). |
| Quality flags | None raised on readings (all CGM). |

Still pending: production Firestore, Render deployment, and a physical phone.

## 10. Limitations and risks

- **No cloud or phone test yet.** The live Nightscout Pro site was verified with the real backend code and the local
  emulator (§9.6); production Firestore, Render and a physical phone are still to be validated. The live data had no
  soft-deleted or revised records, so those paths are verified only with synthetic data.
- **Live history was 4.6 days**, not 30: what Nightscout Pro keeps depends on the site and its uploader.
- **Trusted hosts:** only `nightscoutpro.com` sites. Self-hosted Nightscout is not offered (its DNS, certificates and
  redirects vary; it can be enabled per host through configuration after testing).
- **Permission format:** the read-only check relies on `/api/v3/status` `apiPermissions` letters (`r`, `c`, `u`,
  `d`) as documented; a server reporting permissions differently would be refused as `UNSUPPORTED_SERVER`.
- **Hard deletes** (outside API v3) and late uploads older than the 26-hour deep lookback are not detected.
- **Page limit:** more than 20,000 changed records in one collection between two runs keeps returning `PARTIAL`
  (checkpoint held by design) until the limit is raised; 30 days of 5-minute CGM data is 8,640.
- **Lookup cost (Phase 2):** each bucket write runs the cross-window lookup query inside its transaction. On the
  emulator the 30-day initial sync took 522 s, close to the 600 s run ceiling; it is safe if a slower environment
  exceeds it (`PARTIAL`/`RUN_DEADLINE`, the next run continues), but production timing is not yet measured.
- **Lock behaviour under contention is emulator-verified only.** The emulator serializes transactions that contain
  a query, so concurrent users produce transient `Transaction lock timeout` / too-many-retries failures (see §9).
  They are recovered safely, but their production rate is unknown. Amir should watch the logs for `status=FAILED`
  ingestion lines and "too many retries"; if frequent, lower `REPOCARE_NIGHTSCOUT_SCHEDULER_CONCURRENCY`.
- **A locally abandoned transaction** (20 s timeout) can hold server locks until the server's lock timeout; the
  retry only comes after the backoff (10 min or more), which is longer.
- **No account deletion workflow** exists in RepoCare (see §3).
- **Background sync** runs only while the backend process runs (a sleeping free Render instance does not sync).

## 11. Deployment instructions for Amir

Do these when deploying the merged branch (nothing was deployed from this branch):

1. **Environment variables (Render backend service):**
   - `REPOCARE_NIGHTSCOUT_ENABLED=true`
   - `REPOCARE_NIGHTSCOUT_TOKEN_KEYS=k1:<base64 of 32 random bytes>` (secret; generate with `openssl rand -base64 32`;
     keep separate from `REPOCARE_GOOGLE_HEALTH_TOKEN_KEYS`; store a copy safely: losing it makes stored keys unusable)
   - `REPOCARE_NIGHTSCOUT_TOKEN_ACTIVE_KEY_ID=k1`
   - `REPOCARE_NIGHTSCOUT_SCHEDULER_ENABLED=true` (only on ONE always-on instance type is fine; leases make several
     instances safe too)
   - Optional: `REPOCARE_NIGHTSCOUT_TRUSTED_HOST_SUFFIXES` (default `nightscoutpro.com`),
     `REPOCARE_NIGHTSCOUT_SYNC_INTERVAL` (5m), `REPOCARE_GLUCOSE_FIRESTORE_TIMEOUT` (20s).
   - Key rotation: add `k2:<new>` to the list, set the active id to `k2`; keep `k1` until all users reconnected.
2. **Firestore indexes (console):** composite index on `providerConnections`: `provider ASC, status ASC,
   nextSyncAt ASC` (may already exist from the removed Medtronic scheduler). Keep the automatic single-field index on
   `recordKeyTokens`. Optional: exempt `records` on `glucoseReadings` and `glucoseTreatments`.
3. **Security rules:** clients must have no access to `providerConnections`, `glucoseReadings`,
   `glucoseTreatments`, `glucoseSources` (deny-all for clients; the backend uses the Admin SDK).
4. **Service availability:** the backend must be always on for background sync (a sleeping free instance syncs only
   while awake); outbound HTTPS to `*.nightscoutpro.com` must be allowed.
5. **Health check:** unchanged (`/actuator/health`).
6. **Post-deployment verification:** startup log shows `Nightscout background sync started`; with a test account,
   connect a Nightscout Pro site with a `readable` key → status `SYNCING` then `SYNCED`/`STALE`/`NO_DATA`;
   `GET /coverage` shows the real history span; Sync Now twice within 60 s returns `429`; disconnect → `DISCONNECTED`;
   a key with write permissions is refused with `ACCESS_KEY_NOT_READ_ONLY`; no access key appears in the logs.
