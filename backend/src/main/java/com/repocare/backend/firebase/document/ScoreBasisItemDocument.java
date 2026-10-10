package com.repocare.backend.firebase.document;

import java.time.LocalDate;

public record ScoreBasisItemDocument(
        String component,
        String status,
        Integer points,
        String reason,
        String sourceType,
        String sourceReportId,
        LocalDate reportDate
) {
}
