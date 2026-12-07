package com.repocare.backend.ai.chat;

import com.repocare.backend.report.rules.BiomarkerCatalog;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Chat matching only. Canonical identities and English aliases remain owned by Medical Reports. */
public final class ChatBiomarkerLexicon {
    private static final Map<String, String> NAMES = new LinkedHashMap<>();
    private static final List<Alias> ALIASES = aliases();
    private static final Pattern LAB_CONTEXT = Pattern.compile(
            "\\b(?:results?|values?|levels?|counts?|labs?|tests?|blood|serum|biomarkers?)\\b|نتيجة|تحليل|عندي|نسبة|المطلق");
    private static final Set<String> GUARDED = Set.of("got", "alk", "mon");
    /** First words of the aliases (Arabic article removed): a joined prefix is retried only where it can matter. */
    private static final Set<String> ALIAS_FIRST_WORDS = aliasFirstWords();
    private static final Pattern WORD = Pattern.compile("\\S+");

    private ChatBiomarkerLexicon() { }

    public record Match(Set<String> codes, boolean ambiguous) {
        public Match { codes = Collections.unmodifiableSet(new LinkedHashSet<>(codes)); }
    }

    public static Set<String> codes() { return Collections.unmodifiableSet(NAMES.keySet()); }

    /** Normalized unambiguous aliases per code, for locating marker mentions in generated prose (never for routing). */
    static Map<String, Set<String>> unambiguousAliases() {
        Map<String, Set<String>> byCode = new LinkedHashMap<>();
        for (Alias alias : ALIASES) {
            if (alias.codes().size() != 1 || alias.text().length() <= 2 || GUARDED.contains(alias.text())) continue;
            byCode.computeIfAbsent(alias.codes().iterator().next(), ignored -> new LinkedHashSet<>()).add(alias.text());
        }
        return byCode;
    }

    /** A whole, unambiguous label only; never a mention embedded in educational prose. */
    static String exactLabelCode(String label) {
        String normalized = normalize(label);
        String displayCode = ChatBiomarkerDisplayNames.all().entrySet().stream()
                .filter(e -> normalize(e.getValue().english()).equals(normalized)
                        || normalize(e.getValue().arabic()).equals(normalized))
                .map(Map.Entry::getKey).findFirst().orElse(null);
        if (displayCode != null) return displayCode;
        return ALIASES.stream().filter(a -> a.text().equals(normalized) && a.codes().size() == 1)
                .map(a -> a.codes().iterator().next()).findFirst().orElse(null);
    }

    public static boolean personalWording(String question) {
        String text = normalize(question);
        return Pattern.compile("\\b(?:my|mine)\\b|عندي|نتيجتي|نتائجي|تحليلي|حقي|حقتي|حقتنا|(?<!\\p{L})و?حقنا(?!\\p{L})").matcher(text).find()
                || (!match(question).codes().isEmpty() && text.matches("^(?:كم|وش نتيجة|وش نسبة|عطني|اعطني).*"));
    }

