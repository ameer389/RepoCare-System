package com.repocare.backend.glucose.normalize;

/**
 * A source time exactly as a provider gave it. At least one of {@code epochMillis} and {@code text} is needed.
 *
 * @param epochMillis milliseconds since the epoch (Nightscout {@code date}), or {@code null}
 * @param text        ISO-8601 text, with an offset ({@code 2026-11-20T08:15:00+03:00}) or without one
 *                    ({@code 2026-11-20 08:15:00}), or {@code null}
 * @param timeZone    IANA zone id used ONLY to read {@code text} that has no offset (CSV exports); {@code null}
 *                    otherwise. Text without an offset and without a zone is rejected, never guessed.
 */
public record SourceTimestamp(Long epochMillis, String text, String timeZone) {

    public static SourceTimestamp ofEpochMillis(long epochMillis) {
        return new SourceTimestamp(epochMillis, null, null);
    }

    public static SourceTimestamp ofText(String text) {
        return new SourceTimestamp(null, text, null);
    }

    public static SourceTimestamp ofLocalText(String text, String timeZone) {
        return new SourceTimestamp(null, text, timeZone);
    }
}
