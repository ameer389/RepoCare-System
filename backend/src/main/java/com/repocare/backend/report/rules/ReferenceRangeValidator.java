package com.repocare.backend.report.rules;

import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;

public final class ReferenceRangeValidator {

    public boolean isValid(BiomarkerDefinition definition, ReferenceRange referenceRange) {
        if (definition == null || referenceRange == null) {
            return false;
        }
        if (referenceRange.rule() == ReferenceRule.NONE) {
            return referenceRange.source() == ReferenceSource.NONE
                    && referenceRange.minimum() == null
                    && referenceRange.maximum() == null;
        }
        if (!unitCompatible(definition.canonicalUnit(), referenceRange.unit())) {
            return false;
        }
        return switch (referenceRange.rule()) {
            case RANGE -> referenceRange.source() != ReferenceSource.NONE
                    && referenceRange.minimum() != null
                    && referenceRange.maximum() != null
                    && referenceRange.minimum().compareTo(referenceRange.maximum()) < 0;
            case LT, LTE -> referenceRange.source() != ReferenceSource.NONE
                    && referenceRange.minimum() == null
                    && referenceRange.maximum() != null;
            case GT, GTE -> referenceRange.source() != ReferenceSource.NONE
                    && referenceRange.minimum() != null
                    && referenceRange.maximum() == null;
            case NONE -> true;
        };
    }

    private boolean unitCompatible(String canonicalUnit, String referenceUnit) {
        if (canonicalUnit == null || canonicalUnit.isBlank()) {
            return referenceUnit == null || referenceUnit.isBlank();
        }
        return canonicalUnit.equals(referenceUnit);
    }
}
