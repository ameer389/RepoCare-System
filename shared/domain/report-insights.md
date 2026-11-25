# Report Insights Domain Design

---

# Document Information

## Purpose

This document defines the domain design of the Report Insights feature in RepoCare.

It describes what a report insight represents, where its texts come from, how an insight is built from a completed Medical Report, how the language is chosen, and how Report Insights relates to Medical Reports, Health Alerts, Health Summary, and AI Chat.

This document does not define API endpoints, DTO shapes, Flutter UI implementation, or backend code.

---

## Scope

This document covers:

- Report insight purpose and ownership
- The biomarker knowledge base (format, versioning, review status, source and attribution)
- How an insight is built from a completed report
- Flag-to-text mapping, including standard (trusted fallback) reference ranges
- Summary wording in English and Arabic
- Language selection
- Compute-on-read strategy (no stored insight)
- Legacy `reportInsights` Firestore data
- Relationship with AI Chat
- Safety wording rules
- Out of scope items and the decision log

---

## Related Documents

```text
docs/REPORT_INSIGHTS_V1_DESIGN.md
docs/REPORT_INSIGHTS_CONTENT.md
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/api-contracts/report-insights.md
shared/dto-specs/Report-Insights/
shared/domain/medical-reports.md
shared/domain/ai-chat.md
```

---

# Overview

A report insight is a plain-language explanation of one completed medical report. For each measured biomarker it says what the test measures and what the user's result can be related to, and it adds a short report-level summary and, when needed, one follow-up sentence.

Report Insights V1 is **deterministic**. Every text comes from a curated, reviewed, bilingual knowledge base stored in the backend repository. No AI provider is called, and the user's values never leave the backend to build an insight.

The insight is **computed on read**. Each `GET /api/v1/reports/{reportId}/insight` builds the insight from the stored report and the knowledge base. Nothing is generated in advance and nothing is persisted.

Report Insights is informational only.

It does not diagnose diseases, prescribe treatment, replace healthcare professionals, or provide emergency medical decisions.

---

# Ownership

- Report Insights V1 is backend-owned. Ameer owns the feature and the knowledge-base content.
- The AI team does not generate report insights. AI Chat does not send insight texts to the AI provider: a `REPORT_INSIGHT` chat question is answered from the same owned report's biomarkers (see `shared/domain/ai-chat.md`, Source-specific answers).
- Flutter displays insights only. It never builds, edits, or stores them.

---

# Feature Boundaries

## Report Insights Owns

- The biomarker knowledge base and its review status.
- Selecting the right text for each measured biomarker from its Medical Reports flag.
- The report-level summary, follow-up sentence, and source attribution.
- Language selection for insight texts.

## Report Insights Does Not Own

- Values, units, reference ranges, reference sources, or flags. Medical Reports owns them and Report Insights never recalculates them.
- Attention priority or severity. Health Alerts owns attention; Report Insights has no risk level.
- Health Summary calculation. Health Summary does not read Report Insights.
- Combined interpretation of several results, personal advice, or trends.

---

# Source Data

An insight is built only for a Medical Report that:

- belongs to the authenticated user, and
- has status `COMPLETED`.

From that report it uses, per biomarker: `code`, `displayName`, `panelType`, `order`, `value` (present or not), `flag`, and the internal `referenceSource`.

Medical Reports marks a report `COMPLETED` only when it has at least one usable value, so a completed report normally has at least one measured biomarker. A `COMPLETED` report with no measured values returns the same 404 as a report that is not `COMPLETED` (see Not available).

Raw extracted text, Firebase Storage paths, and the original file are never used or exposed.

---

# Knowledge Base

## Location and format

The knowledge base is a static JSON resource in the backend repository:

```text
backend/src/main/resources/insights/biomarker-insights.json
```

It is reviewed in git like code. The backend loads it once at startup; a missing or malformed file stops startup.

