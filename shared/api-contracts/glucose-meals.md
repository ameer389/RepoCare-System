# Glucose Meal Intelligence API Contract

## Implementation status

- All routes below: `IMPLEMENTED`, behind `REPOCARE_GLUCOSE_MEALS_ENABLED` (default
  `false`). When off, every route returns `404` and the app hides the meal feature.
- Separate from the team's Meal Analysis (`/api/v1/meals/**`), which is unchanged and not used here.
- Thresholds live in `MealPolicy` (methodology `meal-response-2`). They are product heuristics, not clinical
  standards.

## Conventions

- Base path `/api/v1/glucose/meals`. Firebase ID token required (`Authorization: Bearer …`); the uid comes from the
  token only. A `uid` in a body or query is ignored.
- Envelope `{success, message, data, errors, timestamp}` as in `shared/api-contracts/glucose.md`.
  Every response has `Cache-Control: no-store`.
- Errors: `errors[0] = {field: "meals", message: <CODE>}`; for a taken name also
  `errors[1] = {field: "existingId", message: <mealId>}`. Error bodies never contain names, notes, times or values.
- Times are ISO-8601 UTC instants. Glucose in mg/dL. Unknown values are `null`, never `0`. Values are unrounded.
- All examples are synthetic.

| Code | Status | Meaning |
| --- | --- | --- |
| `INVALID_NAME` | 400 | Name empty, longer than 60 characters, or with control characters |
| `INVALID_MEAL_ID` / `INVALID_LOG_ID` / `INVALID_REQUEST_ID` | 400 | Malformed id (8–40 letters, digits, `-`, `_` for meals) |
| `INVALID_MEAL_TIME` | 400 | `eatenAt` missing, more than 5 minutes in the future, or more than 365 days ago |
| `INVALID_CARBS` | 400 | Not 0–500 g |
| `INVALID_NOTE` / `INVALID_DESCRIPTION` | 400 | Longer than 200 / 120 characters or control characters |
| `INVALID_UPDATE` | 400 | A value and its `clear…` flag together |
| `INVALID_ANSWER` / `INVALID_FACTOR` / `INVALID_CONTEXT` / `INVALID_FOOD_TIME` | 400 | Context answer not valid (factors only with `OTHER_FACTOR`; food time and description only with `ADDITIONAL_FOOD`; food time within ±4 h of the meal) |
| `INVALID_DECISION` / `INVALID_SUGGESTION` / `INVALID_PREFERENCES` / `INVALID_RANGE` / `INVALID_BODY` | 400 | Malformed input |
| `MEAL_NOT_FOUND` / `LOG_NOT_FOUND` / `EVENT_NOT_FOUND` | 404 | Not found **for this user** (another user's ids look the same as missing ones) |
| `MEAL_NAME_EXISTS` | 409 | An active meal with the same normalized name exists (`existingId` given) |
| `MEAL_LIMIT_REACHED` | 409 | 300 meals |
| `EVENT_ALREADY_DECIDED` | 409 | The recorded event already has a log or a decision (`existingId` = its log id, if any) |
| `LOG_ALREADY_LINKED` | 409 | The log already has another source event |
| `QUESTION_ALREADY_CLOSED` | 409 | The automatic question was already answered or skipped |
| `REQUEST_ID_CONFLICT` | 409 | Defensive: a stored document with this id is unreadable |
| `SUGGESTION_EXPIRED` | 410 | The event is older than 24 h, or no longer countable or positive |

## Library

`GET /api/v1/glucose/meals` → `{ "meals": [ { "mealId": "kq3…", "name": "Chicken Shawarma", "archived": false, "createdAt": "…" } ] }`

`POST /api/v1/glucose/meals` `{ "name": "Chicken Shawarma" }` → `201` `MealView`.
Names are compared after Unicode NFKC, case folding, Arabic diacritic/tatweel removal and whitespace collapsing.

`PATCH /api/v1/glucose/meals/{mealId}` `{ "name": "Shawarma wrap", "archived": false }` (each optional) → `MealView`.
Renaming keeps the id, so every occurrence follows; archiving hides the meal from choice lists but keeps its history.

## Meal logs (occurrences)

`GET /api/v1/glucose/meals/logs?from=&to=` (default last 30 days, at most 92 days, newest first, at most 200;
`truncated` when more exist) → `{ "from", "to", "logs": [LogView], "truncated": false }`

```json
{ "logId": "log-7f3k2…", "mealId": "kq3…", "mealName": "Chicken Shawarma", "mealArchived": false,
  "eatenAt": "2026-03-10T12:00:00Z", "carbsGrams": 60.0, "carbsOrigin": "RECORDED", "note": null,
  "origin": "SUGGESTION", "sourceProvider": "NIGHTSCOUT", "sourceEventAt": "2026-03-10T12:05:00Z",
  "recordedCarbsGrams": 60.0, "context": null, "followUp": null, "createdAt": "…" }
```

`POST /api/v1/glucose/meals/logs`

```json
{ "requestId": "log-0k2j…", "mealId": "kq3…", "eatenAt": "2026-03-10T12:00:00Z",
  "carbsGrams": null, "note": null, "suggestionToken": null }
```

→ `201 {log, replayed: false}`; repeating the same `requestId` → `200 {log, replayed: true}` with the stored log
(never a second log). With `suggestionToken`, the recorded event is verified in the user's own canonical records and
linked in the same transaction: one event → at most one log, also under concurrent requests. `carbsGrams` omitted →
the recorded amount (`carbsOrigin: RECORDED`); a different amount → `USER_ENTERED` and `recordedCarbsGrams` keeps the
recorded one. No carbohydrate or insulin record is created in canonical storage.

`PATCH /api/v1/glucose/meals/logs/{logId}` `{ "mealId", "eatenAt", "carbsGrams", "clearCarbs", "note", "clearNote" }`
→ `LogView`. `DELETE /api/v1/glucose/meals/logs/{logId}` → `200`; also releases its source event (it may be
suggested and confirmed again if still recent).

## Response (computed on request)

`GET /api/v1/glucose/meals/logs/{logId}/response` → `ResponseView`:

```json
{ "methodologyVersion": "meal-response-2", "log": { "…": "LogView" },
  "provider": "NIGHTSCOUT", "sourceId": "site-1", "excludedSources": [ { "provider": "CARELINK_CSV", "sourceId": "…", "readings": 40 } ],
  "windowEnd": "2026-03-10T16:00:00Z", "observedThrough": "2026-03-10T16:05:00Z",
  "measurement": "AVAILABLE", "measurementReasons": [],
  "baseline": { "at": "2026-03-10T12:00:00Z", "mgDl": 120.0, "offsetMinutes": 0.0 }, "preTrendMgDl": 0.0,
  "milestones": [ { "hour": 1, "target": "2026-03-10T13:00:00Z", "status": "AVAILABLE",
                    "sample": { "at": "…", "mgDl": 180.0, "offsetMinutes": 60.0 }, "deltaMgDl": 60.0, "exclusion": null },
                  { "hour": 2, "status": "AVAILABLE", "sample": { "…": "…" }, "deltaMgDl": 75.0, "exclusion": "AFTER_NEXT_INTAKE" } ],
  "full":   { "from": "…", "to": "…", "minutes": 240.0, "readings": 48, "peak": { "mgDl": 210.0, "offsetMinutes": 90.0, "at": "…" },
              "peakDeltaMgDl": 90.0, "low": { "…": "…" }, "lowDeltaMgDl": 0.0, "coveragePercent": 100.0, "gapCount": 0,
              "gapMinutes": 0.0, "sustainedHigh": false, "sustainedLow": false },
  "usable": { "minutes": 120.0, "…": "same shape; the observed part before the next intake, or null" },
  "nextIntakeAt": "2026-03-10T14:00:00Z", "nextIntakeKind": "CONFIRMED_MEAL", "priorIntake": false,
  "unknownTimeIntake": false, "context": "KNOWN_OVERLAP", "userReportedNoAdditionalFood": false,
  "userReportedFactors": false, "sourceEvidence": "VALID",
  "insulin": [ { "provider": "NIGHTSCOUT", "sourceId": "site-1", "mealLinkedBoluses": 1, "mealLinkedUnits": 5.0,
                 "otherBoluses": 2, "otherUnits": 0.8 } ],
  "insulinComplete": false, "curve": [ { "at": "…", "mgDl": 120.0, "offsetMinutes": -30.0 } ], "question": null }
```

- `measurement`: `AWAITING_DATA`, `PARTIAL`, `AVAILABLE`, `INSUFFICIENT` (`measurementReasons`: `NO_READINGS`,
  `NO_BASELINE`, `LOW_COVERAGE`). `context`: `NO_KNOWN_OVERLAP`, `KNOWN_OVERLAP`, `UNKNOWN_CONTEXT`,
  `USER_REPORTED_FACTORS`.
- Milestone `status`: `PENDING`, `AVAILABLE`, `MISSING`. `exclusion` (null = comparable): `PENDING`, `MISSING`,
  `NO_BASELINE`, `LOW_COVERAGE`, `PRIOR_INTAKE`, `REPORTED_FACTOR`, `UNKNOWN_CONTEXT`, `AFTER_NEXT_INTAKE`. Excluded
  values are still returned. Intakes are considered up to the +4 h target plus the 10-minute milestone tolerance
  (inclusive): a milestone whose target **or** selected sample is at or after another intake is `AFTER_NEXT_INTAKE`.
  An intake at or after +4 h only appears as `nextIntakeAt` when it excluded the +4 h milestone; `full`/`usable` and
  the peak still end at +4 h. When the user's other logs around the meal could not all be read (more than 200 in the
  8 h 10 min neighbourhood), `context` is `UNKNOWN_CONTEXT` and every milestone `UNKNOWN_CONTEXT`.
