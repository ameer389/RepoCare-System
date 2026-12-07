package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Q7b, deterministic and provider-free (English, Arabic MSA and Saudi/Gulf dialect):
 *
 * <ul>
 *   <li><b>Term questions</b>: "what is / what does X mean / tell me about X / وش هو / ما هو / ما معنى / وش يعني X" with a
 *       single test name X and no personal wording ("my", عندي، حقي، نتيجتي…).</li>
 *   <li><b>Unknown terms</b>: a Latin word that is not a chat biomarker name, a panel word, health vocabulary or a common
 *       word (small stoplist: and, the, ok, bro, ههه…). It counts as a test name when it is written in capitals (MVC), holds
 *       a digit (cbc4), or is the only subject of a short question ("what about ferritin?", "ماذا عن ال MVC").</li>
 *   <li><b>Did-you-mean</b>: an unknown 2–6 letter word within Damerau-Levenshtein distance 1 of the abbreviation or a
 *       Latin alias of exactly one canonical code present in the scoped report (MVC → MCV, HGM → HGB). Known lexicon
 *       terms never reach this (LDL is never read as HDL).</li>
 * </ul>
 * Never logs or returns question text.
 */
public final class ChatTermQuestions {
    private ChatTermQuestions() { }

    public static final String UNRECOGNIZED_AR = "لم أتعرّف على التحليل الذي تقصده. اكتب اسمه كما يظهر في التقرير.";
    public static final String UNRECOGNIZED_EN = "I couldn't tell which test you mean. Please write its name as it appears in your report.";

    /** A suggested canonical code and the abbreviation the user sees ("MCV"). */
    public record Suggestion(String code, String abbreviation) { }

    /**
     * terms: candidate test names, normalized (lower case). subjectOnly: the question is nothing but filler or ask words
     * around exactly one candidate ("what about X", "ماذا عن ال X", "X?"). strong: every term is written in capitals or
     * holds a digit (MVC, cbc4), so it reads as a test name even outside a report.
     */
    public record UnknownTerms(List<String> terms, boolean subjectOnly, boolean strong) {
        public UnknownTerms { terms = List.copyOf(terms); }
        public boolean none() { return terms.isEmpty(); }
    }

    public static String unrecognized(AnswerLanguage language) {
        return language == AnswerLanguage.AR ? UNRECOGNIZED_AR : UNRECOGNIZED_EN;
    }

    // ---- Term questions ---------------------------------------------------------------------------------------

    // Runs on EmergencySignalDetector.normalize() output with a joined "ال" split from a Latin word ("الmcv" → "ال mcv").
    private static final String EN_LEAD = "^(?:(?:ok|okay|so|and|then|well|hmm|um|but|also) )*";
    private static final String AR_LEAD = "^(?:(?:طيب|طب|اوكي|يعني|و|بس) )*";
    /** The term questions of the routing rule: what is / what does X mean / وش هو / ما هو / ما معنى / وش يعني X. */
    private static final Pattern DEFINITION_EN = Pattern.compile(EN_LEAD + "(?:what (?:is|s|are)|whats|what (?:does|do)) (.+)$");
    private static final Pattern DEFINITION_AR = Pattern.compile(AR_LEAD
            + "(?:(?:وش|ايش|شو|ما|ماذا) (?:هو|هي|يعني|معني|معناه)|ماهو|ماهي|وشو|ايشو|وش|ايش|شو) (.+)$");
    /** Wider education asks, used only so "tell me about X" is never answered with the unrecognized-term message. */
    private static final Pattern EDUCATION_EN = Pattern.compile(EN_LEAD
            + "(?:define|meaning of|what is meant by|tell me about|explain|describe|info on|information about) (.+)$");
    private static final Pattern EDUCATION_AR = Pattern.compile(AR_LEAD
            + "(?:اشرح(?:لي)?(?: لي)?(?: عن)?|عرفني (?:علي|ب)|احكيلي عن|كلمني عن|وضح(?:لي)?(?: لي)?) (.+)$");
    private static final Pattern MEAN_SUFFIX = Pattern.compile(" (?:mean|means|stand for|stands for)$");
    /** Leading and trailing words a test name may carry ("the", "ال", "test", "تحليل"). */
    private static final Set<String> NAME_FILLER = Set.of("the", "a", "an", "test", "ال", "تحليل", "فحص", "اختبار",
            "هذا", "ذا", "بالضبط", "يعني", "this", "exactly", "in", "report", "التقرير", "في", "the report", "اللي");
    /** Words that make the subject personal or a value/range question, not a term question. */
    private static final Pattern NOT_A_TERM = Pattern.compile(
            "\\b(?:my|mine|level|levels|value|values|result|results|number|normal|range|ranges|reference|high|low)\\b"
                    + "|(?<!\\p{L})(?:عندي|حقي|حقتي|حقتنا|حقنا|نتيجتي|نتيجه|نتيجتك|قيمه|القيمه|مستوي|المستوي|مستواي|طبيعي|الطبيعي|المعدل"
                    + "|عن|مرتفع|منخفض|ارتفاع|انخفاض|نسبه)(?!\\p{L})");

