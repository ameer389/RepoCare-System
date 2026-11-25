# Report Insights V1 — Design

**Date:** 2026-10-15
**Owner:** Ameer (backend and content). The AI team does not generate insights; chat answers insight questions from the owned report's biomarkers, not from the insight texts (section 6). AI owner (Faisal) informed.
**Status:** approved by Ameer; content verified against sources (2026-10-16); implemented on 2026-10-17 in four phases
(contracts, knowledge base, compute-on-read endpoint, final check). Current rules: `shared/domain/report-insights.md`.

---

## 1. Problem

`GET /api/v1/reports/{reportId}/insight` exists, but nothing generates insights. The current contract assumes
a generated document per report stored in `reportInsights`, possibly with AI-written text.

Using the AI provider to write insights for every report is rejected because:

- **Privacy:** the user's values would leave the backend for every report, not only when the user chats.
- **Cost and latency:** one provider call per report, on top of chat usage and intent understanding.
- **Consistency and review:** generated text differs per call and cannot be reviewed in advance.

## 2. Decision summary

| ID | Decision |
|----|----------|
| R1 | Insights are **deterministic**: built from a curated, versioned knowledge base plus the report's own Medical Reports truth. No AI provider call. |
| R2 | **Compute on read.** `GET .../insight` builds the insight from the stored report and the knowledge base each time. No generation step, no per-report insight document. |
| R3 | The knowledge base is a **static resource in the backend repository** (JSON), reviewed in git. One entry per catalog biomarker code. |
| R4 | Each entry has `about` (always shown) and optional `low` / `high` texts. Normal results use one shared sentence. Directions that have no useful meaning are left empty and use a shared sentence. |
| R5 | **Bilingual from V1:** every text exists in English and Arabic. The language is chosen from `Accept-Language` (`ar` → Arabic, anything else → English). |
| R6 | **Source:** MedlinePlus Medical Tests and health topic pages (public domain; attribution required) are the primary source. Texts are paraphrased in plain language, never copied verbatim. Other reputable sources (NIH, NHS, Cleveland Clinic, Mayo Clinic, peer-reviewed and Saudi studies) are used only to check facts, and their wording is never reused. MedlinePlus Medical Encyclopedia (A.D.A.M.) pages are copyrighted and are not used. |
| R7 | Attribution is shown once per insight (`sourceAttribution`), not per biomarker. |
| R8 | **Safety wording:** no diagnosis; no named serious diseases as likely causes of a single value; possible factors are phrased as "can be related to", with common everyday factors first; every abnormal text ends by suggesting discussion with a doctor; no medication or dose advice. |
| R9 | Medical Reports stays the truth: insights never recalculate values, ranges, or flags. |
| R10 | `riskLevel` is removed (already planned). Attention priority belongs to Health Alerts. Coordinated with Flutter. |
| R11 | Content is verified against published sources (MedlinePlus first, plus regional studies for Saudi/Gulf specifics) and every decision is recorded in the content document. A clinician review is welcome but not blocking. |

## 3. Knowledge base

### Location and format

`backend/src/main/resources/insights/biomarker-insights.json` (path final at implementation).

```json
{
  "version": "RC_INSIGHTS_V1",
  "source": "MedlinePlus, National Library of Medicine",
  "shared": {
    "normal":   { "en": "...", "ar": "..." },
    "noFlag":   { "en": "...", "ar": "..." },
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
      "low":   { "en": "...", "ar": "..." },
      "high":  { "en": "...", "ar": "..." },
      "sourcePages": ["lab-tests/hemoglobin-test"],
      "review": "PENDING"
    }
  }
}
```

- `low` / `high` may be `null` → the shared `noDirectionText` is used for that direction.
- `review`: `PENDING` | `REVIEWED`. Release requires `REVIEWED` for all entries (enforced by a test that can be
  relaxed only in development).

### Shared texts (draft)

