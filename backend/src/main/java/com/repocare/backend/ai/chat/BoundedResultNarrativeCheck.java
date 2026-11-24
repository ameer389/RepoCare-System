package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.Measurement;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic post-check of a generated personal explanation against the bounded results in its context
 * (valueComparator LT, LTE, GT or GTE). The explanation is rejected when, for a bounded measurement, it
 * <ul>
 *   <li>mentions the bound number without a comparator in the same phrase, or with a comparator of the wrong
 *       direction ("Non-HDL 160 mg/dL", "Non-HDL is above 160" for "&lt; 160"), or</li>
 *   <li>claims a classification for that marker while its stored flag is null ("your Non-HDL exceeds the
 *       threshold", "الكوليسترول غير HDL أعلى من المرجع").</li>
 * </ul>
 * Scoping: the text is folded character-for-character (Arabic-Indic digits, Arabic decimal separator, alef and
 * alef maksura variants, case, directional marks), split into sentences, and every biomarker name or alias of the
 * catalog is located. A number equal to a bounded value is attributed to the nearest preceding marker in its
 * sentence, else the nearest following one, else the last marker of the previous sentence in the same paragraph. A
 * number attributed to another marker (for example the same 160 as an exact LDL value) or to no marker at all (an
 * educational "20 of 100") is never checked against the bounded one, and a number introduced as a reference bound
 * ("reference &lt; 130") is not a value mention. Classification words
 * are attributed the same way and count only when the sentence is about this user's result (your / لديك / the value
 * itself / a classification directly after the marker) and the sentence expresses no uncertainty ("cannot be
 * classified", "لا يمكن"). Generic education ("levels above 130 are generally considered high") is not rejected.
 * Chat performs no unit conversion, so numbers are compared as stored. Never logs or returns text.
 */
final class BoundedResultNarrativeCheck {
    enum Outcome { ACCEPTED, BOUND_WITHOUT_COMPARATOR, UNSTORED_CLASSIFICATION }

    private static final Set<String> BOUNDED = Set.of("LT", "LTE", "GT", "GTE");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\p{N}.\\-/])\\d+(?:\\.\\d+)?(?![\\d]|\\.\\d|[\\-/]\\d)");
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?؟](?=\\s|$)|\\n");
    private static final Pattern PARAGRAPH = Pattern.compile("\\n\\s*\\n");
    private static final String LESS = "<=?|≤|=<|less than(?: or equal to)?|at most|no more than|not more than|under|below|lower than|up to"
            + "|اقل من(?: او يساوي)?|لا [يت]زيد (?:عن|على)|تحت|دون|ادني من";
    private static final String GREATER = ">=?|≥|=>|more than|greater than(?: or equal to)?|at least|no less than|not less than|above|over|higher than"
            + "|اكثر من|اكبر من(?: او يساوي)?|اعلي من|لا [يت]قل (?:عن|على)|فوق";
    private static final Pattern BEFORE = Pattern.compile("(?<![\\p{L}])(?:(" + LESS + ")|(" + GREATER + "))[\\s(:\"'“”]*(?:a value of |a level of |قيمة )?$");
    private static final Pattern COMPARISON_BEFORE = Pattern.compile(
            "(?:\\b(?:above|over|higher than|greater than|below|under|lower than|less than|within|inside|outside|in|out of) (?:the |your |its |a )?"
                    + "|(?<!\\p{L})(?:اعلي|اقل|ادني|فوق|تحت|دون|ضمن|خارج|داخل) (?:من )?(?:[وب])?)$");
    private static final Pattern AFTER = Pattern.compile("^\\s*(?:[^\\s\\d]{1,12}\\s*)?(?:(or (?:less|lower|below|fewer)|او (?:اقل|ادني))"
            + "|(or (?:more|higher|above|greater)|او (?:اكثر|اعلي)))(?![\\p{L}])");
    private static final Pattern REFERENCE_CUE = Pattern.compile(
            "(?:reference|target|threshold|guideline|limit|range|cut-?off|recommended|goal|المرجع|الحد|النطاق|المدي|المعدل|الهدف)");
    // Generic phrases naming a normal or reference range are not classifications of the user's result.
    private static final Pattern RANGE_PHRASE = Pattern.compile(
            "\\b(?:normal|reference|healthy|target|desirable|optimal|recommended) (?:range|ranges|values?|limits?|levels?)\\b"
                    + "|(?:ال)?(?:مدي|معدل|نطاق|قيم|حد|حدود) (?:ال)?طبيعي[ةه]?");
    private static final Pattern CLASSIFICATION = Pattern.compile(
            "\\b(?:exceed(?:s|ed|ing)?|(?:above|over|higher than|greater than|below|under|lower than|less than|within|inside|outside|in|out of)"
                    + " (?:the |your |its |a )?(?:normal |reference |target |guideline |recommended |healthy |desirable |optimal |upper |lower )*"
                    + "(?:range|reference|threshold|target|limit|cut-?off|goal))\\b"
                    + "|\\b(?:high|elevated|raised|normal|low|abnormal|borderline|optimal|healthy|unhealthy)\\b(?![\\- ]density)"
                    + "|(?<!\\p{L})(?:يتجاوز|تتجاوز|تجاوز|تجاوزت|يتخطي|تتخطي)(?!\\p{L})"
                    + "|(?<!\\p{L})(?:اعلي|اقل|ادني|فوق|تحت|دون|ضمن|خارج|داخل) (?:من )?(?:ال)?(?:مرجع|حد|حدود|نطاق|مدي|معدل|هدف)(?!\\p{L})"
                    + "|(?<!\\p{L})(?:مرتفع|منخفض|طبيعي|عالي|غير طبيعي|سليم)[ةه]?(?!\\p{L})(?! (?:ال)?كثاف)");
    private static final Pattern UNCERTAINTY = Pattern.compile(
            "\\b(?:cannot|can ?not|can't|can’t|not possible|isn't possible|unable|unclear|uncertain|whether|not known|no way to"
                    + "|doesn't (?:tell|show|mean)|does not (?:tell|show|mean)|not (?:enough|sufficient)|impossible"
                    + "|may or may not|either|or not)\\b|above or below|below or above|higher or lower|lower or higher"
                    + "|لا يمكن|لا نستطيع|لا يمكننا|غير ممكن|غير واضح|ما اذا|يتعذر|تعذر|لا يتضح|لا تكفي|لا يعني|او لا|سواء");
    private static final Pattern PERSONAL = Pattern.compile(
            "\\b(?:your|you|you're|this result|this value|the result|the value|its value)\\b"
                    + "|(?<!\\p{L})(?:لديك|عندك|نتيجتك|قيمتك|مستواك|هذه النتيجه|هذه النتيجة|هذه القيمه|هذه القيمة)(?!\\p{L})");
    private static final Pattern GENERIC = Pattern.compile(
            "\\b(?:considered|generally|typically|usually|in general|people|adults|guidelines?|many|often|can be|may be)\\b"
                    + "|(?<!\\p{L})(?:يعتبر|تعتبر|عاده|عادة|عموما|بشكل عام|الاشخاص|البالغين|غالبا|قد يكون)(?!\\p{L})");
    private static final Pattern DEMONSTRATIVE = Pattern.compile(
            "\\b(?:this result|this value|it|its)\\b|(?<!\\p{L})(?:هذه النتيجه|هذه النتيجة|هذه القيمه|هذه القيمة|هي|قيمتها|نتيجتها)(?!\\p{L})");
    private static final List<Marker> MARKERS = markers();

    private BoundedResultNarrativeCheck() { }

    static Outcome check(String explanation, ResponseContext context) {
        var bounded = context.measurements().stream().filter(BoundedResultNarrativeCheck::bounded).toList();
        if (bounded.isEmpty() || explanation == null || explanation.isBlank()) return Outcome.ACCEPTED;
        String text = fold(explanation);
        var mentions = mentions(text);
        var paragraphs = PARAGRAPH.matcher(text);
        int paragraphStart = 0;
        while (paragraphStart <= text.length()) {
            int paragraphEnd = paragraphs.find(paragraphStart) ? paragraphs.start() : text.length();
            // A marker carries over to the next sentence of the same paragraph only ("... Non-HDL ... . It was 160").
            String previousMarker = null;
            int start = paragraphStart;
            var end = SENTENCE_END.matcher(text).region(paragraphStart, paragraphEnd);
            while (start < paragraphEnd) {
                final int from = start;
                final int stop = end.find() ? end.end() : paragraphEnd;
                var sentence = new Sentence(text, from, stop, mentions.stream()
                        .filter(m -> m.start() >= from && m.end() <= stop).toList(), previousMarker);
                Outcome outcome = sentence.check(bounded);
                if (outcome != Outcome.ACCEPTED) return outcome;
                if (!sentence.mentions().isEmpty()) previousMarker = sentence.mentions().get(sentence.mentions().size() - 1).code();
                start = stop;
            }
            if (paragraphEnd == text.length()) break;
            paragraphStart = paragraphs.end();
        }
        return Outcome.ACCEPTED;
    }

    private static boolean bounded(Measurement m) {
        return "AVAILABLE".equals(m.availability()) && m.value() != null && Double.isFinite(m.value())
                && BOUNDED.contains(m.valueComparator() == null ? "" : m.valueComparator());
    }

    private record Sentence(String text, int start, int end, List<Mention> mentions, String previousMarker) {
        Outcome check(List<Measurement> bounded) {
            String body = text.substring(start, end);
            var numbers = NUMBER.matcher(body);
            while (numbers.find()) {
                BigDecimal number = new BigDecimal(numbers.group());
                int at = start + numbers.start();
                for (Measurement m : bounded) {
                    if (BigDecimal.valueOf(m.value()).compareTo(number) != 0) continue;
                    // Only a number attributed to this marker is its value; an unattributed or other marker's number
                    // (an educational "20 of 100", an exact LDL of 160) is never checked against the bound.
                    if (!m.canonicalCode().equals(attribute(at, false))) continue;
                    if (referenceBound(m, number, at)) continue;
                    Boolean less = comparatorBefore(at);
                    if (less == null) less = comparatorAfter(start + numbers.end());
                    boolean expectedLess = m.valueComparator().startsWith("L");
                    if (less == null || less != expectedLess) return Outcome.BOUND_WITHOUT_COMPARATOR;
                }
            }
            if (UNCERTAINTY.matcher(body).find()) return Outcome.ACCEPTED;
            // Range phrases ("normal range", "المدى الطبيعي") are blanked, keeping character positions, unless a
            // comparison directly precedes them ("below the normal range", "أقل من المدى الطبيعي").
            String scan = blankRangePhrases(body);
            var words = CLASSIFICATION.matcher(scan);
            boolean personal = PERSONAL.matcher(body).find();
            while (words.find()) {
                int at = start + words.start();
                Mention preceding = nearestBefore(at);
                String code = preceding != null ? preceding.code() : personal ? attribute(at, true) : null;
                if (code == null && mentions.isEmpty() && (personal || DEMONSTRATIVE.matcher(body).find())) code = previousMarker;
                if (code == null) continue;
                for (Measurement m : bounded) {
                    if (m.storedFlag() != null || !m.canonicalCode().equals(code)) continue;
                    boolean valueInSentence = NUMBER.matcher(body).results()
                            .anyMatch(r -> new BigDecimal(r.group()).compareTo(BigDecimal.valueOf(m.value())) == 0);
                    boolean adjacent = preceding != null && at - preceding.end() <= 25 && !GENERIC.matcher(body).find();
                    if (personal || valueInSentence || adjacent) return Outcome.UNSTORED_CLASSIFICATION;
                }
            }
            return Outcome.ACCEPTED;
        }

        private String attribute(int at, boolean followingOnly) {
            Mention before = followingOnly ? null : nearestBefore(at);
            if (before != null) return before.code();
            Mention after = mentions.stream().filter(m -> m.start() >= at).findFirst().orElse(null);
            if (after != null) return after.code();
            // Carry the previous sentence's marker only when this sentence points back at it ("It was 160",
            // "this value is 160"); an unrelated example ("20 of 100") stays unattributed.
            String body = text.substring(start, end);
            boolean pointsBack = DEMONSTRATIVE.matcher(body).find() || PERSONAL.matcher(body).find();
            return followingOnly || !mentions.isEmpty() || !pointsBack ? null : previousMarker;
        }

        private Mention nearestBefore(int at) {
            Mention found = null;
            for (Mention m : mentions) if (m.end() <= at) found = m;
            return found;
        }

        private boolean referenceBound(Measurement m, BigDecimal number, int at) {
            boolean bound = (m.referenceMin() != null && BigDecimal.valueOf(m.referenceMin()).compareTo(number) == 0)
                    || (m.referenceMax() != null && BigDecimal.valueOf(m.referenceMax()).compareTo(number) == 0);
            return bound && REFERENCE_CUE.matcher(text.substring(Math.max(start, at - 40), at)).find();
        }

        private Boolean comparatorBefore(int at) {
            var matcher = BEFORE.matcher(text.substring(Math.max(start, at - 40), at));
            return matcher.find() ? matcher.group(1) != null : null;
        }

        private Boolean comparatorAfter(int at) {
            var matcher = AFTER.matcher(text.substring(at, Math.min(end, at + 40)));
            return matcher.find() ? matcher.group(1) != null : null;
        }
    }

    /** Blanks generic range phrases with spaces (positions unchanged) unless a comparison directly precedes them. */
    private static String blankRangePhrases(String text) {
        var out = new StringBuilder(text);
        Matcher matcher = RANGE_PHRASE.matcher(text);
        while (matcher.find()) {
            if (COMPARISON_BEFORE.matcher(text.substring(Math.max(0, matcher.start() - 25), matcher.start())).find()) continue;
            for (int i = matcher.start(); i < matcher.end(); i++) out.setCharAt(i, ' ');
        }
        return out.toString();
    }

    /** One-to-one character folding, so positions in the folded text match the original. */
    static String fold(String text) {
        var out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.getType(c) == Character.DECIMAL_DIGIT_NUMBER) c = (char) ('0' + Character.digit(c, 10));
            else if (c == '٫') c = '.';
            else if (c == '٬' || c == '،') c = ',';
            else if (c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ') c = 'ا';
            else if (c == 'ى') c = 'ي';
            else if (c == '‎' || c == '‏' || (c >= '⁦' && c <= '⁩') || c == ' ' || c == '_') c = ' ';
            else c = Character.toLowerCase(c);
            out.append(c);
        }
        return out.toString();
    }

    private record Mention(int start, int end, String code) { }
    private record Marker(String code, Pattern pattern) { }

    private static List<Mention> mentions(String text) {
        var hits = new ArrayList<Mention>();
        for (Marker marker : MARKERS) {
            var matcher = marker.pattern().matcher(text);
            while (matcher.find()) hits.add(new Mention(matcher.start(), matcher.end(), marker.code()));
        }
        // Longest non-overlapping names win: "Non-HDL cholesterol" over "HDL", "الكوليسترول غير HDL" over "الكوليسترول".
        hits.sort(Comparator.comparingInt((Mention m) -> m.end() - m.start()).reversed().thenComparingInt(Mention::start));
        var selected = new ArrayList<Mention>();
        for (Mention hit : hits)
            if (selected.stream().noneMatch(s -> hit.start() < s.end() && s.start() < hit.end())) selected.add(hit);
        selected.sort(Comparator.comparingInt(Mention::start));
        return selected;
    }

    private static List<Marker> markers() {
        var names = new LinkedHashMap<String, Set<String>>();
        ChatBiomarkerLexicon.unambiguousAliases().forEach((code, aliases) ->
                names.computeIfAbsent(code, ignored -> new LinkedHashSet<>()).addAll(aliases));
        ChatBiomarkerDisplayNames.all().forEach((code, name) -> {
            var set = names.computeIfAbsent(code, ignored -> new LinkedHashSet<>());
            set.add(ChatBiomarkerLexicon.normalize(name.english()));
            set.add(ChatBiomarkerLexicon.normalize(name.arabic()));
        });
        var markers = new ArrayList<Marker>();
        names.forEach((code, aliases) -> {
            for (String alias : aliases) {
                if (alias.isBlank()) continue;
                boolean arabic = alias.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.ARABIC);
                String stem = arabic && alias.startsWith("ال") ? alias.substring(2) : alias;
                String words = String.join("[\\s\\-]+", Arrays.stream(stem.split(" ")).map(Pattern::quote).toList());
                String prefix = arabic ? "(?:[وفبل]{0,2}(?:ال)?)" : "";
                markers.add(new Marker(code, Pattern.compile("(?<![\\p{L}\\p{N}])" + prefix + words + "(?![\\p{L}\\p{N}])")));
            }
        });
        return List.copyOf(markers);
    }
}
