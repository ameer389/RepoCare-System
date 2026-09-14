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
        String normalized = Normalizer.normalize(unit
                        // Some embedded PDF fonts expose an otherwise explicit squared
                        // glyph as U+FFFD.  Repair it only inside the standard indexed
                        // filtration-rate unit shape; an unknown symbol elsewhere stays unknown.
                        .replaceAll("(?i)(ml/min/1\\.73\\s*m)\\uFFFD", "$1\u00b2")
                        .replace("\u00b3", "^3")
                        .replace("\u2079", "^9"), Normalizer.Form.NFKC)
                .replace('\u00b5', 'u')
                .replace('\u03bc', 'u')
                .replace('\u00d7', 'x')
                .replace('\u2215', '/')
                .replace('\u2044', '/')
                .replace("\u00b2", "2")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", "")
                .replace("per", "/")
                .replace("cells/", "/")
                .replaceAll("10\\*([39])(?=/)", "10^$1");
        normalized = normalized.replaceFirst("^x?10\\^([36])u/l$", "10^$1/ul");
        normalized = normalized.replaceFirst("^x10\\^([36])/ul$", "10^$1/ul");
        return switch (normalized) {
            case "gms/dl", "gm/dl" -> "g/dl";
            case "k/mcl" -> "10^3/ul";
            case "m/mcl" -> "10^6/ul";
            case "mil./cmm" -> "million/cumm";
            case "millions/cmm", "million/cmm", "m/cmm", "10^6/cmm" -> "10^6/ul";
            case "thousands/cmm", "thousand/cmm", "10^3/cmm" -> "10^3/ul";
            case "vol%" -> "%";
            case "/c.mm", "/cmm." -> "/cmm";
            default -> normalized;
        };
    }
}
