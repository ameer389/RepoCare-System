package com.repocare.backend.report.rules;

import java.util.Optional;

public final class InterpretationCategoryResolver {

    private final TrustedReferenceCatalog trustedReferenceCatalog;

    public InterpretationCategoryResolver() {
        this(new TrustedReferenceCatalog());
    }

    InterpretationCategoryResolver(TrustedReferenceCatalog trustedReferenceCatalog) {
        this.trustedReferenceCatalog = trustedReferenceCatalog;
    }

    public Optional<InterpretationCategory> resolve(
            BiomarkerDefinition definition,
            BiomarkerMeasurement measurement,
            DemographicContext demographics
    ) {
        if (definition == null || measurement == null || measurement.value() == null) {
            return Optional.empty();
        }
        CategoricalEvaluation evaluation = trustedReferenceCatalog.findCategoricalPolicy(definition, demographics)
                .map(policy -> policy.evaluate(measurement))
                .orElseGet(CategoricalEvaluation::unknown);
        return evaluation.interpretationCategory() == InterpretationCategory.UNKNOWN
                ? Optional.empty()
                : Optional.of(evaluation.interpretationCategory());
    }
}
