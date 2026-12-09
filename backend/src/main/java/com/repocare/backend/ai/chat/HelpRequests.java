package com.repocare.backend.ai.chat;

import java.util.List;
import java.util.regex.Pattern;

/**
 * E4c: a generic help or capability request ("can you help me?", "what can you do?", "ممكن تساعدني؟", "ساعدني",
 * "وش تقدر تسوي؟") is answered with a fixed, localized guide instead of being routed as a medical question.
 *
 * <p>A small closed EN/AR/Gulf set, like {@link RephraseRequests}: the whole message must match one pattern after
 * {@link EmergencySignalDetector#normalize} (lower case, punctuation removed, Arabic letters folded). Only greetings,
 * polite words and "with this report" / "في التقرير" may surround it, so a message that names a biomarker, topic or
 * source ("help me understand my LDL", "ممكن تساعدني في فهم الكوليسترول؟") never matches and is routed normally.
 */
public final class HelpRequests {

    private static final String EN_PREFIX = "(?:(?:hi|hello|hey|ok|okay|so|um|please|pls) )*";
    private static final String EN_REPORT = "(?: (?:with|in|on|about) (?:this|the|my) report)?";
    private static final String EN_SUFFIX = "(?: (?:please|pls|thanks|thank you))*";
    private static final String AR_PREFIX = "(?:(?:مرحبا|اهلا|هلا|السلام عليكم|لو سمحت|طيب|يا|اوكي|اوك) )*";
    private static final String AR_REPORT = "(?: (?:في|ب|مع|بخصوص) ?(?:هذا )?(?:التقرير|تقريري))?";
    private static final String AR_SUFFIX = "(?: (?:لو سمحت|الله يعافيك|بليز|يا) ?)*";

    private static final List<Pattern> HELP = List.of(
            // English
            en("help(?: me)?|i need (?:some )?help|(?:can|could) i (?:get|have) (?:some )?help"),
            en("(?:can|could|would|will) you (?:please )?help(?: me)?"),
            en("how (?:can|could|do) you help(?: me)?"),
            en("what (?:can|do|could) you do(?: for me)?|what are you able to do|what can you help (?:me )?with"),
            // Arabic (MSA and Saudi/Gulf), normalized spelling
            ar("ساعدني|ساعدوني"),
            ar("(?:(?:ممكن|تقدر|تقدرين|تقدري|هل يمكنك|يمكنك|هل تستطيع|تستطيع) )?تساعدني"),
            ar("(?:ممكن|هل يمكنك|اريد|ابي|ابغي) مساعدتك|(?:ممكن|هل يمكنك) مساعدتي"),
            ar("(?:ابي|ابغي|اريد|احتاج|محتاج|محتاجه) (?:مساعده|مساعدتك)"),
            ar("(?:وش|ايش|شو|ماذا|ما الذي) (?:تقدر|تقدرين|تستطيع|يمكنك)(?: ان)? (?:تسوي|تفعل|تعمل|تساعدني فيه|تساعدني به)"),
            ar("(?:وش|ايش|شو) تسوي|(?:وش|ايش) شغلك"),
            ar("كيف (?:تقدر|ممكن|يمكنك|تستطيع)(?: ان)? تساعدني"),
            ar("بماذا (?:تستطيع|يمكنك)(?: ان)? (?:مساعدتي|تساعدني)"));

    /** "Explain it" right after the guide: the attached report's summary (the caller's existing route). */
    private static final List<Pattern> EXPLAIN_AFTER_GUIDE = List.of(
            Pattern.compile("(?:(?:ok|okay|so|yes|sure|then|go ahead and) )*explain"
                    + "(?: (?:it|this|that|the report|this report|my report))?(?: (?:please|pls|for me))*"),
            Pattern.compile("(?:(?:طيب|اوكي|اوك|ايه|نعم|يلا|ممكن|اوكيه) )*(?:[ات]شرح|وضح)(?:ه|ها|يه|لي)?(?: لي)?"
                    + "(?: (?:التقرير|هذا التقرير|تقريري))?(?: (?:لو سمحت|الله يعافيك))*"));

    private HelpRequests() { }

    /** True when the whole message is a generic help or capability request. */
    public static boolean detect(String message) {
        String text = normalized(message);
        return text != null && HELP.stream().anyMatch(p -> p.matcher(text).matches());
    }

    /** True when the whole message asks to explain "it" (the report the guide was about): "طيب اشرحه", "explain it". */
    public static boolean explainAfterGuide(String message) {
        String text = normalized(message);
        return text != null && EXPLAIN_AFTER_GUIDE.stream().anyMatch(p -> p.matcher(text).matches());
    }

    private static String normalized(String message) {
        if (message == null || message.isBlank()) return null;
        String text = EmergencySignalDetector.normalize(message);
        return text.isEmpty() || text.length() > 80 ? null : text;
    }

    private static Pattern en(String core) {
        return Pattern.compile(EN_PREFIX + "(?:" + core + ")" + EN_REPORT + EN_SUFFIX);
    }

    private static Pattern ar(String core) {
        return Pattern.compile(AR_PREFIX + "(?:" + core + ")" + AR_REPORT + AR_SUFFIX);
    }
}
