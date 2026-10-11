package com.repocare.backend.healthsummary.status;

import java.time.LocalDate;

/**
 * One group of attention evidence, as in the public {@code AttentionItem}. MEDICAL_REPORT groups are keyed by
 * (panel, sourceReportId); PROFILE_BMI has count 1 and no other fields.
 */
public record AttentionItem(
        Type type,
        String panel,
        int count,
        String sourceReportId,
        LocalDate reportDate
) {

    public enum Type {
        MEDICAL_REPORT,
        PROFILE_BMI
    }

    static AttentionItem profileBmi() {
        return new AttentionItem(Type.PROFILE_BMI, null, 1, null, null);
    }
}