    public static String normalize(String text) {
        if (text == null) return "";
        // Identifier-shaped spans are not medical vocabulary, even when they contain a biomarker code.
        String withoutIdentifiers = text.replaceAll("(?i)(?<![\\p{L}\\p{N}])(?:rep|report|patient|user|uid|document)[_-][\\p{L}\\p{N}_-]+", " ");
        String normalized = Normalizer.normalize(withoutIdentifiers, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[\\u0610-\\u061a\\u064b-\\u065f\\u0670\\u06d6-\\u06ed\\u0640]", "")
                .replaceAll("[أإآٱ]", "ا").replace('ى', 'ي').replace(':', '/');
        StringBuilder digits = new StringBuilder();
        normalized.codePoints().forEach(c -> digits.appendCodePoint(Character.getType(c) == Character.DECIMAL_DIGIT_NUMBER
                ? '0' + Character.digit(c, 10) : c));
        return digits.toString().replaceAll("\\s*([%#])", " $1").replaceAll("[^\\p{L}\\p{N}%#/+]+", " ")
                .replaceAll("\\s*/\\s*", "/").replaceAll("\\s+", " ").strip();
    }

    public static Match match(String question) {
        String text = normalize(question);
        List<Hit> hits = hits(text, question);
        // "والصوديوم", "وبالسكر", "للهيموغلوبين": retry a joined conjunction/preposition prefix only where the whole word
        // did not match, and keep the retry only when a biomarker name then starts exactly at that word.
        String deprefixed = withoutJoinedPrefixes(text, hits, question);
        if (!deprefixed.equals(text)) {
            text = deprefixed;
            hits = hits(text, question);
        }
        hits.sort(Comparator.comparingInt((Hit h) -> h.end() - h.start()).reversed().thenComparingInt(Hit::start));
        List<Hit> selected = new ArrayList<>();
        boolean ambiguous = false;
        for (Hit hit : hits) {
            if (selected.stream().anyMatch(h -> hit.start() < h.end() && h.start() < hit.end())) continue;
            selected.add(hit);
            ambiguous |= hit.codes().size() != 1;
        }
        selected.sort(Comparator.comparingInt(Hit::start));
        Set<String> result = new LinkedHashSet<>();
        selected.forEach(h -> result.addAll(h.codes()));
        if (text.matches(".*\\bfasting and random (?:blood )?(?:glucose|sugar)\\b.*")
                || text.matches(".*(?:الصائم|الصايم) و?العشوائي.*")) {
            result.add("GLUCOSE_FASTING"); result.add("GLUCOSE_RANDOM"); result.remove("GLUCOSE_UNSPECIFIED");
        }
        // An unsupported modifier must not degrade to a plausible parent measurement.
        ambiguous |= text.contains("vitamin k") || text.contains("procalcitonin")
                || text.matches(".*\\bpdw sd\\b.*") || text.matches(".*\\bionized calcium\\b.*")
                || ((text.matches(".*\\brdw\\b.*") || text.contains("red cell distribution width"))
                        && result.stream().noneMatch(c -> c.equals("RDW_CV") || c.equals("RDW_SD")))
                || (text.contains(" ratio") && result.stream().noneMatch(c -> c.endsWith("_RATIO")));
        return new Match(result, ambiguous);
    }

    /**
     * The normalized words of the question that are not part of any biomarker name (after the same joined-prefix
     * retry as {@link #match}). Used only to find a test name the lexicon does not know; never for routing.
     */
    public static List<String> unmatchedWords(String question) {
        String text = normalize(question);
        List<Hit> hits = hits(text, question);
        String deprefixed = withoutJoinedPrefixes(text, hits, question);
        if (!deprefixed.equals(text)) {
            text = deprefixed;
            hits = hits(text, question);
        }
        List<String> words = new ArrayList<>();
        var matcher = WORD.matcher(text);
        while (matcher.find()) {
            int start = matcher.start(), end = matcher.end();
            if (hits.stream().noneMatch(h -> h.start() < end && start < h.end())) words.add(matcher.group());
        }
        return words;
    }

    private static List<Hit> hits(String text, String question) {
        List<Hit> hits = new ArrayList<>();
        for (Alias alias : ALIASES) {
            if ((alias.text().length() <= 2 || GUARDED.contains(alias.text())) && !LAB_CONTEXT.matcher(text).find()
                    && !Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(alias.text().toUpperCase(Locale.ROOT))
                            + "(?![\\p{L}\\p{N}])").matcher(question == null ? "" : question).find()) continue;
            var matcher = alias.pattern().matcher(text);
            while (matcher.find()) hits.add(new Hit(matcher.start(), matcher.end(), alias.codes()));
        }
        return hits;
    }

    /**
     * Arabic words joined to a leading و (optionally وال / وب / ول) or to لل ("بالنسبة للهيموغلوبين"). A word that
     * matched as a whole is never changed, so words that start with و themselves (وظائف، وزن، وش، ولادة) keep their
     * meaning; a prefix is dropped only when a biomarker name then starts exactly at that word.
     */
    private static String withoutJoinedPrefixes(String text, List<Hit> wholeWordHits, String question) {
        var words = WORD.matcher(text);
        StringBuilder out = new StringBuilder();
        int cursor = 0;
        while (words.find()) {
            String word = words.group();
            int start = words.start(), end = words.end();
            out.append(text, cursor, start);
            cursor = end;
            boolean covered = wholeWordHits.stream().anyMatch(h -> h.start() < end && start < h.end());
            String replacement = word;
            if (!covered) {
                for (String candidate : prefixCandidates(word, afterBinNisba(out))) {
                    if (!startsAliasWord(candidate)) continue;
                    int at = out.length();
                    String trial = out + candidate + text.substring(end);
                    if (hits(trial, question).stream().anyMatch(h -> h.start() == at)) { replacement = candidate; break; }
                }
            }
            out.append(replacement);
        }
        return out.append(text.substring(cursor)).toString();
    }