```json
{
  "version": "RC_INSIGHTS_V1",
  "source": "MedlinePlus, National Library of Medicine",
  "shared": {
    "normal": { "en": "...", "ar": "..." },
    "noFlag": { "en": "...", "ar": "..." },
    "noDirectionText": { "en": "...", "ar": "..." },
    "fallbackNote": { "en": "...", "ar": "..." },
    "fallbackNormal": { "en": "...", "ar": "..." },
    "fallbackOutside": { "en": "...", "ar": "..." },
    "followUp": { "en": "...", "ar": "..." },
    "sourceAttribution": { "en": "...", "ar": "..." }
  },
  "biomarkers": {
    "HGB": {
      "about": { "en": "...", "ar": "..." },
      "low": { "en": "...", "ar": "..." },
      "high": { "en": "...", "ar": "..." },
      "sourcePages": ["lab-tests/hemoglobin-test"],
      "review": "REVIEWED"
    }
  }
}
```

## Rules

- One entry per `BiomarkerCatalog` code (61 codes in V1). No entry exists for an unknown code.
- `about` is required in both languages.
- `low` and `high` are optional. `null` means that direction has no useful specific text, and the shared `noDirectionText` (or `fallbackOutside`, see below) is used.
- Every non-null text has non-blank English and Arabic versions.
- `sourcePages` lists MedlinePlus paths without the domain (for example `lab-tests/hemoglobin-test`, `triglycerides.html`). It is `[]` when no MedlinePlus page describes the test.
- `review` is `PENDING` or `REVIEWED`. Release requires `REVIEWED` for every entry; a test enforces it.
- `version` identifies the content version and is returned as `knowledgeVersion`. Any text change goes into `docs/REPORT_INSIGHTS_CONTENT.md` first, then into the JSON, and a content release changes `version`.

## Content source

`docs/REPORT_INSIGHTS_CONTENT.md` is the reviewed source of every text. The JSON is generated from it exactly, with no rewording. The generator, the verifier, and the regeneration steps are in `backend/tools/report-insights/`. Conversion conventions:

- "null → shared text" means the direction is `null` in JSON.
- "Same texts as X" / "Same as X low" copy X's texts, applying the stated word replacement. For BUN and BUN_CREATININE_RATIO, "urea" becomes "BUN" in English and «اليوريا» becomes «BUN» in Arabic.
- Differential `_PCT` / `_ABS`: the `about` text gets the PCT or ABS ending shown for Neutrophils; low/high texts are shared; in `_PCT` low and high texts the percentage sentence is inserted right before the closing doctor sentence ("Your doctor can tell you what it means for you." / «طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.»), joined with single spaces, so every text still ends with the doctor line; a `_PCT` text without that closing sentence fails the conversion. A `null` direction stays `null`.
- Notes (lines starting with `>`) are never copied into JSON.

## Source and attribution

MedlinePlus Medical Tests and health topic pages (public domain) are the primary source. Texts are paraphrased in plain language, never copied. Other reputable sources are used only to check facts. MedlinePlus Medical Encyclopedia (A.D.A.M.) pages are not used.

Attribution is shown once per insight through `sourceAttribution`, not per biomarker:

| Language | Text |
|----------|------|
| en | Source: MedlinePlus, National Library of Medicine. |
| ar | المصدر: MedlinePlus، المكتبة الوطنية الطبية الأمريكية. |

## Shared texts

| Key | English | Arabic |
|-----|---------|--------|
| normal | This result is within the reference range printed on your report. | هذه النتيجة ضمن النطاق المرجعي المذكور في تقريرك. |
| noFlag | This result has no reference range it can be compared with, so it is shown without a comparison. | لا يوجد نطاق مرجعي يمكن مقارنة هذه النتيجة به، لذلك تُعرض دون مقارنة. |
| noDirectionText | This result is outside the reference range on your report. Its meaning depends on your other results and your health history. | هذه النتيجة خارج النطاق المرجعي في تقريرك، ويعتمد معناها على بقية نتائجك وتاريخك الصحي. |
| fallbackNote | Your report does not include a reference range for this result, so it was compared with a standard reference range. | لا يحتوي تقريرك على نطاق مرجعي لهذه النتيجة، لذلك قورنت بنطاق مرجعي قياسي. |
| fallbackNormal | It is within that range. | وهي ضمن هذا النطاق. |
| fallbackOutside | It is outside that range. Its meaning depends on your other results and your health history. | وهي خارج هذا النطاق، ويعتمد معناها على بقية نتائجك وتاريخك الصحي. |
| followUp | Some results are outside their reference ranges. A single result outside the range does not always mean a health problem. Consider discussing these results with your doctor. | بعض النتائج خارج النطاق المرجعي. النتيجة الواحدة خارج النطاق لا تعني دائماً وجود مشكلة صحية. يُنصح بمناقشة هذه النتائج مع طبيبك. |

