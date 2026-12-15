# RepoCare Shared Dev Backend Deployment

## Purpose

RepoCare uses a Shared Dev Backend so Flutter, QA, AI, and integration testing can work against one deployed Spring Boot backend connected to Firebase Dev.

Approved flow:

```text
Local Spring Boot development
    -> tests
    -> merge/push to main
    -> Render builds Docker image
    -> Docker container runs Spring Boot
    -> Shared Dev Backend URL
    -> Flutter / QA / AI integration
```

The first deployment is verified manually before Render Auto Deploy is enabled.

## Render Service Model

RepoCare uses one Render Web Service for the Spring Boot backend.

Render service:

- Service type: Web Service
- Runtime: Docker
- Branch: `main`
- Backend source location: `backend`
- Java runtime inside container: Java 17

Docker is used only as deployment packaging for Render. Normal Backend and AI local development does not require Docker.

Do not add these services unless a future feature explicitly requires one:

- Render PostgreSQL
- Redis
- Key Value
- Worker
- Cron service
- Persistent disk

## Repository Configuration

Render Root Directory:

```text
backend
```

Render uses the Dockerfile in the backend source location.

Docker image build behavior:

```bash
./mvnw clean package
```

The Docker builder stage runs this package build during image creation, including the project's tests through the Maven default lifecycle.

Docker container start behavior:

```bash
java -jar /app/app.jar
```

Render should use the Dockerfile `ENTRYPOINT` as the source of truth for starting the container. Do not configure a separate native Java start command for this Docker runtime deployment.

The JAR name comes from `backend/pom.xml`:

- `artifactId`: `backend`
- `version`: `0.0.1-SNAPSHOT`
- `packaging`: `jar`

Java version requirement:

```text
Java 17
```

## Port

Render provides the HTTP port through the `PORT` environment variable.

Spring Boot is configured to bind to:

```text
${PORT:8080}
```

This means:

- Render: use `PORT`.
- Local development: fall back to `8080`.

## Firebase Admin Credentials On Render

RepoCare uses Google Application Default Credentials for Firebase Admin.

Approved Render Secret File:

```text
firebase-service-account.json
```

Runtime location:

```text
/etc/secrets/firebase-service-account.json
```

Render environment variable:

```text
GOOGLE_APPLICATION_CREDENTIALS=/etc/secrets/firebase-service-account.json
```

The JSON file is entered into Render securely as a Secret File. It is never committed to Git.

Render secret files are mounted as runtime secrets and are not copied into the Docker image.

Firebase credentials are never returned by APIs. Flutter, QA, and Hardware developers never receive Firebase Admin credentials.

The existing Firebase Admin ADC mechanism uses `GOOGLE_APPLICATION_CREDENTIALS` to load this credential at runtime.

## Environment Variables

Required for Firebase Admin:

```text
GOOGLE_APPLICATION_CREDENTIALS=/etc/secrets/firebase-service-account.json
```

Platform-provided:

```text
PORT
```

Optional:

```text
SPRING_PROFILES_ACTIVE
REPOCARE_AI_INTENT_ENABLED
REPOCARE_MAYO_COLLECTION
```

`REPOCARE_FIREBASE_CREDENTIALS_PATH` is a local-development variable (see `docs/LOCAL_DEVELOPMENT.md`). Leave it unset on Render, which keeps using `GOOGLE_APPLICATION_CREDENTIALS` above. Render does not read `backend/.env`.

`REPOCARE_AI_INTENT_ENABLED` defaults to `false`. Leave it unset (or `false`) unless AI-assisted intent understanding is intentionally enabled.

`REPOCARE_MAYO_COLLECTION` selects the Firestore collection used for Mayo knowledge retrieval:

| Value | Collection |
|-------|------------|
| `VERIFIED_R2` (default when unset) | `mayoKnowledgeChunks_r2` (parser v2 corpus; production default since 2026-10-10) |
| `PRODUCTION` | `mayoKnowledgeChunks` (previous corpus; kept as rollback) |