    /**
     * و, وب, ول (وال keeps its article). لل is read as ال only after a joined و ("وللصوديوم") or after بالنسبة
     * ("وبالنسبة للهيموغلوبين"); elsewhere ("العدد الفعلي للعدلات") it is left alone.
     */
    private static List<String> prefixCandidates(String word, boolean afterBinNisba) {
        List<String> candidates = new ArrayList<>();
        if (word.length() > 2 && word.charAt(0) == 'و') {
            String rest = word.substring(1);
            candidates.add(rest);
            if (rest.length() > 2 && (rest.charAt(0) == 'ب' || rest.charAt(0) == 'ل')) candidates.add(rest.substring(1));
        }
        List<String> doubled = new ArrayList<>(candidates);
        if (afterBinNisba) doubled.add(0, word);
        for (String candidate : doubled)
            if (candidate.length() > 3 && candidate.startsWith("لل")) candidates.add("ال" + candidate.substring(2));
        return candidates;
    }

    private static boolean afterBinNisba(CharSequence before) {
        String text = before.toString().stripTrailing();
        return text.endsWith("بالنسبة") || text.endsWith("بالنسبه");
    }

    private static boolean startsAliasWord(String candidate) {
        return ALIAS_FIRST_WORDS.contains(candidate)
                || (candidate.startsWith("ال") && ALIAS_FIRST_WORDS.contains(candidate.substring(2)));
    }

    private static Set<String> aliasFirstWords() {
        Set<String> words = new HashSet<>();
        for (Alias alias : ALIASES) {
            String first = alias.text().split(" ")[0];
            words.add(first.startsWith("ال") && first.length() > 2 ? first.substring(2) : first);
        }
        return Collections.unmodifiableSet(words);
    }

    public static boolean unsupportedStoredSpecimen(String question) {
        var identities = match(question).codes();
        if (identities.isEmpty()) return false;
        // "حمض البول" is the established uric-acid name, not a urine specimen qualifier.
        String text = normalize(question).replace("حمض البول", "");
        return text.matches(".*\\b(?:urine|csf|body fluid|pleural|peritoneal|synovial)\\b.*")
                || text.contains("بول") || text.contains("سائل") || text.contains("سوائل")
                || (identities.contains("CREATININE") && (text.contains("clearance") || text.contains("تصفية")));
    }

    /** Legacy processed-context codes only; never infer identity from a stored display name. */
    public static String storedCode(String code) {
        if (code == null) return "";
        return switch (code.toUpperCase(Locale.ROOT)) {
            case "HEMOGLOBIN" -> "HGB";
            case "PLATELETS" -> "PLT";
            case "ANC" -> "NEUT_ABS";
            case "HDL" -> "HDL_C";
            case "LDL" -> "LDL_C";
            case "CHOLESTEROL", "CHOLESTEROL_TOTAL" -> "TOTAL_CHOLESTEROL";
            case "TOTAL_BILIRUBIN" -> "BILIRUBIN_TOTAL";
            case "DIRECT_BILIRUBIN" -> "BILIRUBIN_DIRECT";
            case "INDIRECT_BILIRUBIN" -> "BILIRUBIN_INDIRECT";
            case "GLUCOSE" -> "GLUCOSE_UNSPECIFIED";
            default -> code.toUpperCase(Locale.ROOT);
        };
    }

