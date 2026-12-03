# Glucose Intelligence — Phase 6: Personalized Meal Intelligence

Status: implemented on `feature/glucose-intelligence`, on top of the approved Phase 5 commit `ad91d06`. Not committed
until the owner approves. Phase 7 has not started.

## Validation status

| Validation | State |
| --- | --- |
| Backend unit tests: response analysis, service over real canonical ingestion, HTTP boundary, feature flag | **Completed** — all pass (§12) |
| Local Firestore emulator: real transactions, concurrency, demo flow, bounded reads and performance | **Completed** — 3/3 pass, every test document deleted (§12.3) |
| Full backend suite `./mvnw -B clean test` | **Completed** — see §12.4 |
| Flutter analysis and widget tests | **Completed** — see §12.5 |
| Real Nightscout or CareLink data | **Not used** — not needed for this phase; synthetic data only |
| Production Firestore, Render, physical phone, screenshots | **Not done** |

## In one paragraph (for the defense)

Inside Glucose Insights, a user records what they ate in two ways: by answering a suggestion created from a recent
carbohydrate entry in Nightscout ("60 g carbohydrates recorded 20 minutes ago. What did you eat?"), or by logging a meal
manually at any time, also without Nightscout. Each meal gets a reusable name ("Chicken Shawarma") and every occurrence
keeps its own time and optional carbohydrate amount. For each occurrence the app shows, from the stored sensor data,
what happened in the four hours after it: the glucose before the meal, at +1 h to +4 h, and the observed peak, with gaps,
pending values and overlapping meals shown as such. When a clear high or low was observed, the app asks one optional
question ("Did you eat anything else?"). Repeated occurrences of the same meal with similar carbohydrate amounts are
compared hour by hour, and a recurring observation is reported only with enough evidence. Everything is a factual
description: no cause, no prediction and never anything about doses.

## 1. Scope and ownership

In scope: the meal library, meal logs, recent-carbohydrate suggestions, the four-hour response, overlap and context,
one follow-up question, repeated-meal comparison and recurrence, the API, the Flutter UI (English/Arabic) and tests.

Unchanged and not used: the team's Meal Analysis feature (`com.repocare.backend.meal`, collection `mealAnalyses`,
`/api/v1/meals/**`), AI chat, RAG, reports, Google Health, RepoCare Band, authentication. No LLM calls, image
recognition, food database, calorie calculation, dosing logic, notifications, background jobs or new services.
Shared files touched narrowly: `application.yml` (feature flag), the Flutter router (three routes), the localization
files, `shared/api-contracts/glucose.md` (status line).

## 2. Product flow

**Record → Understand → Personalize.** On Glucose Insights a compact "Meals" block offers *Log meal* and *My meals*,
plus at most one suggestion card and one question card. Three views: suggestions/question (on Glucose Insights), *My
meals* (history and the prompt setting) and the meal detail (response, context, comparison).

- **Suggestion:** "60 g carbohydrates recorded 20 minutes ago. What did you eat?", with "This is the recorded
  carbohydrate amount, not verified nutrition. It may not be a meal." Actions: *Choose meal* (opens the form with the
  recorded time and amount prefilled), *Not a meal*, *Skip*, and *Yes, link it* when one manual log is a credible
  match.
- **Manual log:** choose or create a meal, the actual eating time (default now; past dates allowed), optional
  carbohydrate. Works for CSV-only and disconnected users and before any glucose data exists.

## 3. Identity, matching and the prompt lifecycle

- **Meal identity:** `mealId` (random, server-generated). The name can be renamed; occurrences reference the id, so
  history follows. Duplicate check on a normalized name (NFKC, case folded, Arabic diacritics and tatweel removed,
  whitespace collapsed) among active meals; similar names are different meals. Archived meals keep their history.
- **Occurrence identity:** `logId` = the client's `requestId`. Repeating a request returns the stored log
  (`replayed: true`), so retries never duplicate.
- **Event identity:** a suggestion refers to a canonical treatment by provider, connection and the canonical
  `recordKey` (stable across Nightscout revisions). The opaque token is always re-verified against the user's own
  canonical records: countable, carbohydrate > 0, at most 24 h old, Nightscout source of this user.
- **One event → one log:** the decision document of the event is created in the same Firestore transaction as the log.
  A second confirmation (another request id, concurrently or later) gets `409 EVENT_ALREADY_DECIDED`. Removing the log
  deletes the decision in the same transaction, so the event becomes available again.