- `nextIntakeKind`: `CONFIRMED_MEAL`, `POSSIBLE_CARBS`, `REPORTED_FOOD`.
- `sourceEvidence`: `NONE` (manual), `VALID`, `INVALIDATED` (deleted, superseded or conflicting at the source),
  `NOT_FOUND`. The user's log is never changed by it.
- `insulin`: delivered bolus records per source, context only; `insulinComplete` is always `false`.

## Context and the follow-up question

`PUT /api/v1/glucose/meals/logs/{logId}/context`

```json
{ "answer": "ADDITIONAL_FOOD", "foodAt": "2026-03-10T14:30:00Z", "description": "dates",
  "factors": null, "note": null, "viaQuestion": true }
```

`answer`: `ADDITIONAL_FOOD` (optional approximate `foodAt` within ±4 h, optional `description` ≤120),
`NO_ADDITIONAL_FOOD`, `OTHER_FACTOR` (`factors` ⊆ `ACTIVITY`, `ADDITIONAL_INSULIN`, `ILLNESS_STRESS`,
`PUMP_SENSOR_ISSUE`, `OTHER`; optional `note` ≤200), `NOT_SURE`. A later answer replaces the earlier one. With
`viaQuestion: true` the automatic question is closed (`409 QUESTION_ALREADY_CLOSED` if it already was).

