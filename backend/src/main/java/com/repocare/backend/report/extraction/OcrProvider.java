package com.repocare.backend.report.extraction;

public interface OcrProvider {

    ExtractedDocument extract(OcrRequest request);
}
