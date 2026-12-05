# Glucose Intelligence — Phase 7: Final UI, Period Comparison and System Validation

Branch `feature/glucose-intelligence`, on top of Phase 6 (`6818aac`). Deployment checklist for Amir:
`docs/GLUCOSE_INTELLIGENCE_DEPLOYMENT.md`. AI team handover draft: `docs/GLUCOSE_INTELLIGENCE_AI_HANDOVER.md`.

## Status

| Gate | State |
| --- | --- |
| Local implementation, unit/HTTP/widget tests, local emulator end-to-end | **LOCAL_COMPLETE** |
| Production Firestore indexes and rules, Render flags and secrets | **CLOUD_PENDING** (Amir; separate owner approval; no deployment or production change in this phase) |
| Physical Samsung phone against the deployed backend | **PHONE_PENDING** (owner, after deployment) |

Nothing here is a clinical tool, a diagnosis or dosing advice. Every number is a deterministic description of stored
readings.

## 1. Scope

A refinement and verification phase, not a new product. Phases 1–6 are reused unchanged except for the fixes listed
in §6. No AI, RAG, team Meal Analysis, reports, Google Health, Band or authentication code was edited. No LLM, external
service, notification, health score, prediction or dose advice was added. PDF import is not planned.

## 2. Information architecture (approved by the owner)

Devices → Glucose Insights (unchanged entry card). Inside, a localized segmented control (not a global navigation
bar): **Overview | Trends | Meals**, Overview by default. One scrolling list per view (no nested scrolling).
**Data sources** is a secondary screen opened from the header icon, from "Manage data sources" on Overview, and from
the empty state.

| View | Content |
| --- | --- |
| Overview | Nightscout state and last successful sync (when connected) and "stored, not live" note; empty state with **Import CareLink CSV** and **Connect Nightscout**; latest recorded value with measurement time and source (Nightscout: current / not current; otherwise "newest stored reading, not a live value"); the existing history chart (3/6/12/24 h, earlier/later, per-source freshness, meter values apart); at most one meal suggestion and one question (shared Phase 6 state); **Highlights** (≤ 3) |
| Trends | **Compare periods** action (keeps the Trends length and source); the Phase 5 analytics unchanged (7/14/30 days, source chips, period, zone, observed span, coverage, sufficiency, mean/SD/CV, GMI only when representative, five-range shares, recurring patterns with evidence, previous period, treatment context, day and hour summaries) plus two charts drawn from the returned data: a five-range distribution bar and time in range per day (a day without readings is a short grey mark, never 0 %) |
| Meals | Log meal (works without Nightscout or CGM data), My meals, the shared suggestion/question, the 5 most recent logs opening their detail, "All meals and prompt settings" (prompt opt-out lives in My meals). Feature off: "Meal logging is not enabled on this server." |
| Data sources | Nightscout connect form (masked read-only key, guide), or the connected panel (state, last sync, Sync now, reconnect after an access problem, disconnect keeping data); CareLink CSV import entry with its export guide; safety and provenance notes. Nightscout feature off: the CSV import stays available |

State: the selected view (`glucoseInsightsTabProvider`), the Trends period/source and the comparison selection
(`comparisonSelectionProvider`) live in Riverpod notifiers keyed to the signed-in uid, so they are kept while
details are open and reset for another account. Returning to the screen refreshes only the Nightscout status and the
prompts (the old screen invalidated the source list, which rebuilt the analytics and reset Trends); imports and syncs
refresh their own data.

Trend arrows: the latest-reading card no longer shows the uploader-reported direction (the brief: no arrow unless
computed and verified; RepoCare does not compute one).

Screenshots of the guides: none were added. The guides keep their written steps and verified links; no portal UI,
identifier or placeholder image is shown. Capturing redacted screenshots from an authorized test account remains open.

## 3. Period comparison

### 3.1 Contract and rationale

`GET /api/v1/glucose/analytics/compare` (`shared/api-contracts/glucose.md`). A dedicated read-only endpoint rather
than two `/analytics` calls: two independent `AUTO` calls may pick different sources for A and B, and
`/analytics` reads one contiguous window. `/analytics` is unchanged for older clients.

