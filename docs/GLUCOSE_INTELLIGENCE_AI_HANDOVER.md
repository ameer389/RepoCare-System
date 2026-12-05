# Glucose Intelligence — Handover Draft for the AI Team

Draft for review by the owner before it is passed on. It describes how backend AI features may **optionally** read
deterministic glucose and meal evidence. Nothing in the AI, RAG or chat code was changed by Glucose Intelligence, and
the in-feature insights work without AI.

## 1. Rules for consumers

- Consume the typed evidence below. Do not recalculate metrics from raw samples or Firestore documents.
- Always pass the authenticated Firebase uid of the requesting user; never a uid from model input.
- Keep the scope the evidence states: one source, one time zone, the stated dates and coverage.
- Never claim glucose is live (imported data never is; synced data is as fresh as `lastSuccessAt`/`measureEnd`).
- Never recommend or adjust insulin doses, invent causes ("because of the walk"), predict, diagnose, or score health.
- Bolus/carb figures are context only: `insulinComplete` is always `false` (no basal); never a total daily dose.
- Respect `null`: it means "not computable honestly" (no data, too little data), never zero.
- Respect evidence states: `INSUFFICIENT_EVIDENCE` / `NOT_DETECTED` / `REPRESENTATIVE` / `DESCRIPTIVE`,
  `COMPARED_WITH_LIMITATIONS` and every limitation note must be carried into any wording.

## 2. Services (Spring beans, same backend)

| Bean | Availability | Methods |
| --- | --- | --- |
| `com.repocare.backend.glucose.analytics.GlucoseAnalyticsService` | always (`GlucoseConfiguration`) | `AnalyticsResponse analyze(String uid, Query query)`; `PeriodComparisonResponse compare(String uid, CompareQuery query)` |
| `com.repocare.backend.glucose.meals.MealIntelligenceService` | only when `repocare.glucose.meals.enabled=true` (`REPOCARE_GLUCOSE_MEALS_ENABLED`); inject as `ObjectProvider<MealIntelligenceService>` / `Optional` | `LogsResponse logs(String uid, Instant from, Instant to)`; `ResponseView response(String uid, String logId)`; `ComparisonResponse comparison(String uid, String mealId, String referenceLogId)` |

Both are read-only for these methods, compute on request, store nothing and contact no external service.

Inputs:

- `Query(Integer days, LocalDate startDate, LocalDate endDate, String timeZone, String source)`: `days` 7/14/30
  (default 14) or explicit dates (≤ 31 days); `timeZone` IANA id (required); `source` `AUTO`/`NIGHTSCOUT`/
  `CARELINK_CSV`.
- `CompareQuery(Integer days, LocalDate aStartDate, LocalDate bStartDate, String timeZone, String source,
  String sourceId)`: both starts null → newest period vs the one before; otherwise two custom periods; changes A − B.
- Invalid input throws `GlucoseAnalyticsService.InvalidAnalyticsQueryException` (`code()`: `INVALID_TIME_ZONE`,
  `INVALID_PRESET`, `INVALID_RANGE`, `INVALID_SOURCE`, `PERIODS_OVERLAP`, `PERIOD_IN_FUTURE`, `PERIOD_TOO_OLD`).
  Meal methods throw `MealIntelligenceService.MealRequestException` (`status()`, `code()`, e.g. 404
  `LOG_NOT_FOUND`; another user's ids behave as missing).

Exact field documentation: `GlucoseAnalyticsDtos`, `GlucoseComparisonDtos`, `MealDtos` (Javadoc), and the contracts
`shared/api-contracts/glucose.md`, `shared/api-contracts/glucose-meals.md`.

## 3. What the evidence carries

Analytics (`methodologyVersion` `glucose-analytics-1`):
`period` (dates, zone, `from`/`to`, `measureEnd`, `partial`, `anchor`); `source` (provider, sourceId, `kind`
IMPORT/SYNC, `live`, `reason`, `excluded` sources and what they hold); `sufficiency` (status, reasons, observed days,
coverage); `metrics` (readings, mean, SD, CV, GMI only when representative + `gmiSuppressedReason`, TIR/TBR/TAR, five
ranges, cadence, coverage and gaps); `days`, `hours`; `patterns` (status, rules, findings with eligible/affected days
and dates); previous-period `comparison`; `treatments` (per source, `insulinComplete=false`); `meter` count.

Comparison: `mode`, `status`, `source` + `reason`, `candidates`, `a`/`b` (period, sufficiency, metrics, `dayCounts`,
`requestedCoveragePercent`, patterns), `deltas` (A − B; `gmiPp` only when both representative), typed `notes`,
`patternChanges` (per-period evidence), `rules`.

Meal response (`meal-response-1`): the log, provider/source, measurement status, baseline, +1…+4 h milestones (each
with status, sample time and exclusion such as `AFTER_NEXT_INTAKE`, `PRIOR_INTAKE`), full vs usable segment, next or
prior intake, `context` (`NO_KNOWN_OVERLAP`, `KNOWN_OVERLAP`, `UNKNOWN_CONTEXT`, `USER_REPORTED_FACTORS`),
`userReportedNoAdditionalFood` (true only when the user said so), `insulin` per source (`InsulinView`:
`mealLinkedBoluses`, `mealLinkedUnits`, `otherBoluses`, `otherUnits`; delivered boluses only) with
`insulinComplete=false`. `logs` returns `LogsResponse(from, to, logs, truncated)`. Meal comparison: ±10 g carbohydrate group, up to 12 analysed occasions in 180 days,
per-hour `n` and exclusions by reason, and `recurrence` with numerator, denominator, horizon and `notEligible`.

## 4. Synthetic example (comparison → wording)

Evidence: `status=COMPARED_WITH_LIMITATIONS`, `notes=[TIR_ROSE a=68 b=60 Δ=+8, TBR_ROSE a=1.5 b=1.2,
NOT_REPRESENTATIVE period=null]`, source CARELINK_CSV (IMPORT).

Acceptable: "In the imported data, time in range was 68% in the week of 23–29 Nov and 60% the week before (+8
percentage points). Time below range also rose, from 1.2% to 1.5%. A single week does not meet the 14-day guideline,
so these numbers describe those days only."

Not acceptable: "Your diabetes improved", "lower your insulin", "this is live", "the lows are caused by …".

## 5. Integration notes

- Optional: the AI feature may call these methods; the Glucose Insights screens do not depend on AI.
- Do not log evidence values, uids or meal names from AI code paths.
- `methodologyVersion` changes whenever a definition changes; future response changes are additive.
