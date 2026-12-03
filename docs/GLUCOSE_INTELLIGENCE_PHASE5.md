# Glucose Intelligence — Phase 5: Glucose Analytics & Pattern Detection

Status: implemented on `feature/glucose-intelligence`, on top of the approved Phase 4 commit. Phase 6 has not started.

## Validation status

| Validation | State |
| --- | --- |
| Synthetic unit tests (metrics, boundaries, gaps, cadence, DST, patterns, service, isolation, ranges) | **Completed** — all pass (§9) |
| HTTP boundary (authentication, user scoping, validation codes, no-store) | **Completed** — all pass (§9) |
| Local Firestore emulator: CSV-only, Nightscout-only, combined users, latency | **Completed** — 3/3 pass (§9.2) |
| Owner's real CareLink export vs an independent script (LOCAL emulator only, data deleted) | **Completed** — every compared value identical (§9.3); numbers only in the private handover |
| Owner's real export vs the official CareLink report (current period only) | **Completed** — glucose summary and range bar agree after display rounding; non-comparable fields listed (§9.3) |
| Real Nightscout ↔ CSV overlap gate (live site, LOCAL emulator, key deleted afterwards) | **Completed** — CGM and carbohydrates match one-to-one; insulin completeness differs by source, so treatment totals stay separate (§2.4) |
| Primary-source selection does not hide data | **Completed** — a real case was found and fixed: unused sources' newer and gap readings are now stated (§2.5) |
| Flutter analysis and widget tests | **Completed** (§9.4) |
| Production Firestore, Render, physical phone | **Not done** — nothing deployed |

## In one paragraph (for the defense)

Glucose Insights now explains a period of stored sensor data instead of only drawing it. For the last 7, 14 or 30 days
of the user's data (also for users who only imported a CareLink file), the backend computes, deterministically and on
request, the average, the spread (SD, CV), the GMI estimate, and the share of readings in five standard glucose ranges,
together with how much of the period the sensor actually covered. Every number states what it is based on: a period
that is too short or too sparse is called "descriptive", and the GMI is then not shown at all. Simple, published rules
look for lows and highs that recur at the same time of day on several days, and the app says clearly when there is not
enough data to tell. The period is compared with the previous one of the same length. Insulin and carbohydrates are
shown only as context and never as a total daily dose. Nothing is predicted and nothing is recommended.

## 1. Scope

In scope: a read-only analytics service and endpoint over the existing canonical records, rule-based historical
patterns, an equal-period comparison, the Flutter summary on Glucose Insights (English and Arabic), and validation.

Out of scope (unchanged): LLM / AI / RAG code, meal confirmation, personalized meal comparisons, treatment or dosing
advice, prediction, the medical report feature, PDF parsing, Render deployment, the Google Health and Band cards, and
the Nightscout and CareLink import code paths. No new collection is written: analytics are computed from
`glucoseReadings`, `glucoseTreatments` and `glucoseSources` on demand and never stored.

## 2. Sources and the cross-source gate

### 2.1 What is counted

Only **countable CGM** readings: `measurementType = CGM` and no excluding quality flag (`DELETED_AT_SOURCE`,
`REVISION_CONFLICT`, `SUPERSEDED_BY_REVISION`, `POSSIBLE_DUPLICATE`, `CONFLICTING_VALUES_AT_SAME_TIME`,
`AMBIGUOUS_IDENTITY`). Within one source, one value per instant (a remaining same-instant tie keeps the lowest record
key). Meter (fingerstick) readings are counted separately and never enter CGM metrics or coverage.

### 2.2 The overlap gate (`NightscoutCsvOverlapIT`, opt-in)

The owner's live Nightscout history and their CareLink export are both stored in the **local emulator** under a
temporary user, then compared over the same UTC interval, separately for CGM readings, carbohydrate entries and
delivered boluses: overlap duration, counts per source, one-to-one pairs within the product tolerance (60 s), records
with more than one candidate, unmatched records on each side, time offsets and amount differences, plus a 15-minute
**diagnostic** search that reveals a systematic clock or zone offset (it is not a product tolerance). The product's
own `CrossSourceReconciler` classification over the same records is reported too. Only aggregates are printed; the key
is read from a file outside the repository; every document of the temporary user is deleted.

Run (local only): `FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 NIGHTSCOUT_LIVE_SITE=… NIGHTSCOUT_LIVE_KEY_FILE=…
CARELINK_REAL_EXPORT=… CARELINK_REAL_TIMEZONE=… ./mvnw test -Dtest=NightscoutCsvOverlapIT`.

### 2.3 Safe behaviour until the gate passes

Similar values at similar times are not proof of identity, so CGM from different sources is **never added together**:

- `source=AUTO` (default) selects the single source with the most countable CGM readings in the period (ties: provider
  order, then source id). Other sources with readings in the period are listed in `source.excluded` with
  `reason = MULTIPLE_SOURCES_NOT_COMBINED`; the app explains this.
- `source=NIGHTSCOUT` or `source=CARELINK_CSV` selects one explicitly.
- Treatments are reported **per source**. With more than one source, `treatments.combined` is `null` with
  `CROSS_SOURCE_TREATMENTS_UNVERIFIED`.

A combined (reconciled) mode may be added later as an additive contract change (see §2.4 for the evidence).

### 2.4 Gate result on real data

Run against the owner's live Nightscout site and the CareLink export, over their real overlap (about 4.6 days of
readings, the same UTC interval for both sources, one device on each side). Counts are in the private handover.

| Category | Result |
| --- | --- |
| CGM readings | Every reading paired one-to-one within 60 s; no record had more than one candidate; no unmatched reading on either side; values identical. The time offset is a **constant 16 s** (Nightscout earlier than the CSV) for every pair, the same in the 15-minute diagnostic search: a fixed clock difference between the two exports, not a zone error (a zone error would be hours) and well inside the product tolerance, which was **not** changed. The product reconciler classified every reading `SAME_ACROSS_SOURCES`. |
| Carbohydrate entries | Every entry paired one-to-one, offset 0 s, amounts identical. |
| Delivered boluses | Every CSV bolus paired one-to-one with a Nightscout bolus, offset 0 s, amounts identical. Two CSV boluses had a second Nightscout candidate within 60 s (an automatic correction close to a manual bolus); the exact-time, equal-amount pair was chosen and the reconciler agreed. Nightscout additionally holds many **individual automatic correction boluses** that are not in the CSV import: CareLink exports automatic insulin only as daily aggregates, which Phase 4 deliberately does not import. |

Conclusion: CGM and carbohydrate identity across the two sources is demonstrated for this device. Insulin is **not**
comparable as totals, because the two sources cover different insulin (manual boluses only vs manual plus automatic
corrections). Treatment totals therefore stay per source, and CGM stays single-source (a combined CGM view would show
the same values, so nothing is lost by not combining).

### 2.5 Selecting one source never hides data silently

With both real sources stored, the default 7/14/30-day views end today. `AUTO` selected the CSV (more readings in each
period), whose data ends earlier than Nightscout's, so Nightscout's newest readings were outside the metrics while the
response only said "multiple sources". This was a real disclosure gap and is fixed:

- Each `source.excluded` entry now states the unused source's first/last reading, `readingsInSelectedGaps` (its
  readings inside the selected source's gaps, including before its first reading) and `readingsAfterSelectedEnd`
  (its readings after the selected source's observable end).
- The app shows, for example, "Nightscout has N newer readings after this data ends. They are not included; choose
  Nightscout to see them." and the same for gaps, and offers Automatic / Nightscout / CareLink import chips whenever
  another source exists.
- The period remains marked `partial`, the days without selected data are `NOT_OBSERVED` (not "no glucose"), and the
  coverage denominator still ends at the selected source's observable end, so a missing tail is never counted as a
  sensor gap nor hidden as complete.

Covered by `GlucoseAnalyticsServiceTests.choosingOneSourceStatesWhatTheOtherHoldsInGapsAndAfterTheEnd` and the widget
test for the notice and the source switch.

## 3. Periods

- Presets 7 / 14 (default) / 30 days, or explicit `startDate`/`endDate` (local dates, inclusive, at most 31 days).
  `timeZone` is a required IANA region id; fixed offsets are rejected because they ignore daylight saving.
- Without dates the period ends on the local date of the selected data's newest reading (`anchor = LATEST_DATA`),
  never after today. A user who only imported an older file therefore sees that file's last days, not an empty "now".
- The period is half-open: `[start of startDate, start of the day after endDate)` in the zone, computed through
  instants, so DST days have 23 or 25 hours.
- **Three different things are reported**: the requested dates (`period`), the observed span (first/last reading), and
  the coverage denominator `[from, measureEnd)`. `measureEnd` is the earliest of the period end, now, and what the
  source could have observed: an import up to its last reading plus one cadence, a sync source also up to its last
  successful synchronization. Unobserved future time is never counted as missing.
- Day summaries are `COMPLETE`, `PARTIAL` (observation ends during the day) or `NOT_OBSERVED`.

## 4. Metrics (methodology `glucose-analytics-1`)

| Metric | Definition | Weighting |
| --- | --- | --- |
| Count | countable CGM readings in `[from, to)` | — |
| Mean, SD, CV | mean; **population** SD; CV = 100·SD/mean | sample count |
| GMI | 3.31 + 0.02392 × mean (mg/dL) — Bergenstal et al., Diabetes Care 2018, doi:10.2337/dc18-1581 | sample count |
| Ranges | very low < 54; low 54–<70; in range 70–180 inclusive; high > 180–250 inclusive; very high > 250 mg/dL — Battelino et al., Diabetes Care 2019, doi:10.2337/dci19-0028 (https://pmc.ncbi.nlm.nih.gov/articles/PMC6973648/) | sample count (primary) and time-weighted (beside it) |
| TIR / TBR / TAR | in range; very low + low; high + very high | sample count |
| Coverage | distinct cadence slots holding a reading ÷ slots in `[from, measureEnd)` | time |
| Gaps | an interval between the period start, consecutive readings and `measureEnd` longer than max(15 min, 3 cadences) | time |

- Cadence = median interval of consecutive readings (clamped to 1–15 min); `regular` when ≥ 90 % of non-gap
  intervals are within 30 s of it. Sample-based statistics assume a regular cadence; `IRREGULAR_CADENCE` is reported
  otherwise.
- Time weighting: each reading stands for the time until the next one, capped at one cadence. A gap therefore adds
  nothing, and denser readings do not count extra.
- All values are unrounded in the API; the app rounds for display only.

**Rounding.** The API returns unrounded doubles. The app rounds only for display: mg/dL values to whole numbers,
percentages, CV and GMI to one decimal, each value independently (range shares may therefore add up to 99.9 or
100.1). The official CareLink report rounds the average and SD to whole mg/dL, GMI and CV to one decimal, and shows
the range bar in whole percent that add up to 100 (largest-remainder rounding of the sample shares; verified on the
owner's data). Differences between the app and the report of this kind are display rounding, not different results.

**Sufficiency.** `REPRESENTATIVE` needs at least 14 days of observable time and ≥ 70 % coverage (the consensus
minimum) and a regular cadence; otherwise `DESCRIPTIVE` with reasons (`PERIOD_TOO_SHORT`, `LOW_COVERAGE`,
`IRREGULAR_CADENCE`), or `NO_DATA`. GMI is returned **only** for representative periods (`gmiSuppressedReason`
otherwise). GMI is never called HbA1c, and no personal targets are set: the ranges are the standard consensus ranges.

## 5. Patterns (historical, rule-based; product heuristics in `AnalyticsPolicy`)

1. **Episode**: consecutive readings below 70 (low) or above 250 mg/dL (high). Excursions less than 15 minutes apart,
   with no data gap, merge. An episode must last at least 15 minutes (first reading to last reading plus one cadence).
   A data gap always ends an episode; nothing is bridged or extrapolated.
2. **Attribution**: an episode belongs only to the local 3-hour block and date where it **starts**, so an excursion
   crossing a block border or midnight is counted once.
3. **Eligibility**: a day counts for a block when that block's coverage on that day is ≥ 70 %. A block needs ≥ 5
   eligible days to be evaluated.
4. **Recurrence**: episodes on ≥ 3 distinct eligible days **and** on ≥ 25 % of the block's eligible days.

Status: `DETECTED`; `NONE_DETECTED` only when every block had enough eligible days; otherwise
`INSUFFICIENT_EVIDENCE` — "nothing found" and "cannot tell" are never confused. Each finding carries its evidence
(threshold, block, eligible and affected days, share, episode count, median duration, affected dates and onsets).
Order: lows first, then most affected days, then earliest block. The rules are returned in `patterns.rules`; the text
shown to the user is generated in the app from these fields.

Time-of-day (24 local hours: count, mean, quartiles by linear interpolation, in/below/above range) and day-by-day
summaries are returned beside the patterns.

## 6. Comparison

The previous period has the same number of local days and ends the day before `startDate`; the same source is used.
`COMPARED` when both are representative, `COMPARED_WITH_LIMITATIONS` otherwise, `NO_PRIOR_DATA` when the previous
period has no readings. Deltas are current − previous: mean and SD in mg/dL; CV, TIR, TBR, TAR, very low and very high
in percentage points; GMI only when both periods are representative. The coverage of both periods is returned.

## 7. Insulin and carbohydrates (context only)

Per source: countable delivered boluses (count, units), carbohydrate entries (count, grams), other insulin records
(programmed/unspecified/non-bolus, never added to delivered units) and excluded records. Basal and daily totals are not
imported, so `insulinComplete` is always `false` and bolus units are **never** a total daily dose. In the official
CareLink report, the auto-correction, basal, auto-basal and total-daily-dose fields are **not comparable** with these
values.

## 8. API, service seam and Flutter

- `GET /api/v1/glucose/analytics` — `shared/api-contracts/glucose.md`. Typed DTOs in `GlucoseAnalyticsDtos`.
- `GlucoseAnalyticsService.analyze(uid, Query)` is the seam other backend features (for example the AI team) can call
  instead of re-deriving numbers. No AI or RAG file was changed.
- Computed on demand with one bounded read per source covering both periods (no per-day queries). Logs contain only a
  duration and a reading count at DEBUG level; no uid, value, zone or date is logged by the service.
- Flutter: a "Glucose summary" section on Glucose Insights (both the connected and the not-connected view) with
  7/14/30-day chips, period, zone, source and freshness (imports are labelled "imported history, not live"), span,
  coverage, sufficiency, metrics, GMI with its "not a laboratory HbA1c" note or its suppression note, range breakdown,
  source chips and notices about unused sources (§2.5), patterns or the insufficient/none states, comparison, bolus/carb context with the "not a total daily dose" note, and
  expandable day-by-day and time-of-day lists. The zone is the user's confirmed import zone, else Asia/Riyadh when the
  phone is at UTC+3, else UTC (shown on screen). Setup guides, Google Health and Band cards are unchanged.

## 9. Tests

### 9.1 Automated (synthetic data only)

- `CgmMetricsTests` (11): boundaries 53.9/54/69.9/70/180/180.1/250/250.1, exact mean/population SD/CV/GMI, five
  disjoint ranges, time weighting vs dense readings, gaps (exactly-threshold is not a gap), leading/trailing gaps,
  unobserved time, 0 and 1 reading, half-open windows, cadence and irregular cadence.
- `PatternDetectorTests` (11): detection with evidence, too few days / too small share, minimum duration, merging,
  gap splitting, block-border attribution, eligibility, insufficient vs none, ordering, DST (America/New_York).
- `GlucoseAnalyticsServiceTests` (12): unused-source disclosure, CSV-only anchoring, partial period and GMI suppression, live sync ending now,
  overlapping sources never added, meter/duplicate/conflict exclusion, user isolation, comparison deltas, limited
  comparison, per-source treatments, DST days, invalid queries and the 31-day bound.
- `GlucoseAnalyticsHttpBoundaryTests` (3): 401 without a token, the token's uid only (a `uid` parameter is ignored),
  `Cache-Control: no-store`, error codes, query values not logged.

### 9.2 Local emulator (`GlucoseAnalyticsEmulatorIT`)

CSV-only (30 days, representative, recurring synthetic low and high detected, 14-day comparison), Nightscout-only
(live, period ends now, GMI withheld), and combined (sources never added; explicit selection). A warm 30-day request
with ~8,600 readings (both periods read) took about 0.6 s on the developer laptop against the emulator.

### 9.3 Real-data validation (`GlucoseAnalyticsRealExportIT`, opt-in, local only)

The owner's export was imported into the local emulator and analysed for the period of the official report. An
independent Python script (outside the repository, not sharing code with the backend) read the same file and produced
the expected values. **All compared values were identical**: reading count, mean, SD, CV, GMI, per-range counts,
time-weighted shares, coverage slots, gap count and minutes, and every day's count and mean. The CSV starts at the
first minutes of the period and ends on the afternoon of its last day, so that day is partial. The zone was the one
the owner confirmed in Phase 4.

Against the official report (current period only; the prior period cannot be reconstructed from the file): average,
SD, GMI and CV agree after the report's rounding; its range bar equals the sample shares rounded to whole percent; its
sensor-wear figure agrees with the coverage. The report's own pattern list uses different, unpublished definitions and
is not a ground truth for these rules. Auto-correction, basal and total-daily-dose fields are not comparable (§7).
The actual numbers are in the owner's private handover only.

### 9.4 Flutter

`glucose_analytics_section_test.dart` (9): representative period, descriptive period without GMI, preset change, unused-source notices and source switch, no chips for one source,
empty state, sync vs import wording, multiple sources and meter note, failure, Arabic rendering, zone choice.

## 10. Known limitations

- The overlap gate covered about 4.6 days and one pump/sensor; another device or a longer history may behave
  differently (the gate test can be re-run).
- CGM and treatments are never combined across sources, even though the gate showed matching CGM and carbs (§2.4).
- `AUTO` picks the source with the most readings, not the newest; unused data is disclosed (§2.5), not merged.
- Insulin context is bolus-only and source-dependent (the CSV has no individual automatic corrections).
- The app has no IANA zone database; without an import zone it uses Asia/Riyadh at UTC+3 and otherwise UTC.
- Patterns use fixed 3-hour blocks; an episode near a block edge belongs to the block where it starts.
- Sample-based statistics assume regular sensor cadence; irregular data is labelled, not corrected.
