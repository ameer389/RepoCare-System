package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Q9: deterministic detection (EN, MSA, Saudi dialect) of two personal questions that the model must not answer:
 * <ul>
 *   <li>"Is my liver / are my kidneys ok?" ("هل كبدي سليم؟", "كليتي زينة؟", "liver ok?"): answered with the newest liver
 *       (LFT) or kidney (KFT) panel facts and a fixed sentence that lab results alone cannot show organ health.</li>
 *   <li>"Do I have anemia / what type of anemia do I have?" ("وش نوع فقر الدم اللي عندي؟"): answered with the user's
 *       hemoglobin facts and a fixed sentence that whether a condition is present, or its type, cannot be determined
 *       here.</li>
 * </ul>
 * A question that names a lab marker ("is my ALT ok?") is a result question and is not matched.
 */
public final class OrganHealthQuestions {

    public static final String CONDITION_NOTE_EN = "This chat can't tell whether you have a condition or what type it is; "
            + "your doctor can, by looking at all your results and your health history. Here is your latest hemoglobin "
            + "result.";
    public static final String CONDITION_NOTE_AR = "لا يمكن لهذه المحادثة أن تحدد ما إذا كانت لديك حالة صحية أو نوعها؛ "
            + "يستطيع طبيبك ذلك بالاطلاع على جميع نتائجك وتاريخك الصحي. هذه أحدث نتيجة للهيموغلوبين لديك.";

    // All patterns run on EmergencySignalDetector.normalize() output (ة→ه, ى→ي, أ/إ/آ→ا, punctuation removed).
    private static final String AR_STATUS = "(?:سليم|سليمه|سليمين|سليمتين|زين|زينه|زينين|طبيعي|طبيعيه|طبيعيين|كويس|كويسه|تمام"
            + "|بخير|شغال|شغاله|شغالين|يشتغل|تشتغل|يشتغلون|يعمل|تعمل|تعملان|فيه شي|فيها شي|فيهم شي|فيه مشكله|فيها مشكله"
            + "|فيهم مشكله|متعب|تعبان|تعبانه|مريض|مريضه|عليه شي|عليها شي|صحته|صحتها|حالته|حالتها|وضعه|وضعها|بصحه جيده"
            + "|بحاله جيده|متضرر|متضرره|ضعيف|ضعيفه|قوي|قويه)";
    private static final String AR_LIVER = "(?:كبدي|الكبد حقي|الكبد عندي|الكبد لدي|وظايف كبدي|وظيفه كبدي"
            + "|وظايف الكبد (?:عندي|حقتي|لدي|حقي))";
    private static final String AR_KIDNEY = "(?:كليتي|كليتيني|كليتاي|كلاويي|كلاوي حقتي|كلاوي عندي|الكلي حقتي|الكلي عندي"
            + "|الكلي لدي|الكليتين حقتي|وظايف كليتي|وظايف كلاويي|وظايف الكلي (?:عندي|حقتي|لدي|حقي))";
    private static final String EN_STATUS = "(?:ok|okay|fine|healthy|normal|good|alright|all right|working|functioning"
            + "|damaged|failing|in good shape|in good condition|doing)";
    private static final String AR_LEAD = "^(?:(?:و|طيب|يعني|بس|اسالك|سوال) )*(?:هل )?";

    private static Pattern organ(String arabic, String english) {
        return Pattern.compile(AR_LEAD + "(?:و)?" + arabic + "(?: (?:هل|عندي|حقي|لي))?(?: " + AR_STATUS + ")?(?: (?:ولا لا|او لا|ام لا|ولا))?$"
                + "|(?<!\\p{L})" + arabic + "(?!\\p{L})(?: \\S+){0,2} " + AR_STATUS + "(?!\\p{L})"
                + "|\\b(?:is|are) (?:my|the) " + english + "(?: function(?:ing)?| health)? " + EN_STATUS + "\\b"
                + "|\\bhow (?:is|are|s) my " + english + "(?: function(?:ing)?| health| doing)?\\b"
                + "|^(?:is |are )?(?:my )?" + english + "(?: function)? " + EN_STATUS + "$"
                + "|\\bmy " + english + "(?: function)?$");
    }

    /** Lifestyle and cause questions ("how can I keep my kidneys healthy?", "هل الأكل الدهني يضر كبدي؟") are education. */
    private static final Pattern LIFESTYLE = Pattern.compile(
            "\\b(?:keep|protect|improve|support|strengthen|help|helps|good for|bad for|damage|damages|harm|harms|hurt|hurts"
            + "|affect|affects|cleanse|detox|foods?|eat|drink|exercise)\\b"
            + "|(?<!\\p{L})(?:احافظ|نحافظ|حافظ|المحافظه|احمي|يحمي|حمايه|اقوي|يقوي|تقويه|يفيد|تفيد|مفيد|يضر|تضر|يضرون|ضار|اكل|الاكل"
            + "|اكلات|اشرب|شرب|اطعمه|اغذيه|رياضه|تنظيف|ينظف)(?!\\p{L})");

    private static final Pattern LIVER = organ(AR_LIVER, "liver");
    private static final Pattern KIDNEY = organ(AR_KIDNEY, "kidneys?");

    private static final Pattern CONDITION_TYPE = Pattern.compile(
            "(?<!\\p{L})(?:نوع|انواع|سبب|اسباب) (?:ال)?(?:فقر (?:ال)?دم|انيميا|انيميه)(?: \\S+){0,3} (?:عندي|لدي|حقي|معي)(?!\\p{L})"
            + "|(?<!\\p{L})(?:هل )?(?:عندي|لدي|فيني|معي) (?:ال)?(?:فقر (?:ال)?دم|انيميا|انيميه)(?!\\p{L})"
            + "|(?<!\\p{L})(?:هل )?(?:انا )?(?:مصاب|مصابه) ب(?:ال)?(?:فقر (?:ال)?دم|انيميا|انيميه)(?!\\p{L})"
            + "|\\b(?:do|could|might|may) i have (?:an? )?(?:anemia|anaemia)\\b|\\bam i an(?:a)?emic\\b"
            + "|\\b(?:what|which) (?:type|kind|sort) of (?:anemia|anaemia) (?:do i have|have i got|is (?:it|mine)|i have)\\b");

    private OrganHealthQuestions() { }

    /** LFT or KFT for a question about the user's own liver or kidneys that names no lab marker; otherwise empty. */
    public static Optional<String> organPanel(String question) {
        if (question == null || !ChatBiomarkerLexicon.match(question).codes().isEmpty()) return Optional.empty();
        String text = EmergencySignalDetector.normalize(question);
        if (text.isEmpty() || text.split(" ").length > 10 || LIFESTYLE.matcher(text).find()) return Optional.empty();
        if (LIVER.matcher(text).find()) return Optional.of("LFT");
        if (KIDNEY.matcher(text).find()) return Optional.of("KFT");
        return Optional.empty();
    }

    /** True for "do I have anemia?" / "what type of anemia do I have?" in EN or AR, with no other lab marker named. */
    public static boolean conditionTypeQuestion(String question) {
        if (question == null) return false;
        var named = ChatBiomarkerLexicon.match(question).codes();
        if (!named.isEmpty() && !named.equals(java.util.Set.of("HGB"))) return false;
        return CONDITION_TYPE.matcher(EmergencySignalDetector.normalize(question)).find();
    }

    public static String conditionNote(AnswerLanguage language) {
        return language == AnswerLanguage.AR ? CONDITION_NOTE_AR : CONDITION_NOTE_EN;
    }
}
