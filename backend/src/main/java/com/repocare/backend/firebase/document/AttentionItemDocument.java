package com.repocare.backend.firebase.document;

import java.time.LocalDate;

public record AttentionItemDocument(
        String type,
        String panel,
        Integer count,
        String sourceReportId,
        LocalDate reportDate
) {
}
