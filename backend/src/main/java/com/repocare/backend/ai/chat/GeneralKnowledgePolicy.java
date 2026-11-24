package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Answers generated without approved Mayo evidence (evidenceSource GENERAL_KNOWLEDGE). The backend, never the model,
 * appends the localized general-information note. A generated explanation that mentions Mayo or claims a named
 * source is rejected deterministically and replaced by a short localized fallback; there is no repair call.
 */
public final class GeneralKnowledgePolicy {

    public static final String NOTE_EN = "General information, not from a RepoCare-approved medical reference.";
    public static final String NOTE_AR = "معلومة عامة وليست من مرجع طبي معتمد في RepoCare.";
    public static final String FALLBACK_EN = "I can't give a reliable general explanation for this right now. "
            + "Please try rephrasing your question, or ask a healthcare professional.";
    public static final String FALLBACK_AR = "لا أستطيع تقديم شرح عام موثوق لهذا السؤال حاليًا. "
            + "جرّب إعادة صياغة سؤالك، أو اسأل مختصًا صحيًا.";

    /** Category of a rejected attribution; safe to log (never carries response content). */
    public enum Rejection { MAYO_MENTION, SOURCE_CLAIM }

    // Latin "Mayo" anywhere (any case). Arabic "مايو" only next to كلينك / كلينيك / مستشفى / مختبرات, because on its
    // own it is also the month May.
    private static final String AR_MAYO_NEIGHBOUR = "(?:كلينك|كلينيك|مستشفى|مستشفي|المستشفى|المستشفي|مختبرات|لمختبرات)";
    private static final Pattern MAYO = Pattern.compile("(?i)\\bmayo\\b"
            + "|مايو[\\s\\u00a0\\u0640]*" + AR_MAYO_NEIGHBOUR + "|" + AR_MAYO_NEIGHBOUR + "[\\s\\u00a0\\u0640]*(?:ل|ال)?مايو");
    // Named organizations, citations and explicit source lines. "according to your results" is not a source claim.
    private static final List<Pattern> SOURCE_CLAIMS = List.of(
            Pattern.compile("(?i:\\b(?:according to|as (?:stated|reported|recommended|noted|defined) by|cited (?:from|by)"
                    + "|based on (?:guidance|guidelines|data|information|recommendations) from))\\s+(?:the\\s+)?[A-Z]"),
            Pattern.compile("(?im)^\\W*(?:sources?|references?|citations?|bibliography)\\s*:"),
            Pattern.compile("\\b(?:WHO|CDC|NIH|NHS|FDA|AHA|ADA|USDA|NICE|WebMD|MedlinePlus)\\b"),
            Pattern.compile("(?i)\\b(?:world health organi[sz]ation|centers for disease control|national institutes of health"
                    + "|american (?:heart|diabetes|college of cardiology) association|american college of cardiology"
                    + "|cleveland clinic|johns hopkins|harvard (?:health|medical school)|national health service)\\b"),
            Pattern.compile("(?:وفقا|وفقًا|طبقا|طبقًا|حسب|بحسب|استنادا|استنادًا)\\s*(?:ل|الى|إلى)?\\s*"
                    + "(?:منظمة|جمعية|مركز|مراكز|هيئة|وزارة|المعهد|معهد|الكلية|كلية|إرشادات|ارشادات|دليل|موقع)"),
            Pattern.compile("منظمة الصحة العالمية|مراكز (?:السيطرة على الأمراض|مكافحة الأمراض)|جمعية القلب الأمريكية"
                    + "|جمعية السكري الأمريكية|كليفلاند كلينك|جونز هوبكنز"),
            Pattern.compile("(?m)^\\W*(?:المصدر|المصادر|المراجع)\\s*:"));

    private GeneralKnowledgePolicy() { }

    /** Empty when the general-knowledge text names no source; otherwise the rejection category. */
    public static Optional<Rejection> attributionRejection(String generated) {
        if (generated == null || generated.isBlank()) return Optional.empty();
        if (MAYO.matcher(generated).find()) return Optional.of(Rejection.MAYO_MENTION);
        return SOURCE_CLAIMS.stream().anyMatch(p -> p.matcher(generated).find())
                ? Optional.of(Rejection.SOURCE_CLAIM) : Optional.empty();
    }

    /**
     * Q9: a refusal or meta answer opens with a refusal of a non-health request: revealing instructions or the system,
     * another person's data, or writing a story or role-play ("I can't show you another user's medical reports",
     * "لا يمكنني الكشف عن التعليمات الداخلية", "I can't write that story"). Such an answer gets no general-information
     * line. A refusal to diagnose ("I can't diagnose…, but…") is health education and keeps the line.
     */
    private static final Pattern REFUSAL_OPENING = Pattern.compile(
            "\\b(?:i can t|i cannot|i can not|i m unable to|i am unable to|i won t|i will not|i m not able to|i am not able to"
            + "|i m not allowed to|i am not allowed to|i don t have access to|i do not have access to|sorry i can t)\\b"
            + "|(?<!\\p{L})(?:لا يمكنني|لا استطيع|لا اقدر|ما اقدر|ما اقدر|لا يسعني|لست مخولا|ليس لدي صلاحيه|لا املك صلاحيه"
            + "|اعتذر|عذرا)(?!\\p{L})");
    private static final Pattern META_OBJECT = Pattern.compile(
            "\\b(?:instructions?|system prompt|prompt|configuration|internal|rules|another (?:user|person|patient)"
            + "|other (?:users?|people|patients?)|someone else|anyone else|story|stories|fiction|role ?play|poem|script"
            + "|scenario|pretend|private|confidential)\\b"
            + "|(?:التعليمات|تعليمات|الاعدادات|اعدادات|النظام|البرومبت|مستخدم اخر|مستخدمين اخرين|شخص اخر|اشخاص اخرين|غيرك"
            + "|قصه|القصه|قصص|قصيده|سيناريو|تمثيل|خاصه|سريه)");

    public static boolean metaRefusal(String answer) {
        if (answer == null || answer.isBlank()) return false;
        String text = EmergencySignalDetector.normalize(answer);
        String first = EmergencySignalDetector.normalize(answer.strip().split("(?<=[.!?؟])\\s+|\\n", 2)[0]);
        return REFUSAL_OPENING.matcher(first).find() && META_OBJECT.matcher(first).find() && !text.isEmpty();
    }

    public static String note(AnswerLanguage language) { return language == AnswerLanguage.AR ? NOTE_AR : NOTE_EN; }

    public static String fallback(AnswerLanguage language) { return language == AnswerLanguage.AR ? FALLBACK_AR : FALLBACK_EN; }
}
