# Medical Reports API Contract

## Overview

The Medical Reports module allows authenticated users to upload, manage, retrieve, view, delete, and retry laboratory report processing.

Medical reports are processed asynchronously by the Spring Boot backend using the locked Medical Reports v1 pipeline.

Each uploaded physical file is stored in Firebase Storage unless the user deletes it. One uploaded physical file remains one `MedicalReport`, even when more than one supported panel is detected.

Processed biomarkers, internal raw extraction data, processing status, and report metadata are stored in Cloud Firestore inside the `medicalReports` collection.

The backend is responsible for:

- Upload validation
- Authentication verification
- Authorization
- Firebase Storage access
- Firestore access
- Native PDF text extraction
- OCR provider execution through an abstracted provider boundary
- Text and layout normalization
- Contextual panel detection
- Report-specific parsing
- Canonical biomarker mapping
- Candidate validation and conflict resolution
- Schema completion for backend-detected panels only
- Unit normalization
- Reference range resolution and validation
- Comparator-aware biomarker flag calculation
- Structured data storage
- Report retrieval
- Report deletion
- Retry processing

The Flutter application only uploads reports through backend APIs and displays returned DTOs.

Flutter must never access Firestore or Firebase Storage directly.

---

# Authentication

Every Medical Reports endpoint requires authentication.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

The Spring Boot backend validates the Firebase ID Token using Firebase Admin SDK before executing any business logic.

Users may only access reports that belong to their own Firebase UID.

---

# Base Path

All endpoints in this contract use:

```text
/api/v1
```

---

# Medical Reports Rules

The following rules apply to every Medical Reports endpoint:

- Every report belongs to exactly one authenticated user.
- Users may only access their own reports.
- Supported report formats are PDF and image files.
- One uploaded physical file represents one `MedicalReport`.
- Users must select the expected or primary report type before uploading.
- The public upload request field remains `reportType`.
- `reportType` means the user-selected expectation, not the final detected truth.
- Backend detection is the source of truth for processed report contents.
- Report processing is asynchronous.
- Reports cannot be modified after upload.
- Original report files remain stored in Firebase Storage unless deleted.
- Biomarkers are embedded as one flat array inside the `medicalReports` document.
- Firestore document structures are never exposed directly to Flutter.
- Firebase Storage paths are never exposed directly to Flutter.
- Raw extracted text is never exposed directly to Flutter.
- All communication uses backend DTOs.
- Medical report results are informational and non-diagnostic.

---

# Report Type Values

Allowed upload `reportType` expectation values:

- CBC
- LFT
- KFT
- LIPID_PROFILE
- BLOOD_GLUCOSE
- MIXED

`MIXED` means the user expects the file may contain multiple supported panels. It is not a detected medical panel.

Processed reports expose `detectedReportTypes[]` based on backend-confirmed supported panels. Allowed detected values are only:

- CBC
- LFT
- KFT
- LIPID_PROFILE
- BLOOD_GLUCOSE

`MIXED` must never appear inside `detectedReportTypes[]`.

---

# Report Status Values

Medical reports may have one of the following API-visible statuses:

| Status | Description |
|----------|-------------|
| PROCESSING | Report has been uploaded and is currently being processed asynchronously. |
| COMPLETED | The processing pipeline produced safe supported structured medical data and persisted it successfully. Partial supported panels and individual null biomarkers may still be completed. |
| FAILED | A technical, processing, persistence, or readability failure prevented reliable processing or classification. The user may retry or delete the report. |
| UNSUPPORTED | The document was readable and processable, but no supported v1 panel could be identified with sufficient evidence. |

Mismatch between the user-selected `reportType` and backend-detected panels is not a lifecycle status. Do not add public statuses such as `MISMATCH`, `QUEUED`, or `RETRYING`.

Internal lifecycle states such as `UPLOADING` and `DELETED` are not returned by the API.

Deleted reports are permanently removed and therefore are not returned by the API.

