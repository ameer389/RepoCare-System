# Report Insights API Contract

## Implementation status

Report Insights V1 contract approved on 2026-10-17. The read endpoint exists; the V1 compute-on-read behavior described here is being implemented in the backend. Until it ships, the endpoint still returns the legacy shape (see Transitional riskLevel note).

## Overview

The Report Insights module provides backend-built, non-diagnostic explanations for completed medical reports.

A report insight is computed on read: each request builds it from the stored Medical Report and a reviewed, bilingual knowledge base in the backend. No AI provider is called and no insight is stored.

Report Insights V1 is backend-owned. The AI team does not generate insights; AI Chat may use the computed texts as chat context only.

Flutter reads report insights through backend APIs only.

Flutter must never create report insights directly.

Report insights are informational only.

They do not diagnose diseases, prescribe treatment, replace healthcare professionals, or provide emergency medical decisions.

Domain rules:

```text
shared/domain/report-insights.md
```

---

# Authentication

Every Report Insights endpoint requires authentication.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

The Spring Boot backend validates the Firebase ID Token using Firebase Admin SDK before executing any business logic.

Users may only access insights related to their own medical reports.

---

# Base Path

All endpoints in this contract use:

```text
/api/v1
```

---

# Report Insight Rules

The following rules apply to Report Insights:

- Every report insight belongs to exactly one authenticated user and references one medical report.
- Users may only access insights related to their own reports.
- Report insights are built by backend services only, on each read. There is no generation step and no stored insight.
- Only `COMPLETED` Medical Reports are eligible.
- Medical Reports remains the structured medical truth; Report Insights must not recalculate values, references, or flags, or create new medical facts.
- Only measured biomarkers (value present) are included, in the report display order (panel order, then `order`).
- `abnormalFindings` contains only measured biomarkers whose Medical Report flag is `LOW` or `HIGH`.
- Texts never restate values; Flutter shows values and ranges from the Medical Report.
- Report insights must not expose raw extracted text or Firebase Storage paths.
- Report insights do not include a risk level. Attention priority belongs to Health Alerts.
- Report insights are informational and non-diagnostic.

---

# Language

The response language is chosen from the `Accept-Language` request header:

| Header | Language |
|--------|----------|
| Highest-priority entry has primary language `ar` (e.g. `ar`, `ar-SA`, `ar;q=0.9, en;q=0.8`) | Arabic (`ar`) |
| Anything else, `*`, missing, or invalid | English (`en`) |

The chosen language is returned in `language`. All user-facing texts in one response use that language. `displayName` stays the English catalog name in V1.

---

# Endpoint

## GET /api/v1/reports/{reportId}/insight

### Purpose

Returns the insight for a specific `COMPLETED` medical report owned by the authenticated user, built at request time.

This endpoint is used by the report details screen, the report result screen, and AI context preparation.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Request Headers

| Header | Required | Description |
|--------|----------|-------------|
| Authorization | Yes | `Bearer <Firebase ID Token>` |
| Accept-Language | No | `ar` for Arabic; anything else or missing gives English. |

---

### Path Parameters

| Parameter | Required | Description |
|----------|----------|-------------|
| reportId | Yes | Medical report identifier. |

---

### Success Response (English)

Request header: `Accept-Language: en`

Status Code:

```text
200 OK
```

Response:

```json
{
  "success": true,
  "message": "Report insight retrieved successfully.",
  "data": {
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
  },
  "errors": null,
  "timestamp": "2026-10-17T12:30:00Z"
}
```

---

### Success Response (Arabic, no abnormal findings)

Request header: `Accept-Language: ar-SA`

Status Code:

```text
200 OK
```

Response:

```json
{
  "success": true,
  "message": "Report insight retrieved successfully.",
  "data": {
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
  },
  "errors": null,
  "timestamp": "2026-10-17T12:30:00Z"
}
```

The envelope `message` stays in English, like every other RepoCare endpoint.

DTO References:

```text
shared/dto-specs/Report-Insights/ReportInsightResponse.md
shared/dto-specs/Report-Insights/BiomarkerExplanationResponse.md
shared/dto-specs/Report-Insights/AbnormalFindingResponse.md
```

---

### Not Available Case

If the report exists and belongs to the user but its status is not `COMPLETED` (`PROCESSING`, `UNSUPPORTED`, or `FAILED`), the backend returns:

Status Code:

```text
404 Not Found
```

Response:

```json
{
  "success": false,
  "message": "Report insight is not available for this report.",
  "data": null,
  "errors": null,
  "timestamp": "2026-10-17T12:30:00Z"
}
```

---

### Report Not Found Case

If the report does not exist or belongs to another user, the backend returns:

Status Code:

```text
404 Not Found
```

Response:

```json
{
  "success": false,
  "message": "Medical report not found.",
  "data": null,
  "errors": null,
  "timestamp": "2026-10-17T12:30:00Z"
}
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 404 | Medical report not found. |
| 404 | Report insight is not available for this report. |
| 500 | Unexpected server error. |

---

# Transitional riskLevel note

`riskLevel` is not part of the V1 response. Until the V1 implementation ships, the current backend still returns the legacy stored shape, which includes `riskLevel`. The backend removes it in the Report Insights V1 implementation (Phase 3), and Flutter (Abdulmalik) removes the risk badge in the same release. Attention priority belongs to Health Alerts.

---

# Standard Response Structure

All Report Insights endpoints follow the standard RepoCare API response format.

Successful Response:

```json
{
  "success": true,
  "message": "Operation completed successfully.",
  "data": {},
  "errors": null,
  "timestamp": "2026-10-17T12:30:00Z"
}
```

Error Response:

```json
{
  "success": false,
  "message": "Report insight is not available for this report.",
  "data": null,
  "errors": null,
  "timestamp": "2026-10-17T12:30:00Z"
}
```

---

# Security Rules

The backend enforces the following rules:

- Every request requires a valid Firebase ID Token.
- Users may only access insights related to their own reports.
- Report ownership is enforced by the backend.
- Flutter must never create or update report insights directly.
- Raw extracted text must not be exposed through this endpoint.
- Firebase Storage paths must not be exposed through this endpoint.
- The backend must not log biomarker values, report text, or insight texts.

---

# Update Behavior

There is no generation or update step. Each read reflects the current Medical Report:

- When a report becomes `COMPLETED`, its insight is available on the next read.
- When a report is retried and reprocessed, the next read uses the new biomarkers.
- When the knowledge base changes (new `knowledgeVersion`), the next read uses the new texts.

The legacy `reportInsights` Firestore collection is not written or read in V1. Deleting a report still removes any legacy insight documents for it.

Report Insight does not own Health Summary calculation or Health Alert generation, and it never changes Medical Reports truth.

---

# Related DTO Specifications

```text
shared/dto-specs/Report-Insights/ReportInsightResponse.md
shared/dto-specs/Report-Insights/BiomarkerExplanationResponse.md
shared/dto-specs/Report-Insights/AbnormalFindingResponse.md
```

---

# Related Documents

```text
shared/domain/report-insights.md
docs/REPORT_INSIGHTS_V1_DESIGN.md
docs/REPORT_INSIGHTS_CONTENT.md
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/domain/medical-reports.md
shared/api-contracts/medical-reports.md
shared/api-contracts/ai-chat.md
shared/domain/ai-chat.md
```

---

# Future Endpoints

The following endpoint may be introduced in a future release:

```text
GET /api/v1/report-insights/recent
```

It is not required in the current prototype.