---

# Building an Insight

For a `COMPLETED` report owned by the caller:

1. **Measured biomarkers only.** A biomarker is included only when its `value` is present. Biomarkers with `value = null` (schema completion) are skipped everywhere.
2. **Order.** The report display order: panel order (`CBC`, `LFT`, `KFT`, `LIPID_PROFILE`, `BLOOD_GLUCOSE`), then `order` within the panel. This is the same order Medical Reports uses.
3. **Per biomarker:** `about` from the knowledge base and `meaning` from the flag (see Flag-to-Text Mapping).
4. **`biomarkerExplanations`:** one item per measured biomarker that has a knowledge-base entry.
5. **`abnormalFindings`:** the measured biomarkers flagged `LOW` or `HIGH`, in the same order; `message` is the `meaning` text.
6. **`summary`:** the template in Summary Wording. It contains no values.
7. **`recommendedFollowUp`:** the shared `followUp` text when at least one abnormal finding exists; otherwise `null`.
8. **`sourceAttribution`** and **`knowledgeVersion`** from the knowledge base.

## Missing knowledge-base entry

A test keeps every catalog code covered, so this should not happen. If it does:

- The biomarker is left out of `biomarkerExplanations` only.
- It is still counted in the summary and still listed in `abnormalFindings`; its `meaning` uses the shared texts as if both directions were `null`, following the reference source: report range → `noDirectionText`; standard range (`TRUSTED_FALLBACK`, or `NONE` with a flag) → `fallbackNote` + " " + `fallbackOutside` (`NORMAL` → `fallbackNote` + " " + `fallbackNormal`); `null` flag → `noFlag`.
- The backend logs a WARN with the biomarker code only.

## Bounded values

Bounded results (`GT`, `GTE`, `LT`, `LTE`) use the same flag-based text as exact results. Flutter shows the value and comparator from the report; the insight never restates numbers.

---

# Flag-to-Text Mapping

`meaning` depends on the Medical Reports `flag` and `referenceSource`. Report Insights never recalculates either.

Only a result whose range came from the report may be described as compared with the range "printed on your report". A result classified by RepoCare's own standard ranges (a trusted fallback range or a built-in categorical band) always gets the standard-range wording.

| `referenceSource` | Wording |
|-------------------|---------|
| `REPORT` | Reference range from the report |
| `TRUSTED_FALLBACK` | Standard reference range |
| `NONE` with a non-null flag (built-in categorical band, see `shared/domain/medical-reports.md`, Built-in categorical bands) | Standard reference range |
| missing (legacy documents) | Reference range from the report (unchanged V1 behaviour) |

## Reference range from the report

`referenceSource` is `REPORT` (or missing on a legacy document):

| Flag | meaning |
|------|---------|
| `LOW` | the biomarker's `low` text, or `noDirectionText` when `low` is `null` |
| `HIGH` | the biomarker's `high` text, or `noDirectionText` when `high` is `null` |
| `NORMAL` | shared `normal` |
| `null` | shared `noFlag` |

## Standard reference range (trusted fallback or built-in band)

When the report had no usable range and Medical Reports flagged the value against a standard range RepoCare uses (`referenceSource = TRUSTED_FALLBACK`, or `referenceSource = NONE` with a non-null flag from a built-in categorical band), `meaning` is `fallbackNote` + one space + the text below. `fallbackNote` says the result "was compared with a standard reference range" and never says "printed on your report".

| Flag | Text after `fallbackNote` |
|------|---------------------------|
| `LOW` | the biomarker's `low` text, or `fallbackOutside` when `low` is `null` |
| `HIGH` | the biomarker's `high` text, or `fallbackOutside` when `high` is `null` |
| `NORMAL` | `fallbackNormal` |
| `null` | — (`meaning` is `noFlag` alone) |

## Null flag

A `null` flag always uses `noFlag`, whatever the reference source. A stored flag other than `LOW`, `NORMAL`, or `HIGH` is treated as `null` (returned as `flag: null` and counted as N). It covers both a result with no reference range and a bounded value that overlaps the range (for example `>60` against `60-120`), where Medical Reports cannot decide `LOW`, `NORMAL`, or `HIGH`.

