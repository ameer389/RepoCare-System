# Feature Review Before Code Freeze (November 2026), Part 3

Session 3 of 3 of the pre-freeze review. Sessions 1 and 2 are in `docs/FEATURE_REVIEW_2026-11.md`; this file follows
the same structure, severities and statuses (see "How to read this file" there). This session was **review only**:
no code, test, `shared/` or other `docs/` file was changed.

**Finding IDs** in this file: `MA` Meal Analysis, `AP` Auth and Profile, `CC` Cross-cutting (security, errors, logging,
configuration, CI, dependencies, run/deploy docs). These prefixes are not used by sessions 1 and 2.

**Severity**

| Severity | Meaning |
|----------|---------|
| High | Wrong health data stored or shown to the user, or a security/privacy hole. |
| Medium | Contract mismatch, or a reliability/concurrency/cost defect with a user-visible effect. |
| Low | Performance, hygiene, validation hardening, or documentation drift. At most 5 per area. |

**Effort:** S = under half a day with tests, M = one to two days, L = more than two days.

All findings are **Proposed**. File references are `path:line` at commit `94f5206`, from
`backend/src/main/java/com/repocare/backend/` unless the path says otherwise.

---

# Session 3 (2026-11-25): Meal Analysis, Auth and Profile, Cross-cutting

Scope: Meal Analysis (upload, `ai/meal` analyzer, parser and review analyzer, storage, contract), Auth and Profile
(Firebase token verification, registration completion, health profile, validation), and cross-cutting concerns:
security filters and CORS, the standard error body, request logging and log content, configuration and env variables,
CI workflows, dependency vulnerabilities, and the README/docs for running and deploying.

Rules applied: `shared/` wins over `docs/`; logs never contain health values, names, tokens, keys or image content
(opaque record ids are allowed in WARN logs, per the session 1 decision MR-12); no secrets in code or docs.

### Findings by severity

| Severity | Findings |
|----------|----------|
| High | CC-1 (health values in WARN logs), CC-2 (Tomcat and Jackson CVEs), AP-1 (implausible profile values produce a wrong Heart Health Score) |
| Medium | MA-1 (no cost/rate limit on meal analysis), MA-2 (image size vs provider limit, to verify), MA-3 (image readability not validated → 500), MA-4 (no provider retry), AP-2 (`null` list element locks the profile), AP-3 (unbounded profile fields) |
| Low | MA-5 to MA-9, AP-4 to AP-6, CC-3 to CC-7 |

### Decisions needed (team lead)