---

# Status Semantics

## COMPLETED

`COMPLETED` means the processing pipeline produced safe supported structured medical data and persisted it successfully.

A partial supported panel may still be `COMPLETED`. Individual biomarkers that cannot be extracted safely may remain `null` without failing the entire report.

Report Insights and AI context read the completed report on demand (Report Insights is computed on read, with no generation step). A failure in Report Insights or AI must never change the `MedicalReport` from `COMPLETED` to `FAILED`.

## UNSUPPORTED

`UNSUPPORTED` means the document was readable and processable, but no supported v1 panel could be identified with sufficient evidence.

Examples:

- Urinalysis only
- Thyroid report only
- Vitamin report only
- Readable laboratory content with insufficient evidence for any supported v1 panel

Poor readability must not be classified as `UNSUPPORTED` when the system cannot determine what the document actually contains.

## FAILED

`FAILED` means a technical, processing, persistence, or readability failure prevented reliable processing or classification.

Examples:

- OCR provider timeout or outage
- Storage read failure
- PDF decode failure after report creation
- Unexpected processing exception
- Persistence failure
- Image or document too unreadable to obtain usable text
- PDF with more than 20 pages, or extraction over its time limit (60 seconds native PDF extraction, 120 seconds per OCR request)

Retry remains allowed only for `FAILED` in v1.

---

# Type Mismatch Behavior

The user-selected `reportType` is an expectation only. It must never create detection evidence and must never cause schema completion for a panel that was not actually detected.

Behavior:

| Scenario | Result |
|----------|--------|
| Selected type is present in `detectedReportTypes[]` | `COMPLETED` |
| Selected type is absent but another supported panel is detected | `COMPLETED`; mismatch may be derived for UI or business messaging |
| Selected `MIXED` and one supported panel is detected | `COMPLETED` |
| Selected `MIXED` and multiple supported panels are detected | `COMPLETED` |

Mismatch is not persisted as a lifecycle status and does not make an otherwise supported report `UNSUPPORTED`.

---

# Endpoints

## POST /api/v1/reports

### Purpose

Uploads a new medical report and starts asynchronous processing.

The uploaded report is immediately stored in Firebase Storage and represented by one `MedicalReport`.

After upload completes successfully, the backend dispatches bounded asynchronous processing independently.

This endpoint does not wait for processing completion.

If processing cannot be started because the processing queue is full, the upload is rolled back (no `MedicalReport`, no stored file, no Health Alert) and the endpoint returns `503` with `Retry-After`.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Request

Content Type:

```text
multipart/form-data
```

Fields:

| Field | Type | Required | Description |
|---------|------|----------|-------------|
| file | File | Yes | Original laboratory report file. |
| reportType | String | Yes | User-selected expected or primary report type. |
| reportName | String | No | User-facing report display name. |
| reportDate | LocalDate | Yes | Date when the laboratory report was issued. |

DTO Reference:

```text
shared/dto-specs/Medical-Reports/UploadMedicalReportRequest.md
```

---

### Success Response

Status Code:

```text
201 Created
```

Response:

```json
{
  "success": true,
  "message": "Medical report uploaded successfully.",
  "data": {
    "reportId": "rep_123456",
    "status": "PROCESSING"
  },
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

---

### Validation Rules

The backend validates:

- User authentication.
- Uploaded file exists.
- Supported file type: the extension, the `Content-Type`, and the file signature must all agree (`%PDF-` within the first 1,024 bytes for PDF, the PNG signature for PNG, `FF D8 FF` for JPEG). A file whose bytes are not the declared type is rejected as `Unsupported file format.`
- Valid upload `reportType` expectation value.
- Valid report date.
- Future report dates are not allowed.
- Optional `reportName`: not blank when sent, and at most 100 characters after trimming (longer → `422`).
- Maximum upload size.
- Authenticated user identity.

Validation errors prevent report creation.

The page count is not validated at upload. A PDF with more than 20 pages is accepted and its processing ends `FAILED` (see Status Semantics).

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 400 | Invalid request. |
| 400 | Missing uploaded file. |
| 400 | Unsupported file format. |
| 400 | Invalid report type value. |
| 400 | Invalid report date. |
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 400 | Upload body could not be read (malformed multipart request); `errors[0].field = "file"`. |
| 413 | Uploaded file exceeds allowed size. |
| 422 | Report name longer than 100 characters; `errors[0].field = "reportName"`. |
| 503 | Report processing is busy (the processing queue is full). No report is created and no file is kept. The response has a `Retry-After` header in seconds; the client may upload again after that delay. |
| 500 | Unexpected server error. |

---

## GET /api/v1/reports

### Purpose

Returns the authenticated user's uploaded medical reports.

Reports are returned in reverse chronological order by upload date.

This endpoint is intended for the Reports History screen.

Only summary information is returned.

Detailed biomarker information is retrieved using:

```text
GET /api/v1/reports/{reportId}
```

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Query Parameters

No query parameters are required in the current prototype.

Reports are returned as a simple list sorted by `uploadedAt` in descending order.

Pagination is intentionally not used to keep the API simple.

### Success Response

Status Code:

```text
200 OK
```

Response:

```json
{
  "success": true,
  "message": "Medical reports retrieved successfully.",
  "data": {
    "reports": [
      {
        "reportId": "rep_123456",
        "reportName": "Annual CBC",
        "reportType": "CBC",
        "detectedReportTypes": ["CBC"],
        "status": "COMPLETED",
        "reportDate": "2026-06-20",
        "uploadedAt": "2026-06-20T13:25:11Z"
      }
    ]
  },
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

DTO Reference:

```text
shared/dto-specs/Medical-Reports/GetMedicalReportsResponse.md
```

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 500 | Unexpected server error. |

---

## GET /api/v1/reports/{reportId}

### Purpose

Returns the complete details of a single medical report.

This endpoint provides report metadata together with extracted biomarkers.

If the report is still being processed, only available metadata and processing status are returned.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Path Parameters

| Parameter | Required | Description |
|------------|----------|-------------|
| reportId | Yes | Medical report identifier. |

---

### Success Response

Status Code:

```text
200 OK
```

Response:

```json
{
  "success": true,
  "message": "Medical report retrieved successfully.",
  "data": {
    "reportId": "rep_123456",
    "reportName": "Annual CBC",
    "reportType": "CBC",
    "detectedReportTypes": ["CBC"],
    "status": "COMPLETED",
    "reportDate": "2026-06-20",
    "uploadedAt": "2026-06-20T13:25:11Z",
    "processedAt": "2026-06-20T13:26:05Z",
    "biomarkers": [
      {
        "code": "HGB",
        "displayName": "Hemoglobin",
        "panelType": "CBC",
        "value": 14.2,
        "valueComparator": "EQ",
        "unit": "g/dL",
        "referenceMin": 13.0,
        "referenceMax": 17.0,
        "referenceRule": "RANGE",
        "flag": "NORMAL",
        "order": 1
      }
    ]
  },
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

DTO Reference:

```text
shared/dto-specs/Medical-Reports/GetMedicalReportResponse.md
```

---

### Response Notes

The response never exposes:

- Firebase Storage paths
- Raw extracted text
- Internal extraction provenance
- Internal processing metadata
- Firestore document structure
- AI provider details

Only client-facing DTO fields are returned.

`biomarkers` are ordered by panel (`CBC`, `LFT`, `KFT`, `LIPID_PROFILE`, `BLOOD_GLUCOSE`; unknown panel last), then by `order` inside the panel, because `order` restarts in each panel.

Public processed biomarker output includes `valueComparator` so Flutter can distinguish exact values from bounded patient results such as `>60`, `>=60`, `<60`, and `<=60`. Do not add a redundant `displayValue` field.

`valueComparator` is separate from `referenceRule`:

- `valueComparator` describes the patient result.
- `referenceRule` describes the reference interval or reference rule.

Exact numeric results use `valueComparator = EQ`. Bounded results preserve the operator while `value` remains numeric. If `value` is `null`, `valueComparator` is also `null`.

Do not store values such as `>60` as strings.

Flag calculation must be comparator-aware. If `LOW`, `NORMAL`, or `HIGH` cannot be determined with mathematical certainty from the bounded result and final validated reference rule, `flag` must be `null`.

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 403 | Report does not belong to authenticated user. |
| 404 | Medical report not found. |
| 500 | Unexpected server error. |

---

## GET /api/v1/reports/{reportId}/file

### Purpose

Returns the original uploaded medical report file.

The backend validates report ownership before generating secure access to the stored file.

Flutter never accesses Firebase Storage directly.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Path Parameters

| Parameter | Required | Description |
|------------|----------|-------------|
| reportId | Yes | Medical report identifier. |

---

### Success Response

Status Code:

```text
200 OK
```

The backend streams the original uploaded report.

Supported response content types include:

```text
application/pdf
image/jpeg
image/png
```

---

### Response Notes

The original uploaded report remains unchanged after processing.

Downloading or viewing the file does not trigger report processing.

Storage paths are not exposed to Flutter.

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 404 | Medical report not found. |
| 404 | Original report file not found. |
| 500 | Unexpected server error. |

---

## DELETE /api/v1/reports/{reportId}

### Purpose

Deletes a medical report.

Deleting a report permanently removes:

- Original uploaded file
- Report metadata
- Extracted biomarkers
- Internal raw extraction data
- Any legacy `reportInsights` documents for the report (Report Insights V1 stores none)

The operation cannot be undone.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Path Parameters

| Parameter | Required | Description |
|------------|----------|-------------|
| reportId | Yes | Medical report identifier. |

---

### Success Response

Status Code:

```text
200 OK
```

Response:

```json
{
  "success": true,
  "message": "Medical report deleted successfully.",
  "data": null,
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

---

### Business Rules

Reports may be deleted regardless of their current status.

This includes:

- PROCESSING
- COMPLETED
- FAILED
- UNSUPPORTED

Deletion permanently removes the report from the system.

Deleted reports cannot be restored.

Deleted reports are not returned by the API.

Workers must not recreate or overwrite a report that was deleted during processing.

As implemented downstream cleanup, deleting a report removes Health Alerts whose `sourceType` is `MEDICAL_REPORT` and whose `sourceId` matches the deleted `reportId`. Health Alert rules remain owned by `shared/api-contracts/alerts.md`; this does not change Medical Reports lifecycle or endpoint semantics.

A processing attempt that finishes while the report is being deleted leaves no alert behind: the linked alerts are removed again after the report document is deleted, and alert reconciliation removes any alert it just created for a report that no longer exists.

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 404 | Medical report not found. |
| 500 | Unexpected server error. |

---

## POST /api/v1/reports/{reportId}/retry

### Purpose

Retries processing for a medical report that previously failed.

This endpoint allows the backend to execute the report processing pipeline again without requiring the user to upload the report a second time.

The original uploaded report stored in Firebase Storage is reused during retry processing.

---

### Authentication

Required.

Authorization Header:

```text
Authorization: Bearer <Firebase ID Token>
```

---

### Path Parameters

| Parameter | Required | Description |
|------------|----------|-------------|
| reportId | Yes | Medical report identifier. |

---

### Success Response

Status Code:

```text
200 OK
```

Response:

```json
{
  "success": true,
  "message": "Medical report processing restarted successfully.",
  "data": {
    "reportId": "rep_123456",
    "status": "PROCESSING"
  },
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

DTO Reference:

```text
shared/dto-specs/Medical-Reports/RetryMedicalReportResponse.md
```

---

### Business Rules

Retry is allowed only when the report status is:

- FAILED

Retry is not allowed when the report status is:

- PROCESSING
- COMPLETED
- UNSUPPORTED

The backend reuses the original uploaded file stored in Firebase Storage.

A retry does not create a new medical report.

The existing report document is updated after processing completes.

Before the new attempt, the backend now reconciles/removes the stale `REPORT_PROCESSING_FAILED` Health Alert for this report. After processing, only alerts valid for the new final report state remain or are generated. Alert failures must not change the Medical Report processing truth/status; FCM delivery remains a later phase.

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 400 | Report cannot be retried in its current state. |
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 404 | Medical report not found. |
| 503 | Report processing is busy (the processing queue is full). The retry is not started: the report stays `FAILED`, keeps its failure Health Alert, and can be retried again after `Retry-After` seconds. |
| 500 | Unexpected server error. |

---

# Standard Response Structure

All Medical Reports endpoints follow the standard RepoCare API response format.

Successful Response:

```json
{
  "success": true,
  "message": "Operation completed successfully.",
  "data": {},
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

Validation Error:

```json
{
  "success": false,
  "message": "Validation failed.",
  "data": null,
  "errors": [
    {
      "field": "reportType",
      "message": "Unsupported report type."
    }
  ],
  "timestamp": "2026-07-03T17:30:00Z"
}
```

Unexpected Error:

```json
{
  "success": false,
  "message": "Unexpected server error.",
  "data": null,
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

Service Busy Error (upload or retry while the processing queue is full):

```text
HTTP/1.1 503 Service Unavailable
Retry-After: 30
```

```json
{
  "success": false,
  "message": "Report processing is busy. Please try again shortly.",
  "data": null,
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

`Retry-After` is a whole number of seconds, configured on the server (default 30). "Busy" is a response, not a report status: no `QUEUED` status exists.

---

# Standard Status Codes

| Status Code | Description |
|--------------|-------------|
| 200 OK | Request completed successfully. |
| 201 Created | Medical report uploaded successfully. |
| 400 Bad Request | Invalid request or validation failure. |
| 401 Unauthorized | Authentication required. |
| 403 Forbidden | User is not authorized to access the requested report. |
| 404 Not Found | Requested report or file was not found. |
| 413 Payload Too Large | Uploaded report exceeds the maximum allowed file size. |
| 422 Unprocessable Entity | A well-formed upload field breaks a limit (report name longer than 100 characters). |
| 500 Internal Server Error | Unexpected server error. |
| 503 Service Unavailable | Report processing is busy; try again after the `Retry-After` delay. |

---

# Security Rules

The backend enforces the following security rules for every request:

- Every request requires a valid Firebase ID Token.
- Users may only access reports that belong to their own Firebase UID.
- Firebase Storage is never accessed directly by Flutter.
- Firestore is never accessed directly by Flutter.
- Firestore document structures are never exposed through public APIs.
- Firebase Storage paths are never exposed through public APIs.
- Raw extracted text is never exposed through public APIs.
- Authorization is enforced entirely by the backend.
- Business rules are validated before every operation.

---

# Related DTO Specifications

Medical Reports request and response objects are defined separately.

```text
shared/dto-specs/Medical-Reports/UploadMedicalReportRequest.md
shared/dto-specs/Medical-Reports/UploadMedicalReportResponse.md
shared/dto-specs/Medical-Reports/GetMedicalReportsResponse.md
shared/dto-specs/Medical-Reports/GetMedicalReportResponse.md
shared/dto-specs/Medical-Reports/RetryMedicalReportResponse.md
shared/dto-specs/Medical-Reports/BiomarkerResponse.md
```

---

# Related Documents

```text
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/domain/medical-reports.md
```

---

# Future Endpoints

The following endpoints may be introduced in future releases:

- POST /api/v1/reports/{reportId}/reprocess
- GET /api/v1/reports/statistics
- GET /api/v1/reports/types
- POST /api/v1/reports/bulk-upload