---

# Summary Wording

The summary is deterministic. It names the abnormal results and their direction and contains no values. It never says "printed on your report", because some ranges are standard ranges.

Counts, over measured biomarkers:

| Symbol | Meaning |
|--------|---------|
| T | measured results |
| A | results flagged `LOW` or `HIGH` |
| M | results flagged `NORMAL` |
| N | results with `flag = null` |

The abnormal list is `displayName (low)` / `displayName (high)` in display order, joined with `, ` (Arabic `، `). In Arabic the English `displayName` is used in V1, with `(منخفض)` / `(مرتفع)`.

## English

| Case | Sentences |
|------|-----------|
| A > 0 | "This report has {T}. {A} {is/are} outside {its/their} reference {range/ranges}: {list}." |
| A = 0, N = 0 | "This report has {T}, and all of them are within their reference ranges." (T = 1: "This report has 1 result, and it is within its reference range.") |
| A = 0, N > 0, M > 0 | "This report has {T}. {M} {is/are} within {its/their} reference {range/ranges}." |
| A = 0, M = 0 | "This report has {T}." |
| N > 0 (added last) | "{N} {result/results} could not be compared with a reference range." |

{T} and {N} are "1 result" or "{n} results". The singular forms ("is", "its", "range") are used when the count is 1.

Examples:

- "This report has 18 results. 3 are outside their reference ranges: Hemoglobin (low), White Blood Cell Count (high), Platelet Count (high)."
- "This report has 18 results, and all of them are within their reference ranges."
- "This report has 18 results. 16 are within their reference ranges. 2 results could not be compared with a reference range."

## Arabic

| Case | Sentences |
|------|-----------|
| A > 0 | «في هذا التقرير {T}، منها {A} خارج النطاق المرجعي: {list}.» |
| A = 0, N = 0 | «في هذا التقرير {T}، وجميعها ضمن النطاق المرجعي.» (T = 1: «في هذا التقرير نتيجة واحدة، وهي ضمن النطاق المرجعي.») |
| A = 0, N > 0, M > 0 | «في هذا التقرير {T}، منها {M} ضمن النطاق المرجعي.» |
| A = 0, M = 0 | «في هذا التقرير {T}.» |
| N > 0 (added last) | «{N} دون مقارنة بنطاق مرجعي.» |

Every count is written with the Arabic count formatter. A report has at most 61 results, so the formatter covers 1–61:

| n | Form |
|---|------|
| 1 | نتيجة واحدة |
| 2 | نتيجتان |
| 3–10 | {n} نتائج |
| 11 and above | {n} نتيجة |

Examples:

- «في هذا التقرير 18 نتيجة، منها 3 نتائج خارج النطاق المرجعي: Hemoglobin (منخفض)، White Blood Cell Count (مرتفع)، Platelet Count (مرتفع).»
- «في هذا التقرير 18 نتيجة، وجميعها ضمن النطاق المرجعي.»
- «في هذا التقرير 18 نتيجة، منها 16 نتيجة ضمن النطاق المرجعي. نتيجتان دون مقارنة بنطاق مرجعي.»

---

# Language Selection

The language is chosen from the `Accept-Language` request header:

- The header is parsed as a weighted language list, and the entry with the highest priority is used. Entries with `q=0` are ignored.
- If its primary language is `ar` (for example `ar`, `ar-SA`), the insight is in Arabic.
- Anything else, `*`, a missing header, or an invalid header gives English.

The response states the chosen language in `language` (`en` or `ar`). Every user-facing text in one response is in that language; `displayName` stays the English catalog name in V1.

---

# Compute on Read

```text
GET /api/v1/reports/{reportId}/insight
    ->
read the caller's report (ownership)
    ->
check status COMPLETED
    ->
build the insight from the report and the knowledge base
    ->
return it
```

- No AI provider call, no Firestore write, no stored insight.
- `insightId` is deterministic: `insight_{reportId}`.
- `generatedAt` is the computation time; `updatedAt` equals `generatedAt` and is kept for compatibility.
- Medical Reports does not call Report Insights. A completed report is picked up on the next read, and a reprocessed report shows the new truth immediately.
- A Report Insights failure never changes Medical Reports truth.

