# UploadMedicalReportRequest DTO

## Purpose

Represents the request used by Flutter to upload a new medical report.

The request contains the original report file and report metadata.

The report is uploaded as `multipart/form-data`.

The backend validates the request, stores the file in Firebase Storage, creates the report document in Firestore, and starts asynchronous processing.

Flutter must not access Firebase Storage directly.

---

# Used By

```text
POST /api/v1/reports
```

---

# Content Type

```text
multipart/form-data
```

---

# Fields

| Field | Type | Required | Description |
|---------|------|----------|-------------|
| file | MultipartFile | Yes | Original laboratory report in PDF or image format. |
| reportType | String | Yes | Selected laboratory report type. |
| reportName | String | No | User-facing report display name. |
| reportDate | LocalDate | Yes | Date when the laboratory report was issued. |

---

# Field Details

## file

The original laboratory report uploaded by the user.

Allowed formats:

- PDF
- JPG
- JPEG
- PNG

Rules:

- Required.
- Must not be empty.
- Must be a supported file type.
- Must not exceed the backend maximum upload size.
- One file represents one medical report.
- Multiple files are not allowed in one request.

---

## reportType

The report type selected by the user before upload.

Allowed values:

- CBC
- LFT
- KFT
- Lipid Profile
- Blood Glucose

Rules:

- Required.
- Must match one of the supported report types.
- Backend validates that the uploaded document matches the selected report type during processing.
- If the uploaded file does not match the selected type, the report status becomes `UNSUPPORTED`.

---

## reportName

Optional user-facing display name.

Rules:

- Optional.
- If provided, it must not be empty.
- If not provided, the backend may generate a display name using the report type and report date.

Example generated name:

```text
CBC - 2026-06-20
```

---

## reportDate

The date when the laboratory report was issued.

Rules:

- Required.
- Must be a valid date.
- Future dates are not allowed.

Format:

```text
YYYY-MM-DD
```

---

# Validation Rules

The backend validates:

- Firebase ID Token.
- Authenticated user identity.
- File existence.
- File type.
- File size.
- Report type.
- Report date.
- Optional report name.

Invalid requests are rejected before a report is created.

---

# Example

```text
file = cbc_report.pdf
reportType = CBC
reportName = Annual CBC
reportDate = 2026-06-20
```

---

# Notes

- This request starts asynchronous processing.
- The immediate response returns `PROCESSING`.
- Flutter should not expect extracted biomarkers in the upload response.
- Flutter should call `GET /api/v1/reports/{reportId}` or `GET /api/v1/reports` to check processing status.
- Flutter must not upload the file directly to Firebase Storage.