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
| reportType | String | Yes | User-selected expected or primary report type. |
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
- Must be a supported file type. The extension, the `Content-Type`, and the file signature must agree: `%PDF-` within the first 1,024 bytes (PDF), the 8-byte PNG signature (PNG), `FF D8 FF` (JPG/JPEG). Otherwise `400` with `Unsupported file format.`
- Must not exceed the backend maximum upload size.
- A PDF may have at most 20 pages. This is not checked at upload: a longer PDF is accepted and its processing ends `FAILED`.
- One physical file represents one medical report.
- Multiple files are not allowed in one request.

---

## reportType

The report type selected by the user before upload.

This field remains public as `reportType`, but its v1 meaning is the user-selected expectation or primary report type. It is not the final truth about report contents.

Allowed values:

- CBC
- LFT
- KFT
- LIPID_PROFILE
- BLOOD_GLUCOSE
- MIXED

Rules:

- Required.
- Must match one of the allowed upload expectation values.
- Backend detection is the source of truth for processed report contents.
- `MIXED` means the user expects that the file may contain multiple supported panels.
- `MIXED` must never appear inside processed `detectedReportTypes[]`.
- A selected/detected type mismatch does not by itself make the report `UNSUPPORTED`.

---

## reportName

Optional user-facing display name.

Rules:

- Optional.
- If provided, it must not be empty (`400`).
- If provided, it is trimmed and must be at most 100 characters (`422`, `errors[0].field = "reportName"`, message `Report name must be at most 100 characters.`).
- If not provided, the backend may generate a display name using the selected report type and report date.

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
- Future dates are not allowed (Asia/Riyadh calendar date).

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
- Upload `reportType` expectation value.
- Report date.
- Optional report name.

Invalid requests are rejected before a report is created.

---

# Example

```text
file = chemistry_report.pdf
reportType = MIXED
reportName = Annual Lab Report
reportDate = 2026-06-20
```

---

# Notes

- This request starts asynchronous processing.
- The immediate response returns `PROCESSING`.
- Flutter should not expect extracted biomarkers in the upload response.
- Flutter should call `GET /api/v1/reports/{reportId}` or `GET /api/v1/reports` to check processing status.
- Flutter must not upload the file directly to Firebase Storage.
