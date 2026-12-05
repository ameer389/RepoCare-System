# Glucose Intelligence — Deployment Checklist (Amir)

For: the person with Render and Firebase console access. Every step is **additive**: do not replace existing team
rules, indexes or variables. Nothing here has been done yet. Each production action needs the owner's approval.
Background: `docs/DEPLOYMENT.md` (service model), `docs/GLUCOSE_INTELLIGENCE_PHASE7.md` (what is shipped).

## 0. Integration (owner's decision)

- All seven phases stay on `feature/glucose-intelligence`. No direct push to `main`.
- When the owner approves, ONE comprehensive pull request (feature → `main`) will cover Phases 1–7. It stays **open and
  unmerged** until the owner decides otherwise.
- No deployment and no production configuration change (Render, Firebase) is part of this phase. Everything below is
  prepared for a later, separately approved deployment.
- `origin/main` (`0f9e990`) had not moved when Phase 7 was committed (branch ahead, 0 behind: no conflict at that
  time). Re-check with `git fetch && git rev-list --left-right --count origin/main...origin/feature/glucose-intelligence`
  before the pull request is opened.
- Render builds `main` (Root Directory `backend`, its Dockerfile, `./mvnw clean package` including the tests; start =
  Dockerfile `ENTRYPOINT`), so nothing reaches Render until a later, approved merge.
- Render deployment and physical-phone acceptance remain **pending**.

## 1. Render environment (backend service)

Generate secrets on your own machine and paste them only into Render. Never into chat, Git or logs.

| Variable | Value | Notes |
| --- | --- | --- |
| `REPOCARE_GLUCOSE_CARELINK_CSV_ENABLED` | `true` | CSV import route; no secret |
| `REPOCARE_GLUCOSE_MEALS_ENABLED` | `true` | Meal routes; enable only after §2 indexes are **Enabled** |
| `REPOCARE_NIGHTSCOUT_ENABLED` | `true` | Startup fails (naming the missing variable) if the two keys below are unset |
| `REPOCARE_NIGHTSCOUT_TOKEN_KEYS` | `k1:<base64 of 32 random bytes>` | AES-256 keyring, comma-separated `keyId:base64Key`; separate from Google Health's keys. Example generator: `openssl rand -base64 32` |
| `REPOCARE_NIGHTSCOUT_TOKEN_ACTIVE_KEY_ID` | `k1` | Must name a key in the keyring |
| `REPOCARE_NIGHTSCOUT_SCHEDULER_ENABLED` | `true` | Background sync; needs the §2 `providerConnections` index |

Optional (defaults are fine): `REPOCARE_NIGHTSCOUT_TRUSTED_HOST_SUFFIXES` (default `nightscoutpro.com`),
`REPOCARE_NIGHTSCOUT_SYNC_INTERVAL` (5m), `REPOCARE_NIGHTSCOUT_MANUAL_SYNC_MIN_INTERVAL` (60s),
`REPOCARE_NIGHTSCOUT_INITIAL_HISTORY` (30d), `REPOCARE_NIGHTSCOUT_SCHEDULER_TICK_INTERVAL` / `_BATCH_SIZE` /
`_CONCURRENCY` (60s / 25 / 4), `REPOCARE_GLUCOSE_FIRESTORE_TIMEOUT` (20s), CSV limits
`REPOCARE_GLUCOSE_CARELINK_CSV_MAX_FILE_BYTES` / `_MAX_RECORDS` / `_MAX_COLUMNS` / `_MAX_FIELD_CHARS` / `_MAX_SPAN`
(5242880 / 60000 / 100 / 512 / 92d), `REPOCARE_MULTIPART_MAX_FILE_SIZE` / `_MAX_REQUEST_SIZE` (6MB; must stay above
the CSV limit). The analytics, comparison, history and sources routes have no flag (read-only, authenticated).

- Key rotation: add `k2:<new>` to the keyring, set the active id to `k2`, redeploy; keep `k1` until every connection
  has re-saved (or users reconnect). Removing a key makes connections sealed with it unreadable (users reconnect).
- Remove if still present (ignored since Phase 1): every `REPOCARE_MEDTRONIC_*` variable listed in
  `docs/GLUCOSE_INTELLIGENCE_PHASE1.md` ("Render changes for Amir") and any `CARELINK_BRIDGE_*`. Do not touch shared
  credentials (`GOOGLE_APPLICATION_CREDENTIALS`, AI keys) or other services.
- **Always-on requirement**: background Nightscout sync runs inside the web service. On a plan that sleeps when idle,
  no sync runs while asleep and the first request after sleeping is slow (cold start). Confirm the plan with the
  owner; nothing else (worker, cron, database) is needed.

## 2. Firestore indexes (Firebase console or `firestore.indexes.json`, collection scope)

Create, then wait until each shows **Enabled** before turning on the matching flag.

```json
{ "indexes": [
  { "collectionGroup": "providerConnections", "queryScope": "COLLECTION",
    "fields": [ { "fieldPath": "provider", "order": "ASCENDING" }, { "fieldPath": "status", "order": "ASCENDING" },
                { "fieldPath": "nextSyncAt", "order": "ASCENDING" } ] },
  { "collectionGroup": "glucoseMealLogs", "queryScope": "COLLECTION",
    "fields": [ { "fieldPath": "uid", "order": "ASCENDING" }, { "fieldPath": "eatenAt", "order": "DESCENDING" } ] },
  { "collectionGroup": "glucoseMealLogs", "queryScope": "COLLECTION",
    "fields": [ { "fieldPath": "uid", "order": "ASCENDING" }, { "fieldPath": "mealId", "order": "ASCENDING" },
                { "fieldPath": "eatenAt", "order": "DESCENDING" } ] } ] }
```