## Not available

| Case | Result |
|------|--------|
| Unknown report or another user's report | 404 "Medical report not found." |
| Report status is not `COMPLETED` (`PROCESSING`, `UNSUPPORTED`, `FAILED`) | 404 "Report insight is not available for this report." |
| `COMPLETED` report with no measured values | 404 "Report insight is not available for this report." |

---

# Legacy Firestore Data

The `reportInsights` collection is legacy. V1 does not write or read it. Deleting a medical report still removes any legacy `reportInsights` documents for that report.

---

# Relationship With AI Chat

- AI Chat does not read the insight response. A `REPORT_INSIGHT` chat request (`contextId` = reportId) is answered from the same owned, `COMPLETED` report projected as `MEDICAL_REPORT`; the insight text the app pastes into the question is dropped and never reaches the AI provider (see `shared/domain/ai-chat.md`, Source-specific answers).
- After AI plan Stage B, chat may use `about` and `meaning` texts as reviewed grounding for "what does my result mean" questions. AI does not generate or rewrite insights.

---

# Safety Wording

The content rules are recorded in `docs/REPORT_INSIGHTS_CONTENT.md`:

- No diagnosis. Texts say what a result "can be related to", never what the person has.
- Common everyday factors first; serious diseases are described in broad terms and are not named as likely causes of a single value.
- Medicines only as general groups; no brand or drug names, no doses, no advice to take or stop anything.
- No numbers; results are never combined.
- Each abnormal text ends by pointing to the doctor, with three exception groups:
  - **High potassium** ends with "contact your doctor soon".
  - **Low blood glucose** texts end with a symptom line ("seek medical help").
  - **Reassuring texts** (low RDW_CV / RDW_SD, low AST, low GGT, low BILIRUBIN_TOTAL, low URIC_ACID) have no doctor line because they describe a usually harmless result.
- The shared `followUp` sentence is shown once per report whenever a result is outside its range.

A test rejects forbidden terms in every text: "diagnos", "cure", "dose", "prescri", and Arabic «تشخيص», «علاج», «جرعة», «وصفة».

---

# Out of Scope (V1)

- Interpreting combinations of results (for example patterns across CBC indices).
- Personalised advice based on the Profile.
- Trend-based insights (Trends owns history).
- Arabic biomarker display names.
- Risk level or attention severity (Health Alerts owns attention).

---

# Decision Log

| ID | Decision |
|----|----------|
| R1 | Insights are deterministic: a curated, versioned knowledge base plus the report's Medical Reports truth. No AI provider call. |
| R2 | Compute on read. No generation step and no per-report insight document. |
| R3 | The knowledge base is a static JSON resource in the backend repository, reviewed in git, one entry per catalog code. |
| R4 | Each entry has `about` and optional `low` / `high`. Normal and missing directions use shared texts. |
| R5 | Bilingual from V1 (English and Arabic), chosen from `Accept-Language`. |
| R6 | MedlinePlus is the primary source; texts are paraphrased; other sources only check facts. |
| R7 | Attribution once per insight (`sourceAttribution`). |
| R8 | Safety wording as above, with the three recorded exception groups. |
| R9 | Medical Reports stays the truth; no recalculation of values, ranges, or flags. |
| R10 | `riskLevel` is removed; attention priority belongs to Health Alerts. Coordinated with Flutter. |
| R11 | Content verified against published sources (2026-10-16); clinician review welcome but not blocking. |
| 2026-10-17 | Results flagged against a standard range (`TRUSTED_FALLBACK`) get `fallbackNote` before their text. `noFlag` covers both no range and an overlapping bounded value. The summary never says "printed on your report". |
| 2026-10-17 | Report Insights V1 is backend-owned (Ameer, including content). The AI team does not generate insights. |
| 2026-11-25 | A flagged result with `referenceSource = NONE` (classified by a built-in categorical band, for example lipid or glucose bands when the report printed no range) uses the standard-range wording (`fallbackNote` + text), like `TRUSTED_FALLBACK`. It is never described as within or outside the range "printed on your report". Existing reviewed texts are reused, so `knowledgeVersion` is unchanged. Review finding RI-1 (`docs/FEATURE_REVIEW_2026-11.md`). |