- **Suggestions:** only countable Nightscout carbohydrate events from the last 24 h without a decision, newest first, at
  most 3 shown. CSV imports never produce suggestions; an older backfill never appears; a decision (`LOGGED`,
  `NOT_A_MEAL`, `SKIPPED`) is durable, so reloads, retries, reconnects and imports never replay it. Expired suggestions
  never come back; manual logging stays available. Insulin-only events, automatic corrections and glucose rises are
  never suggested; meal names are never inferred.
- **Linking:** an unlinked manual log within 90 min of the event is offered only when it is the single candidate.
  Similar time or amount never merges anything automatically; linking is explicit and idempotent.
- **Source changes:** a later deletion, supersession or conflict of the linked event is shown as
  `sourceEvidence: INVALIDATED` (or `NOT_FOUND`); the user's confirmed log, time and amount are kept.
- **No canonical writes:** saving a meal never creates a carbohydrate or insulin record. A CSV copy of the linked
  Nightscout entry is recognized by the Phase 4 reconciler and is not a second meal.
- **Preference:** one in-feature switch ("Meal suggestions and questions") disables both suggestions and automatic
  questions. Prompts exist only inside the app; nothing is delivered while it is closed.

## 4. Storage (backend-only Firestore collections)

| Collection | Document id | Fields |
| --- | --- | --- |
| `glucoseMeals` | `{uid}_{mealId}` | `uid, mealId, name, normalizedName, archived, createdAt, updatedAt` |
| `glucoseMealLogs` | `{uid}_{logId}` | `uid, logId, mealId, eatenAt, carbsGrams, carbsOrigin (RECORDED/USER_ENTERED), note, origin (MANUAL/SUGGESTION), sourceEvent {provider, connectionId, recordKey, eventAt, recordedCarbsGrams}, context {answer, foodAt, description, factors[≤5], note, viaQuestion, answeredAt}, followUp (ANSWERED/SKIPPED), followUpAt, createdAt, updatedAt` |
| `glucoseMealEvents` | `{uid}_{sha256(provider_connection_recordKey)[0..40]}` | `uid, provider, connectionId, recordKey, eventAt, decision (LOGGED/NOT_A_MEAL/SKIPPED), logId, decidedAt` |
| `glucoseMealPreferences` | `{uid}` | `uid, promptsEnabled, updatedAt` |

- One small document per meal, log, decided event and user; no growing arrays. No glucose values, curves or derived
  metrics are stored: responses are computed from the canonical records on every request, so later syncs, imports,
  corrections and answers always apply.
- Bounds: 300 meals per user; list queries capped (logs 200, comparison 500 candidates / 12 analysed); text limits 60
  (name), 200 (note), 120 (description).
- Atomic rules (transactions): unique active name; one log per request id; one decision per event; log + decision
  created and removed together; link of an existing log; context and question state updated on the stored log.
- **Indexes (production):** two composite indexes on `glucoseMealLogs`:
  1. `uid` ASC, `eatenAt` DESC (history and windows);
  2. `uid` ASC, `mealId` ASC, `eatenAt` DESC (comparison).
  Other queries use automatic single-field indexes. The emulator needs no indexes.
- **Security rules:** clients get no access to the four collections (backend Admin SDK only). Add them to the deny list
  if the console rules are not already deny-all.
- **Deletion:** removing a log deletes its document and its event decision. Archived meals and "not a meal"/"skipped"
  decisions remain. There is no whole-account meal deletion in this phase (§14).

## 5. Data used for a response

- Window: from the confirmed meal time `t0` to `t0 + 4 h` (all meals), plus the 4 h before `t0` for earlier intake and
  the pre-meal reading. UTC instants and elapsed time only: DST and midnight do not change any interval.
- **One source per occurrence:** countable CGM of the source with the most readings in `[t0 − 15 min, t0 + 4 h)`
  (ties: Nightscout, then CSV, then source id), exactly the Phase 5 quality rules. Never spliced across sources, meter
  readings never used, nothing interpolated. Other sources with readings are listed in `excludedSources`.
- Observed-through time: an import up to its last reading plus 5 min, a sync source also up to its last successful
  synchronization, never after now (Phase 5 rule). Unobserved time is pending, never missing.

