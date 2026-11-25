package com.repocare.backend.report;

import java.nio.charset.StandardCharsets;

/**
 * Checks that the uploaded bytes really are the declared type (file signature), not only the extension and
 * Content-Type sent by the client.
 */
final class ReportFileSignatures {

    /** The PDF header may follow a few junk bytes; readers accept it within the first 1,024 bytes. */
    private static final int PDF_HEADER_SEARCH_BYTES = 1024;
    private static final byte[] PDF_HEADER = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    private ReportFileSignatures() {
    }

    static boolean matches(String contentType, byte[] content) {
        if (content == null) {
            return false;
        }
        return switch (contentType) {
            case "application/pdf" -> containsWithin(content, PDF_HEADER, PDF_HEADER_SEARCH_BYTES);
            case "image/png" -> startsWith(content, PNG_SIGNATURE);
            case "image/jpeg" -> startsWith(content, JPEG_SIGNATURE);
            default -> false;
        };
    }

    private static boolean startsWith(byte[] content, byte[] prefix) {
        if (content.length < prefix.length) {
            return false;
        }
        for (int index = 0; index < prefix.length; index++) {
            if (content[index] != prefix[index]) {
                return false;
            }
        }
        return true;
    }

    private static boolean containsWithin(byte[] content, byte[] needle, int searchBytes) {
        int lastStart = Math.min(content.length, searchBytes) - needle.length;
        for (int start = 0; start <= lastStart; start++) {
            boolean found = true;
            for (int index = 0; index < needle.length; index++) {
                if (content[start + index] != needle[index]) {
                    found = false;
                    break;
                }
            }
            if (found) {
                return true;
            }
        }
        return false;
    }
}