- Any other value fails application startup; the error names `repocare.ai.mayo.collection` and lists the valid values. There is no silent fallback.
- At startup the backend logs the active collection once at `INFO`: `Mayo knowledge collection: <name>`.
- Both collections already exist with an enabled vector index on `embedding`, so switching needs no indexing or migration.
- Normal deployment: leave the variable unset (or set it to `VERIFIED_R2`). The startup log line shows `mayoKnowledgeChunks_r2`.
- To roll back: set `REPOCARE_MAYO_COLLECTION=PRODUCTION` on Render, redeploy, and check that the startup log line shows `mayoKnowledgeChunks`. To return to r2, remove the variable (or set it to `VERIFIED_R2`) and redeploy.
- The Mayo bulk indexer (`MayoBulkIndexer`) writes to the active collection selected by `REPOCARE_MAYO_COLLECTION`. Check the `Mayo knowledge collection:` startup log line before any indexing run. Indexing is an operator action and is not part of normal deployment.

Medical Reports requires Firebase Storage and Google Document AI configuration in deployed environments that process uploads/OCR:

```text
FIREBASE_STORAGE_BUCKET
REPOCARE_MEDICAL_REPORT_GOOGLE_DOCUMENT_AI_ENABLED
REPOCARE_MEDICAL_REPORT_GOOGLE_DOCUMENT_AI_PROJECT_ID
REPOCARE_MEDICAL_REPORT_GOOGLE_DOCUMENT_AI_LOCATION
REPOCARE_MEDICAL_REPORT_GOOGLE_DOCUMENT_AI_PROCESSOR_ID
REPOCARE_MEDICAL_REPORT_GOOGLE_DOCUMENT_AI_PROCESSOR_VERSION
```

Document AI uses Google Application Default Credentials. Keep credential material in the deployment platform's secret mechanism and never commit it. Optional gateway secrets are required only when that not-yet-main workflow is deployed; their values remain team-owned.

Required at startup (the backend does not start when either is missing or blank):

```text
ANTHROPIC_API_KEY
GEMINI_API_KEY
```

Optional, meal analysis (defaults in brackets):

```text
MEAL_AI_MODEL                           [claude-sonnet-4-6]
MEAL_AI_REVIEW_ENABLED                  [false]
REPOCARE_MEAL_ANALYSIS_LIMIT_PER_HOUR   [20]
REPOCARE_MEAL_ANALYSIS_LIMIT_PER_DAY    [50]
```

The meal analysis limits are counted in memory per instance and reset on every deploy or restart. They are correct only while the service runs as a single instance; scaling out needs a shared counter first.

Optional, upload size limits (defaults in brackets; the meal image limit of 5 MiB is fixed in code):

```text
REPOCARE_MULTIPART_MAX_FILE_SIZE        [6MB]
REPOCARE_MULTIPART_MAX_REQUEST_SIZE     [6MB]
REPOCARE_MEDICAL_REPORT_MAX_FILE_SIZE   [5MB]
```

Nightscout (Glucose Intelligence) is off by default (`REPOCARE_NIGHTSCOUT_ENABLED=false`). Enabling it requires `REPOCARE_NIGHTSCOUT_TOKEN_KEYS` and `REPOCARE_NIGHTSCOUT_TOKEN_ACTIVE_KEY_ID` (a separate key set from Google Health); background sync additionally needs `REPOCARE_NIGHTSCOUT_SCHEDULER_ENABLED=true` and the Firestore composite index `providerConnections (provider, status, nextSyncAt)`. The key ring is comma-separated `keyId:base64Key` (32-byte AES-256 keys); to rotate, add a new key, switch the active id and keep the old key until existing connections have re-saved.

CareLink CSV import (Glucose Intelligence) is off by default (`REPOCARE_GLUCOSE_CARELINK_CSV_ENABLED=false`). It needs no secrets, no new collection and no index; the read-only `/api/v1/glucose/sources` and `/history` routes are always on. `REPOCARE_MULTIPART_MAX_FILE_SIZE` must stay above the CSV file limit (5 MB).

Meal intelligence is off by default (`REPOCARE_GLUCOSE_MEALS_ENABLED=false`). Before enabling it, create the two `glucoseMealLogs` composite indexes listed in `FIREBASE_STRUCTURE.md` and wait until they are enabled. Glucose analytics, period comparison, history and sources routes have no flag (read-only, authenticated).