## 6. Measurements (methodology `meal-response-1`)

| Item | Rule |
| --- | --- |
| Pre-meal glucose | the closest reading at or before `t0` within **15 min** |
| Short pre-meal trend | pre-meal value minus the reading nearest to 30 min earlier (±10 min), if any |
| +1 h … +4 h | the reading nearest to the target within **±10 min** (a tie keeps the earlier one); `PENDING` while the source has not observed up to target + 10 min (a closer reading could still arrive); `MISSING` when no reading is within the tolerance. Actual time, offset, value and change from the pre-meal value are returned |
| Peak / low | highest / lowest reading of the observed window, with its offset; separately for the **usable segment** (before the next intake), labelled with its duration |
| Coverage, gaps | Phase 5 cadence slots and gap rule (interval longer than max(15 min, 3 cadences)) |
| Sustained high / low | Phase 5 episode rule: above 250 / below 70 mg/dL for ≥ 15 min, excursions < 15 min apart merged, gaps never bridged |

Measurement status: `AWAITING_DATA` (no reading after `t0` yet, window open), `PARTIAL` (window not fully observed),
`AVAILABLE` (window observed, pre-meal value present, coverage ≥ **70 %**), `INSUFFICIENT` (window over but
`NO_READINGS`, `NO_BASELINE` or `LOW_COVERAGE`). A finished four-hour clock alone is never "available". A milestone
is also excluded (`LOW_COVERAGE`) when the coverage from `t0` to its target is below 70 %.

## 7. Context and overlap

Other intakes considered for an occurrence:

| Kind | Source | Effect |
| --- | --- | --- |
| `CONFIRMED_MEAL` | another meal log of the user | known overlap |
| `POSSIBLE_CARBS` | a countable carbohydrate event (any source, reconciled) not linked to any log, including a declined suggestion | possible intake: same boundaries, context `UNKNOWN_CONTEXT` |
| `POSSIBLE_SAME_MEAL` | such an event within **30 min** of an unlinked meal | identity unresolved: every milestone `UNKNOWN_CONTEXT` |
| `REPORTED_FOOD` | the user's "additional food" answer | time moved **30 min earlier** (approximate); unknown time → every milestone excluded |

The meal's own linked entry (and its copy from another source) is never an intake. Milestone exclusion order:
`PENDING`, `MISSING`, `NO_BASELINE`, `LOW_COVERAGE`, `PRIOR_INTAKE` (any intake in the 4 h before `t0`),
`REPORTED_FACTOR`, `UNKNOWN_CONTEXT`, `AFTER_NEXT_INTAKE`. A milestone is after the next intake when its target **or**
its sample is at or after the intake time: a coincident boundary is never "unaffected". Every value stays visible.

Example (synthetic): meal A 13:00, meal B 15:00. A's +1 h is comparable; A's +2 h (target 15:00 = B) is excluded;
+3 h, +4 h are shown as overlapping. B carries `PRIOR_INTAKE` on every milestone. Nothing is causally separated.

Occurrence context: `KNOWN_OVERLAP` > `USER_REPORTED_FACTORS` > `UNKNOWN_CONTEXT` > `NO_KNOWN_OVERLAP`, plus the
separate flag `userReportedNoAdditionalFood`. "No recorded overlap" (unverified) and "the user reported no additional
food" are different states; neither is assumed.

**Follow-up question** (product heuristic): asked for a log without context or an earlier question outcome, created
within **6 h** of the meal (no questions for retrospective or backfilled logs), when the observation is complete — the
full window, or a usable segment of at least **1 h** before a known next intake — has a pre-meal value and ≥ 70 %
coverage, and shows a sustained high or low. It expires **24 h** after the evaluated segment ends. Only the newest
eligible log is asked, at most one question per occurrence; skip, answer or expiry is final; turning prompts off stops
future questions. Wording is neutral (see §9). Answers: additional food (approximate time, short description), no
additional food or other factor, another factor (activity, additional insulin, illness/stress, pump/sensor issue,
other; short note), not sure, skip. A voluntary answer later never creates a question. Answers are self-reported,
never proof of cause, and never create a meal or a canonical record.

## 8. Repeated-meal comparison and recurrence (product heuristics)

- Group: same `mealId`; with a known reference amount, occurrences with recorded carbohydrate within **±10 g
  inclusive** of the reference (not chained); with an unknown reference amount, only occurrences without an amount.
  Carbohydrate similarity does not prove the same portion (stated in the UI).
