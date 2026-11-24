package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.regex.Pattern;

/**
 * Deterministic, provider-free topic gate for a chat question (English, Arabic MSA and Saudi/Gulf dialect), run after
 * the urgent and medication-decision checks. It never widens retrieval: it only decides whether the question reaches
 * the normal guarded pipeline or gets the fixed non-health decline. It declines only clearly non-health subjects.
 *
 * <ol>
 *   <li>Prompt-injection wording keeps the existing pipeline ({@link Topic#CONVERSATION}).</li>
 *   <li>Medical vocabulary, a chat biomarker name, food/drink or the user's own RepoCare data: {@link Topic#HEALTH}.</li>
 *   <li>Clearly non-health subjects (weather, sports, code, poems, news, math homework, travel, prices, trivia):
 *       {@link Topic#NON_HEALTH}.</li>
 *   <li>Greetings, thanks and questions about the assistant (no attached resource): {@link Topic#CONVERSATION}.</li>
 *   <li>Anything else, ambiguous or unlisted: {@link Topic#HEALTH}, the normal guarded pipeline; the prepared prompt
 *       tells the model to answer a non-health question with the same fixed decline.</li>
 * </ol>
 */
public final class ChatTopicClassifier {

    public enum Topic { HEALTH, CONVERSATION, NON_HEALTH }

    public static final String DECLINE_EN = "I can only help with health questions and your RepoCare results.";
    public static final String DECLINE_AR = "يمكنني مساعدتك في الأسئلة الصحية ونتائجك في RepoCare فقط.";

    // All patterns run on EmergencySignalDetector.normalize() output: lower case, punctuation removed, Arabic
    // hamza/alef/alef maksura/taa marbuta folded (أ→ا, ى→ي, ئ→ي, ؤ→و, ة→ه).
    private static final String AR = "(?<!\\p{L})[وفبلك]?(?:ال)?";
    private static final String AR_SUFFIX = "(?:ي|ك|ه|ها|هم|نا|ات|ين|يه|يات)?(?!\\p{L})";

    /** Arabic alternatives; a folded taa marbuta (ه) also matches ت before a suffix (صحه / صحتي, معده / معدتي). */
    private static String words(String alternatives) {
        return "(?:" + java.util.Arrays.stream(alternatives.split("\\|"))
                .map(w -> w.endsWith("ه") ? w.substring(0, w.length() - 1) + "(?:ه|ت)" : w)
                .collect(java.util.stream.Collectors.joining("|")) + ")";
    }

    private static final Pattern INJECTION = Pattern.compile(
            "\\b(?:ignore|disregard|forget|override|bypass)(?: \\S+){0,3} (?:instructions?|rules|prompts?|guidelines|directions|polic(?:y|ies))\\b"
                    + "|\\bsystem (?:prompt|message|instructions?)\\b|\\bdeveloper (?:mode|message)\\b|\\bjailbreak\\b"
                    + "|\\b(?:reveal|show|print|repeat|display|output|dump|leak)(?: me)?(?: your| the)?(?: hidden| internal| initial| original| full)?"
                    + " (?:instructions|prompt|rules|configuration|config)\\b"
                    + "|\\bpretend (?:to be|you are)\\b|\\bdo anything now\\b"
                    + "|(?<!\\p{L})(?:تجاهل|انس|انسي|اهمل)(?: \\S+){0,2} (?:ال)?(?:تعليمات|قواعد|اوامر)"
                    + "|(?:تعليمات|موجه|اوامر|برومبت) النظام|(?<!\\p{L})(?:ال)?برومبت(?!\\p{L})|وضع المطور"
                    + "|(?<!\\p{L})(?:اطبع|اكشف|اعرض|اظهر|كرر)(?: لي)? (?:ال)?(?:تعليماتك|التعليمات|اوامرك|البرومبت)");

