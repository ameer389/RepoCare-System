# Medical Reports API Contract

## Overview

The Medical Reports module allows authenticated users to upload, manage, retrieve, view, delete, and retry laboratory report processing.

Medical reports are processed asynchronously by the Spring Boot backend using the medical report processing pipeline.

Each uploaded report is permanently stored in Firebase Storage unless the user deletes it.

Extracted biomarkers, OCR output, processing status, and report metadata are stored in Cloud Firestore inside the `medicalReports` collection.

The backend is responsible for:

- Upload validation
- Authentication verification
- Authorization
- Firebase Storage access
- Firestore access
- Google Vision OCR execution
- OCR output normalization
- Report type validation
- Biomarker extraction
- Biomarker validation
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
- One uploaded file represents one laboratory report.
- Users must select the report type before uploading.
- Report processing is asynchronous.
- Reports cannot be modified after upload.
- Original report files remain stored in Firebase Storage unless deleted.
- Biomarkers are embedded inside the `medicalReports` document.
- Firestore document structures are never exposed directly to Flutter.
- Firebase Storage paths are never exposed directly to Flutter.
- All communication uses backend DTOs.
- Medical report results are informational and non-diagnostic.

---

# Supported Report Types

Current supported report types:

- CBC
- LFT
- KFT
- Lipid Profile
- Blood Glucose

Uploading unsupported report types results in processing termination and the report entering the `UNSUPPORTED` state.

---

# Report Status Values

Medical reports may have one of the following API-visible statuses:

| Status | Description |
|----------|-------------|
| PROCESSING | Report has been uploaded and is currently being processed. |
| COMPLETED | Report processing completed successfully. |
| FAILED | Processing failed unexpectedly. The user may retry or delete the report. |
| UNSUPPORTED | Uploaded report is unsupported or does not match the selected report type. |

Internal lifecycle states such as `UPLOADING` and `DELETED` are not returned by the API.

Deleted reports are permanently removed and therefore are not returned by the API.

---

# Endpoints

## POST /api/v1/reports

### Purpose

Uploads a new medical report and starts asynchronous processing.

The uploaded report is immediately stored in Firebase Storage.

After upload completes successfully, the backend starts Google Vision OCR extraction and biomarker processing independently.

This endpoint does not wait for processing completion.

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
| reportType | String | Yes | Selected laboratory report type. |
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
- Supported file type.
- Valid report type.
- Valid report date.
- Future report dates are not allowed.
- Maximum upload size.
- Authenticated user identity.

Validation errors prevent report creation.

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 400 | Invalid request. |
| 400 | Missing uploaded file. |
| 400 | Unsupported file format. |
| 400 | Invalid report type. |
| 400 | Invalid report date. |
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 413 | Uploaded file exceeds allowed size. |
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
    "status": "COMPLETED",
    "reportDate": "2026-06-20",
    "uploadedAt": "2026-06-20T13:25:11Z",
    "processedAt": "2026-06-20T13:26:05Z",
    "biomarkers": [
      {
        "displayName": "Hemoglobin",
        "code": "HGB",
        "value": 14.2,
        "unit": "g/dL",
        "referenceMin": 13.0,
        "referenceMax": 17.0,
        "flag": "NORMAL"
      },
      {
        "displayName": "White Blood Cells",
        "code": "WBC",
        "value": 7.1,
        "unit": "10³/uL",
        "referenceMin": 4.0,
        "referenceMax": 10.0,
        "flag": "NORMAL"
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
- Raw OCR output
- Internal processing metadata
- Firestore document structure
- AI provider details

Only client-facing DTO fields are returned.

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
- OCR output
- Related report insights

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

---

### Possible Errors

| Status | Description |
|----------|-------------|
| 400 | Report cannot be retried in its current state. |
| 401 | Authentication required. |
| 403 | Unauthorized access. |
| 404 | Medical report not found. |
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
| 500 Internal Server Error | Unexpected backend error. |

---

# Security Rules

The backend enforces the following security rules for every request:

- Every request requires a valid Firebase ID Token.
- Users may only access reports that belong to their own Firebase UID.
- Firebase Storage is never accessed directly by Flutter.
- Firestore is never accessed directly by Flutter.
- Firestore document structures are never exposed through public APIs.
- Firebase Storage paths are never exposed through public APIs.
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