package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.SourceProjection;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Bounded numeric check for generated band-reading, health-summary, Google Health and CGM glucose explanations: every
 * number in the text must be a supplied value, a supplied range bound or a number from the supplied relative-time text
 * (health summary: the score, points, counts and the fixed scale numbers; Google Health and glucose: a number in the
 * supplied facts). Anything else means the model computed or invented a number.
 * Digits inside a word (SpO2, HbA1c) are not numbers.
 */
public final class SourceExplanationNumbers {
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\p{N}.])\\d+(?:\\.\\d+)?");
    private static final Pattern HEALTH_DATA_NUMBER = Pattern.compile(
            "(?<![\\p{L}\\p{N}.])[+−-]?(?:\\d{1,3}(?:[,٬]\\d{3})+|\\d+)(?:\\.\\d+)?");

    private SourceExplanationNumbers() { }

    /** True when this kind's explanation is held to the supplied numbers. */
    public static boolean checked(SourceProjection.Kind kind) {
        return kind == SourceProjection.Kind.BAND_READINGS || kind == SourceProjection.Kind.HEALTH_SUMMARY
                || kind == SourceProjection.Kind.GOOGLE_HEALTH || kind == SourceProjection.Kind.CGM_GLUCOSE;
    }

    public static List<BigDecimal> allowed(SourceProjection p, PersonalSourceFormatter formatter) {
        var allowed = new ArrayList<BigDecimal>();
        if (p.kind() == SourceProjection.Kind.BAND_READINGS) {
            for (var r : p.readings()) {
                allowed.add(BigDecimal.valueOf(r.value()));
                for (double bound : r.rangeBounds()) allowed.add(BigDecimal.valueOf(bound));
                numbers(formatter.relativeTime(r.recordedAt(), p.language().answerLanguage()), NUMBER).forEach(allowed::add);
            }
        } else if (p.kind() == SourceProjection.Kind.HEALTH_SUMMARY && p.summary() != null) {
            var s = p.summary();
            if (s.healthScore() != null) allowed.add(BigDecimal.valueOf(s.healthScore()));
            s.scoreBasis().forEach(b -> { if (b.points() != null) allowed.add(BigDecimal.valueOf(b.points())); });
            s.attentionItems().forEach(a -> { if (a.count() != null) allowed.add(BigDecimal.valueOf(a.count())); });
            for (int fixed : new int[] {0, 3, 20, 100}) allowed.add(BigDecimal.valueOf(fixed));
        } else if ((p.kind() == SourceProjection.Kind.GOOGLE_HEALTH || p.kind() == SourceProjection.Kind.CGM_GLUCOSE)
                && p.healthData() != null) {
            p.healthData().facts().forEach(fact -> numbers(fact, HEALTH_DATA_NUMBER).forEach(allowed::add));
        }
        return allowed;
    }

    public static boolean onlyAllowed(String text, List<BigDecimal> allowed) {
        return onlyAllowed(text, allowed, NUMBER);
    }

    public static boolean onlyAllowed(String text, SourceProjection projection, PersonalSourceFormatter formatter) {
        Pattern number = projection.healthData() == null ? NUMBER : HEALTH_DATA_NUMBER;
        return onlyAllowed(text, allowed(projection, formatter), number);
    }

    private static boolean onlyAllowed(String text, List<BigDecimal> allowed, Pattern number) {
        return numbers(text, number).allMatch(n -> allowed.stream().anyMatch(a -> a.compareTo(n) == 0));
    }

    private static java.util.stream.Stream<BigDecimal> numbers(String text, Pattern number) {
        if (text == null) return java.util.stream.Stream.empty();
        var ascii = new StringBuilder();
        text.replace('٫', '.').codePoints().forEach(c -> ascii.appendCodePoint(
                Character.getType(c) == Character.DECIMAL_DIGIT_NUMBER ? '0' + Character.digit(c, 10) : c));
        var matcher = number.matcher(ascii);
        var found = new ArrayList<BigDecimal>();
        while (matcher.find()) {
            found.add(new BigDecimal(matcher.group().replace(",", "").replace("٬", "").replace('−', '-')));
        }
        return found.stream();
    }
}