| ID | Decision | Findings |
|----|----------|----------|
| D1 | Approve one set of profile bounds and list rules for registration and profile update (proposal: age 1–120, height 50–250 cm, weight 2–400 kg; list elements non-null and non-blank, no duplicates, at most 20 items of at most 100 characters; `fullName` at most 100 characters; all 422). Needs `shared/dto-specs/authentication/CompleteRegistrationRequest.md` and `shared/dto-specs/profile/UpdateProfileRequest.md` updated first, then the Flutter validators. | AP-1, AP-2, AP-3 |
| D2 | Meal analysis rate limit: the numbers (proposal: 20 per hour and 50 per day per user), where the counter lives (a Firestore document, which works with several instances; in memory works only while Render runs one instance), and adding `429` to `shared/api-contracts/meal-analysis.md`. | MA-1 |
| D3 | After the live check in MA-2: lower the meal image limit to 3.75 MiB (contract change) or downscale on the server (no contract change, more work). | MA-2, MA-3 |
| D4 | Permission to change `ai/AnthropicVisionProvider.java` (under `ai/`, outside this session's `ai/meal` scope) for the retry and the provider-400 mapping. | MA-3, MA-4 |
| D5 | Apply the Tomcat and Jackson version overrides before the freeze; plan the Spring Boot 4.0 upgrade after it. | CC-2, CC-3 |
| D6 | Accept for the freeze: no token-revocation check (AP-4), and idempotent `201` for a repeated `complete-registration` (AP-5, document only). | AP-4, AP-5 |

---

## Meal Analysis

### Summary

The implementation matches `shared/api-contracts/meal-analysis.md` and the four DTO specs for paths, envelopes and
status codes (`201` completed, `422` with `data` for an analysis that ends `FAILED`, `500` with the standard AI
message for a provider failure, `404` for a missing or foreign meal):

- **Authentication and ownership.** All four endpoints need a token (deny-by-default security; pinned by
  `MealAnalysisHttpTests.allEndpointsRequireAuthentication`). The uid comes only from the token. `find` checks `uid`
  before mapping the document, so a foreign meal and a missing meal both give the same `404`
  (`MealAnalysisHttpTests.anotherOwnerAndMissingIds…`). The storage path is never in a DTO.
- **Input validation.** Exactly one non-empty image; 5 MiB checked on the declared size and again on the bytes
  actually read; the type comes from the file signature (JPEG, PNG, WebP), never from the client's `Content-Type`;
  `mealName` ≤ 200 and `notes` ≤ 2000 characters. All of these run before any AI call or storage write.
- **Prompt injection.** The system prompt treats all text in the image as untrusted. `mealName` and `notes` go to the
  model as JSON-encoded data marked untrusted, and the review prompt treats the draft the same way. The reply is parsed
  strictly: the exact field set, no duplicate keys, no trailing tokens, `riskLevel` must be `UNKNOWN`, `confidence`
  must be `null`, at most 30 foods, names ≤ 200 and summary ≤ 2000 characters, the whole reply ≤ 16,000 characters.
  Injected text can therefore change only the food names and the summary text, never the structure (see Known
  limitations).
- **AI reliability and cost.** Timeouts are 5 s to connect and 30 s to read; `max_tokens` is 2048. The review call is
  off by default and skipped for `FAILED`. Provider response bodies are never kept in exceptions.
- **Storage.** The image is stored only after the analysis returns, at `users/{uid}/meal-images/{mealId}/original`. A
  failed document write is checked first, and the image is removed only if the document really does not exist.
  Delete removes the image, then the document.
- **Logs.** Exception class names and the `HttpStatus`/`AiProviderException.Reason` enum names only. No meal names,
  notes, image bytes or AI text.

There is no Flutter meal screen yet (`mobile-app/lib/features/meals/` holds only `.gitkeep` files), so the feature can
only be demonstrated through the API.

### Findings

| ID | Severity | Area | File:line | Finding | Proposed fix | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| MA-1 | Medium | Cost control / abuse | `meal/MealAnalysisController.java:45-61`, `meal/MealAnalysisService.java:46-86` | No per-user limit on `POST /api/v1/meals/analyze`. Each request makes one paid vision call (two with `MEAL_AI_REVIEW_ENABLED=true`) and stores one image. Anyone can create a Firebase account (email sign-up is open) and repeat the call without limit. `AiTokenUsageTracker` counts tokens in memory, but nothing reads or reports the totals. | Check a per-uid limit before the AI call and return `429` with a fixed message (D2). Log daily token totals at INFO (counts only). Set a monthly spend limit on the Anthropic workspace as a backstop. | M | Proposed |
| MA-2 | Medium (to verify) | Reliability (demo-visible) | `meal/MealAnalysisService.java:28`, `ai/AnthropicVisionProvider.java:19,45-50` | The 5 MiB limit applies to the raw bytes, but the image is sent base64-encoded, about 4/3 larger. Anthropic's per-image limit is 5 MB, and its rejection messages appear to measure the base64 data. If so, images of about 3.75–5 MiB pass backend validation, the provider returns `400`, and the user gets `500 "Unable to generate a response…"`. Phone photos are commonly 2–6 MB. **Not verified live in this review.** | First, run `MealAiLiveTest` with a 4.5 MiB JPEG (`MEAL_TEST_IMAGE`). If confirmed, either lower the limit to 3.75 MiB (contract, DTO spec, `docs/API_STRUCTURE.md`) or downscale on the server before sending (D3). When the Flutter screen is built, compress on pick (`image_picker` `maxWidth: 1568`, `imageQuality: 85`). | S / M | Proposed |
| MA-3 | Medium | Contract / validation | `meal/MealAnalysisService.java:132-144`; `shared/dto-specs/Meal-Analysis/AnalyzeMealRequest.md` (Validation Rules: "Image readability") | Only the first bytes are checked. A truncated or corrupt image with a valid signature, or one beyond the provider's pixel limit (8000 px per side), passes validation. The provider rejects it (`INVALID_REQUEST`), and the client gets `500` for its own bad input. The DTO spec says readability is validated. | Read the image header before the AI call (PNG `IHDR`, JPEG `SOFn`, WebP `VP8`/`VP8L`/`VP8X`; no full decode needed). Unreadable → `400` `errors[0] = {field: "image", message: "Meal image could not be read."}`. Too many pixels → `400`, or downscale (D3). Map a provider `400` to the same response (D4). | S–M | Proposed |
| MA-4 | Medium | Reliability | `ai/AnthropicVisionProvider.java:64-86`, `ai/AnthropicVisionConfiguration.java:27-33` | No retry. One `429`, `529` (overloaded) or `5xx` from the provider, or one connect failure, becomes a `500` for the user. The chat provider does retry (`AnthropicProviderException.attemptCount`). With review enabled, a failure of the second call discards the first, already-paid result. | One retry with jittered backoff for `429`/`5xx`/`529` and connect failures, honouring `retry-after`, with a total time budget (e.g. 45 s). Never retry a read timeout (cost). The file is under `ai/` (D4). | S | Proposed |
| MA-5 | Low | Correctness | `ai/meal/MealAiResponseParser.java:57-67` | `estimatedCalories` has no upper bound: any `int` up to 2,147,483,647 is stored and shown. | Above a plausible ceiling for one photo (e.g. 10,000 kcal), store `null` (or reject with `INVALID_CALORIES`). | S | Proposed |
| MA-6 | Low | Error codes | `meal/FirebaseMealStore.java:86-95` | `find` rejects only `/`. Ids such as `__x__`, or ids over 1,500 bytes, reach Firestore, which rejects them → `MealStorageException` → `500` instead of `404`. Reports, alerts, chat and devices use `FirestoreDocumentIds.isDirectDocumentId`, but that helper is package-private in `firebase.repository`. | Apply the same rule (make the helper public, or move it to a shared package) and return empty for invalid ids. | S | Proposed |
| MA-7 | Low | Robustness | `meal/FirebaseMealStore.java:103-116` | `toResponse` assumes every field exists. A document without `status`, `detectedFoods` or `createdAt` throws a `NullPointerException`, so one bad document makes `GET /api/v1/meals` fail with `500` for that user. Only the backend writes these documents today, but the planned schema change will leave old and new shapes side by side. | Map defensively. Skip the document with a WARN that carries only the `mealId`, or use documented defaults. Add a test with a partial document. | S | Proposed |
| MA-8 | Low | Error body | `common/exception/GlobalExceptionHandler.java:136-142`, `meal/MealAnalysisService.java:113-130` | Two different `413` bodies. 5–6 MB gives `"Validation failed."` with `errors[0].field = "image"`. Above the 6 MB multipart limit gives `"Uploaded file exceeds the maximum allowed size."` with `errors: null`. | Document both in the contract, or return the meal body for `MaxUploadSizeExceededException` on `/meals/analyze` (as `handleMalformedUpload` already does per path). | S | Proposed |
| MA-9 | Low | Observability | `meal/MealAnalysisService.java:73-84`, `meal/MealAnalysisController.java:90-99` | Storage failures and failed upload cleanups are logged without the `mealId`, so an orphaned image cannot be traced from the logs. | Add the `mealId` (an opaque id, which the logging rule allows) to both WARN lines. | S | Proposed |

### Tests

| Area | Tests |
|------|-------|
| `com.repocare.backend.meal` (`MealAnalysisServiceTests` 6, `MealAnalysisHttpTests` 5, `FirebaseMealStoreTests` 2) | 13 |
| `com.repocare.backend.ai.meal` (`MealAiAnalyzerTest` 5, `MealAiContextTest` 2, `MealAiResponseParserTest` 6, `ReviewedMealAiAnalyzerTest` 4) | 17 |
| `ai/MealAiLiveTest` (live provider; off by default) | 1 |
| `ai/AnthropicVisionProvider` | **0** |
| **Total** | **30**, plus 1 live test |

Counts are test methods (`@Test`/`@ParameterizedTest`) counted in the source; the suite was not run, because nothing
was changed.

Top missing tests:

1. `AnthropicVisionProvider` unit tests: HTTP status mapping (401/403, 429, 5xx, 529, other 4xx), `stop_reason` other
   than `end_turn`, a missing text block, usage recording, and a read timeout → `TEMPORARY_FAILURE`. None exist today.
2. A live check with a 4–5 MiB JPEG (settles MA-2).
3. `FirebaseMealStore` with the fake Firestore: save/list/delete round trip, a partial document (MA-7), reserved and
   overlong ids (MA-6).
4. Spoofed signatures: `RIFF` without `WEBP`; a valid signature with a truncated body (MA-3).
5. `Accept-Language: ar` at the HTTP boundary, choosing the Arabic summary prompt (service-level only today).

### Known limitations

- Analysis is synchronous on the request thread: up to about 35 s, or about 70 s with review, per request. There is no
  `PROCESSING` state (contract decision).
- Prompt injection: text in the image can still shape food names and the free-text `nutritionSummary` (for example a
  phone number or a health claim). The structure, the enums and the lengths are enforced; the content is not filtered.
- `riskLevel` is always `UNKNOWN` and `confidence` always `null` (contract); calories are approximate.
- `GET /api/v1/meals` has no pagination (contract) and reads all of the user's meal documents, sorted in Java.
- Meal images are kept until the user deletes the meal; there is no retention policy and no account-deletion
  cleanup.
- A blank `mealName` is stored as sent (not trimmed or nulled).
- No Flutter meal screen; AI Chat's meal context is a stub
  (`ai/context/PersonalContextRetrievalService.java:443-452`).

### Notes for the planned follow-up (food categories and backend meal notes)

Not a design; these are the parts of the current code that will make that change harder:

1. **The API DTO reuses the AI types.** `meal/dto/MealAnalysisResponse.java:10-14` exposes `MealAiResult.Status`,
   `MealAiResult.DetectedFood` and `MealAiResult.RiskLevel` directly. Adding a `category` to `DetectedFood` changes
   the AI parser contract and the public API in one step. Introduce API-owned DTOs first.
2. **The schema is enforced in three places that must change together.** The system prompt
   (`ai/meal/MealAiPromptBuilder.java:63-96`), the review prompt (`ai/meal/ReviewedMealAiAnalyzer.java:72-97`) and
   the parser's exact field set (`ai/meal/MealAiResponseParser.java:34-36,78`). Any mismatch makes every analysis
   fail with `INVALID_FIELDS` → `500`.
3. **`notes` is not stored.** It is accepted, length-checked and sent to the AI, but `FirebaseMealStore.save`
   (`meal/FirebaseMealStore.java:55-74`) writes from the response record, which has no notes field. Backend notes
   need a Firestore field, a DTO field and a contract change. Also decide whether notes stay AI input (part of the
   prompt-injection surface) or become stored only.
4. **The document mapping is strict** (MA-7). Old documents without the new fields will break the history list
   unless the mapping tolerates missing fields.
5. **There is no update path.** Documents are written once with `create`. Editing notes needs a new endpoint, an
   ownership check and an `updatedAt` rule.
6. **The analyzers are built with `new`** in `meal/MealAnalysisService.java:41-42` rather than injected, so new
   category logic cannot be swapped or mocked on its own. The `mealName`/`notes` length rules are duplicated in
   `meal/MealAnalysisService.java:49-50` and `ai/meal/MealAiAnalyzer.java:40-41`.

---

## Auth and Profile

### Summary

`GET /api/v1/auth/me`, `POST /api/v1/auth/complete-registration`, `GET /api/v1/profile` and `PUT /api/v1/profile`
match `shared/api-contracts/authentication.md`, `shared/api-contracts/profile.md` and their DTO specs for paths,
messages, status codes and response shapes:

- **Token verification.** `FirebaseAuthenticationFilter` accepts only `Bearer <token>` with one token and verifies it
  with the Firebase Admin SDK `verifyIdToken`. A malformed header or an invalid token → `401` with the standard body;
  nothing about the token is logged. The uid comes only from the verified token: a `uid` in the request body is
  ignored (`AuthControllerIntegrationTests.completeRegistrationUsesAuthenticatedPrincipalUidInsteadOfRequestBody`).
- **Registration completion.** One batch: a merge of `users/{uid}` (keeps `photoUrl`, an existing `createdAt` and
  the embedded FCM registrations) and a set of `healthProfiles/{uid}`. A second call on a completed account writes
  nothing.
- **Profile.** Read and update need a completed registration (otherwise `404 "Profile not found."`). The update
  merges the user document (FCM registrations survive) and keeps omitted lists. No Firestore internals are exposed.

The findings concern the input rules, which feed the Heart Health Score, report demographics and AI Chat context.

### Findings

| ID | Severity | Area | File:line | Finding | Proposed fix | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| AP-1 | High | Data correctness (health score) | `profile/dto/UpdateProfileRequest.java:15-29`, `auth/dto/CompleteRegistrationRequest.java:15-30`, `healthsummary/score/HeartHealthScoreCalculator.java:42-48` | Profile update accepts any positive age, height and weight; registration requires age 1–120, height > 30 cm and weight > 1 kg. A user who enters height `1.75` (metres) on the edit page gets BMI ≈ 228,571. That falls in the "BMI ≥ 40" band (0 points) and lowers the Heart Health Score and Overall Status on the dashboard. The code matches each spec (`UpdateProfileRequest.md`: "greater than zero"); the two `shared/` specs disagree. Flutter's edit page also checks only `> 0`. | One set of plausible bounds for both endpoints, `422` per field (D1). Update both DTO specs in `shared/` first, then the Flutter validators. | S (+ shared and Flutter) | Proposed |
| AP-2 | Medium | Data correctness / availability | `auth/dto/CompleteRegistrationRequest.java:32-34`, `profile/dto/UpdateProfileRequest.java:31-41`, `common/validation/NoDuplicateValuesValidator.java:12-24`, `firebase/repository/FirestoreHealthProfileRepository.java:143-153`, `profile/ProfileService.java:38,62` | A list containing `null` (e.g. `"allergies": [null]`, or `"chronicConditions": [null]` at registration) passes validation and is stored. Every later read rejects it. `GET` and `PUT /api/v1/profile` both read the document first and return `500`, so the user cannot repair it through the API. Health Summary and AI Chat profile context fail as well. Registration lists have no element rules at all, not even the duplicate check that the update spec requires. | Reject `null`/blank elements with `422` (e.g. `List<@NotBlank String>` on both DTOs) and add `@NoDuplicateValues` to registration (D1). Optionally let the reader skip invalid elements with a WARN carrying only the uid, so existing bad data can be repaired. | S | Proposed |
| AP-3 | Medium | Input limits / cost | `auth/dto/CompleteRegistrationRequest.java:12-34`, `profile/dto/UpdateProfileRequest.java:12-41`, `ai/context/PersonalContextRetrievalService.java:426-441` | There is no maximum length for `fullName`, list sizes or list elements, and JSON bodies have no size cap (only multipart is limited). The profile lists are copied into every AI Chat profile context, so an oversized list inflates every chat prompt (cost). A document near Firestore's 1 MiB limit makes writes fail with `500`. | `@Size` limits → `422` (D1), recorded in both DTO specs. | S | Proposed |
| AP-4 | Low | Security | `security/FirebaseAdminTokenVerifier.java:22` | No revocation check: after a password reset or an account disable, existing ID tokens keep working until they expire (up to 1 hour). Already documented as deferred (`backend/README.md:58`). | Accept for the freeze (D6), or use `verifyIdToken(token, true)` later, at the cost of one Auth lookup per request. | S | Proposed |
| AP-5 | Low | Contract | `auth/AuthService.java:46-48` | A repeated `complete-registration` on a completed account returns `201 "Registration completed successfully."` and silently ignores the new body. The contract does not describe this case. | Document the idempotent behaviour in `shared/api-contracts/authentication.md` (D6). | S | Proposed |
| AP-6 | Low | Data freshness | `auth/AuthService.java:55-62`, `auth/AuthService.java:79-88` | The email is stored once, at registration. After an email change in Firebase Auth, `/auth/me` and `/profile` still return the stored address. | Refresh `email` from the verified token on registration and profile update, or prefer the token's email in responses. | S | Proposed |

### Tests

| Area | Tests |
|------|-------|
| `AuthControllerIntegrationTests` (`/auth/me`, `complete-registration`: 401, uid source, document shapes, partial notification-only user, invalid body, already complete) | 14 |
| `ProfileControllerIntegrationTests` 13, `ProfileControllerTests` 2 | 15 |
| Firestore: `FirestoreUserRepositoryTests` 3, `FirestoreHealthProfileRepositoryTests` 5, `FirestoreProfileUpdateRepositoryTests` 2, `FirestoreRegistrationCompletionRepositoryTests` 2 | 12 |
| **Total** | **41** |

Top missing tests:

1. A `null` list element at registration and on update → `422`, and nothing written (AP-2).
2. Boundary parity between registration and update for age, height and weight (AP-1).
3. Oversized `fullName` and lists → `422` (AP-3).
4. An expired or wrong-project token through the real `FirebaseAdminTokenVerifier` → `401` (only a mocked verifier is
   tested).

### Known limitations

- Email verification is not required for any endpoint (the authentication contract lists it as future).
- There is no account-deletion endpoint, so the user's Firestore and Storage data are not removed when a Firebase
  account is deleted (future endpoint in the contract).
- Two concurrent `complete-registration` calls both write; the last write wins, which is harmless because both carry
  the same user's data.

---

## Cross-cutting

### Summary

- **Security filters.** Stateless; CSRF, HTTP Basic, form login and logout are off (no cookies are used). The rule is
  deny-by-default (`security/SecurityConfig.java:46-54`). Only three requests are public: the error dispatch,
  `/actuator/health`, and the Google Health OAuth callback. Any new controller is therefore protected automatically.
  The Firebase filter runs only inside the security chain (its servlet registration is disabled), and Spring
  Security's default response headers are kept.
- **CORS.** None is configured, so a browser on another origin cannot call the API (its preflight gets `401`). This is
  correct for the mobile app and means Flutter web is not a supported client.
- **Error body.** Exception handlers, the `401` entry point, the `403` handler and `RepoCareErrorController` all
  return `{success, message, data, errors, timestamp}`. `5xx` messages are fixed strings, and exception messages,
  paths and stack traces are never returned.
- **Request logging.** One line per request: method, path without the query string, status and duration, with
  `[requestId, uid]` from the MDC. No headers (other than `X-Request-Id`) and no bodies are read. An unhandled
  exception's stack trace is logged exactly once. Application log lines use class names, enum names and opaque ids.
  The exception is CC-1, which comes from a Spring framework logger.
- **Configuration and secrets.** `backend/.env` is optional, is not loaded under the `test` profile, and is ignored by
  Git and Docker. Credentials errors never echo the file path or its content. A scan of tracked files and Git history
  found no keys or credential files; the only matches are generated test fixtures. `backend/README.md:71-76` names
  the Firebase project and the Document AI processor id; these are identifiers, not secrets.
- **CI.** Backend tests run on every push and pull request touching `backend/**`, and the Docker build on Render runs
  them again.

### Endpoints and authentication

Every endpoint needs `Authorization: Bearer <Firebase ID Token>` except the three marked **Public**. Each public one is
intentional, and none is unintentionally public.

| Group | Method and path (`/api/v1` prefix unless shown) | Auth | Notes |
|-------|--------------------------------------------------|------|-------|
| Health check | `GET /actuator/health`, `/actuator/health/**` | **Public** | Intentional (Render health check). Only `health` is exposed; `show-details: never`. |
| Error dispatch | `/error` | **Public** for container error dispatches only | A direct client request to `/error` still needs a token. |
| Google Health | `GET /devices/google-health/callback` | **Public** | Intentional: Google redirects the browser without a Firebase token; the single-use, hashed OAuth state authenticates it. Exists only when `REPOCARE_GOOGLE_HEALTH_ENABLED=true`. |
| Google Health | `POST /devices/google-health/connect`, `GET …/status`, `DELETE …/connection`, `POST …/sync`, `DELETE …/data`; `GET /sensor-readings/daily`, `/samples`, `/sessions` | Token | Only when Google Health is enabled. |
| Auth | `GET /auth/me`, `POST /auth/complete-registration` | Token | |
| Profile | `GET /profile`, `PUT /profile` | Token | |
| Medical Reports | `POST /reports`, `GET /reports`, `GET /reports/{reportId}`, `GET /reports/{reportId}/file`, `POST /reports/{reportId}/retry`, `DELETE /reports/{reportId}` | Token | |
| Report Insights | `GET /reports/{reportId}/insight` | Token | |
| Health Summary | `GET /health-summary` | Token | |
| Alerts | `GET /alerts`, `PATCH /alerts/{alertId}/status` | Token | |
| Notifications | `PUT /notifications/registration`, `DELETE /notifications/registration/{installationId}` | Token | |
| Meal Analysis | `POST /meals/analyze`, `GET /meals`, `GET /meals/{mealId}`, `DELETE /meals/{mealId}` | Token | |
| Devices | `GET /devices`, `GET /devices/{deviceId}`, `POST /devices/register` | Token | |
| Sensor Readings | `GET /sensor-readings`, `GET /sensor-readings/latest`, `POST /sensor-readings` | Token | |
| Medtronic | `POST /devices/medtronic/sync`, `GET …/glucose/latest`, `GET …/glucose`, `POST …/connect`, `GET …/status`, `DELETE …/connection` | Token | Only when `REPOCARE_MEDTRONIC_ENABLED=true`. |
| Medtronic (dev only) | `POST /devices/medtronic/connect/complete` | Token | Also needs `REPOCARE_MEDTRONIC_MANUAL_COMPLETION_ENABLED=true`; must stay off on shared deployments (CC-6). |
| AI Chat | `POST /ai-chat/sessions`, `GET /ai-chat/sessions`, `GET /ai-chat/sessions/{sessionId}`, `DELETE /ai-chat/sessions/{sessionId}`, `POST /ai-chat/sessions/{sessionId}/messages` | Token | |
| Trends | `GET /trends` | Token | |

Hardware gateway ingestion (`/hardware/readings`) has a contract but no controller, so it is not exposed.

### Findings

| ID | Severity | Area | File:line | Finding | Proposed fix | Effort | Status |
|----|----------|------|-----------|---------|--------------|--------|--------|
| CC-1 | High | Privacy (logs) | `common/exception/GlobalExceptionHandler.java` (no handler for `HttpMessageNotReadableException`); `backend/src/main/resources/application.yml:124-131` | A JSON body with a wrong-type value is logged at WARN, including the rejected value. Spring's `DefaultHandlerExceptionResolver` logs `Resolved [<exception>]` for the framework exceptions it handles (this repo's test output shows such a line for another exception type), and Jackson's message contains the value. Checked with jackson-databind 2.21.4: `"weightKg":"85kg"` → `Cannot deserialize value of type java.lang.Double from String "85kg"`. This affects every JSON endpoint: registration and profile (age, height, weight), sensor readings (values), alert status and AI Chat. It breaks the rule that logs never contain health values. The response itself is fine (`400 "Bad request."` with the standard body). | Add a `GlobalExceptionHandler` method for `HttpMessageNotReadableException` that keeps today's `400` body and logs the class name only. Also set `org.springframework.web.servlet.mvc.support.DefaultHandlerExceptionResolver` to `ERROR` in `application.yml`. Add a log-capture test that sends a health value. | S | Proposed |
| CC-2 | High | Dependencies (CVEs) | `backend/pom.xml:10` (Spring Boot 3.5.16 manages Tomcat 10.1.55 and Jackson 2.21.4) | An OSV check on 2026-11-25 of the 161 runtime dependencies found 38 advisories in 13 packages. Two packages sit on the inbound request path. **tomcat-embed-core 10.1.55:** 5 Critical, 1 High, 1 Moderate, fixed in 10.1.56–10.1.59. Several concern DIGEST/FORM authentication, the rewrite valve and HTTP/2 SNI, which RepoCare does not use, but CVE-2026-55276, CVE-2026-65182 and CVE-2026-55956 are general. **jackson-core/-databind 2.21.4:** 5 High (parser denial of service), fixed in 2.21.7. Any signed-in user's JSON body is parsed, and sign-up is open. Spring Boot 3.5.16 is the last 3.5.x on Maven Central, so a Boot patch bump will not fix these. | Override in `pom.xml` properties: `tomcat.version` 10.1.62 and `jackson-bom.version` 2.21.9 (latest on Maven Central today). Run the full suite and redeploy. Plan Spring Boot 4.0 after the freeze (L). (D5) | S | Proposed |
| CC-3 | Low | Dependencies (not reachable or outbound only) | `backend/pom.xml`, `carelink-bridge/package.json:20` | Other advisories: spring-webmvc 6.2.19 (2 Critical, in SSE fragment rendering and `XsltView`, neither used; fixed only in 7.0.9); Netty 4.1.135 (SPDY, WebSocket, CORS, Bzip2, SNI; used only by outbound Google clients); httpclient5 5.5.2 and httpcore5 5.3.6 (outbound); guava 33.5.0 (Java deserialization, not used); opentelemetry-api 1.49.0; log4j-api 2.24.3 (`MapMessage` JSON, while Logback is the logger). In carelink-bridge, `npm audit` reports `qs` 6.16.0 (Moderate denial of service, fixed in 6.17.1). | Accept for the freeze. Bump `qs` to 6.17.1. Pick up Netty and httpcore fixes with the Boot 4 upgrade. | S | Proposed |
| CC-4 | Low | CI | `.github/workflows/backend-ci.yml:14-40` | Backend CI has no `permissions:` block (the token gets the repository default, possibly write access) and no `timeout-minutes`; the bridge workflow has both. No dependency or secret scanning runs, which is how CC-2 went unnoticed. The Flutter app (54 test files) has no CI job. | Add `permissions: contents: read` and `timeout-minutes: 30`. Add Dependabot (maven, npm, github-actions) or an OSV scan step. Add a `flutter analyze` + `flutter test` workflow. | S–M | Proposed |
| CC-5 | Low | Configuration docs | `ai/AnthropicAiConfiguration.java:50,67-71`, `ai/AnthropicVisionConfiguration.java:22-25`, `ai/embedding/GeminiEmbeddingConfiguration.java:23,39-44`; `docs/DEPLOYMENT.md:180-190`, `docs/LOCAL_DEVELOPMENT.md:83-87`, `backend/.env.example:77,83` | `ANTHROPIC_API_KEY` and `GEMINI_API_KEY` are both required for the backend to start (outside the `test` profile their beans throw when the value is blank). The docs say "Required when … enabled" and "Future Mayo RAG embedding support will require". A fresh local run or deploy without `GEMINI_API_KEY` fails at startup. | State in all three files that both keys are required at startup. | S | Proposed |
| CC-6 | Low | Configuration docs | `docs/LOCAL_DEVELOPMENT.md:29`, `backend/.env.example`, `docs/DEPLOYMENT.md:127-197` | `.env.example` is described as listing every variable, but it has no `REPOCARE_MEDTRONIC_*` entries (`application.yml:79-119`). `DEPLOYMENT.md` omits `MEAL_AI_MODEL`, `MEAL_AI_REVIEW_ENABLED`, the multipart limits, and the Medtronic flags that must stay off on shared deployments (`manual-completion-enabled`, `emulator-capture.enabled`). | Add the missing variables with their defaults. In `DEPLOYMENT.md`, list the dev-only flags that must stay `false` on Render. | S | Proposed |
| CC-7 | Low | Docs (stale status) | `README.md:620,630,642,654`, `docs/PROGRESS.md:33`, `backend/README.md:3,60` | README and PROGRESS still call Meal Analysis "PROVISIONAL / NOT YET IMPLEMENTED" (the backend is implemented; the Flutter screen is not). README also says Health Alerts status mutation is "not yet implemented" and Report Insights "generation workflow remains incomplete". `backend/README.md` calls the backend a "foundation" with "thin authenticated read APIs". | Update the status lines to match `docs/API_STRUCTURE.md` and the code, e.g. Meal Analysis: "Backend implemented; Flutter UI not built". | S | Proposed |

