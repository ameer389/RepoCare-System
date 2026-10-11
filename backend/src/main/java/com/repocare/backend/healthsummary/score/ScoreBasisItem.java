package com.repocare.backend.healthsummary.score;

import java.time.LocalDate;

/** One Heart Health Score component, as in the public {@code ScoreBasisItem}. Enum names match the contract values. */
public record ScoreBasisItem(
        Component component,
        Status status,
        Integer points,
        Reason reason,
        SourceType sourceType,
        String sourceReportId,
        LocalDate reportDate
) {

    public enum Component {
        BMI,
        LIPIDS,
        GLUCOSE
    }

    public enum Status {
        USED,
        UNAVAILABLE
    }

    public enum Reason {
        MISSING_PROFILE_DATA,
        AGE_NOT_ELIGIBLE,
        BMI_NOT_SCORED,
        NO_RECENT_RESULT,
        RESULT_NOT_SCORABLE
    }

    public enum SourceType {
        PROFILE,
        MEDICAL_REPORT
    }

    static ScoreBasisItem used(Component component, int points, SourceType sourceType, String sourceReportId,
            LocalDate reportDate) {
        return new ScoreBasisItem(component, Status.USED, points, null, sourceType, sourceReportId, reportDate);
    }

    static ScoreBasisItem unavailable(Component component, Reason reason, SourceType sourceType,
            String sourceReportId, LocalDate reportDate) {
        return new ScoreBasisItem(component, Status.UNAVAILABLE, null, reason, sourceType, sourceReportId,
                reportDate);
    }

    static ScoreBasisItem unavailable(Component component, Reason reason) {
        return unavailable(component, reason, null, null, null);
    }

    public boolean used() {
        return status == Status.USED;
    }
}
