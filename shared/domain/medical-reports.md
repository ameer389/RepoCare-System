# Medical Reports Domain Design

---

# Document Information

## Purpose

This document defines the domain design of the Medical Reports feature in RepoCare.

It serves as the single source of truth for business rules, report lifecycle, report components, processing workflow, storage strategy, and relationships with other system components before implementation.

This document does not define API endpoints, DTO response shapes, controller logic, Flutter UI logic, or implementation-level code.

---

## Scope

This document covers:

- Supported medical report types
- Medical report lifecycle
- Report components
- Biomarker model
- Processing workflow
- Storage strategy
- Business rules
- Relationships with other system components
- Feature boundaries

---

## Dependencies

The Medical Reports feature depends on:

- Firebase Authentication
- Firebase Storage
- Cloud Firestore
- Google Vision OCR
- Spring Boot backend processing pipeline
- Backend validation services
- Backend biomarker extraction services

The AI module may consume processed report data through RAG retrieval, but it is not part of the medical report processing pipeline.

Flutter is only a client that uploads reports through backend APIs and displays returned DTOs.

Flutter must not process reports, extract biomarkers, access Firestore directly, or access Firebase Storage directly.

---

## Related Documents

```text
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/api-contracts/medical-reports.md
shared/dto-specs/Medical-Reports/
```

---

# Overview

Medical Reports is one of the core features of RepoCare.

It enables users to upload supported laboratory reports in PDF or image format, extract medical text using Google Vision OCR, convert the extracted text into structured biomarkers, and store the results securely for visualization, trend tracking, health summaries, and AI retrieval.

The feature transforms unstructured laboratory reports into standardized medical data that can be used by other RepoCare modules.

Medical report processing is performed asynchronously by the Spring Boot backend to keep the Flutter application responsive.

Users upload a report and receive an initial `PROCESSING` status while the backend continues OCR extraction, normalization, validation, biomarker extraction, and storage independently.

RepoCare currently supports five laboratory report types:

- CBC
- LFT
- KFT
- Lipid Profile
- Blood Glucose

Any uploaded document that does not match one of the supported report types or does not match the selected report type is marked as `UNSUPPORTED`.

Once processing completes successfully, extracted biomarkers become available to:

- Report visualization
- Report history
- Health summary generation
- Historical comparison
- AI RAG retrieval
- Non-diagnostic insights

Medical Reports does not provide diagnosis, treatment decisions, emergency alerts, or clinical-grade interpretation.

---

# Feature Boundaries

## Medical Reports Owns

The Medical Reports feature owns:

- Report upload lifecycle
- Original report storage
- OCR execution
- OCR output cleaning
- Report type validation
- Biomarker extraction
- Biomarker normalization
- Biomarker validation
- Report status management
- Structured report data storage
- Report retrieval
- Report deletion
- Retry processing

---

## Medical Reports Does Not Own

The Medical Reports feature does not own:

- Flutter UI rendering
- Firebase Authentication user registration
- AI chat response generation
- Meal image analysis
- Sensor data ingestion
- Reminder generation
- Final health score calculation
- Emergency medical decision-making
- Medical diagnosis

---

# Supported Report Types

RepoCare currently supports a predefined set of laboratory report types.

The supported report types are intentionally limited to ensure reliable OCR extraction, standardized biomarker mapping, and consistent data visualization.

| Report Type | Description |
|-------------|-------------|
| CBC | Complete Blood Count |
| LFT | Liver Function Test |
| KFT | Kidney Function Test |
| Lipid Profile | Lipid Profile Test |
| Blood Glucose | Blood Glucose Test |

Only reports that belong to one of these supported types can be processed.

During upload, the user must select the report type before submitting the report.

After OCR processing, the backend validates that the uploaded document matches the selected report type.

If the uploaded report does not belong to the selected type or is not supported by RepoCare, processing stops and the report is marked as `UNSUPPORTED`.

---

# Standardized Report Schema

Each supported report type has a predefined biomarker schema maintained by the backend.

Different laboratories may use different layouts, labels, abbreviations, and units for the same laboratory test.

To maintain a consistent structure across the system, RepoCare follows predefined schemas for supported report types.

If a biomarker defined in the schema is not found in the uploaded report, its value is stored as `null` instead of being omitted.

This guarantees a consistent data model for:

- Flutter display
- Backend services
- Historical comparison
- Health summary generation
- AI retrieval
- Future report reprocessing

---

# Biomarker Model

A biomarker represents one extracted medical indicator from a laboratory report.

Examples:

- Hemoglobin
- White Blood Cells
- Platelets
- ALT
- AST
- Creatinine
- Total Cholesterol
- LDL
- HDL
- Glucose

Each biomarker contains standardized information.

## Biomarker Fields

| Field | Description |
|------|-------------|
| code | Standard biomarker code. |
| displayName | User-facing biomarker name. |
| value | Extracted numeric value. |
| unit | Standardized measurement unit. |
| referenceMin | Minimum reference value. |
| referenceMax | Maximum reference value. |
| flag | LOW, NORMAL, or HIGH. |
| order | Display order inside the report type. |

---

## Biomarker Flag Values

| Flag | Description |
|------|-------------|
| LOW | Value is below the reference range. |
| NORMAL | Value is within the reference range. |
| HIGH | Value is above the reference range. |

The flag is informational only.

It does not represent a diagnosis.

---

## Missing Biomarkers

If a predefined biomarker is not found in the uploaded report:

- The biomarker remains in the structured result.
- Its value is stored as `null`.
- Its flag is stored as `null`.
- Its unit and reference range may still be included if defined by the backend schema.

This prevents inconsistent report structures across different laboratories.

---

# Report Lifecycle

A medical report progresses through a predefined lifecycle from upload until it becomes available for display and system consumption.

The lifecycle hides internal processing details from Flutter and exposes only stable user-facing states through the API.

---

## Report States

| State | Description |
|--------|-------------|
| UPLOADING | The report file is being uploaded to Firebase Storage. |
| PROCESSING | The report has been uploaded successfully and is being processed asynchronously by the backend. |
| COMPLETED | The report has been processed successfully and extracted biomarkers are available. |
| FAILED | An unexpected error occurred during processing. The user may retry or delete the report. |
| UNSUPPORTED | The uploaded document is unsupported or does not match the selected report type. |
| DELETED | The report has been permanently removed by the user. |

---

## API-Visible States

Flutter should only receive these states from the API:

| State | Description |
|--------|-------------|
| PROCESSING | Report is still being processed. |
| COMPLETED | Report is processed and ready. |
| FAILED | Processing failed and retry may be available. |
| UNSUPPORTED | Report cannot be processed by RepoCare. |

Internal states such as `UPLOADING` and `DELETED` are not returned by the API.

`DELETED` is not returned because reports are hard deleted.

---

## Lifecycle Flow

```text
UPLOADING
    │
    ▼
PROCESSING
    │
    ├──────────────► COMPLETED
    │
    ├──────────────► FAILED
    │
    └──────────────► UNSUPPORTED

FAILED
    │
    ├──────────────► PROCESSING  (retry)
    └──────────────► DELETED

COMPLETED
    │
    └──────────────► DELETED

UNSUPPORTED
    │
    └──────────────► DELETED
```

Reports in the `FAILED` state can be retried or deleted.

Reports in the `UNSUPPORTED` state cannot be processed further and must be replaced with a supported report.

Completed reports become available for visualization, historical comparison, health summary generation, and AI retrieval.

---

# Report Components

A medical report consists of the original uploaded document together with processed medical information and metadata.

Each report represents one laboratory examination uploaded by one authenticated user.

---

## Original Report

The original report is the file uploaded by the user.

Supported formats:

- PDF
- JPG
- JPEG
- PNG

The original file is stored in Firebase Storage by the backend.

The original file is retained unless the user deletes the report.

Purpose of retaining the original report:

- Allow user viewing
- Support future reprocessing
- Support debugging
- Preserve historical reference
- Improve future extraction logic

---

## Raw OCR Text

Google Vision OCR extracts raw text from the uploaded report.

Raw OCR text is stored for backend use only.

It is preserved for:

- Debugging
- Extraction refinement
- Reprocessing
- Traceability
- Future OCR improvement
- AI retrieval preparation through processed context

Raw OCR text must not be exposed directly to Flutter.

Raw OCR text must not be treated as the final structured medical result.

---

## Extracted Biomarkers

After OCR processing and normalization, the backend extracts structured biomarkers from the report.

Each extracted biomarker is mapped to the predefined schema for the selected report type.

Extracted biomarkers are validated before storage.

Invalid values may cause the report to enter the `FAILED` state.

---

## Report Metadata

Each report contains metadata that describes the uploaded file and its processing status.

Metadata may include:

- User UID
- Report ID
- Report name
- Report type
- Report date
- Processing status
- Upload timestamp
- Processing timestamp
- File name
- Storage path
- Extraction version
- Created timestamp
- Updated timestamp