- The `providerConnections` index may already exist (from the removed Medtronic integration): keep it.
- `glucoseReadings` / `glucoseTreatments` use the automatic single-field array index on `recordKeyTokens`
  (`array-contains-any`): make sure it is **not exempted**. No other glucose query needs a composite index; no
  collection-group query exists. No single-field exemption is required for this feature.
- If deploying with the Firebase CLI: merge these entries into the team's existing file; never replace it.

## 3. Firestore security rules (backend-only collections)

The backend uses the Admin SDK, which bypasses rules. Clients must have **no** access to:
`providerConnections`, `glucoseReadings`, `glucoseTreatments`, `glucoseSources`, `glucoseMeals`, `glucoseMealLogs`,
`glucoseMealEvents`, `glucoseMealPreferences`.

1. Open the current console rules (none are committed in this repository, so they are unverified).
2. Search for broad grants such as `match /{document=**} { allow read, write: if request.auth != null; }` or any
   wildcard covering these collections. Rules are **OR-combined**: an explicit deny below does NOT override such an
   allow. If one exists, narrow it (owner and team decision) so it does not match these collections.
3. Add (additively):

   ```
   match /providerConnections/{id}    { allow read, write: if false; }
   match /glucoseReadings/{id}        { allow read, write: if false; }
   match /glucoseTreatments/{id}      { allow read, write: if false; }
   match /glucoseSources/{id}         { allow read, write: if false; }
   match /glucoseMeals/{id}           { allow read, write: if false; }
   match /glucoseMealLogs/{id}        { allow read, write: if false; }
   match /glucoseMealEvents/{id}      { allow read, write: if false; }
   match /glucoseMealPreferences/{id} { allow read, write: if false; }
   ```
4. Verify in the Rules Playground with a signed-in **test** user, for EACH of the eight collections, that every client
   operation is denied: **read** (`get`, `list`) and **write** (`create`, `update`, `delete`). Record the result per
   collection and operation.
5. Re-check that existing team features still work with the final rules (any narrowed wildcard must keep the
   collections other features use from the client): test the app's existing screens with a test account.

## 4. After deploying: checks

- `GET /actuator/health` → `UP`. Startup log has no missing-variable error.
- Logs: one request line per call (method, path, status, ms); no health values, sites, keys, file names. Error rate and
  latency of `/api/v1/glucose/**` and `/api/v1/devices/nightscout/**` normal.
- Scheduler: after enabling, test connections show a recent "last successful sync" within one sync interval.
- Production test-user isolation: two test accounts; account B sees none of A's sources, history, comparisons or meals.
- Never put real medical values or keys in any report. Production acceptance is not "passed" without this evidence.

## 5. Rollback (no destructive cleanup)

- Feature-level: set `REPOCARE_GLUCOSE_MEALS_ENABLED`, `REPOCARE_NIGHTSCOUT_SCHEDULER_ENABLED`,
  `REPOCARE_NIGHTSCOUT_ENABLED` or `REPOCARE_GLUCOSE_CARELINK_CSV_ENABLED` to `false` and redeploy (routes return
  404; the app hides or explains the feature; stored data stays).
- Release-level: redeploy the previous successful Render deployment.
- Do not delete collections, indexes or connection documents as part of a rollback.

## 6. Owner's Samsung phone against the deployed backend

Prerequisites: Flutter SDK, Android SDK/`adb`, USB debugging on the phone, and the team's Firebase Android config
`mobile-app/android/app/google-services.json` (present locally, not tracked in Git; obtain it from the team).

```bash
cd mobile-app
flutter pub get
flutter build apk --release --dart-define=API_BASE_URL=https://<deployed-render-host>/api/v1
flutter install --release          # or: adb install -r build/app/outputs/flutter-apk/app-release.apk
```

`API_BASE_URL` defaults to `https://repocare-dev-backend.onrender.com/api/v1` (`lib/core/config/app_config.dart`);
pass the deployed host explicitly, never `localhost`. The release build uses the repository's existing signing setting
(debug keys); no new signing configuration is introduced here.

Acceptance (record pass/fail and blockers; use a test account; never fabricate live events):

- [ ] Sign in; app launches; Devices cards (Google Health, Band, Glucose Insights) unchanged.
- [ ] Glucose Insights: Overview / Trends / Meals; Data sources reachable from the header.
- [ ] Data sources: both guides open; CSV import of the synthetic test file; repeat import says nothing new.
- [ ] Nightscout: owner enters their own read-only key on the phone (never in chat); freshness and "not current" states.
- [ ] Trends 7/14/30 and source chips; Compare periods automatic 7/14/30 and custom dates; explicit source.
- [ ] Meals: manual log; a recent suggestion if one exists; link or separate meal; context; comparison states.
- [ ] Disconnect → history retained → reconnect.
- [ ] Arabic and large text; back navigation keeps the selected view.