`POST /api/v1/glucose/meals/logs/{logId}/question/skip` → closes the question without an answer (idempotent).

## Suggestions and preferences

`GET /api/v1/glucose/meals/prompts` →

```json
{ "promptsEnabled": true,
  "suggestions": [ { "token": "s2.Kq3v…", "provider": "NIGHTSCOUT", "eventAt": "2026-03-10T12:05:00Z",
                     "carbsGrams": 60.0, "linkCandidate": null } ],
  "question": { "logId": "log-…", "mealName": "Chicken Shawarma", "eatenAt": "…", "kind": "HIGH",
                "from": "2026-03-10T13:00:00Z", "to": "2026-03-10T15:00:00Z", "expiresAt": "…" } }
```

At most 3 suggestions (newest first) and 1 question. Nothing when `promptsEnabled` is `false`.

`POST /api/v1/glucose/meals/suggestions/{token}/decision` `{ "decision": "NOT_A_MEAL" | "SKIPPED" }` → `200`;
idempotent (the first decision is kept).
`POST /api/v1/glucose/meals/suggestions/{token}/link` `{ "logId": "…" }` → `LogView`; idempotent for the same log.

`GET` / `PUT /api/v1/glucose/meals/preferences` `{ "promptsEnabled": false }` → `{ "promptsEnabled": false }`.

## Comparison

`GET /api/v1/glucose/meals/{mealId}/comparison?referenceLogId=` (default: newest log of the meal) →