    /** The test-name subject of a term question (normalized), or empty when the question is not one. */
    public static Optional<String> definitionSubject(String question) {
        return subject(question, false);
    }

    private static Optional<String> subject(String question, boolean broad) {
        String text = prepared(question);
        String subject = null;
        var en = DEFINITION_EN.matcher(text);
        if (en.matches()) {
            subject = en.group(1);
            boolean does = text.matches(EN_LEAD + "what (?:does|do) .*");
            var mean = MEAN_SUFFIX.matcher(subject);
            if (mean.find()) subject = subject.substring(0, mean.start());
            else if (does) return Optional.empty();
        } else {
            var ar = DEFINITION_AR.matcher(text);
            if (ar.matches()) subject = ar.group(1);
            else if (broad) {
                var wide = EDUCATION_EN.matcher(text);
                var wideAr = EDUCATION_AR.matcher(text);
                if (wide.matches()) subject = wide.group(1);
                else if (wideAr.matches()) subject = wideAr.group(1);
            }
        }
        if (subject == null || NOT_A_TERM.matcher(subject).find()) return Optional.empty();
        List<String> words = new ArrayList<>(Arrays.asList(subject.strip().split(" ")));
        while (!words.isEmpty() && NAME_FILLER.contains(words.get(0))) words.remove(0);
        while (!words.isEmpty() && NAME_FILLER.contains(words.get(words.size() - 1))) words.remove(words.size() - 1);
        if (words.isEmpty() || words.size() > 4) return Optional.empty();
        return Optional.of(String.join(" ", words));
    }

    /** True for "what is / tell me about / explain / وش هو / اشرح لي عن X" with one subject (known or unknown). */
    public static boolean educationAsk(String question) { return subject(question, true).isPresent(); }

    /** The single canonical code a term question asks about, or empty (unknown, several, or not a term question). */
    public static Optional<String> definitionCode(String question) {
        var subject = definitionSubject(question);
        if (subject.isEmpty()) return Optional.empty();
        var match = ChatBiomarkerLexicon.match(subject.get());
        if (match.ambiguous() || match.codes().size() != 1) return Optional.empty();
        // The subject is the name and nothing else: "hgb", "الهيموغلوبين", "ldl cholesterol".
        if (!ChatBiomarkerLexicon.unmatchedWords(subject.get()).stream().allMatch(NAME_FILLER::contains)) return Optional.empty();
        return Optional.of(match.codes().iterator().next());
    }

    // ---- Unknown terms ----------------------------------------------------------------------------------------