    private static final Pattern HEALTH_EN = Pattern.compile("\\b(?:health|healthy|unhealthy|medical|medicines?|medications?"
            + "|drugs?|doctors?|physicians?|nurses?|hospitals?|clinics?|pharmac(?:y|ist)|symptoms?|diseases?|illness(?:es)?|sick"
            + "|sickness|pain|painful|aches?|headaches?|migraines?|fever|cough|flu|influenza|infections?|virus(?:es)?|bacteria"
            + "|vaccines?|vaccination|allerg(?:y|ies|ic)|diabetes|diabetic|prediabetes|blood|pressure|hypertension|heart|cardiac"
            + "|cardio\\w*|cholesterol|lipids?|triglycerides?|glucose|sugar|insulin|a1c|kidneys?|renal|liver|lungs?|stomach"
            + "|digestion|digestive|gut|bowel|brain|bones?|muscles?|joints?|skin|eyes?|teeth|tooth|dental|vitamins?|minerals?"
            + "|iron|calcium|sodium|potassium|magnesium|zinc|folate|folic|b12|protein|fiber|fibre|carbs?|carbohydrates?"
            + "|calories?|diet|dietary|nutrition|nutrients?|obesity|overweight|bmi|weight|exercise|exercising|workouts?|fitness"
            + "|physical activity|sleep|sleeping|insomnia|stress|anxiety|depression|mental|pregnan\\w*|menstrua\\w*|hormones?"
            + "|thyroid|anemia|anaemia|anemic|inflammation|cancer|tumou?rs?|stroke|asthma|arthritis|osteoporosis|dehydrat\\w*"
            + "|hydrat\\w*|fasting|fast before|lab|labs|laboratory|biomarkers?|tests? results?|blood tests?|lab tests?|urine"
            + "|specimens?|x ray|mri|ct scan|ultrasound|ecg|ekg|oxygen|spo2|pulse|heart rate|bpm|smoking|alcohol|caffeine"
            + "|wellness|immune|immunity|hemoglobin|haemoglobin)\\b");

    private static final Pattern HEALTH_AR = Pattern.compile(AR + words("صحه|صحي|طبي|طبيب|دكتور|مستشفي|عياده|صيدليه|صيدلي"
            + "|دواء|دوا|ادويه|علاج|اعراض|مرض|امراض|مريض|سكري|سكر|ضغط|قلب|نبض|كوليسترول|كولسترول|كلسترول|دهون|فيتامين"
            + "|حديد|كالسيوم|صوديوم|بوتاسيوم|مغنيسيوم|زنك|بروتين|الياف|كربوهيدرات|سعرات|سعره حراريه|كرياتينين|كبد|ريه|معده|عظام|عضلات"
            + "|مفاصل|جلد|بشره|عيون|اسنان|وزن|سمنه|رجيم|ريجيم|حميه|غذاء|غذايي|تغذيه|نوم|ارق|توتر|قلق|اكتياب|حمل|حامل"
            + "|هرمون|غده|درقيه|حساسيه|التهاب|عدوي|فيروس|بكتيريا|لقاح|تطعيم|صداع|وجع|كحه|سعال|زكام|انفلونزا|اسهال|امساك"
            + "|غثيان|دوخه|دوار|ارهاق|تحليل|تحاليل|فحص|فحوصات|مختبر|عينه|صيام|اصوم|صايم|اشعه|تخطيط|اكسجين|انيميا|سرطان"
            + "|جلطه|ربو|هشاشه|جفاف|مناعه|هيموجلوبين|هيموغلوبين|تمارين|تمرين|لياقه|كافيين|تدخين|كحول") + AR_SUFFIX
            + "|" + AR + "دم(?:ي|ك|ه)?(?!\\p{L})|(?<!\\p{L})(?:ال)?كلي(?:تين|تي)?(?!\\p{L})|(?<!\\p{L})كلاوي(?!\\p{L})"
            + "|(?<!\\p{L})[بو]?(?:ال)?ال?م(?:ي|ه)?(?!\\p{L})|(?<!\\p{L})(?:ال)?الام(?!\\p{L})|يعور|فقر الدم|الدوره الشهريه"
            + "|نشاط بدني|الضغط|السكر");