```json
{ "methodologyVersion": "meal-response-2", "mealId": "kq3…", "mealName": "Chicken Shawarma",
  "referenceLogId": "log-…", "carbGroup": "SIMILAR_CARBS", "referenceCarbsGrams": 60.0, "carbsFrom": 50.0,
  "carbsTo": 70.0, "historyFrom": "…", "historyTo": "…", "groupSize": 5, "analyzed": 5, "notAnalyzed": 0,
  "outsideGroup": 2, "status": "COMPARED",
  "hours": [ { "hour": 1, "n": 5, "noAdditionalFoodReported": 4, "meanMgDl": 182.0, "meanDeltaMgDl": 60.0,
               "minMgDl": 160.0, "maxMgDl": 210.0, "excluded": {} } ],
  "occurrences": [ { "logId": "…", "eatenAt": "…", "carbsGrams": 60.0, "provider": "NIGHTSCOUT",
                     "measurement": "AVAILABLE", "context": "NO_KNOWN_OVERLAP", "userReportedNoAdditionalFood": true,
                     "baseline": { "…": "…" }, "milestones": [ "…" ], "full": { "…": "…" },
                     "sustainedHigh": true, "sustainedLow": false, "eligibleForRecurrence": true } ],
  "curves": [ { "logId": "…", "eatenAt": "…", "context": "NO_KNOWN_OVERLAP", "points": [ "…" ] } ],
  "recurrence": [ { "kind": "HIGH", "status": "RECURRING", "affected": 4, "eligible": 5, "minShare": 0.6,
                    "minAffected": 3, "minEligible": 3, "affectedLogIds": [ "…" ], "affectedDates": [ "…" ],
                    "noAdditionalFoodReported": 4, "horizonHours": 4,
                    "notEligible": { "AFTER_NEXT_INTAKE": 1, "MEASUREMENT_PARTIAL": 1 } } ] }
```

- `carbGroup`: `SIMILAR_CARBS` (reference ±10 g inclusive, not chained) or `CARBS_NOT_RECORDED` (only occurrences
  without carbohydrates). History: last 180 days, searched through at most the 500 most recent logs of the meal (newest first): when a meal
  has more, older matching occasions inside the 180 days may be omitted and `groupSize` / `outsideGroup` count only the
  searched logs (the reference is always included). At most 12 occurrences analysed (`notAnalyzed` counts the rest).
  Occurrences whose window is not yet observed (including logs up to 5 minutes ahead) are analysed but never
  comparable: their pending milestones are excluded and they are never eligible for recurrence.
- `hours[].meanMgDl` etc. are `null` with fewer than 2 comparable observations; `status` is `INSUFFICIENT` when no
  hour reaches 2.
- `status` `REFERENCE_OUTSIDE_HORIZON`: the reference log is older than `historyFrom` (180 days). Nothing is compared
  (`groupSize`, `analyzed` 0; empty `occurrences`, `curves`; `hours[].n` 0; recurrence `INSUFFICIENT_EVIDENCE`). The
  log's own response (`GET …/logs/{logId}/response`) is unchanged. Only occurrences with `eatenAt >= historyFrom` ever
  contribute to statistics or recurrence.
- Each analysed occurrence's neighbouring intakes are read for that occurrence alone (bounded, truncation detected),
  never from one capped read across the whole history.
- `recurrence[].status`: `RECURRING` (≥3 eligible, ≥3 affected and ≥60 % of eligible), `NOT_RECURRING` (no claim of
  safety), `INSUFFICIENT_EVIDENCE`. Eligible = complete 4-hour window, every milestone comparable. `affected` /
  `eligible` are the numerator / denominator, `horizonHours` the observation horizon of every eligible occurrence, and
  `notEligible` counts the analysed occurrences left out of the denominator by reason (the first milestone exclusion,
  or `MEASUREMENT_<status>`).

## Security rules

- Collections `glucoseMeals`, `glucoseMealLogs`, `glucoseMealEvents`, `glucoseMealPreferences` are backend-only
  (Admin SDK); clients have no access.
- No meal name, note, description, time, glucose value, uid or token is logged by the meal service or controller.
  The shared request-log line records the URL path (and the uid in its log context): suggestion tokens are therefore
  one-way (`s2.` + base64url SHA-256 of user, source, record and time), so a logged path reveals no
  record or meal time. A token is matched by re-reading the user's own recent Nightscout carbohydrate events (twice
  the 24-hour suggestion window; older → `410 SUGGESTION_EXPIRED`, unknown → `404 EVENT_NOT_FOUND`, malformed →
  `400 INVALID_SUGGESTION`). Earlier `v1` tokens are no longer accepted; clients re-read `/prompts`.
