package com.repocare.backend.ai.response;

import java.util.Optional;

/**
 * E3: how a REPHRASE follow-up asks for the previous answer to be given again. The answer is regenerated from the same
 * prepared source data; only its style changes. Never a source of facts.
 */
public enum ResponseStyle {
    /** Plain words for a non-expert, shorter than before. */
    SIMPLER,
    /** Only the main point. */
    SHORTER,
    /** A fuller explanation within the existing answer limits. */
    MORE_DETAIL;

    /** The stored value of an untrusted turn scope; anything else is no style. */
    public static Optional<ResponseStyle> parse(String value) {
        if (value == null) return Optional.empty();
        for (ResponseStyle style : values()) if (style.name().equals(value)) return Optional.of(style);
        return Optional.empty();
    }
}