Storage paths and internal metadata must not be exposed through public API DTOs.

---

# Storage Strategy

Medical Reports stores both the original uploaded document and the processed structured data.

The storage strategy is designed to reduce Firestore reads, simplify retrieval, and support future reprocessing.

---

## Firebase Storage

The original uploaded report is stored in Firebase Storage.

Storage path:

```text
users/{uid}/reports/{reportId}/original
```

Rules:

- Flutter does not upload directly to Firebase Storage.
- Spring Boot backend uploads the file.
- Backend validates ownership before returning file access.
- Public API responses must not expose raw storage paths.

---

## Firestore

Report metadata, OCR output, and extracted biomarkers are stored in the `medicalReports` collection.

Each document represents one report.

All biomarkers are embedded inside the report document.

Firestore subcollections are intentionally not used for biomarkers.

This strategy provides:

- Fewer Firestore reads
- Faster report loading
- Lower operational cost
- Simpler backend implementation
- Simpler Flutter display logic
- Consistent report representation

Since supported laboratory reports contain a limited number of biomarkers, embedding biomarkers remains suitable for the prototype scope.

---

## Raw OCR Storage

Raw OCR text is stored with the report document.

It is backend-only data.

It supports future extraction improvements and reprocessing.

Raw OCR text must not be returned in client-facing DTOs.

---

# Processing Pipeline

Medical report processing is performed asynchronously after the report has been uploaded successfully.

The processing workflow is executed entirely by the Spring Boot backend.

Flutter does not participate in OCR, parsing, validation, normalization, or biomarker extraction.

---

## Processing Flow

```text
User Uploads Report
        │
        ▼
Backend Validates Request
        │
        ▼
Store Original Report in Firebase Storage
        │
        ▼
Create medicalReports Document
        │
        ▼
Set Status to PROCESSING
        │
        ▼
Run Google Vision OCR
        │
        ▼
Normalize OCR Output
        │
        ▼
Validate Report Type
        │
        ▼
Extract Biomarkers
        │
        ▼
Normalize Biomarker Units
        │
        ▼
Validate Biomarker Values
        │
        ▼
Store Structured Data
        │
        ▼
Update Status to COMPLETED
```

---

## Failure Flow

```text
Processing Error
        │
        ▼
Update Status to FAILED
        │
        ▼
Allow Retry or Delete
```

---

## Unsupported Flow

```text
Report Type Mismatch or Unsupported Report
        │
        ▼
Update Status to UNSUPPORTED
        │
        ▼
Allow Delete
```

---

# Pipeline Stages

## 1. Upload Validation

The backend validates:

- Authentication
- File existence
- File type
- File size
- Selected report type
- Report date
- User ownership context

Invalid upload requests are rejected before a report is created.

---

## 2. Store Original Report

The uploaded file is stored in Firebase Storage.

A corresponding report document is created in Firestore.

The report status becomes `PROCESSING`.

---

## 3. OCR Extraction

Google Vision OCR extracts text from the uploaded report.

OCR output is stored for backend use.

If OCR fails unexpectedly, the report status becomes `FAILED`.

---

## 4. OCR Output Normalization

The backend cleans and normalizes OCR output to improve extraction accuracy.

Normalization may include:

- Removing unnecessary whitespace
- Standardizing line breaks
- Handling OCR noise
- Normalizing symbols
- Preparing text for parser strategies

---

## 5. Report Type Validation

The backend validates that the uploaded report matches the selected report type.

If the report type does not match, the report status becomes `UNSUPPORTED`.

---

## 6. Biomarker Extraction

The backend extracts biomarkers based on the selected report type.

Extraction should use report-specific parser strategies instead of one giant parser.

Examples:

- CBC parser
- LFT parser
- KFT parser
- Lipid Profile parser
- Blood Glucose parser

---

## 7. Unit Normalization

Extracted values and units are normalized into canonical backend-supported units where needed.

This ensures consistent comparison and visualization.

---

## 8. Biomarker Validation

Extracted biomarker values are validated to detect OCR or parsing errors.

Validation is intended to detect corrupted extraction results, not to diagnose the user.

Examples of invalid extraction results:

- Missing required numeric value where extraction claims success
- Invalid measurement unit
- Impossible numeric value
- Corrupted OCR output
- Unparseable reference range

Reports that fail validation are marked as `FAILED` and may be retried or deleted by the user.

---

## 9. Structured Data Storage

Validated biomarkers are stored inside the report document.

The report status becomes `COMPLETED`.

The report can then be consumed by:

- Report details screen
- Reports history screen
- Health summary
- AI retrieval
- Trends
- Report insights

---

# Retry Processing

Retry processing allows the backend to process a failed report again without requiring a new upload.

Retry is allowed only for reports in the `FAILED` state.

Retry is not allowed for:

- PROCESSING
- COMPLETED
- UNSUPPORTED

Retry reuses the original uploaded file stored in Firebase Storage.

Retry does not create a new report document.

The existing report document is updated after processing finishes.

---

# Deletion

Users may delete reports regardless of current status.

Deletion applies to:

- PROCESSING
- COMPLETED
- FAILED
- UNSUPPORTED

Deleting a report permanently removes:

- Original uploaded file
- Report metadata
- Extracted biomarkers
- Raw OCR output
- Related report insights

Deleted reports cannot be restored.

Deleted reports are not returned by the API.

---

# Business Rules

## Upload Rules

- A user must be authenticated to upload a report.
- One uploaded file represents one laboratory report.
- Multiple files cannot be uploaded as one report.
- Users must select the report type before uploading.
- Users must provide a valid report date.
- Future report dates are not allowed.
- Supported formats are PDF, JPG, JPEG, and PNG.
- Upload size must be limited by backend validation.

---

## Ownership Rules

- Every report belongs to exactly one Firebase UID.
- Users may only access their own reports.
- Backend enforces ownership checks on every report endpoint.
- Flutter must not enforce ownership as the source of truth.

---

## Processing Rules

- Processing is asynchronous.
- Flutter receives `PROCESSING` after upload.
- Flutter may poll the report details or list endpoint to check status.
- Users cannot edit reports after upload.
- Failed reports may be retried.
- Unsupported reports may only be deleted.
- Completed reports may be viewed or deleted.

---

## Biomarker Rules

- Every supported report type follows a predefined biomarker schema.
- Missing biomarkers are stored with null values.
- Extracted values must be validated before storage.
- Units should be normalized when needed.
- Biomarker flags are informational only.
- Biomarker flags do not represent diagnosis.

---

## Data Preservation Rules

- Original uploaded files are preserved unless deleted.
- Raw OCR output is preserved for backend improvements.
- Extracted biomarkers are preserved for historical comparison.
- Public APIs must not expose raw OCR output.
- Public APIs must not expose Firebase Storage paths.
- Public APIs must not expose Firestore document structures.

---

## Safety Rules

- Medical report analysis is informational only.
- The system must not diagnose diseases.
- The system must not prescribe treatment.
- The system must not replace healthcare professionals.
- The system should encourage professional consultation when necessary.
- Abnormal biomarker flags must be presented as non-diagnostic indicators.

---

# Relationships With Other Components

Medical Reports serves as one of the primary health data sources within RepoCare.

| Component | Relationship |
|------------|-------------|
| Firebase Authentication | Provides authenticated user identity. |
| Firebase Storage | Stores original uploaded report files. |
| Cloud Firestore | Stores report metadata, OCR output, and structured biomarkers. |
| Google Vision OCR | Extracts text from uploaded reports. |
| Health Summary | Consumes completed report biomarkers to update dashboard summaries. |
| Report Insights | Uses completed biomarkers to generate non-diagnostic report summaries. |
| AI Module | Retrieves processed report context through RAG retrieval. |
| Flutter App | Uploads reports and displays DTOs returned by backend APIs. |
| Trends Module | Uses historical biomarkers to show changes over time. |

Medical Reports does not directly invoke AI chat responses.

The AI module retrieves processed data when needed through retrieval boundaries.

---

# Relationship With RAG

Processed medical report data may become part of the RAG context used by the AI module.

Allowed RAG context:

- Report type
- Report date
- Extracted biomarkers
- Biomarker flags
- Report-level summaries
- Relevant health profile context
- Related sensor summaries

Not allowed as direct AI input:

- Raw Firestore documents
- Raw Firebase Storage paths
- Unfiltered raw OCR text
- Internal processing metadata
- Credentials or user secrets

AI responses based on report data must remain non-diagnostic.

---

# Future Extensions

The Medical Reports domain is designed to support future enhancements without changing the core architecture.

Potential future extensions include:

- Additional laboratory report types
- Improved OCR processing
- Automatic report type detection
- Reprocessing using newer extraction versions
- Laboratory-specific extraction templates
- Multi-language laboratory reports
- Advanced historical comparison
- Physician-ready report exports
- Better confidence scoring
- Report-level insight generation
- OpenAPI-generated contracts