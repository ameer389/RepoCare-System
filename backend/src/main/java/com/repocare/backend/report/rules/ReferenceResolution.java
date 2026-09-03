package com.repocare.backend.report.rules;

public record ReferenceResolution(
        ReferenceRange referenceRange,
        CategoricalReferencePolicy categoricalPolicy,
        boolean usedReportReference
) {
    public static ReferenceResolution report(ReferenceRange referenceRange) {
        return new ReferenceResolution(referenceRange, null, true);
    }

    public static ReferenceResolution trustedRange(ReferenceRange referenceRange) {
        return new ReferenceResolution(referenceRange, null, false);
    }

    public static ReferenceResolution categorical(CategoricalReferencePolicy categoricalPolicy) {
        return new ReferenceResolution(ReferenceRange.none(), categoricalPolicy, false);
    }

    public static ReferenceResolution none() {
        return new ReferenceResolution(ReferenceRange.none(), null, false);
    }

    public boolean usedCategoricalPolicy() {
        return categoricalPolicy != null;
    }
}