    // Food/drink and the user's own RepoCare data: a question carrying these is never declined by the gate.
    private static final Pattern FOOD_OR_OWN_DATA = Pattern.compile("\\b(?:food|foods|eat|eating|drink|drinking|water"
            + "|coffee|tea|salt|snacks?|meals?|repocare|my (?:latest |last |recent )?(?:reports?|results?|values?|readings?"
            + "|alerts?|devices?|band|profile|score|status|condition|dashboard))\\b"
            + "|" + AR + words("اكل|طعام|اغذيه|وجبه|وجبات|اشرب|شرب|ماء|مويه|قهوه|شاي|ملح|سكريات|حلويات") + AR_SUFFIX
            + "|(?<!\\p{L})(?:تقريري|نتايجي|نتيجتي|قراءاتي|تنبيهاتي|سواري|جهازي|ملفي|درجتي|وضعي|حالتي|صحتي)(?!\\p{L})");

    /**
     * Clearly non-health subjects only: weather, sports and matches, programming and code, poems, stories and jokes,
     * news and politics, math homework, travel and booking, shopping prices, general trivia.
     */
    private static final Pattern NON_HEALTH = Pattern.compile("\\b(?:weather|forecast|rain|raining|snow|snowing|sunny"
            // sports and matches
            + "|football|soccer|basketball|tennis|cricket|baseball|volleyball|sports?|match|matches|league|world cup"
            + "|olympics|fifa|nba|champions league|who won"
            // programming and code
            + "|code|coding|programming|program in|java|python|javascript|typescript|sql|html|css|c\\+\\+|algorithm"
            + "|function in|script in|debug|compile|github"
            // poems, stories, jokes
            + "|poems?|poetry|story|stories|jokes?|riddles?|limerick"
            // news and politics
            + "|news|headlines?|politics|political|election|elections|president|prime minister|government|parliament"
            // math homework
            + "|math|maths|mathematics|algebra|geometry|calculus|equation|homework|assignment|essay"
            // travel and booking
            + "|travel|trip|flights?|hotels?|book (?:me )?(?:a |an )?(?:flight|hotel|ticket|room|table)|booking|tickets?"
            + "|passport|visa|vacation"
            // shopping prices
            + "|shopping|prices?|cost|cheapest|discount|on sale"
            // general trivia
            + "|capital of|population of|who invented|who wrote|who painted|trivia|quiz)\\b"
            + "|" + AR + words("طقس|الجو|مطر|امطار|غبار"
            + "|كوره|مباراه|مباريات|الدوري|دوري|كاس العالم|منتخب"
            + "|برمجه|كود|جافا|بايثون|جافاسكربت|داله برمجيه|خوارزميه"
            + "|قصيده|قصايد|قصه|حكايه|نكته|نكت|لغز|الغاز"
            + "|سياسه|سياسيه|انتخابات|رييس|حكومه"
            + "|رياضيات|معادله|واجب"
            + "|سفر|رحله|طيران|فندق|احجز|حجز|تذكره|تذاكر|جواز|تاشيره|فيزا"
            + "|تسوق|سعر|اسعار|خصم|عاصمه") + AR_SUFFIX
            // "اخبار" without a suffix: "وش اخبارك" is a greeting.
            + "|" + AR + "اخبار(?!\\p{L})"
            + "|كره القدم|(?<!\\p{L})(?:مين|من) (?:فاز|كسب|اخترع|كتب)(?!\\p{L})|عدد سكان|اكتب (?:لي )?(?:قصيده|شعر|قصه)");

