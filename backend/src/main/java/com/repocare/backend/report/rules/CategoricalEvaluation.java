package com.repocare.backend.report.rules;

public record CategoricalEvaluation(
        String publicFlag,
        InterpretationCategory interpretationCategory
) {
    public CategoricalEvaluation {
        interpretationCategory = interpretationCategory == null ? InterpretationCategory.UNKNOWN : interpretationCategory;
    }

    public static CategoricalEvaluation unknown() {
        return new CategoricalEvaluation(null, InterpretationCategory.UNKNOWN);
    }
}