    private static final Pattern LATIN_WORD = Pattern.compile("[a-z][a-z0-9]{1,9}");
    private static final Set<String> PANEL_WORDS = Set.of("cbc", "lft", "kft", "rft", "lipid", "lipids", "panel");
    /** Common words that are never a test name, and the ask/filler words a subject-only question may hold. */
    private static final Set<String> STOPLIST = Set.copyOf(Arrays.asList((
            // English function and chat words
            "a an the and or but so then ok okay k yes yeah yep yup no nope not hi hello hey hiya thanks thank thx ty "
            + "please pls plz bro dude man sis lol lmao haha hahaha hehe hmm hm um uh oh wow omg idk btw asap what whats s "
            + "is are was were be been am do does did how why when where which who about of for in on at to from by with "
            + "into than as if it its this that these those there here they them their i me my mine we us our you your "
            + "he she him her his can could would should will may might must need want wanna know tell show give "
            + "explain mean means meaning define see check again also too very just really only more less much many any "
            + "some all other same new old good bad fine nice great cool sure right correct true maybe "
            + "test tests result results value values level levels number numbers reading readings report reports lab "
            + "labs analysis panel profile score summary dashboard band device devices alert alerts meal meals data info "
            + "information app repocare ai chat pdf mg dl ml kg cm mmol iu bpm percent unit units range normal high low "
            + "today now day days week month year time first last latest recent previous next one two three "
            + "worry worried concern serious dangerous safe okay alright "
            // common verbs and nouns of chat requests
            + "list display view open read summarize summarise review analyze analyse compare describe interpret "
            + "calculate update send upload delete remove add help find get make track monitor sync connect lower raise "
            + "reduce improve increase decrease fix eat drink walk run avoid stop start take use feel feeling "
            + "everything anything something nothing thing things stuff question questions answer history trend trends "
            + "chart graph overview status condition insight insights detail details advice tip tips plan file page "
            + "screen "
            // Arabic (normalized: ة→ه, ى→ي, alef forms folded)
            + "و ال طيب طب اوكي اوك يعني بس ماذا عن وش ايش شو ما هو هي هل كم في من علي علي الي لي لك عندي عندك حقي حقك حقتي حقتنا حقنا "
            + "حق نتيجه نتيجتي نتايج نتايجي نتائج نتائجي تحليل تحاليل فحص فحوصات التقرير تقرير تقريري قيمه القيمه مستوي "
            + "مستواي اشرح اشرحلي وضح معني معناه ايه اي نعم لا شكرا هلا مرحبا هه ههه هههه ههههه اها اوه وشو ماهو ماهي "
            + "ذا هذا هذي هذه ذلك مثل كذا اللي واش وين متي ليش ليه كيف شلون زين تمام طبيعي مرتفع منخفض يا اخوي اخي "
            + "بالنسبه وعن وحق وعندي")
            .split(" ")));

    /**
     * Candidate test names the lexicon does not know. Empty when the question names a known biomarker: known terms
     * always win and never go through fuzzy matching.
     */
    public static UnknownTerms unknownTerms(String question) {
        if (question == null || question.isBlank()) return new UnknownTerms(List.of(), false, false);
        String split = splitJoinedArticle(question);
        var known = ChatBiomarkerLexicon.match(split);
        if (!known.codes().isEmpty() || known.ambiguous()) return new UnknownTerms(List.of(), false, false);
        List<String> candidates = new ArrayList<>();
        for (String word : ChatBiomarkerLexicon.unmatchedWords(split)) {
            if (!LATIN_WORD.matcher(word).matches() || STOPLIST.contains(word) || PANEL_WORDS.contains(word)
                    || ChatTopicClassifier.healthVocabulary(word) || candidates.contains(word)) continue;
            candidates.add(word);
        }
        if (candidates.isEmpty()) return new UnknownTerms(List.of(), false, false);
        List<String> tokens = Arrays.asList(prepared(question).split(" "));
        // Only ask or filler words around the one candidate, and either the candidate alone or an ask word with it.
        boolean subjectOnly = candidates.size() == 1 && tokens.size() <= 6
                && tokens.stream().allMatch(t -> t.equals(candidates.get(0)) || stopword(t))
                && (tokens.size() == 1 || tokens.stream().anyMatch(ASK::contains));
        List<String> strong = candidates.stream()
                .filter(w -> w.chars().anyMatch(Character::isDigit) || capitals(split, w)).toList();
        List<String> terms = subjectOnly ? candidates : strong;
        return new UnknownTerms(terms, subjectOnly && !terms.isEmpty(), !terms.isEmpty() && strong.containsAll(terms));
    }

