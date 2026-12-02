package com.repocare.backend.glucose.carelink;

import org.springframework.http.HttpStatus;

/**
 * A CareLink CSV import failure with a stable code (sent to Flutter in {@code errors[0].message}). Messages never
 * contain the file name, a row, a health value, a device serial number or a patient detail.
 */
public class CareLinkCsvException extends RuntimeException {

    public enum Kind {
        MISSING_FILE(HttpStatus.UNPROCESSABLE_ENTITY, "Choose a CareLink CSV file to import."),
        UNSUPPORTED_FILE_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Only CareLink CSV exports (.csv) can be imported. Archives, spreadsheets and PDFs are not supported."),
        FILE_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "The file is larger than RepoCare accepts."),
        EMPTY_FILE(HttpStatus.UNPROCESSABLE_ENTITY, "The file is empty."),
        INVALID_ENCODING(HttpStatus.UNPROCESSABLE_ENTITY, "The file is not UTF-8 text."),
        MALFORMED_CSV(HttpStatus.UNPROCESSABLE_ENTITY, "The file is not valid CSV."),
        NOT_A_CARELINK_EXPORT(HttpStatus.UNPROCESSABLE_ENTITY,
                "This file does not look like a CareLink Personal CSV export."),
        MISSING_REQUIRED_COLUMN(HttpStatus.UNPROCESSABLE_ENTITY, "A required CareLink column is missing."),
        DUPLICATE_COLUMN(HttpStatus.UNPROCESSABLE_ENTITY, "A column name appears more than once."),
        UNSUPPORTED_UNIT(HttpStatus.UNPROCESSABLE_ENTITY,
                "This export uses a glucose unit RepoCare does not import yet (only mg/dL is supported)."),
        MISSING_DEVICE_IDENTITY(HttpStatus.UNPROCESSABLE_ENTITY, "A device section of the export has no device."),
        UNSUPPORTED_DATE_FORMAT(HttpStatus.UNPROCESSABLE_ENTITY,
                "The dates in this export are not in a format RepoCare can read without guessing."),
        DEVICE_CLOCK_CHANGED(HttpStatus.UNPROCESSABLE_ENTITY,
                "The pump clock was changed during this export, so its local times cannot be converted reliably. "
                        + "Export a period without a clock change."),
        TOO_MANY_ROWS(HttpStatus.UNPROCESSABLE_ENTITY, "The file has more rows than RepoCare accepts."),
        TOO_MANY_COLUMNS(HttpStatus.UNPROCESSABLE_ENTITY, "The file has more columns than RepoCare accepts."),
        FIELD_TOO_LONG(HttpStatus.UNPROCESSABLE_ENTITY, "A value in the file is longer than RepoCare accepts."),
        SPAN_TOO_LONG(HttpStatus.UNPROCESSABLE_ENTITY, "The export covers a longer period than RepoCare accepts."),
        NO_SUPPORTED_DATA(HttpStatus.UNPROCESSABLE_ENTITY,
                "The export contains no glucose readings, carbohydrate entries or delivered boluses to import."),
        MISSING_TIMEZONE(HttpStatus.UNPROCESSABLE_ENTITY, "Confirm the time zone of the export."),
        INVALID_TIMEZONE(HttpStatus.UNPROCESSABLE_ENTITY,
                "Choose a region time zone such as Asia/Riyadh (fixed offsets are not accepted)."),
        TIMEZONE_MISMATCH(HttpStatus.CONFLICT,
                "Earlier imports from this device used a different time zone. Confirm the change to continue."),
        IMPORT_IN_PROGRESS(HttpStatus.CONFLICT, "Another import is already running. Please wait for it to finish."),
        STORAGE_FAILURE(HttpStatus.SERVICE_UNAVAILABLE,
                "The import could not be saved completely. Please try again; nothing will be counted twice.");

        private final HttpStatus status;
        private final String message;

        Kind(HttpStatus status, String message) {
            this.status = status;
            this.message = message;
        }

        public HttpStatus status() {
            return status;
        }

        public String message() {
            return message;
        }
    }

    private final Kind kind;
    private final String previousTimeZone;

    public CareLinkCsvException(Kind kind) {
        this(kind, null);
    }

    /** {@link Kind#TIMEZONE_MISMATCH} with the zone of the earlier imports (an IANA id, not personal data). */
    public CareLinkCsvException(Kind kind, String previousTimeZone) {
        super(kind.message());
        this.kind = kind;
        this.previousTimeZone = previousTimeZone;
    }

    public Kind kind() {
        return kind;
    }

    public String previousTimeZone() {
        return previousTimeZone;
    }
}
