package com.repocare.backend.report.rules;

public final class ReferenceRangeResolver {

    private final ReferenceRangeValidator validator;
    private final TrustedReferenceCatalog trustedReferenceCatalog;

    public ReferenceRangeResolver() {
        this(new ReferenceRangeValidator(), new TrustedReferenceCatalog());
    }

    ReferenceRangeResolver(ReferenceRangeValidator validator, TrustedReferenceCatalog trustedReferenceCatalog) {
        this.validator = validator;
        this.trustedReferenceCatalog = trustedReferenceCatalog;
    }

    public ReferenceResolution resolve(
            BiomarkerDefinition definition,
            ReferenceRange reportReference,
            DemographicContext demographics
    ) {
        if (validator.isValid(definition, reportReference) && reportReference.source() == com.repocare.backend.firebase.document.ReferenceSource.REPORT) {
            return ReferenceResolution.report(reportReference);
        }
        return trustedReferenceCatalog.find(definition, demographics)
                .map(ReferenceResolution::trustedRange)
                .or(() -> trustedReferenceCatalog.findCategoricalPolicy(definition, demographics)
                        .map(ReferenceResolution::categorical))
                .orElseGet(ReferenceResolution::none);
    }
}