The legacy Medtronic CareLink integration and the `carelink-bridge` service were removed. The backend no longer reads any `REPOCARE_MEDTRONIC_*` variable, and no `CARELINK_BRIDGE_*` variable is used anywhere. Any `REPOCARE_MEDTRONIC_*` or `CARELINK_BRIDGE_*` variable still set on Render is ignored and should be deleted.

Rules:

- Provider keys must be configured through Render secret/environment variable mechanisms.
- Provider keys must never be committed, logged, returned by APIs, or sent to Flutter.
- Gemini is documented only as the embedding provider for Mayo semantic retrieval, not as the AI Chat answer-generation provider.
- Claude/generation remains behind the shared `AiProvider` abstraction.

## Health Check

Render Health Check Path:

```text
/actuator/health
```

This endpoint is intentionally unauthenticated.

## Logging

Spring Boot application logs go to standard output/error.

Use Render logs to inspect startup, request handling, Firebase credential loading failures, and deployment errors.

No custom logging system is required at this stage.

## Auto Deploy

Intended final behavior:

```text
main
    -> Render Auto Deploy
    -> Docker build/tests
    -> deployment
```

Auto Deploy should only be enabled after the first manually triggered deployment is successfully verified.

## Firestore Console Checklist (Google Health)

These settings live in the Firebase console, not in this repository. The backend owner applies them to each Firebase project (`repocare-dev` and production) before `REPOCARE_GOOGLE_HEALTH_ENABLED` is turned on. Full design: `docs/GOOGLE_HEALTH_INTEGRATION_DESIGN.md` §8.

- [ ] **TTL policy** on collection `oauthStates`, field `expiresAt`. Expired states that were never used are removed only by this policy.
- [ ] **Composite indexes**, all starting with `uid` ASC, `source` ASC:
  - `healthSamples`: `dataType` ASC, `bucketStart` ASC
  - `healthDailyMetrics`: `metric` ASC, `date` ASC
  - `healthSessions`: `sessionType` ASC, `startTime` DESC (range reads)
  - `healthSessions`: `sessionType` ASC, `startTime` ASC (sync replacement)
- [ ] **Single-field index exemptions** on `healthSamples` for `t`, `v`, `d`, `o`, and `provenance`. These arrays are not queried, and exempting them reduces write cost.
- [ ] Confirm each index shows as enabled before turning the feature flag on.

### Sensor readings

Required whether or not Google Health is enabled. `FirestoreSensorReadingReadRepository` filters, orders, and limits `sensorReadings` in Firestore, so without these indexes the sensor reading list, `/latest`, Trends sensor trends, and AI sensor context fail (Firestore `FAILED_PRECONDITION`, returned as `500`). Create them, and confirm they are enabled, before deploying a backend version that includes the query change.

- [ ] **Composite indexes** on `sensorReadings`:
  - `uid` ASC, `recordedAt` DESC (no reading type filter)
  - `uid` ASC, `readingType` ASC, `recordedAt` DESC (one reading type, and the per-type `/latest` queries)
- [ ] No index on `deviceId` is needed: a device filter is applied in memory after a bounded over-fetch.

## Rollback

After enabling Google Health or CGM retrieval in AI Chat, keep the health-turn privacy filter in any rollback build.
The backend at `d5b464e` does not recognize the `GOOGLE_HEALTH` or `CGM_GLUCOSE` markers on stored exchanges. Rolling back
to that build can forward previously stored health questions and answers to external providers on later turns.
Turning off the retrieval flags in a build with the filter preserves that protection for existing exchanges. If a
rollback must use a build without the filter, keep its AI Chat endpoint out of service for affected conversations.

If a deployment fails or causes a regression, use the previous successful Render deployment while the team fixes the issue locally and verifies tests before merging again.

If a regression is traced to the Mayo r2 corpus, roll back to the previous collection by setting `REPOCARE_MAYO_COLLECTION=PRODUCTION` and redeploying; see [Environment Variables](#environment-variables).