Implementation: `GlucoseAnalyticsService.compare(uid, CompareQuery)` reuses `CgmMetrics`, `PatternDetector`,
`AnalyticsPolicy`, the Phase 5 window/anchor, cadence, `measureEnd`, sufficiency, metrics and pattern DTOs, and one
shared `deltas` helper (the Phase 5 previous-period comparison now calls the same helper; behaviour unchanged).
`PatternDetector.Result` gained `eligibleDaysByBlock` (additive) so that "not detected" is distinguished from
"insufficient evidence". New files: `GlucoseComparisonDtos`, `ComparisonNotes` (the note rules).

### 3.2 Semantics

- Lengths 7, 14, 30 local calendar days (never a calendar month). Half-open `[start 00:00, day after end 00:00)` in
  the IANA zone, so a period containing a daylight-saving change has 167 or 169 hours.
- Automatic: A = the newest period, anchored at the selected data's last day (or today without data); B = the equal
  period immediately before A. Custom: two start dates, each end derived; any order; non-adjacent allowed. A is always
  "selected", B "reference"; every change is A − B. Overlap, future end and starts more than 1095 days ago are rejected
  (codes, never silently swapped). The app checks the same rules locally before sending.
- One logical source for both periods (provider + source id). AUTO ranking: among sources with readings in BOTH
  periods, the highest coverage in the weaker period, then the most readings in the weaker period, then NIGHTSCOUT
  before CARELINK_CSV, then source id. Explicit selection never falls back. No common source → `NO_COMMON_SOURCE` with
  per-source counts; nothing is spliced or summed.
- Reads: per source at most one bounded reading query per period (verified: 2 queries for one source, also for
  periods five months apart). No treatment reads, no new collection, nothing stored.
- Observations only: per period requested dates, observable end, observed days, coverage of the observable time and
  of the whole requested period, days with/without readings and not yet observed. A week is descriptive (TIR, mean,
  SD, CV and range shares shown); GMI and its difference only when both periods meet the existing 14-day / 70 %
  rule. No data is `null`, never 0.

### 3.3 Note rules (product heuristics, `ComparisonNotes`)

| Code | Rule |
| --- | --- |
| `TIR_ROSE` / `TIR_FELL` / `TIR_SIMILAR` | ΔTIR ≥ +1 pp / ≤ −1 pp / otherwise |
| `TBR_ROSE` / `TBR_FELL` | time below 70 differs at one display decimal (1.2 % → 1.5 % is stated even when TIR rose) |
| `VERY_LOW_ROSE` | time below 54 rose at one display decimal |
| `NOT_REPRESENTATIVE` | a period misses the 14-day / 70 % guideline (`period` A, B or both) |
| `LOW_COVERAGE` | a period's coverage < 70 % |
| `FEWER_DAYS_OBSERVED` | observed spans differ by ≥ 1 day |
| `COVERAGE_DIFFERS` | coverages differ by ≥ 20 pp |
| `PARTIAL_PERIOD` | a period's observation ends before its last day |
| `IRREGULAR_CADENCE` | Phase 5 cadence rule fails in a period |

`COMPARED` only when both periods are representative and there is no limitation. The app turns notes into localized
sentences ("Time in range rose from 60.0% to 68.0% (+8.0 percentage points)."). No composite score, no "improved",
no causes. Patterns: each block detected in either period shows both periods' evidence (`DETECTED` n of m eligible
days, `NOT_DETECTED` with eligible days, or `INSUFFICIENT_EVIDENCE`).

### 3.4 Screen

Controls: length chips, "Latest and the one before" / "Choose dates" (date pickers limited to starts whose period ends
by today and starts ≤ 1095 days ago), source chips (Automatic, then each stored source; numbered when one provider has
several). Result: both labelled ranges with observed span and coverage, "Changes are A minus B.", source and why it was
chosen, the factual summary, side-by-side TIR bars (neutral colours, accessible label), a detail list (below range,
below 54, above range, above 250, mean, SD, CV, GMI or why it is withheld, coverage — each "A · B · change" with pp for
percentages), pattern evidence, limitations, and a disclaimer. Each selection is its own request
(`glucoseComparisonProvider`, auto-disposed, re-computed after an import or sync), so a slower older response never
replaces the newer choice.

## 4. Overview highlights

At most three cards, ordered: a recurring low pattern, a notable period change, a recurring high pattern.

- Period change: the automatic 7-day comparison (the same request and provider as the comparison screen; opening it
  from the card makes no second request). Shown only when TIR moved by ≥ 1 pp or lows rose. Card: both values,
  rising lows, both date ranges, source, "Limited comparison" when limited. Opens the comparison.