- History: last **180 days**; the reference and the newest group members, at most **12** analysed (`notAnalyzed`
  counts the rest).
- Per hour: comparable observations only (no exclusion), `n`, how many with "no additional food" reported, mean value,
  mean change, min, max, and excluded counts by reason. Aggregates only with **n ≥ 2**; otherwise `INSUFFICIENT`.
- Curves: up to **3** most recent occurrences with a complete observation, each labelled with its context.
- Recurrence: eligible = complete 4-hour window with every milestone comparable (same observation duration, no known
  or possible overlap, no reported factor). `RECURRING` when ≥ **3** eligible, sustained high (or low) in ≥ **3** and
  in ≥ **60 %** of them; `NOT_RECURRING` otherwise (never a claim of safety); `INSUFFICIENT_EVIDENCE` below 3 eligible.
  The response returns the numerator (`affected`), the denominator (`eligible`), the observation horizon
  (`horizonHours` = 4), the thresholds, the affected log ids and dates, the "no additional food" count, and
  `notEligible`: every analysed occurrence left out of the denominator, by reason (`AFTER_NEXT_INTAKE`,
  `PRIOR_INTAKE`, `UNKNOWN_CONTEXT`, `REPORTED_FACTOR`, `LOW_COVERAGE`, `MEASUREMENT_PARTIAL`, ...). The app states all
  of them ("… in 4 of 5 comparable recorded occasions, each observed for 4 hours after the meal. 2 other occasions were
  not counted (another intake, a reported factor, unclear context or incomplete data).").

All thresholds live in `MealPolicy` (versioned by `meal-response-1`) and are covered by tests. None is a clinical
standard.

## 9. Safe wording (English templates, Arabic equivalents)

- "You recorded Chicken Shawarma with 60 g carbohydrates. Glucose went from 120 to an observed peak of 265 mg/dL during
  the monitored 240 minutes. You reported no additional food. Other factors may still have contributed."
- Before an overlap: "… in the 120 minutes before the next recorded intake."
- "A delivered meal bolus of 5.0 U was recorded by Nightscout." / "2 delivered meal boluses (6.0 U together) were
  recorded by Nightscout." (only delivered meal boluses within 30 min, or insulin on the
  confirmed entry itself; other boluses — for example automatic corrections — are listed separately as context;
  programmed amounts are never delivered; per source; never a total dose).
- "A sustained high was observed in 4 of 5 comparable recorded occasions. No additional intake was reported for these
  occasions." (second sentence only when true for all of them)
- "No repeated sustained high among 5 comparable occasions. This does not mean the meal is safe or unsafe."
- Questions: "We observed higher glucose after Chicken Shawarma between 1:00 PM and 3:00 PM. Did you eat anything else
  during this time?" / for lows: "… Was there other food, activity, insulin or anything else during this time?"
- Always: "For information only. This is not medical advice and does not replace your CGM or pump alerts. You can
  discuss recurring observations and your recorded carbohydrate and insulin timing with your care team."
- Never generated: dose, ratio or correction suggestions, "the carbs were too low", "eat less", predictions, safety
  claims. A widget test checks the detail screen for such words.

## 10. API

`/api/v1/glucose/meals/**` — full contract with synthetic examples and error codes:
`shared/api-contracts/glucose-meals.md`. Library (`GET`, `POST`, `PATCH /{mealId}`), logs (`GET`, `POST`, `PATCH`,
`DELETE /logs/{logId}`), response (`GET /logs/{logId}/response`), context (`PUT /logs/{logId}/context`,
`POST /logs/{logId}/question/skip`), prompts (`GET /prompts`, `POST /suggestions/{token}/decision|link`), preferences
(`GET`, `PUT /preferences`) and comparison (`GET /{mealId}/comparison`). UID from the token only; `no-store`; errors
carry a code only.

**Service seam for the AI team (not connected):** `MealIntelligenceService` with typed `MealDtos` —
`response(uid, logId)` → `ResponseView`, `comparison(uid, mealId, referenceLogId)` → `ComparisonResponse`,
`logs(uid, from, to)`. Every view carries methodology version, source, observation interval, measurement and context
status, exclusion reasons, denominators and thresholds, so a later consumer can quote facts without re-deriving them.

