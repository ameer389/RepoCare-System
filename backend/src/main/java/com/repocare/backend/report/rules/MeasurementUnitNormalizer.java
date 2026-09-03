package com.repocare.backend.report.rules;

import java.text.Normalizer;
import java.util.Locale;

final class MeasurementUnitNormalizer {

    private MeasurementUnitNormalizer() {
    }

    static String normalize(String unit) {
        if (unit == null || unit.isBlank()) {
            return "";
        }
        return Normalizer.normalize(unit, Normalizer.Form.NFKC)
                .replace('\u00b5', 'u')
                .replace('\u03bc', 'u')
                .replace('\u00d7', 'x')
                .replace('\u2215', '/')
                .replace('\u2044', '/')
                .replace("\u00b2", "2")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", "")
                .replace("per", "/")
                .replace("cells/", "/");
    }
}