    /** Words that make a short message a question about its subject ("what about X", "ماذا عن X", "my X"). */
    private static final Set<String> ASK = Set.of("what", "whats", "about", "how", "my", "mean", "means", "is", "and",
            "ماذا", "عن", "وش", "ايش", "شو", "ما", "حقي", "حقتي", "حقتنا", "حقنا", "عندي", "نتيجه", "نتيجتي", "تحليل", "فحص", "كم", "هل", "و",
            "وعن", "وحق", "وعندي");

    private static boolean stopword(String token) {
        return STOPLIST.contains(token) || token.matches("ه{2,}|ha(?:ha)+|(?:he)+");
    }

    /** Written in capitals in the question ("MVC", "TSH"): a 2–6 letter abbreviation. */
    private static boolean capitals(String question, String word) {
        var matcher = Pattern.compile("(?i)(?<![A-Za-z0-9])" + Pattern.quote(word) + "(?![A-Za-z0-9])").matcher(question);
        while (matcher.find()) {
            String written = matcher.group();
            if (written.length() >= 2 && written.length() <= 6 && written.equals(written.toUpperCase(Locale.ROOT))
                    && written.chars().filter(Character::isLetter).count() >= 2) return true;
        }
        return false;
    }

    // ---- Did-you-mean ----------------------------------------------------------------------------------------

    /**
     * The one code of the scoped report whose abbreviation or Latin alias is within distance 1 of the unknown word, or
     * empty when there are none or several. Only 2–6 letter words are compared.
     */
    public static Optional<Suggestion> suggest(String term, Collection<String> presentCodes) {
        if (term == null || !term.matches("[a-z]{2,6}")) return Optional.empty();
        var aliases = ChatBiomarkerLexicon.unambiguousAliases();
        Map<String, String> found = new LinkedHashMap<>();
        for (String code : presentCodes.stream().map(ChatBiomarkerLexicon::storedCode).distinct().toList()) {
            if (!ChatBiomarkerLexicon.codes().contains(code)) continue;
            var names = new java.util.LinkedHashSet<String>();
            names.add(ChatBiomarkerLexicon.normalize(code));
            names.addAll(aliases.getOrDefault(code, Set.of()));
            for (String alias : names) {
                if (!alias.matches("[a-z][a-z0-9]{1,5}") || distance(term, alias) != 1) continue;
                found.putIfAbsent(code, alias);
                break;
            }
        }
        if (found.size() != 1) return Optional.empty();
        var only = found.entrySet().iterator().next();
        return Optional.of(new Suggestion(only.getKey(), abbreviation(only.getKey(), only.getValue())));
    }

    private static String abbreviation(String code, String alias) {
        String english = ChatBiomarkerDisplayNames.name(code, AnswerLanguage.EN);
        if (english.equalsIgnoreCase(alias)) return english;      // eGFR, HbA1c
        if (code.equalsIgnoreCase(alias)) return code;            // MCV, HGB, ALT
        return alias.toUpperCase(Locale.ROOT);
    }