- Recurring pattern: the first Phase 5 finding of the current Trends period (lows before highs), with affected and
  eligible days, period and source. Opens Trends.
- **Repeated-meal highlight: omitted on Overview (approved by the owner).** Finding one would need a 12-occasion comparison per meal (N+1
  reads). The full recurring insight stays in Meal detail, unchanged from Phase 6. No placeholder is ever shown; without support the section
  says so.

## 5. Quality, security and privacy review (Phases 1–6)

Read-only review of every glucose and meal controller, service and Firestore repository, plus the shared security and
request-logging configuration.

| Area | Result |
| --- | --- |
| UID isolation | All glucose, Nightscout, CareLink and meal routes take the uid only from the Firebase principal; every document id is uid-prefixed and reads re-check the stored uid; no route accepts a uid; another user's ids behave as missing; idempotent decisions are per user. `/api/v1/glucose/**` requires authentication |
| Nightscout | https/443 only, trusted host suffix, no credentials/path/IP in the URL; every resolved address must be public (private, CGNAT, link-local, documentation, 6to4/Teredo refused) and the connection goes to the checked address (no DNS rebinding); redirects off, no cookies or retries, timeouts, 4 MB response cap; GET only; keys with create/update/delete permission refused; key sealed with AES-GCM bound to the uid, never returned or logged (wire/header logging forced off); disconnect deletes the key and lease and keeps data; every write is fenced by lease and session |
| CareLink CSV | 5 MiB (twice checked), 60 000 records, 100 columns, 512 characters per field, 92-day span, IANA zone, zone change needs confirmation, one import per user at a time, idempotent merges, file processed in memory |
| Logging | Glucose services log counts, outcomes and class names only. **Fixed:** the shared request log records URL paths; the Phase 6 suggestion token (base64 of source, record key and meal time) was readable there. It is now one-way (`s2.` + SHA-256 of user, source, record, time), resolved against the user's own recent events (§6). The uid in the request-log context is a team-wide convention outside this feature; the contract text now says so |
| Distinctions | CGM vs meter, missing vs zero, imported vs synced (never live), partial vs complete, conflicts, single source, incomplete (bolus-only) insulin: unchanged and re-verified by the existing tests; comparison adds DST and boundary tests |
| Firestore configuration | No `firestore.rules` or `firestore.indexes.json` exists in the repository: the live console rules could not be verified. Allow rules are OR-combined, so a broad `match /{document=**}` allow would open every glucose collection. Checklist: deployment doc §3 |
| Documentation | Phase 1 said the `providerConnections` index is "no longer queried"; the Phase 3 scheduler queries it again (corrected) |

**Privacy requirement still open before real users:** bulk/account-level deletion of glucose and meal data (approved
deferral, Phase 6). Nothing here implies it exists. No blocker was found for a controlled demo with test users,
provided the rules check in the deployment doc passes.

## 6. Fixes in this phase

1. Suggestion tokens are one-way (above). Unknown → `404 EVENT_NOT_FOUND`, aged out → `410 SUGGESTION_EXPIRED`,
   malformed or old `v1` → `400 INVALID_SUGGESTION`; contract updated. Test:
   `MealIntelligenceServiceTests.suggestionTokensAreOneWayAndBoundToTheUser`.
2. Returning from a detail screen no longer resets the Trends period and source (see §2).
3. Documentation corrections (Phase 1 index note, logging statements in both contracts).

## 7. Verification (local)

| Command | Result |
| --- | --- |
| `./mvnw -B clean test` | 6 322 tests: 6 320 passed, 0 failures, 0 errors, 2 skipped (`MealAiLiveTest.analyzesRealMealImage`, `ChatLiveEvalTest.runsLiveQuestions`: AI team live tests that skip without keys, unchanged) |
| `FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 ./mvnw test -Dtest='GlucoseEndToEndEmulatorIT,MealEmulatorIT,GlucoseAnalyticsEmulatorIT'` | 7/7 passed; 0 documents left; emulator stopped |
| `flutter analyze` | No issues found |
| `flutter test` | 510 passed |
| `flutter build apk --debug` | built (`build/app/outputs/flutter-apk/app-debug.apk`); not installed on a phone |