## 11. Flutter

- `GlucoseMealsSection` on both Glucose Insights views (also without stored data), `LogMealPage`, `MyMealsPage`,
  `MealDetailPage`, `MealContextSheet`, `MealCurveChart` (readings drawn with gaps, target range shaded, overlapping
  part shaded, left-to-right time in both languages). Riverpod providers in `glucose_meal_providers.dart`; repository
  `glucose_meals_repository.dart`; strict models in `glucose_meal_models.dart`.
- A 404 from the prompts route hides the whole meal block (feature off). Errors are shown with retry; nothing is shown
  as success before the backend confirms. One request id per log attempt makes a retry safe.
- 132 new English/Arabic strings; RTL verified on a 320 px screen.

## 12. Tests

### 12.1 Backend unit tests (synthetic)

- `MealResponseAnalyzerTests` (16): exact pre-meal value, milestones, peak, deltas; tolerance edges (15 min, ±10 min,
  1 s beyond); nearest/tie rule; partial, pending and awaiting windows; insufficient data and gaps (no interpolation);
  next meal at 1 h / 2 h / just before / just after / sample after the boundary; prior meal and old meal; unconfirmed
  carbs; possible own entry; reported food with approximate or unknown time; context answers kept apart; source
  selection without splicing and tie order; sustained highs/lows; elapsed hours across a DST change.
- `MealIntelligenceServiceTests` (24, real canonical ingestion): confirming a nearby entry as a different meal (two
  meals, overlap rules, nothing merged); a skipped question confirms nothing; name normalization, renaming and archiving; manual log
  without carbs or CGM; CSV-only retrospective response; request-id replay, correction and removal; suggestion window,
  limit, decisions, expiry; confirmation keeps both times and the recorded amount; user-entered amount; 8 concurrent
  confirmations → exactly one log; unique vs ambiguous link candidates; user isolation (read, change, confirm, link);
  prompt opt-out; source deletion → `INVALIDATED`; own entry and its CSV copy; two meals close together and moving one;
  declined suggestion still a possible intake; context answers and validation; insulin context per source (meal bolus,
  automatic correction, programmed); one question then never again; no question for stable glucose, backfilled logs,
  open windows or after expiry; comparison with the ±10 g boundary and unknown carbs; recurrence 3 of 5; overlap and
  short evidence never recurring.
- `MealHttpBoundaryTests` (4) and `MealsDisabledByDefaultTests` (1): 401 without a token, token uid only, `no-store`,
  code-only errors, `existingId`, malformed body and time, no names/notes in logs, routes absent when the flag is off.

### 12.2 Real data

No real Nightscout or CareLink data and no access key were used in this phase.

### 12.3 Local emulator (`MealEmulatorIT`, opt-in, `FIRESTORE_EMULATOR_HOST`)

- Demo flow: suggestion → new meal (duplicate name rejected through the real transaction) → confirmation → manual
  log without carbs → observed response → one question → context with an additional snack → later milestones
  excluded.
- 8 concurrent confirmations of one event (two clients retrying): exactly one `CREATED`, the winner's retries
  `REPLAY`, the other client `EVENT_ALREADY_DECIDED`; removal releases the event.
- Performance (developer laptop, emulator, warm): history list 30 days ≈ 30 ms, 92 days capped at 200 ≈ 55 ms;
  comparison with 12 analysed occurrences (CSV history) ≈ 230 ms; single response ≈ 30–70 ms; prompts ≈ 30 ms.
- Cleanup: every document of the temporary users deleted (0 remaining); the emulator was stopped afterwards.

### 12.4 Full backend suite

`./mvnw -B clean test`: **6,302 tests, 0 failures, 0 errors**, 2 skipped (Phase 5 baseline 6,257 + 45 new). The
intermittent baseline AI-chat failures did not occur.

### 12.5 Flutter

`flutter analyze`: no issues. `flutter test`: **489 passed** (Phase 5: 474). `glucose_meals_test.dart` (15): feature-off hiding, entry buttons, suggestion text and
decline/skip, link candidate, question skip, neutral low wording, manual log without carbs with a safe retry, suggestion
confirmation with recorded vs edited amount and navigation, detail with overlap labels, usable peak, insulin note,
comparison and recurrence and a banned-word check, partial window with pending values and imported (not live) source,
"no additional food" wording and changed evidence, voluntary context, failure and retry, history and prompt switch,
Arabic RTL at 320 px. Existing Glucose Insights tests pass unchanged.

