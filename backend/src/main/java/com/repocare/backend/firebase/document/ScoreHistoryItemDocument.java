package com.repocare.backend.firebase.document;

import java.time.LocalDate;

public record ScoreHistoryItemDocument(
        LocalDate date,
        Integer score,
        String scoreVersion
) {
}