    /** Fixed catalog-derived topic text, never a history value, identifier, or stored label. */
    public static String topic(String code) {
        return switch (code) {
            case "HGB" -> "hemoglobin";
            case "HBA1C" -> "HbA1c";
            case "GLUCOSE_UNSPECIFIED" -> "glucose";
            case "GLUCOSE_FASTING" -> "fasting glucose";
            case "GLUCOSE_RANDOM" -> "random glucose";
            case "TOTAL_CHOLESTEROL" -> "cholesterol";
            case "CREATININE" -> "creatinine";
            case "RDW_CV" -> "RDW-CV";
            case "RDW_SD" -> "RDW-SD";
            case "NEUT_ABS" -> "absolute neutrophil count";
            case "BILIRUBIN_DIRECT" -> "direct bilirubin";
            case "LDL_C" -> "LDL";
            case "HDL_C" -> "HDL";
            default -> { if (!codes().contains(code)) throw new IllegalArgumentException("Unknown chat biomarker."); yield code; }
        };
    }

    private static List<Alias> aliases() {
        Map<String, Set<String>> indexed = new LinkedHashMap<>();
        var definitions = new BiomarkerCatalog().all();
        definitions.forEach(d -> NAMES.put(d.code(), d.displayName()));
        definitions.forEach(d -> {
            add(indexed, d.code(), d.code()); add(indexed, d.code(), d.displayName());
            // Bounded patient terminology; retain the explicit subtype and time qualifier.
            if (d.code().equals("NON_HDL_C")) add(indexed, d.code(), "cholesterol outside HDL");
            if (d.code().equals("GLUCOSE_POSTPRANDIAL_2H")) {
                for (String duration : List.of("two hour", "2 hour")) {
                    for (String measurement : List.of("sugar", "glucose")) {
                        add(indexed, d.code(), duration + " after meal " + measurement);
                    }
                }
            }
            d.aliases().forEach(a -> {
                add(indexed, d.code(), a);
                if (d.code().endsWith("_RATIO")) add(indexed, d.code(), a.replace('/', ' ').replace(':', ' '));
            });
            if (d.code().endsWith("_RATIO")) add(indexed, d.code(), d.displayName().replace('/', ' '));
            if (d.code().endsWith("_PCT")) add(indexed, d.code(), d.displayName() + "%");
            if (d.code().endsWith("_ABS")) definitions.stream()
                    .filter(p -> p.code().equals(d.code().replace("_ABS", "_PCT"))).findFirst().ifPresent(p -> {
                        add(indexed, d.code(), p.displayName() + "#");
                        add(indexed, d.code(), "Absolute " + p.displayName());
                    });
        });
        try (var input = ChatBiomarkerLexicon.class.getResourceAsStream("/ai/chat/arabic-biomarkers.tsv")) {
            if (input == null) throw new IllegalStateException("Missing chat aliases.");
            try (var lines = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                for (String line; (line = lines.readLine()) != null;) {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    String[] entry = line.split("\\t", 2);
                    if (entry.length != 2 || !NAMES.containsKey(entry[0])) throw new IllegalStateException("Invalid chat alias code.");
                    for (String alias : entry[1].split("\\|")) add(indexed, entry[0], alias);
                }
            }
        } catch (java.io.IOException failure) { throw new IllegalStateException("Unable to read chat aliases.", failure); }
        return indexed.entrySet().stream().map(e -> {
            String article = e.getKey().matches("^[\\p{IsArabic}].*") && !e.getKey().startsWith("ال") ? "(?:ال)?" : "";
            String expression = Pattern.quote(e.getKey());
            if (e.getKey().matches("[\\p{IsArabic} ]+")) {
                // Matching only: at most one personal token per existing Arabic word boundary.
                expression = String.join(" (?:عندي |حقي )?", Arrays.stream(e.getKey().split(" "))
                        .map(Pattern::quote).toList());
            }
            return new Alias(e.getKey(), Set.copyOf(e.getValue()), Pattern.compile(
                    "(?<![\\p{L}\\p{N}])" + article + expression + "(?![\\p{L}\\p{N}#%])"));
        }).toList();
    }

    private static void add(Map<String, Set<String>> indexed, String code, String alias) {
        String normalized = normalize(alias);
        if (normalized.isBlank()) throw new IllegalStateException("Empty chat alias.");
        indexed.computeIfAbsent(normalized, ignored -> new LinkedHashSet<>()).add(code);
    }
    private record Alias(String text, Set<String> codes, Pattern pattern) { }
    private record Hit(int start, int end, Set<String> codes) { }
}