| Key | English | Arabic |
|-----|---------|--------|
| normal | This result is within the reference range printed on your report. | هذه النتيجة ضمن النطاق المرجعي المذكور في تقريرك. |
| noFlag | This result has no reference range it can be compared with, so it is shown without a comparison. | لا يوجد نطاق مرجعي يمكن مقارنة هذه النتيجة به، لذلك تُعرض دون مقارنة. |
| noDirectionText | This result is outside the reference range on your report. Its meaning depends on your other results and your health history. | هذه النتيجة خارج النطاق المرجعي في تقريرك، ويعتمد معناها على بقية نتائجك وتاريخك الصحي. |
| fallbackNote | Your report does not include a reference range for this result, so it was compared with a standard reference range. | لا يحتوي تقريرك على نطاق مرجعي لهذه النتيجة، لذلك قورنت بنطاق مرجعي قياسي. |
| fallbackNormal | It is within that range. | وهي ضمن هذا النطاق. |
| fallbackOutside | It is outside that range. Its meaning depends on your other results and your health history. | وهي خارج هذا النطاق، ويعتمد معناها على بقية نتائجك وتاريخك الصحي. |
| followUp | Some results are outside their reference ranges. A single result outside the range does not always mean a health problem. Consider discussing these results with your doctor. | بعض النتائج خارج النطاق المرجعي. النتيجة الواحدة خارج النطاق لا تعني دائماً وجود مشكلة صحية. يُنصح بمناقشة هذه النتائج مع طبيبك. |

## 4. How an insight is built

For a `COMPLETED` report owned by the caller:

1. **Measured biomarkers only** (value present), in the report display order (panel, then `order`).
2. Per biomarker:
   - `about` from the knowledge base (missing entry → biomarker omitted from explanations and logged at WARN
     with the code only; a test prevents this in practice).
   - `meaning`: flag `LOW` → `low` text; `HIGH` → `high` text; `NORMAL` → shared `normal`; `null` →
     shared `noFlag`. Missing direction text → `noDirectionText`.
   - When the flag came from a standard range RepoCare uses because the report had none (`referenceSource =
     TRUSTED_FALLBACK`, or `NONE` with a flag from a built-in categorical band; never "printed on your report"):
     `meaning` = `fallbackNote` + " " + (LOW/HIGH → the biomarker's low/high text, or `fallbackOutside` when missing;
     NORMAL → `fallbackNormal`).
   - `noFlag` also covers a bounded value that overlaps the range (e.g. `>60` against `60-120`).
   - Bounded values (`GT`, `LT`, ...) use the same flag-based text; the value itself is shown by Flutter from the
     report, so the insight never restates numbers.
3. `abnormalFindings`: the `LOW` / `HIGH` items, `message` = the `meaning` text.
4. `summary` (template, no values), for example:
   - EN: "This report has 18 results. 3 are outside their reference ranges: Hemoglobin (low), White Blood Cell
     Count (high), Platelet Count (high)."
   - EN, none abnormal: "This report has 18 results, and all of them are within their reference ranges."
   - Results that could not be compared with a reference range (`flag = null`) are counted and mentioned ("2 results could not be compared with a reference range."; Arabic: «نتيجتان دون مقارنة بنطاق مرجعي.»).
   - Arabic equivalents with correct Arabic number agreement handled by a small formatter.
5. `recommendedFollowUp`: shared `followUp` when at least one abnormal finding exists; otherwise `null`.

Non-`COMPLETED` report → 404 "Report insight is not available for this report." (unchanged). Unknown report or
another user's report → 404 (unchanged).

## 5. Response shape (contract change)

Backward compatible for Flutter, plus new fields:

| Field | Type | Notes |
|-------|------|-------|
| insightId | String | Deterministic: `insight_{reportId}`. Kept for compatibility. |
| reportId | String | |
| language | String | `en` or `ar` (new). |
| summary | String | Template text (section 4). |
| biomarkerExplanations | List | **New.** One item per measured biomarker: `code`, `displayName`, `flag`, `about`, `meaning`. |
| abnormalFindings | List | Kept: `biomarkerCode`, `displayName`, `flag`, `message`. |
| recommendedFollowUp | String or null | Kept. |
| sourceAttribution | String | **New.** "Source: MedlinePlus, National Library of Medicine." (Arabic: "المصدر: MedlinePlus، المكتبة الوطنية الطبية الأمريكية."). |
| knowledgeVersion | String | **New.** e.g. `RC_INSIGHTS_V1`. |
| generatedAt | Instant | Computation time (compute on read). `updatedAt` equals `generatedAt`; kept for compatibility. |
| riskLevel | — | **Removed** (R10). Flutter currently reads it with default `UNKNOWN`; Abdulmalik removes the risk badge. |

## 6. AI Chat relationship

- AI Chat does not read the insight response. A `REPORT_INSIGHT` chat request (`contextId` = reportId) is answered
  from the same owned, `COMPLETED` report through the ownership-verified `MEDICAL_REPORT` projection; the insight
  text the app pastes into the question is dropped and never reaches the AI provider (see `shared/domain/ai-chat.md`).
- After AI plan Stage B, chat may use `about` / `meaning` texts as reviewed grounding for "what does my result
  mean" questions, reducing dependence on Mayo text for those answers.

## 7. Firestore

- `reportInsights` is no longer written or read. The collection description in `docs/FIREBASE_STRUCTURE.md` is
  marked deprecated (dev data contains no such collection).

## 8. Tests (implementation)

- Every `BiomarkerCatalog` code has a knowledge-base entry with non-blank `about.en` and `about.ar`.
- No text contains forbidden terms (e.g. "diagnos", "cure", "dose", "prescri", Arabic equivalents), checked in
  both languages.
- Language selection from `Accept-Language`; default English.
- Summary templates: none abnormal, some abnormal, some without reference range; Arabic number agreement.
- Flag mapping incl. null flag and missing direction text.
- `riskLevel` absent; old fields present.
- Ownership and non-COMPLETED behaviour unchanged.

## 9. Content workflow

1. One review document covers all five panels (61 biomarkers): `docs/REPORT_INSIGHTS_CONTENT.md`. Each entry has
   English + Arabic texts, its source page, and reviewer questions marked ⚠️.
2. Open questions are resolved by checking sources (done on 2026-10-16, 31 items). A clinician may review later;
   any change goes into the document first, then the JSON.
3. Implementation starts only after the review. The JSON knowledge base is generated from the reviewed document
   exactly (no rewording by the implementer); entries are marked `REVIEWED`.
4. Document conventions the conversion must follow:
   - "null → shared text" means the direction is `null` in JSON.
   - "Same texts as X" / "Same as X low" copy X's texts, applying the stated word replacement.
   - Differential `_PCT` / `_ABS`: the `about` text gets the PCT or ABS ending shown; low/high texts are shared;
     `_PCT` meanings (low and high) get the extra percentage sentence inserted right before the closing doctor sentence
     ("Your doctor can tell you what it means for you." / «طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.»), joined with
     single spaces, so every text still ends with the doctor line. A `_PCT` text without that closing sentence is a
     conversion error.
   - Notes (lines starting with `>`, e.g. `> ✅ Verified`) are never copied into JSON.
5. Exceptions to R8 (verified): high potassium ends with "contact your doctor soon"; reassuring texts (low RDW, AST, GGT, bilirubin, uric acid) have no doctor line; low blood glucose texts end with a symptom line ("seek medical help")
   instead of the standard closing.

## 10. Out of scope (V1)

- Interpreting combinations of results (e.g. patterns across CBC indices). Too close to diagnosis.
- Personalised advice based on the Profile.
- Trend-based insights (Trends owns history).