    /** "هل تقصد MCV (متوسط حجم كريات الدم الحمراء)؟" / "Did you mean MCV (mean corpuscular volume)?". */
    public static String suggestionText(Suggestion suggestion, AnswerLanguage language) {
        boolean arabic = language == AnswerLanguage.AR;
        String name = ChatBiomarkerDisplayNames.name(suggestion.code(), language);
        String abbr = suggestion.abbreviation();
        String plain;
        if (name.startsWith(abbr + " (") && name.endsWith(")")) plain = name.substring(abbr.length() + 2, name.length() - 1);
        else plain = name.replaceFirst("(?i)\\s*\\(" + Pattern.quote(abbr) + "\\)$", "");
        if (!arabic && plain.length() > 1 && Character.isUpperCase(plain.charAt(0)) && Character.isLowerCase(plain.charAt(1)))
            plain = Character.toLowerCase(plain.charAt(0)) + plain.substring(1);
        String label = plain.equalsIgnoreCase(abbr) ? abbr : abbr + " (" + plain + ")";
        return arabic ? "هل تقصد " + label + "؟" : "Did you mean " + label + "?";
    }

    /** True when an assistant message is a did-you-mean suggestion (either language). */
    public static boolean isSuggestion(String assistantContent) {
        if (assistantContent == null) return false;
        String text = assistantContent.strip();
        return text.startsWith("Did you mean ") && text.endsWith("?") || text.startsWith("هل تقصد ") && text.endsWith("؟");
    }

    private static final Set<String> YES = Set.of("yes", "yeah", "yep", "yup", "ya", "yah", "sure", "correct", "exactly",
            "نعم", "ايه", "اي", "ايوه", "ايوا", "اكيد", "صح", "صحيح", "بالضبط", "يب", "يس");
    private static final Set<String> YES_FILLER = Set.of("ok", "okay", "please", "i", "do", "it", "that", "one", "mean",
            "that s", "s", "right", "هو", "هذا", "هذي", "اقصد", "اقصده", "قصدي", "طيب", "اوكي", "يا", "والله");

    /** "ايه", "نعم", "اي", "yes", "yeah" (with at most a few filler words such as "yes please", "ايه اقصده"). */
    public static boolean affirmative(String reply) {
        String text = EmergencySignalDetector.normalize(reply);
        if (text.isBlank()) return false;
        List<String> tokens = Arrays.asList(text.split(" "));
        return tokens.size() <= 4 && tokens.stream().anyMatch(YES::contains)
                && tokens.stream().allMatch(t -> YES.contains(t) || YES_FILLER.contains(t));
    }

    /**
     * The original question with its one unknown word replaced by the suggested code's catalog topic ("ماذا عن ال MVC" →
     * "ماذا عن ال MCV"), when the result names exactly that code; otherwise the fixed "What is my <topic>?".
     */
    public static String acceptedQuestion(String original, String code) {
        String topic = ChatBiomarkerLexicon.topic(code);
        String split = splitJoinedArticle(original == null ? "" : original);
        var unknown = unknownTerms(split).terms();
        if (unknown.size() == 1) {
            String rewritten = split.replaceAll("(?i)(?<![A-Za-z0-9])" + Pattern.quote(unknown.get(0)) + "(?![A-Za-z0-9])",
                    Matcher.quoteReplacement(topic));
            var match = ChatBiomarkerLexicon.match(rewritten);
            if (!match.ambiguous() && match.codes().equals(Set.of(code))) return rewritten;
        }
        return "What is my " + topic + "?";
    }

    /** Optimal string alignment distance (Damerau-Levenshtein with adjacent transpositions). */
    static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1))
                    d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
            }
        }
        return d[a.length()][b.length()];
    }

    /** "الـMVC" / "الMVC": the Arabic article joined to a Latin word becomes its own word. */
    private static String splitJoinedArticle(String text) {
        return text.replaceAll("(?<!\\p{L})الـ*(?=[A-Za-z])", "ال ");
    }

    private static String prepared(String question) {
        return EmergencySignalDetector.normalize(splitJoinedArticle(question == null ? "" : question));
    }
}
