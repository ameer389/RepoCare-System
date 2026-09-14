package com.repocare.backend.report.rules;

import java.text.Normalizer;
import java.util.Locale;

final class AliasNormalizer {

    private AliasNormalizer() {
    }

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replace('\u2010', '-')
                .replace('\u2011', '-')
                .replace('\u2012', '-')
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replace('\u2212', '-')
                .replace('\u2044', '/')
                .replace('\u2215', '/')
                .replace('\u00b5', 'u')
                .replace('\u03bc', 'u')
                .toLowerCase(Locale.ROOT)
                .trim();
        normalized = normalized.replaceAll("\\s*([/#:])\\s*", "$1");
        normalized = normalized.replaceAll("\\(\\s+", "(");
        normalized = normalized.replaceAll("\\s+\\)", ")");
        normalized = normalized.replaceAll("\\s*-\\s*", "-");
        normalized = normalized.replaceAll("[.,;]+$", "");
        normalized = normalized.replaceAll("\\s+", " ");
        return normalized;
    }
}
