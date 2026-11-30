package com.repocare.backend.glucose.normalize;

import com.repocare.backend.glucose.model.QualityFlag;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Turns a {@link SourceTimestamp} into a UTC instant, deterministically.
 *
 * <ul>
 *   <li>Epoch milliseconds are used as given.</li>
 *   <li>Text with an offset or {@code Z} is converted to UTC with its full precision.</li>
 *   <li>Text without an offset needs an explicit IANA time zone; without one the record is rejected. A local time
 *       skipped by a daylight-saving change is rejected; one repeated by it uses the earlier offset and is flagged.</li>
 *   <li>When both forms are present and disagree beyond the tolerance, the epoch time wins and the record is flagged.</li>
 *   <li>The result is truncated to microseconds, the precision Firestore stores, so keys and stored values agree.</li>
 * </ul>
 */
final class TimestampNormalizer {

    /** {@code yyyy-MM-dd} then {@code T} or a space, then {@code HH:mm[:ss[.fraction]]}. */
    private static final DateTimeFormatter LOCAL = new DateTimeFormatterBuilder()
            .append(DateTimeFormatter.ISO_LOCAL_DATE)
            .optionalStart().appendLiteral('T').optionalEnd()
            .optionalStart().appendLiteral(' ').optionalEnd()
            .appendValue(ChronoField.HOUR_OF_DAY, 2).appendLiteral(':')
            .appendValue(ChronoField.MINUTE_OF_HOUR, 2)
            .optionalStart().appendLiteral(':').appendValue(ChronoField.SECOND_OF_MINUTE, 2)
            .optionalStart().appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true).optionalEnd()
            .optionalEnd()
            .toFormatter();

    private final GlucoseValidationProperties limits;

    TimestampNormalizer(GlucoseValidationProperties limits) {
        this.limits = limits;
    }

    record Result(Instant instant, String original, String zoneUsed, Set<QualityFlag> flags, RejectionReason rejection) {

        static Result rejected(RejectionReason reason) {
            return new Result(null, null, null, Set.of(), reason);
        }
    }

    Result normalize(SourceTimestamp source, Instant now) {
        if (source == null || (source.epochMillis() == null && isBlank(source.text()))) {
            return Result.rejected(RejectionReason.MISSING_TIMESTAMP);
        }
        Set<QualityFlag> flags = EnumSet.noneOf(QualityFlag.class);
        Instant fromEpoch = source.epochMillis() == null ? null : Instant.ofEpochMilli(source.epochMillis());
        Instant fromText = null;
        String zoneUsed = null;
        if (!isBlank(source.text())) {
            TextResult text = parseText(source.text().trim(), source.timeZone());
            if (text.rejection() != null) {
                if (fromEpoch == null) {
                    return Result.rejected(text.rejection());
                }
                // The epoch time is authoritative; unreadable text is only a disagreement.
                flags.add(QualityFlag.TIMESTAMP_DISAGREEMENT);
            } else {
                fromText = text.instant();
                zoneUsed = text.zoneUsed();
                flags.addAll(text.flags());
            }
        }
        Instant instant = fromEpoch != null ? fromEpoch : fromText;
        if (fromEpoch != null && fromText != null
                && Duration.between(fromEpoch, fromText).abs().compareTo(limits.timestampDisagreementTolerance()) > 0) {
            flags.add(QualityFlag.TIMESTAMP_DISAGREEMENT);
        }
        instant = instant.truncatedTo(ChronoUnit.MICROS);
        if (instant.isBefore(limits.earliestTimestamp())) {
            return Result.rejected(RejectionReason.TIMESTAMP_TOO_OLD);
        }
        if (instant.isAfter(now.plus(limits.maxFutureSkew()))) {
            return Result.rejected(RejectionReason.TIMESTAMP_IN_FUTURE);
        }
        String original = !isBlank(source.text()) ? source.text().trim() : Long.toString(source.epochMillis());
        return new Result(instant, original, fromEpoch != null ? null : zoneUsed, flags, null);
    }

    private record TextResult(Instant instant, String zoneUsed, Set<QualityFlag> flags, RejectionReason rejection) {
    }

    private TextResult parseText(String text, String timeZone) {
        try {
            return new TextResult(OffsetDateTime.parse(text).toInstant(), null, Set.of(), null);
        } catch (DateTimeParseException notOffset) {
            // fall through: text without an offset
        }
        try {
            return new TextResult(Instant.parse(text), null, Set.of(), null);
        } catch (DateTimeParseException notInstant) {
            // fall through
        }
        LocalDateTime local;
        try {
            local = LocalDateTime.parse(text, LOCAL);
        } catch (DateTimeParseException malformed) {
            return new TextResult(null, null, Set.of(), RejectionReason.MALFORMED_TIMESTAMP);
        }
        if (isBlank(timeZone)) {
            return new TextResult(null, null, Set.of(), RejectionReason.MISSING_TIMEZONE);
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(timeZone.trim());
        } catch (DateTimeException unknown) {
            return new TextResult(null, null, Set.of(), RejectionReason.UNKNOWN_TIMEZONE);
        }
        List<ZoneOffset> offsets = zone.getRules().getValidOffsets(local);
        if (offsets.isEmpty()) {
            return new TextResult(null, null, Set.of(), RejectionReason.NONEXISTENT_LOCAL_TIME);
        }
        Set<QualityFlag> flags = offsets.size() > 1 ? EnumSet.of(QualityFlag.AMBIGUOUS_LOCAL_TIME) : Set.of();
        // getValidOffsets lists the earlier (pre-transition) offset first.
        return new TextResult(local.toInstant(offsets.get(0)), zone.getId(), flags, null);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
