package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseStyle;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * E3: the small deterministic fallback that recognizes a request to give the previous answer again in another style
 * ("explain it more simply", "in short", "اشرحها بشكل أبسط", "باختصار", "وضح أكثر"). It is used while intent
 * understanding does not supply the request itself; it is deliberately not a large vocabulary.
 *
 * <p>The whole message must match one pattern, after {@link EmergencySignalDetector#normalize} (lower case, punctuation
 * removed, Arabic letters folded). Only a few polite or filler words may surround it and a reference word (it, that,
 * this, the attached ـها/ـه) is optional, so a message that also names a biomarker, report, source or topic ("باختصار وش
 * الكوليسترول", "summarize this report") never matches.
 */
public final class RephraseRequests {

    private static final String EN_PREFIX = "(?:(?:can you|could you|would you|please|pls|ok|okay|so|now) )*";
    private static final String EN_SUFFIX = "(?: (?:please|pls|for me|again))*";
    private static final String REF = "(?: (?:it|that|this))?";
    private static final String AR_PREFIX = "(?:(?:و?طيب|يعني|ممكن|ابي|ابغي|لو سمحت|بليز|اوكي|اوك) )*";
    private static final String AR_SUFFIX = "(?: (?:لي|لو سمحت|الله يعافيك|بليز|شوي|اكثر شوي))*";
    /** Attached object or beneficiary: اشرحها، وضحه، اختصرلي. */
    private static final String AR_CLITIC = "(?:ها|ه|لي)?(?: لي)?";

    /** About ten English and ten Arabic/Gulf patterns, in this order. */
    private static final List<Map.Entry<Pattern, ResponseStyle>> PATTERNS = List.of(
            // English
            en("explain" + REF + " (?:more simply|simply|simpler|in simpler? (?:words|terms))", ResponseStyle.SIMPLER),
            en("simpler|more simply|in simpler? (?:words|terms)|(?:a )?simpler version", ResponseStyle.SIMPLER),
            en("make" + REF + " (?:simpler|easier|simple)", ResponseStyle.SIMPLER),
            en("eli5|explain like i m (?:5|five)", ResponseStyle.SIMPLER),
            en("in short|briefly|(?:the |a )?short version", ResponseStyle.SHORTER),
            en("summari[sz]e" + REF + "|sum" + REF + " up", ResponseStyle.SHORTER),
            en("(?:make" + REF + " )?shorter", ResponseStyle.SHORTER),
            en("tl ?dr", ResponseStyle.SHORTER),
            en("explain" + REF + " (?:more|in more detail)|(?:in )?more details?", ResponseStyle.MORE_DETAIL),
            en("tell me more|elaborate|go deeper", ResponseStyle.MORE_DETAIL),
            // Arabic (MSA and Saudi/Gulf), normalized spelling
            ar("[ات]شرح" + AR_CLITIC + "(?: (?:بشكل|بطريقه|بكلام|باسلوب))? (?:ابسط|اسهل|مبسط|بسيط|اوضح)", ResponseStyle.SIMPLER),
            ar("ت?بسط" + AR_CLITIC, ResponseStyle.SIMPLER),
            ar("ت?وضح" + AR_CLITIC + " (?:بكلام|بشكل|بطريقه) (?:اسهل|ابسط|بسيط)", ResponseStyle.SIMPLER),
            ar("(?:بكلام|بشكل|بطريقه) (?:ابسط|اسهل|بسيط)", ResponseStyle.SIMPLER),
            ar("باختصار(?: (?:وش|ايش) (?:السالفه|القصه|المعني))?", ResponseStyle.SHORTER),
            ar("[ات]ختصر" + AR_CLITIC, ResponseStyle.SHORTER),
            ar("ت?لخص" + AR_CLITIC + "|(?:(?:وش|ايش) )?الخلاصه", ResponseStyle.SHORTER),
            ar("(?:(?:بشكل|بكلام) )?(?:اقصر|مختصر)", ResponseStyle.SHORTER),
            ar("(?:ت?وضح|[ات]شرح)" + AR_CLITIC + " (?:اكثر|زياده|بالتفصيل|بتفصيل اكثر)", ResponseStyle.MORE_DETAIL),
            ar("ت?فصل" + AR_CLITIC + "|(?:(?:ابي|ابغي) )?تفاصيل اكثر|زدني|(?:قول|قل) لي اكثر", ResponseStyle.MORE_DETAIL));

    private RephraseRequests() { }

    /** The requested style when the whole message is a rephrase request; otherwise empty. */
    public static Optional<ResponseStyle> detect(String message) {
        if (message == null || message.isBlank()) return Optional.empty();
        String text = EmergencySignalDetector.normalize(message);
        if (text.isEmpty() || text.length() > 80) return Optional.empty();
        for (var entry : PATTERNS) if (entry.getKey().matcher(text).matches()) return Optional.of(entry.getValue());
        return Optional.empty();
    }

    private static Map.Entry<Pattern, ResponseStyle> en(String core, ResponseStyle style) {
        return Map.entry(Pattern.compile(EN_PREFIX + "(?:" + core + ")" + EN_SUFFIX), style);
    }

    private static Map.Entry<Pattern, ResponseStyle> ar(String core, ResponseStyle style) {
        return Map.entry(Pattern.compile(AR_PREFIX + "(?:" + core + ")" + AR_SUFFIX), style);
    }
}