### Tests

| Area | Tests |
|------|-------|
| `security` (`SecurityIntegrationTests`: public health check, 401 without/malformed/invalid token, principal uid, 403 body) | 7 |
| `common.exception` (`ErrorDispatchEmbeddedServerTests` 6, `AiChatExceptionHandlerTests` 4, `GlobalExceptionHandlerLoggingTests` 3) | 13 |
| `common.logging` (`RequestLoggingFilterIntegrationTests` 9, `RequestLoggingEmbeddedServerTests` 1) | 10 |
| `config` (`FirebaseCredentialsLoaderTests` 4, `FirebaseAdminConfigMessagingTests` 1) | 5 |
| **Total** | **35** |

Top missing tests:

1. **A route inventory test.** Read every mapping from `RequestMappingHandlerMapping` and assert `401` without a
   token, except an explicit allow list. Today only Meal, Auth, Profile and a few other features check `401` for their
   own paths, and `SecurityIntegrationTests` uses a test-only path.
2. A log-capture test: a malformed JSON body carrying a health value must not appear in any log line (CC-1).
3. A CI dependency scan that fails on new High or Critical advisories (CC-2, CC-4).

### Known limitations

- The dependency check covers the backend runtime classpath (OSV) and the carelink-bridge production packages
  (`npm audit`) as of 2026-11-25. Flutter packages were not audited (no advisory tool in the repo).
- No CORS configuration, so browser clients are unsupported (intended for the mobile-only prototype).
- Render's free instance sleeps; the first request after idle is slow. Not changed by this review.
