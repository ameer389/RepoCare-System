package com.repocare.backend.report.extraction;

public interface NativePdfTextExtractor {

    ExtractedDocument extract(byte[] pdfBytes);
}