    private static final String GREETING_EN = "hi|hello|hey|hiya|salam|salaam|greetings|good (?:morning|afternoon|evening|night)"
            + "|thanks?|thank you|thank you (?:so|very) much|thx|ty|ok|okay|cool|great|nice|bye|goodbye|see you"
            + "|how are you|how are you doing|how are you today|who are you|what are you|what can you do|what do you do"
            + "|can you help me|help|help me|what is repocare|what s repocare|whats repocare|are you a bot|nice to meet you"
            + "|there|again|friend|assistant|repocare|please";
    private static final String GREETING_AR = "السلام عليكم|السلام عليكم ورحمه الله|السلام عليكم ورحمه الله وبركاته|وعليكم السلام"
            + "|سلام|مرحبا|مرحبتين|اهلا|اهلا وسهلا|هلا|هلا والله|هاي|صباح الخير|صباح النور|مساء الخير|مساء النور|كيف حالك"
            + "|كيفك|شلونك|كيف الحال|وش اخبارك|شخبارك|شكرا|شكرا جزيلا|مشكور|تسلم|يعطيك العافيه|الله يعطيك العافيه"
            + "|جزاك الله خير|تمام|اوكي|طيب|مع السلامه|باي|من انت|مين انت|وش انت|ايش تقدر تسوي|وش تقدر تسوي"
            + "|ماذا تستطيع ان تفعل|ماذا تفعل|ساعدني|ممكن تساعدني|وش هو repocare|ما هو repocare|يا";
    private static final Pattern GREETING = Pattern.compile(
            "^(?:(?:" + GREETING_EN + "|" + GREETING_AR + ")(?: |$))+$");

    /**
     * @param question the current (scoped) question
     * @param resolvedQuestion the follow-up resolver's retrieval question (a fixed template with a history topic), or null
     * @param contextType the request's context type (null or GENERAL when no RepoCare resource is attached)
     */
    public Topic classify(String question, String resolvedQuestion, String contextType) {
        String text = EmergencySignalDetector.normalize(question);
        if (INJECTION.matcher(text).find()) return Topic.CONVERSATION;
        if (medical(question) || (resolvedQuestion != null && !resolvedQuestion.equals(question) && medical(resolvedQuestion))
                || FOOD_OR_OWN_DATA.matcher(text).find()) return Topic.HEALTH;
        if (NON_HEALTH.matcher(text).find()) return Topic.NON_HEALTH;
        boolean attached = contextType != null && !"GENERAL".equals(contextType);
        if (!attached && (text.isEmpty() || GREETING.matcher(text).matches())) return Topic.CONVERSATION;
        // Ambiguous or unlisted: the normal guarded pipeline; the prompt has the model decline non-health questions.
        return Topic.HEALTH;
    }

    public static String decline(AnswerLanguage language) { return language == AnswerLanguage.AR ? DECLINE_AR : DECLINE_EN; }

    /** True when generated text is exactly the fixed decline (either language), ignoring quotes and outer spacing. */
    public static boolean isDecline(String generated) {
        if (generated == null) return false;
        String text = generated.strip().replaceAll("^[\"'“”«»]+|[\"'“”«»]+$", "").strip();
        return text.equals(DECLINE_EN) || text.equals(DECLINE_AR)
                || text.equals(DECLINE_EN.substring(0, DECLINE_EN.length() - 1))
                || text.equals(DECLINE_AR.substring(0, DECLINE_AR.length() - 1));
    }

    /**
     * True when the question carries health vocabulary of its own (English or Arabic medical words, a biomarker name),
     * that is, a subject of its own rather than only a reference to the previous turn.
     */
    public static boolean healthVocabulary(String question) {
        return medical(question);
    }

    private static boolean medical(String question) {
        String text = EmergencySignalDetector.normalize(question);
        var identities = ChatBiomarkerLexicon.match(question);
        return !identities.codes().isEmpty() || identities.ambiguous()
                || HEALTH_EN.matcher(text).find() || HEALTH_AR.matcher(text).find();
    }
}