New backend tests: `GlucosePeriodComparisonTests` (16: automatic and custom bounds, A−B direction, 7/14/30, distant
periods with exact read windows, overlap/future/too-old/invalid rejections before any read, DST 169 h, one logical
source and explicit no-fallback, exact source id, AUTO ranking and ties, partial/fewer days, sparse and dissimilar
coverage, irregular cadence, no data and user isolation, pattern evidence and insufficient evidence),
3 HTTP boundary tests (401, uid only, no-store, codes before any read, no query values in logs), the token test, and
`GlucoseEndToEndEmulatorIT`. New Flutter tests: `glucose_insights_tabs_test.dart` (15) and
`glucose_comparison_models_test.dart` (6). Existing Phase 5/6 tests were kept; tests whose screen moved now pump the
screen that hosts the element, with the same assertions (two deliberate changes are commented in the tests: the trend
label is now absent, and the "no statistics" check is scoped to the reading and chart because Highlights are new).

### 7.1 Local emulator end to end (synthetic test user)

CSV import (30 days) → re-import → history → analytics 30 days → automatic 14-day comparison → custom 7-day periods
23 days apart → 30-day comparison without a period B (`NO_COMMON_SOURCE`) → Nightscout connect + initial sync
(synthetic upstream) → manual log → suggestion linked explicitly → a second suggestion confirmed as a separate meal →
context "no additional food" → response → three early-morning occurrences compared (hours +1/+2: 3 of 3 comparable;
+3/+4: excluded `AFTER_NEXT_INTAKE` because of the imported 08:00 meal) → disconnect → history and meal response still
available → cleanup (0 documents).

Timings on the LOCAL emulator, two runs (not production numbers; the emulator has no real indexes):

| Step | Run 1 | Run 2 |
| --- | --- | --- |
| Compare automatic 14 days (CSV) | 764 ms | 997 ms |
| Compare custom distant 7-day periods | 369 ms | 324 ms |
| Compare automatic 30 days | 457 ms | 592 ms |
| Analytics 30 days | 859 ms | 1 947 ms |
| History 31 days | 659 ms | 1 268 ms |
| Meal prompts / response / comparison (3) | 75 / 88 / 130 ms | 178 / 65 / 171 ms |
| CSV import 30 days / re-import | 5.9 s / 4.0 s | 10.4 s / 5.9 s |

Reading queries per comparison: 2 (one per period, one source), also for distant periods.

## 8. Limitations and deferred items

- Thresholds and note rules are documented product heuristics, not clinically validated.
- Bulk/account glucose and meal deletion: open privacy requirement before real users.
- No repeated-meal highlight on Overview (§4); no suggestion backlog view (Phase 6 decision).
- The comparison has no treatment totals (Trends keeps them per source).
- The phone's local date is used for the date-picker limits; the backend validates in the selected zone.
- Guide screenshots not captured (§2). No screenshots of the new views were captured in this environment.
- Not validated: production indexes/rules, Render, a physical phone, real data, Arabic copy review by a native
  reviewer.

## 9. Defense demo (2–4 minutes, synthetic test account)

Account: a dedicated test user (never a patient) with an imported synthetic CareLink export (the repository's test
fixture generator, 30+ days) and, optionally, a Nightscout test site with synthetic entries. Label it "synthetic demo
data" on screen.

1. Devices → Glucose Insights → **Overview**: source status ("stored, not live"), latest recorded value with time and
   source, history chart (step back a day), Highlights (each with its period and evidence).
2. **Trends**: 14 days → coverage and sufficiency, five-range bar, time in range per day, a recurring pattern with
   affected/eligible days; switch to 7 days (descriptive, GMI withheld and why).
3. **Compare periods**: automatic 7 days (A minus B, TIR bars, "time below range also increased", limitations); then
   **Choose dates** with two non-adjacent weeks.
4. **Meals**: log a meal, open a logged meal → observed curve, +1 to +4 h values, overlap labels, context
   (unknown vs "no additional food"), repeated-meal comparison with per-hour denominators and the recurring sentence.
5. **Data sources**: import and Nightscout entry points, read-only key, disconnect keeps history.

Fallback when Nightscout is unavailable: history already stored in RepoCare (synced earlier or imported) stays
available, as long as the RepoCare backend and an internet connection are available; it is never presented as live.
The app has no offline mode: without the backend or internet, no glucose data is shown.
Say plainly: deterministic descriptions of recorded data, limited validation, not a regulated clinical tool.
