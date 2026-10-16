# ReportInsightResponse DTO

## Purpose

Represents the insight for one completed medical report, built by the backend on each read from the report and the Report Insights knowledge base.

This DTO provides a non-diagnostic summary, a plain-language explanation for each measured biomarker, abnormal findings, a follow-up sentence, and the source attribution.

Flutter reads this DTO through backend APIs only.

Flutter must not create or update report insights directly.

Domain rules:

```text
shared/domain/report-insights.md
```

---

# Returned By

```text
GET /api/v1/reports/{reportId}/insight
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| insightId | String | No | Deterministic identifier: `insight_{reportId}`. Kept for compatibility. |
| reportId | String | No | Related medical report identifier. |
| language | String | No | Language of all texts in this response: `en` or `ar`, chosen from `Accept-Language`. |
| summary | String | No | Template summary of the report (counts and abnormal result names, no values). |
| biomarkerExplanations | List<BiomarkerExplanationResponse> | No | One item per measured biomarker, in report display order. |
| abnormalFindings | List<AbnormalFindingResponse> | No | Measured biomarkers flagged `LOW` or `HIGH`, in report display order. Empty when none. |
| recommendedFollowUp | String | Yes | Shared follow-up sentence when at least one abnormal finding exists; otherwise `null`. |
| sourceAttribution | String | No | Source attribution, shown once per insight. |
| knowledgeVersion | String | No | Knowledge-base content version, e.g. `RC_INSIGHTS_V1`. |
| generatedAt | Instant | No | Computation time (compute on read). |
| updatedAt | Instant | No | Equals `generatedAt`. Kept for compatibility. |

`riskLevel` is not part of this DTO. Attention priority belongs to Health Alerts. The current backend still returns the legacy `riskLevel` until the V1 implementation ships (Phase 3); Flutter (Abdulmalik) removes the risk badge in the same release.

---

# Example (English)

```json
{
  "insightId": "insight_rep_123456",
  "reportId": "rep_123456",
  "language": "en",
  "summary": "This report has 3 results. 2 are outside their reference ranges: Hemoglobin (low), Platelet Count (high).",
  "biomarkerExplanations": [
    {
      "code": "HGB",
      "displayName": "Hemoglobin",
      "flag": "LOW",
      "about": "Hemoglobin is a protein in red blood cells that carries oxygen from your lungs to the rest of your body.",
      "meaning": "A low hemoglobin can be related to anemia, which has many possible causes, such as low iron or vitamin B12, blood loss, or some long-term conditions. Your doctor can tell you what it means for you."
    },
    {
      "code": "WBC",
      "displayName": "White Blood Cell Count",
      "flag": "NORMAL",
      "about": "White blood cells are part of your immune system. They help your body fight infections.",
      "meaning": "This result is within the reference range printed on your report."
    },
    {
      "code": "PLT",
      "displayName": "Platelet Count",
      "flag": "HIGH",
      "about": "Platelets are small cell pieces that help your blood clot and stop bleeding.",
      "meaning": "A high platelet count is often related to an infection, inflammation, low iron, or recent blood loss. Less often, it can be related to other conditions. Your doctor can tell you what it means for you."
    }
  ],
  "abnormalFindings": [
    {
      "biomarkerCode": "HGB",
      "displayName": "Hemoglobin",
      "flag": "LOW",
      "message": "A low hemoglobin can be related to anemia, which has many possible causes, such as low iron or vitamin B12, blood loss, or some long-term conditions. Your doctor can tell you what it means for you."
    },
    {
      "biomarkerCode": "PLT",
      "displayName": "Platelet Count",
      "flag": "HIGH",
      "message": "A high platelet count is often related to an infection, inflammation, low iron, or recent blood loss. Less often, it can be related to other conditions. Your doctor can tell you what it means for you."
    }
  ],
  "recommendedFollowUp": "Some results are outside their reference ranges. A single result outside the range does not always mean a health problem. Consider discussing these results with your doctor.",
  "sourceAttribution": "Source: MedlinePlus, National Library of Medicine.",
  "knowledgeVersion": "RC_INSIGHTS_V1",
  "generatedAt": "2026-10-17T12:30:00Z",
  "updatedAt": "2026-10-17T12:30:00Z"
}
```

---

# Example (Arabic) - No Abnormal Findings

```json
{
  "insightId": "insight_rep_222222",
  "reportId": "rep_222222",
  "language": "ar",
  "summary": "في هذا التقرير 3 نتائج، وجميعها ضمن النطاق المرجعي.",
  "biomarkerExplanations": [
    {
      "code": "HGB",
      "displayName": "Hemoglobin",
      "flag": "NORMAL",
      "about": "الهيموجلوبين بروتين داخل خلايا الدم الحمراء، ينقل الأكسجين من الرئتين إلى باقي أجزاء الجسم.",
      "meaning": "هذه النتيجة ضمن النطاق المرجعي المذكور في تقريرك."
    },
    {
      "code": "WBC",
      "displayName": "White Blood Cell Count",
      "flag": "NORMAL",
      "about": "خلايا الدم البيضاء جزء من جهاز المناعة، وتساعد الجسم على مقاومة العدوى.",
      "meaning": "هذه النتيجة ضمن النطاق المرجعي المذكور في تقريرك."
    },
    {
      "code": "PLT",
      "displayName": "Platelet Count",
      "flag": "NORMAL",
      "about": "الصفائح الدموية أجزاء خلوية صغيرة تساعد الدم على التجلط وإيقاف النزيف.",
      "meaning": "هذه النتيجة ضمن النطاق المرجعي المذكور في تقريرك."
    }
  ],
  "abnormalFindings": [],
  "recommendedFollowUp": null,
  "sourceAttribution": "المصدر: MedlinePlus، المكتبة الوطنية الطبية الأمريكية.",
  "knowledgeVersion": "RC_INSIGHTS_V1",
  "generatedAt": "2026-10-17T12:30:00Z",
  "updatedAt": "2026-10-17T12:30:00Z"
}
```

The wrapped API response examples are in `shared/api-contracts/report-insights.md`.

---

# Notes

- Flutter must not generate this DTO locally.
- Backend builds this DTO on each read from a `COMPLETED` Medical Report and the knowledge base; nothing is stored.
- Only measured biomarkers (value present) appear. Biomarkers with `value = null` are skipped.
- Only biomarkers whose Medical Report flag is `LOW` or `HIGH` may appear in `abnormalFindings`.
- Normal, null, or unclassified values must not be shown as abnormal.
- Texts never restate values; Flutter shows the value and range from the Medical Report.
- Show `sourceAttribution` once, below the explanations.
- Report Insights must not recalculate values, references, or flags.
- This DTO must not expose raw extracted text or Firebase Storage paths.
- This DTO must not diagnose disease or prescribe treatment.
- This DTO is informational and non-diagnostic.