## 13. Configuration for Amir

Order: indexes → rules → flag. Nothing else (no secret, no service, no scheduler).

1. **Composite indexes** on `glucoseMealLogs` (collection scope). Without them the history, window and comparison
   queries fail in production; the emulator does not need them. `firestore.indexes.json` form:

   ```json
   { "indexes": [
       { "collectionGroup": "glucoseMealLogs", "queryScope": "COLLECTION",
         "fields": [ { "fieldPath": "uid", "order": "ASCENDING" }, { "fieldPath": "eatenAt", "order": "DESCENDING" } ] },
       { "collectionGroup": "glucoseMealLogs", "queryScope": "COLLECTION",
         "fields": [ { "fieldPath": "uid", "order": "ASCENDING" }, { "fieldPath": "mealId", "order": "ASCENDING" },
                     { "fieldPath": "eatenAt", "order": "DESCENDING" } ] } ] }
   ```

   All other meal queries (`glucoseMeals` by `uid`, document reads by id) use automatic single-field indexes.
2. **Security rules**: the four collections are backend-only (the Admin SDK bypasses rules). If the console rules are
   not already deny-all for clients, add:

   ```
   match /glucoseMeals/{id}           { allow read, write: if false; }
   match /glucoseMealLogs/{id}        { allow read, write: if false; }
   match /glucoseMealEvents/{id}      { allow read, write: if false; }
   match /glucoseMealPreferences/{id} { allow read, write: if false; }
   ```
3. **Feature flag**: `REPOCARE_GLUCOSE_MEALS_ENABLED=true` (default `false`; when off the routes return 404 and the
   app hides the meal block). Rollback = set it back to `false`; stored data stays untouched.

### Idempotency and ownership (summary)

| Operation | Retry behaviour |
| --- | --- |
| Create log (same `requestId`) | returns the stored log, `replayed: true`; never a second log |
| Confirm an event (any `requestId`) | one log per event, atomically; later or concurrent attempts `409 EVENT_ALREADY_DECIDED` |
| Decide / link / skip question | first outcome kept; repeating returns success without change |
| Create meal | a retry after a lost response returns `409 MEAL_NAME_EXISTS` with `existingId`; the app selects that meal |
| Context answer | the latest answer replaces the earlier one (same answer → same state) |
| Delete log | first call removes it; a repeat returns `404 LOG_NOT_FOUND` |

Every route uses the uid of the Firebase token; every store and canonical read is scoped by it; another user's ids
behave exactly like missing ones (404). Responses are computed on each request, so source revisions or deletions,
later syncs and imports, and log or context corrections always show in the next result.

## 14. Limitations and owner decisions

Approved by the owner: keep the thresholds as documented product heuristics; keep the conservative handling of
unlinked nearby carbohydrate events (no silent merging, no relaxed comparison eligibility); keep linking explicit;
defer the suggestion backlog and bulk meal-data deletion.

- **Production privacy requirement (open):** there is no bulk or whole-account deletion of meal data. Removing a log
  deletes that log and its event decision only; meals (also archived), "not a meal"/"skipped" decisions and the prompt
  preference remain. Before production use with real users, a user-initiated deletion of all four meal collections
  (and its inclusion in any account-deletion process) must be implemented. Never claim full deletion until then.
- All thresholds (4 h window, 15/10 min tolerances, 70 % coverage, 24 h suggestions, 6 h recent logging, 24 h question
  expiry, ±10 g, 180 days, 12 analysed, 3 / 60 % recurrence) are product heuristics, not clinical validation.
- A manual log near an unlinked recorded carbohydrate entry (within 30 min) is treated as unresolved and not compared
  until the user links it — conservative by decision; it can exclude manual logs of Nightscout users who do not link.
- Confirming a nearby entry as a *different* meal keeps two meals: the earlier one gets a known overlap, the later one
  a prior intake (tested); nothing is merged.
- Comparison reads one window per analysed occurrence (bounded at 12); larger histories are not analysed.
- The question date for "approximate food time" uses the meal day; meals across midnight may need a manual time.
- The suggestion card shows the newest suggestion only (others are counted); there is no backlog view (deferred).
- Not validated: production Firestore indexes and rules, Render, a physical phone, real user data, screenshots.
