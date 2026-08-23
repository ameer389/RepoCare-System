package com.repocare.backend.firebase.document;

public record BiomarkerDocument(
        String displayName,
        String code,
        Double value,
        String unit,
        Double referenceMin,
        Double referenceMax,
        String flag,
        Integer order
) {
}
