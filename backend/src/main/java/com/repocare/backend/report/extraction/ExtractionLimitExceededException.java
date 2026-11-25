package com.repocare.backend.report.extraction;

/**
 * A processing limit was exceeded (PDF page count or extraction time). Extends {@link DocumentExtractionException}, so
 * the attempt becomes FAILED with the usual failure alert and there is no OCR fallback.
 */
public class ExtractionLimitExceededException extends DocumentExtractionException {

    public ExtractionLimitExceededException(String message) {
        super(message);
    }
}
