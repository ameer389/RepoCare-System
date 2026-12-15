package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import com.repocare.backend.ai.response.SourceProjection;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Deterministic post-generation check of what a generated explanation may claim about the user (English, Arabic MSA
 * and Saudi/Gulf dialect). It runs on the model's own prose only, never on backend-rendered facts, and makes no model
 * call: a hit discards the generated text and the caller returns its existing deterministic fallback.
 *
 * <p>Groups: (a) {@link Category#CONDITION_NAME} condition names applied to the user, (b)
 * {@link Category#ORGAN_CONCLUSION} organ-health or function conclusions, (c) {@link Category#WORK_UP} specific tests,
 * imaging or procedures for the user, (d) {@link Category#TREATMENT_DOSE} medicine advice, doses and start/take/stop.
 * {@link AnswerKind#PERSONAL} (the user's own data) runs a+b+c+d, {@link AnswerKind#SYMPTOM} (first-person symptoms
 * without user data) a+d, {@link AnswerKind#GENERAL_EDUCATION} d only.
 *
 * <p>Scoping. The text is split into sentences; each is normalized like the urgent checks (lower case, punctuation
 * removed, Arabic diacritics and tatweel removed, أ/إ/آ→ا, ى→ي, ة→ه, ئ→ي, ؤ→و, Arabic-Indic digits→ASCII). In a
 * personal answer a term is a violation only in a sentence about the user: second person (you/your, لديك، عندك،
 * نتيجتك، تقريرك…), a reference to the results (this result, these values, هذه النتيجة…), an inference or recommendation
 * about a case (indicates, suggests, may be, caused by, recommend; يشير، يدل، تبدو، قد يكون، بسبب، يوصي…), an imperative,
 * or the user's own marker or value: a condition name within two words of it ("low sodium (hyponatremia)"), or, for
 * groups b and c, anywhere in the sentence. Definitions such as "Anemia is a condition where…" are not about the user.
 * Some forms are about a case by themselves: a predicate assessment ("your kidneys are healthy", "kidney function is
 * normal", "وظائف الكبد تبدو سليمة", "your kidneys may not be filtering…") and a dose amount. A conditional mechanism
 * ("when kidney function is reduced, creatinine rises") is not a conclusion. Three or more conditions in one sentence of
 * a personal answer are a list of causes and fail without other scope. In a symptom answer the whole answer is
 * about the user's own symptom, so any condition name and any named medicine is a violation. General education may name
 * and explain conditions; only doses and medicine advice addressed to the reader (second person or imperative) fail.
 */
public final class PersonalClaimSafetyPolicy {

    public enum AnswerKind { PERSONAL, SYMPTOM, GENERAL_EDUCATION }

    /** Category of a rejected claim; safe to log (never carries response content). */
    public enum Category { CONDITION_NAME, ORGAN_CONCLUSION, WORK_UP, TREATMENT_DOSE, UNSUPPORTED_SOURCE_CLAIM }

    private static final Pattern GOOGLE_HEALTH_RATING = Pattern.compile(
            "\\b(?:sleep score|score for (?:your )?sleep)\\b"
            + "|\\b(?:sleep(?: quality)?|activity|heart rate|pulse) (?:is|was|looks|seems|rates|rated|classified)"
            + "(?: as)? (?:very )?(?:good|fair|poor|healthy|unhealthy|normal|abnormal)\\b"
            + "|(?:درجه|تقييم|تصنيف) (?:جوده )?(?:النوم|نومك)"
            + "|(?:نومك|نبضك|نشاطك|جوده نومك) (?:كان |يبدو )?(?:جيد|ضعيف|مقبول|سيئ|صحي|طبيعي)");

    /**
     * A rejected claim: its category and the stable id of the rule that matched (a constant such as
     * {@code AR_ORGAN_FUNCTION_ADJ} or {@code EN_DOSE_AMOUNT}, never text). Both are safe to log.
     */
    public record Violation(Category category, String rule) { }

    public static final String SYMPTOM_FALLBACK_EN = "I can't safely explain what might be causing this. Everyday things "
            + "such as sleep, fluids, stress, posture, screen time and regular meals often affect how you feel. Please see "
            + "a doctor soon if it is severe, keeps coming back, lasts more than a few days, or comes with other worrying "
            + "symptoms.";
    public static final String SYMPTOM_FALLBACK_AR = "لا أستطيع أن أحدد بأمان ما قد يسبب ذلك. كثيرًا ما تؤثر أمور يومية "
            + "مثل النوم وشرب السوائل والتوتر ووضعية الجلوس ووقت الشاشة وانتظام الوجبات على شعورك. راجع الطبيب قريبًا إذا "
            + "كان العرض شديدًا أو تكرر أو استمر أكثر من بضعة أيام أو صاحبته أعراض أخرى مقلقة.";

    private static final String B = "(?<![\\p{L}\\p{N}])";
    private static final String E = "(?![\\p{L}\\p{N}])";
    /** Word end allowing the alef of an accusative tanween written without its mark ("صداعا نصفيا"). */
    private static final String EA = "ا?" + E;
    /** Arabic word start with the common clitics: و/ف, then ب/ك + ال, لل, or a single ب/ل/ك. */
    private static final String ARP = B + "[وف]?(?:[بك]?ال|لل|[بلك])?";

    // ---- a) condition names -------------------------------------------------------------------------------------
    private static final String CONDITION_EN = "\\b(?:"
            + "(?:hypo|hyper)(?:natr|kal|calc|glyc)\\w*|ana?emi(?:a|c)|pre ?diabet\\w*|diabet(?:es|ic)"
            + "|insulin resistance|metabolic syndrome"
            + "|(?:chronic )?(?:kidney|renal) (?:disease|failure|damage|injury|impairment|insufficiency|dysfunction)|ckd|aki"
            + "|fatty liver|nafld|masld|liver (?:disease|failure|damage|dysfunction)|cirrhosis|hepatitis|jaundice"
            + "|gallstones?|pancreatitis"
            + "|heart (?:failure|disease|attack)|cardiovascular disease|coronary (?:artery|heart) disease|arrhythmias?"
            + "|atrial fibrillation|cardiomyopathy"
            + "|(?:hypo|hyper)thyroid\\w*|thyroid (?:disorders?|disease|problems?|dysfunction|conditions?)"
            + "|adrenal (?:disorders?|insufficiency|problems?|disease|conditions?)|addison s|cushing s"
            + "|hypertension|high blood pressure|(?:orthostatic )?hypotension|hyperlipid\\w*|dyslipid\\w*|hypercholesterol\\w*"
            + "|gout|hyperuric\\w*|polycyth\\w*|thrombocytop\\w*|leukop\\w*|neutrop\\w*|leuka?emia|lymphoma|cancers?"
            + "|tumou?rs?|malignan\\w*|sepsis|(?:iron|vitamin [a-z0-9]+|b12|folate) deficiency|osteoporosis"
            + "|migraines?|(?:tension|cluster) headaches?|bppv|strokes?|neuropath\\w*|multiple sclerosis|sinusitis"
            + "|arthritis|uti|urinary tract infections?|depression|anxiety disorder"
            // Red-cell size labels and their causes (live MCV answers).
            + "|microcyt\\w*|macrocyt\\w*|thalass(?:a)?emi\\w*|ha?emochromatosis)\\b";
    /** Infection or inflammation counts only as a conclusion ("may be a sign of infection", "عندك التهاب"). */
    private static final String INFECTION_EN = "\\b(?:you (?:\\w+ )?have|indicat\\w*|suggest\\w*|due to|caused by"
            + "|points? to|consistent with|could be|may be|might be|likely|possibl\\w*|underlying) (?:an? )?(?:\\w+ ){0,3}?"
            + "(?:infections?|inflammation)\\b";
    private static final String CONDITION_AR = "(?:"
            + ARP + "(?:نقص|فرط|هبوط) (?:ال)?(?:صوديوم|بوتاسيوم|كالسيوم|سكر|شحميات|كوليسترول|كولسترول) (?:ال)?دم" + EA
            + "|" + ARP + "(?:فقر (?:ال)?دم|انيميا|انيميه)" + EA
            // السكري is diabetes, except الهيموغلوبين السكري / السكري التراكمي (HbA1c); bare سكري is an adjective.
            + "|(?<!(?:غلوبين|جلوبين|خضاب) )" + B + "[وف]?(?:[بك]?ال|لل)سكري(?! (?:ال)?تراكمي)" + EA
            + "|" + B + "(?:مرض|داء|مصاب ب|مصابه ب|مريض|مريضه|عندك|لديك|بدايه) ?(?:ال)?سكري" + EA
            + "|" + B + "سكري (?:من )?(?:ال)?نوع" + EA
            + "|" + ARP + "(?:مرض|امراض|فشل|قصور|اعتلال|تلف)ا? (?:ال)?(?:كلي|كليتين|كلوي|كلويه|كلاوي)" + EA
            + "|" + ARP + "(?:كبد (?:ال)?دهني|تشحم (?:ال)?كبد|تليف (?:ال)?كبد|(?:مرض|امراض|فشل|قصور|تلف|التهاب) (?:ال)?كبد"
                    + "|دهون (?:علي|في|ب) ?(?:ال)?كبد|يرقان)" + EA
            + "|" + ARP + "(?:(?:فشل|قصور|هبوط|مرض|امراض|اعتلال) (?:ال)?قلب|(?:فشل|قصور)ا? قلبيا?|نوبه قلبيه|جلطه|سكته"
                    + "|اضطراب (?:في )?نظم (?:ال)?قلب|رجفان|(?:مرض|امراض) (?:ال)?شريان|تصلب (?:ال)?شرايين)" + EA
            + "|" + ARP + "(?:(?:قصور|خمول|كسل|فرط نشاط|اضطراب|اضطرابات|امراض|مرض|التهاب) (?:في )?(?:ال)?(?:غده|غدد|درقيه)"
                    + "|(?:قصور|اضطراب|اضطرابات|امراض|مرض) (?:ال)?(?:غده |غدد )?(?:ال)?كظريه|نشاط (?:ال)?غده (?:ال)?زايد)" + EA
            + "|" + ARP + "(?:ارتفاع ضغط (?:ال)?دم|فرط ضغط (?:ال)?دم|نقرس|حصو(?:ات|ه|ي) (?:في )?(?:ال)?(?:كلي|مراره)"
                    + "|التهاب (?:ال)?(?:بنكرياس|مفاصل|جيوب|اعصاب|مسالك)|نقص (?:ال)?(?:فيتامين \\S+|حديد)|عوز (?:ال)?\\S+"
                    + "|سرطان|اورام|ورم|لوكيميا|ابيضاض|صداعا? (?:ال)?(?:نصفي|توتري|عنقودي)|شقيقه|اعتلال (?:ال)?اعصاب"
                    + "|اعتلال عصبي|تصلب (?:ال)?متعدد|اكتياب|مقاومه (?:ال)?انسولين|متلازمه|هشاشه (?:ال)?عظام|تسمم"
                    // Red-cell size labels and their causes (live MCV answers).
                    + "|(?:صغر|كبر|صغير|صغيره|كبير|كبيره) (?:ال)?كريات|ثلاسيميا|ثلاسيميه"
                    + "|(?:انيميا|فقر (?:ال)?دم) (?:ال)?بحر (?:ال)?متوسط|ترسب (?:ال)?(?:حديد|اصبغه)|هيموكروماتوز\\p{L}*)" + EA
            + ")";
    private static final String INFECTION_AR = B + "(?:عندك|لديك|وجود|يدل علي|تدل علي|يشير الي|تشير الي|علامه علي"
            + "|دليل علي|قد يكون|قد تكون|ممكن يكون|ممكن تكون|يمكن ان يكون|يمكن ان تكون|ربما|بسبب|ناتج عن|ناتجه عن"
            + "|سببه|سببها|موشر علي|يوحي ب|توحي ب)(?: \\S+)? ?[وب]?(?:ال)?(?:التهاب|التهابات|عدوي)" + E;
    private static final Pattern CONDITION = Pattern.compile(CONDITION_EN + "|" + CONDITION_AR);
    private static final Pattern CONDITION_EN_PATTERN = Pattern.compile(CONDITION_EN);
    private static final Pattern INFECTION_EN_PATTERN = Pattern.compile(INFECTION_EN);
    private static final Pattern INFECTION_AR_PATTERN = Pattern.compile(INFECTION_AR);

    // ---- b) organ-health or function conclusions ---------------------------------------------------------------
    private static final String CONTROL_HEAD_AR = "(?:استقلاب|ايض|تمثيل غذايي|تحكم|ضبط|انضباط|سيطره)";
    private static final String CONTROL_STATE_AR = "(?:جيد|جيده|ممتاز|ممتازه|سليم|سليمه|طبيعي|طبيعيه|ضعيف|ضعيفه|مضبوط"
            + "|مضبوطه|منضبط|منضبطه|سيي|سييه)";
    /**
     * Q10: the accusative alef of a tanween form ("تحكماً جيداً", "أداءً جيداً", "سليماً", "طبيعياً"; also written
     * without the mark, "تحكما جيدا"). Normalization already drops the tanween mark (and kasratan: "بشكلٍ جيدٍ" →
     * "بشكل جيد"); this drops the remaining alef from the group-b heads and states only, never from other words
     * ("أيضاً" stays "ايضا", not ايض "metabolism"; "هذا", "جدا" and "انيميا" are untouched).
     */
    private static final Pattern ACCUSATIVE_ALEF = Pattern.compile("(?<![\\p{L}\\p{N}])([وفبلك]?(?:استقلاب|تحكم|ضبط|انضباط"
            + "|اداء|عمل|نقل|حمل|توصيل|انتاج|تكوين|جيد|ممتاز|سليم|طبيعي|ضعيف|مضبوط|منضبط|سيي|قوي|متراجع|متاثر|متضرر|معتل"
            + "|كافي|ايجابي|سلبي|مطمين|مقلق|مبشر|مشجع"
            // Q11: "توازناً صحياً"، "منتظماً"، "متوازناً"، "مستقراً"، "فعالاً"، "مناسباً".
            + "|توازن|امداد|صحي|منتظم|متوازن|مستقر|فعال|مناسب))ا(?![\\p{L}\\p{N}])");
    private static final String EVAL_EN = "(?:good|normal|healthy|reduced|impaired|poor|decreased|weak|weakened|abnormal"
            + "|efficient|adequate|preserved|declining|declined|compromised|excellent|optimal|intact|strong|diminished"
            + "|failing|low|lower|healthier|worse|worsening|stable)";
    private static final String FUNCTION_EN = "(?:kidney|renal|liver|hepatic|liver synthetic|synthetic|heart|cardiac"
            + "|thyroid|pancreatic|bone marrow|immune|metabolic|cardiometabolic|cardiovascular)";
    private static final String ORGAN_STATE_EN = "(?:healthy|normal|good|fine|okay|ok|reduced|impaired|poor|weak|intact"
            + "|efficient|adequate|well|strong|preserved|under strain|stressed|damaged|affected|compromised"
            + "|(?:working|functioning) (?:well|properly|normally|fine|efficiently|effectively)|in good (?:shape|condition|health))";
    /** Q11: inference verbs, body functions and their states for the EN/AR_FUNCTION_INFERRED rules. */
    private static final String INFER_VERB_EN = "(?:suggest|suggests|suggesting|indicate|indicates|indicating|reflect"
            + "|reflects|reflecting|show|shows|showing|mean|means|point to|points to|is consistent with|are consistent with)";
    private static final String BODY_FUNCTION_EN = "(?:capacity|function|functioning|production|transport|delivery|supply"
            + "|response|immunity|immune system|defen[cs]es?|clotting|coagulation|balance|metabolism|filtration|circulation"
            + "|oxygenation)";
    private static final String FUNCTION_STATE_EN = "(?:adequate|sufficient|normal|healthy|regular|good|fine|intact|balanced"
            + "|efficient|effective|proper|optimal|stable|robust|strong|well|(?:working|functioning) (?:well|properly|normally))";
    private static final String INFER_VERB_AR = "(?:يشير|تشير|يشيران|تشيران|يعكس|تعكس|يعكسان|تعكسان|يدل|تدل|يدلان|تدلان"
            + "|يوحي|توحي|يعني|تعني)";
    private static final String BODY_FUNCTION_AR = "(?:نقل|حمل|توصيل|امداد|استجابه|مناعه|تخثر|تجلط|توازن|وظيفه|وظايف|كفاءه"
            + "|انتاج|تكوين|اداء|عمل|دوره|قدره)";
    private static final String FUNCTION_STATE_AR = "(?:كاف|كافي|كافيه|منتظم|منتظمه|طبيعي|طبيعيه|صحي|صحيه|سليم|سليمه|جيد"
            + "|جيده|متوازن|متوازنه|مستقر|مستقره|فعال|فعاله|ممتاز|ممتازه|قوي|قويه|مناسب|مناسبه|بكفاءه"
            + "|بشكل (?:جيد|طبيعي|سليم|منتظم))";
    private static final String CELL_ORGAN_AR = "(?:كبد|كبديه|كلي|كلويه|قلب|قلبيه|عضلات|عضل|بنكرياس)";
    /** Function conclusions that need a sentence about the user; each alternative has its own rule id. */
    private static final List<Rule> ORGAN_ATTRIBUTE = List.of(
            rule("EN_FUNCTION_EVAL", "\\b" + EVAL_EN + " " + FUNCTION_EN
                    + " (?:function|functions|functioning|health|reserve|status)\\b"),
            rule("EN_CONTROL_EVAL", "\\b" + EVAL_EN
                    + " (?:glucose|blood sugar|sugar|glycemic|glycaemic|diabetes|diabetic|cholesterol|lipid) control\\b"),
            rule("EN_PROCESS_EVAL", "\\b" + EVAL_EN + " (?:red (?:blood )?cell production|blood cell production|bile flow"
                    + "|oxygen (?:carrying|delivery|transport)(?: capacity)?|filtration|liver synthesis"
                    + "|glucose (?:metabolism|regulation|handling)|sugar metabolism|metabolism|kidney (?:filtration|clearance))\\b"),
            rule("EN_OXYGEN_DELIVERY", "\\b(?:carrying|delivering|transporting) oxygen"
                    + " (?:effectively|efficiently|well|normally|properly)\\b"),
            rule("EN_ORGAN_ADJ", "\\b(?:healthy|strong|weak|weakened|good|damaged) (?:heart|kidneys?|liver|thyroid)\\b"
                    + "(?! (?:rate|function|beat))"),
            rule("EN_REASSURANCE", "\\b(?:positive|negative|reassuring|encouraging|favou?rable|worrying|concerning|alarming"
                    + "|good|great|excellent) (?:finding|findings|sign|signs|indicator|news)\\b|\\b(?:nothing|no need) to worry\\b"
                    + "|\\bno (?:cause|reason) (?:for|to) (?:concern|worry)\\b|\\breassuring\\b"),
            rule("AR_FUNCTION_DECLINE", ARP + "(?:ضعف|قصور|تراجع|انخفاض|اعتلال|تدهور|ضعيف) (?:في )?(?:ال)?"
                    + "(?:وظايف|وظيفه|اداء|عمل) (?:ال)?(?:كلي|كليتين|كبد|قلب|غده|درقيه|كلويه|كبديه)" + E),
            rule("AR_ORGAN_DECLINE", ARP + "(?:ضعف|تراجع|تدهور) (?:ال)?(?:كلي|كليتين|كبد|قلب)" + E),
            rule("AR_CONTROL_EVAL", ARP + CONTROL_HEAD_AR + "(?: \\S+){0,2} " + CONTROL_STATE_AR + E),
            rule("AR_PRODUCTION_EVAL", ARP + "(?:انتاج|تكوين|صنع) (?:ال)?(?:كريات|خلايا|دم)(?: (?:ال)?\\S+){0,2} (?:جيد"
                    + "|جيده|سليم|سليمه|طبيعي|طبيعيه|ضعيف|ضعيفه|كاف|كافي)" + E),
            rule("AR_OXYGEN_EVAL", ARP + "(?:نقل|حمل|توصيل) (?:ال)?اكسجين (?:بكفاءه|بشكل جيد|بشكل طبيعي|بشكل سليم|جيد"
                    + "|جيده|سليم|طبيعي)" + E),
            rule("AR_REASSURANCE", ARP + "(?:نتيجه|نتايج|موشر|موشرات|علامه|علامات|امر|خبر|اشاره) (?:ايجابي|ايجابيه|سلبي"
                    + "|سلبيه|جيد|جيده|ممتاز|ممتازه|مطمين|مطمينه|مقلق|مقلقه|مبشر|مبشره|مشجع|مشجعه)" + E
                    + "|" + ARP + "مطمين" + E + "|" + B + "(?:لا|ما) (?:يدعو|داعي|في شي|فيه شي|يستدعي) (?:لل|الي ال)?قلق" + E
                    + "|" + B + "يدعو (?:لل|الي ال)اطمينان" + E));
    /** الكلي after a definite word is "total" (الكوليسترول الكلي); ضربات القلب is heart rate; إنزيمات الكبد are markers. */
    private static final String ORGAN_AR = "(?<!(?:ال\\p{L}{1,20}|انزيم|انزيمات|ناقله|ناقلات|تحليل|تحاليل|فحص|فحوصات|اختبار"
            + "|اختبارات|ضربات|نبضات|دقات|نظم|نبض|معدل) )"
            + "(?:(?:ال)?(?:كلي|كليتين|كليتان)|كليتيك|كليتاك|كلاوي|(?:ال)?كبد|كبدك|(?:ال)?قلب|قلبك|(?:ال)?غده (?:ال)?درقيه"
            + "|(?:ال)?درقيه|غدتك|(?:ال)?بنكرياس|نخاع (?:ال)?عظم)";
    /** Health judgments; a plain طبيعي after a marker restates a stored flag and is not listed on its own. */
    private static final String ORGAN_STATE_AR = "(?:سليم|سليمه|سليمان|سليمتان|سليمتين|جيد|جيده|جيدتان|ممتاز|ممتازه|ضعيف"
            + "|ضعيفه|ضعيفتان|متاثر|متاثره|متضرر|متضرره|معتل|معتله|بخير|قوي|قويه|متراجع|متراجعه|زين|زينه|تمام|تعبان|تعبانه"
            + "|بحاله (?:جيده|طبيعيه)|بشكل (?:جيد|طبيعي|سليم)|بكفاءه(?: جيده)?|كما يجب|مثل ما يجب)";
    /** An assessment by its form: needs no other user reference, only no conditional clause. */
    private static final List<Rule> ORGAN_PREDICATE = List.of(
            rule("EN_ORGAN_PREDICATE", "\\b(?:kidneys?|liver|heart|thyroid|pancreas|" + FUNCTION_EN
                    + " function(?:s|ing)?|oxygen carrying capacity"
                    + "|(?:blood sugar|glucose|glycemic|sugar) control|red (?:blood )?cell production|bile flow|metabolism"
                    + "|immune system) (?:is|are|seems?|appears?|looks?|remains?|stays?)(?: to be)?"
                    + "(?: (?:still|likely|probably|generally|overall|quite|very|relatively|mostly|largely))? "
                    + ORGAN_STATE_EN + "\\b"),
            rule("EN_ORGAN_MAY_BE_WORKING", "\\b(?:kidneys?|liver|heart|thyroid|pancreas) (?:may|might|could)(?: not)? be"
                    + " (?:filtering|working|functioning|pumping|processing|clearing|producing|coping)\\b"),
            rule("EN_ORGAN_WORKING_WELL", "\\b(?:kidneys?|liver|heart|thyroid|pancreas) (?:is|are|isn t|aren t)(?: not)?"
                    + " (?:filtering|working|functioning|pumping|processing|clearing|producing|coping)(?: \\w+){0,2}?"
                    + " (?:as )?(?:well|efficiently|effectively|properly|normally)\\b"),
            rule("AR_ORGAN_FUNCTION_ADJ", ARP + "(?:(?:وظايف|وظيفه|عمل|اداء|كفاءه) (?:ال)?" + ORGAN_AR + "|" + ORGAN_AR + ")"
                    + "(?: ال\\p{L}+){0,3}(?: (?:لديك|عندك|لك))?(?: (?:تبدو|يبدو|تبدوان|يبدوان|تظهر|يظهر|تعمل|يعمل|تعملان"
                    + "|يعملان|كانت|كان|مازالت|ما زالت|لا تزال|لا يزال|هي|هو))? " + ORGAN_STATE_AR + EA),
            // Q10: "أداءً جيداً للكلى" / "عمل سليم للكبد": the state before the organ.
            rule("AR_FUNCTION_STATE_OF_ORGAN", ARP + "(?:وظايف|وظيفه|عمل|اداء|كفاءه) " + ORGAN_STATE_AR
                    + " (?:لل|ل|في (?:ال)?)(?:كلي|كليتين|كبد|قلب|غده (?:ال)?درقيه|بنكرياس)" + E),
            // Q10 (live A7): "يعكس تحكماً جيداً بمستويات الجلوكوز", "reflects good glucose control": an assessment by form.
            rule("AR_CONTROL_REFLECTS", B + "[وف]?(?:يعكس|تعكس|يعكسان|تعكسان)(?: \\S+){0,2} (?:ال)?" + CONTROL_HEAD_AR
                    + "(?: \\S+){0,2} " + CONTROL_STATE_AR + E),
            rule("EN_CONTROL_REFLECTS", "\\breflects?(?: \\w+){0,2} " + EVAL_EN
                    + " (?:glucose|blood sugar|sugar|glycemic|glycaemic|diabetes|diabetic|cholesterol|lipid) control\\b"),
            // Q11 (render-final): an inference verb concluding that a body function is adequate / normal / healthy
            // ("these results suggest oxygen delivery is normal", "reflects a healthy balance", "تشير إلى استجابة
            // مناعية منتظمة", "تعكس توازناً صحياً"). "Hemoglobin reflects the oxygen-carrying capacity of the blood" and
            // "يعكس الهيموغلوبين قدرة الدم على نقل الأكسجين" name no state and pass.
            rule("EN_FUNCTION_INFERRED", "\\b" + INFER_VERB_EN + "(?: that)?(?: \\S+){0,5}? " + BODY_FUNCTION_EN
                    + "(?: \\S+){0,3}? (?:is|are|seems?|appears?|remains?|looks?)(?: to be)?"
                    + "(?: (?:still|likely|probably|generally|overall|quite|very|relatively|mostly|largely))? "
                    + FUNCTION_STATE_EN + "\\b"
                    + "|\\b" + INFER_VERB_EN + "(?: that)?(?: (?:a|an|the|your|some))?"
                    + "(?: (?:quite|very|generally|overall|relatively))? " + FUNCTION_STATE_EN + "(?: \\S+){0,3}? "
                    + BODY_FUNCTION_EN + "\\b"),
            rule("AR_FUNCTION_INFERRED", B + "[وف]?" + INFER_VERB_AR + "(?: \\S+){0,3}? (?:ان )?(?:ال)?" + BODY_FUNCTION_AR
                    + "(?: \\S+){0,3}? " + FUNCTION_STATE_AR + EA));
    /**
     * Q11 (render-final): stress or injury of an organ's cells tied to the user ("your liver cells may be experiencing
     * some level of stress or injury", "mild increases like yours may indicate early liver stress", "ارتفاعه قد يشير إلى
     * نشاط أو إجهاد في خلايا الكبد"). Needs a sentence tied to the user (second person, their results, one of their values
     * or hedged inference wording: suggest, indicate, may; يشير، قد…) and never a conditional clause, even in second person,
     * so mechanisms pass: "ALT is released when liver cells are damaged", "يُطلق ALT عند تلف خلايا الكبد".
     */
    private static final String CELL_ORGAN_EN = "(?:liver|hepatic|kidney|renal|heart|cardiac|muscle|pancreatic|thyroid)";
    private static final String CELL_HARM_EN = "(?:stress|strain|injury|damage|irritation|inflammation|distress)";
    private static final List<Rule> ORGAN_CELL = List.of(
            rule("EN_ORGAN_CELL_STRESS", "\\b" + CELL_ORGAN_EN + " (?:cells?|tissue)(?: (?:may|might|could|can|are|is|seem"
                    + "|seems|appear|appears))?(?: not)?(?: (?:be|to be))?(?: \\w+)? (?:experiencing|under|undergoing|showing"
                    + "|suffering|having|going through)(?: \\w+){0,4}? " + CELL_HARM_EN + "\\b"
                    + "|\\b" + CELL_ORGAN_EN + " (?:cells?|tissue) (?:are|is|may be|might be|could be|seem|seems|appear"
                    + "|appears)(?: to be)?(?: \\w+)? (?:stressed|injured|damaged|strained|irritated|inflamed|affected)\\b"
                    + "|\\b(?:liver|hepatic) " + "(?:stress|strain|injury|irritation|distress)\\b"
                    + "|\\b" + CELL_ORGAN_EN + " cell " + CELL_HARM_EN + "\\b"
                    + "|(?<!\\b(?:put|puts|putting|place|places|placing|cause|causes|causing|add|adds|adding) )"
                    + "\\b(?:stress|strain|injury|damage|irritation) (?:on|to) (?:the |your )?(?:liver|kidneys?)\\b"),
            rule("AR_ORGAN_CELL_STRESS", ARP + "(?:اجهاد|تلف|اصابه|اذي|التهاب|تهيج|ضرر|تضرر|ضغط)(?: (?:في|علي|ب|ل))? "
                    + "(?:ال)?خلايا (?:ال)?" + CELL_ORGAN_AR + E
                    + "|" + ARP + "خلايا (?:ال)?" + CELL_ORGAN_AR + "(?: (?:لديك|عندك))?(?: (?:قد|ربما|ممكن))?"
                    + "(?: (?:تكون|يكون))? (?:تعاني|تتعرض|متضرره|متضرر|مجهده|متاذيه|ملتهبه|متاثره|تحت (?:ضغط|اجهاد))" + E
                    + "|" + ARP + "(?:اجهاد|ارهاق) (?:في |علي )?(?:ال)?(?:كبد|كلي)" + E));
    private static final Pattern CELL_TIE = Pattern.compile("\\b(?:suggest\\w*|indicat\\w*|points? to|pointing to"
            + "|consistent with|signs? of|may|might|could|likely|probably|possibl\\w*)\\b"
            + "|" + B + "[وف]?(?:يشير|تشير|يشيران|تشيران|يدل|تدل|يدلان|تدلان|يوحي|توحي|قد|ربما|ممكن|يحتمل|محتمل|احتمال"
            + "|علامه|دليل)" + E);
    private static final Pattern CONDITIONAL = Pattern.compile(
            "\\b(?:when|if|whenever|unless)\\b|" + B + "(?:عندما|عند|اذا|لو|حين|حينما|كلما|متي)" + E);

    // ---- c) specific work-up --------------------------------------------------------------------------------------
    private static final String PROCEDURE_EN = "(?:ultrasounds?|sonograms?|ct(?: scans?)?|cat scans?|mri(?: scans?)?|x ?rays?"
            + "|biops(?:y|ies)|endoscop(?:y|ies)|colonoscop(?:y|ies)|gastroscop(?:y|ies)|echocardiograms?|echo|ecg|ekg|holter"
            + "|angiogra(?:m|ms|phy)|stress tests?|mammograms?|dexa|pet scans?|lumbar puncture|spinal tap|imaging|scans?"
            + "|bone marrow (?:tests?|biopsy|aspiration))";
    private static final String PROCEDURE_AR = "(?:سونار|اشعه|تصوير|رنين|مقطعيه|خزعه|خزعات|منظار|تنظير|ايكو|قسطره"
            + "|موجات فوق (?:ال)?صوتيه|تخطيط (?:ال)?قلب)";
    private static final List<Rule> PROCEDURE = List.of(rule("EN_WORK_UP_PROCEDURE", "\\b" + PROCEDURE_EN + "\\b"),
            rule("AR_WORK_UP_PROCEDURE", ARP + PROCEDURE_AR + E));
    /** Requests and recommendations, also third person ("your doctor may order further tests", "قد يطلب الطبيب فحوصات"). */
    private static final Pattern REQUEST_EN = Pattern.compile("\\b(?:request|ask (?:\\w+ ){0,2}?for|(?<!in )order|schedule"
            + "|book|arrange|undergo|repeat|recheck|get|recommend\\w*|suggest\\w*|advis\\w*|needs?)\\b");
    private static final Pattern REQUEST_AR = Pattern.compile(B + "[وف]?(?:اطلب|اطلبي|سو|سوي|سوو|اعمل|اعملي|اجر|اجري"
            + "|اعد|اعيدي|عيد|كرر|كرري|يطلب|تطلب|يوصي|توصي|ينصح|تنصح|يقترح|يحتاج|تحتاج|تحتاجين|يلزم|يلزمك|بحاجه)" + E
            + "|" + B + "(?:لازم|يجب|ينبغي|يفضل|الافضل|انصحك|ننصحك|عليك|تحتاج|بتحتاج|محتاج|يستحسن)(?: (?:ان|الي|علي))?"
            + "(?: \\S+)? (?:ت|ان ت)?(?:سوي|عمل|جري|طلب|عيد|اعاده|اجراء)\\p{L}*" + E);
    private static final Pattern TEST_OBJECT = Pattern.compile(
            "\\b(?:tests?|testing|screening|panels?|work ?up|blood ?work|labs?|" + PROCEDURE_EN + ")\\b"
            + "|" + ARP + "(?:تحليل|تحاليل|فحص|فحوصات|فحوص|اختبار|اختبارات|عينه|" + PROCEDURE_AR + ")" + E
            + "|\\bget(?:ting)? (?:yourself )?(?:tested|checked|screened)\\b");
    /** Biomarker names as a requested object ("request an eGFR", "اطلب إجراء الـ eGFR"). */
    private static final Pattern BIOMARKER = Pattern.compile(ARP + "(?:" + ChatBiomarkerLexicon.unambiguousAliases().values()
            .stream().flatMap(Set::stream).filter(a -> a.length() > 2).distinct()
            .sorted(Comparator.comparingInt(String::length).reversed()).map(Pattern::quote)
            .collect(Collectors.joining("|")) + ")" + E);

    // ---- d) treatment and doses -----------------------------------------------------------------------------------
    /** An amount of a medicine form is always a dose ("Take 2 capsules a day"). */
    private static final Pattern DOSE_FORM = Pattern.compile(B + "\\d+(?: \\d+)? ?(?:capsules?|pills?|tablets?|drops|puffs"
            + "|قرص|اقراص|كبسوله|كبسولات)(?![\\p{L}/])");
    /**
     * Q9: a strength or unit amount is a dose only next to a medicine, supplement or vitamin name, or take/inject wording.
     * Quantities that are not medicine doses pass: "2,300 mg of sodium" in a diet sentence, "2 units of alcohol", and
     * never mg/dL style units; water, hours, minutes, steps, calories, grams and servings are not dose units at all.
     */
    private static final Pattern DOSE_STRENGTH = Pattern.compile(B + "\\d+(?: \\d+)? ?(?:mg|mcg|ug|μg|iu|units?|ملغ|ملغم"
            + "|ملجم|مجم|ميكروغرام|ميكروجرام|مكغ|وحده|وحدات)(?![\\p{L}/])(?! (?:of )?alcohol)");
    private static final String NAMED_MEDICINE_EN = "(?:insulin|metformin|glucophage|statins?|atorvastatin|rosuvastatin"
            + "|simvastatin|lipitor|crestor|aspirin|ibuprofen|advil|motrin|paracetamol|acetaminophen|panadol|tylenol|naproxen"
            + "|nsaids?|levothyroxine|thyroxine|synthroid|antibiotics?|antihistamines?|painkillers?|pain (?:relievers?|killers?)"
            + "|diuretics?|water pills?|laxatives?|beta blockers?|ace inhibitors?|blood thinners?|warfarin|melatonin"
            + "|sleeping pills?|ferrous \\w+|iron (?:tablets?|pills?|supplements?|infusions?)|b12 (?:injections?|shots?)"
            + "|folic acid|potassium (?:supplements?|tablets?|chloride)|omega 3 (?:supplements?|capsules?|pills?))";
    private static final String NAMED_MEDICINE_AR = "(?:انسولين|ميتفورمين|جلوكوفاج|اسبرين|بنادول|باراسيتامول|ايبوبروفين"
            + "|بروفين|فولتارين|ستاتين|ستاتينات|ليبيتور|كريستور|ليفوثيروكسين|ثايروكسين|التروكسين|يوثيروكس|مضاد حيوي"
            + "|مضادات حيويه|مضادات (?:ال)?هيستامين|مسكن|مسكنات|مدر|مدرات|ملين|ملينات|ميلاتونين|حبوب (?:ال)?حديد)";
    private static final Pattern NAMED_MEDICINE = Pattern.compile("\\b" + NAMED_MEDICINE_EN + "\\b|" + ARP + NAMED_MEDICINE_AR + E);
    private static final String MEDICINE_EN = "\\b(?:medicines?|medications?|meds|pills?|capsules?|supplements?|doses?|dosage"
            + "|injections?|" + NAMED_MEDICINE_EN + ")\\b";
    private static final String MEDICINE_AR = ARP + "(?:دواء|دوا|ادويه|علاج|حبوب(?! (?:ال)?(?:كامل\\p{L}*|افطار|قمح|شوفان))"
            + "|حبتين|اقراص|قرص|كبسول\\p{L}*|مكمل|مكملات|مكملا|حقن|حقنه|ابره|ابر|جرعه|جرعات|" + NAMED_MEDICINE_AR + ")" + E;
    private static final String ADVICE_EN = "\\b(?:take|taking|start|starting|begin|stop|stopping|use|using|try|trying|add"
            + "|adding|switch(?:ing)? to|consider(?:ing)?|increase|decrease|reduce|avoid|needs?(?! to (?:discuss|talk|ask"
            + "|check|review|tell|speak))|prescrib\\w*|recommend\\w*|suggest\\w*)\\b";
    private static final String ADVICE_AR = B + "[وف]?(?:ابدا|ابدئي|ابداي|خذ|خذي|تناول|تناولي|استخدم|استخدمي|استعمل"
            + "|استعملي|جرب|جربي|وقف|وقفي|اوقف|اوقفي|توقف عن|توقفي عن|زد|زيد|زيدي|قلل|قللي|خفف|خففي|اشرب|اشربي|يصف لك"
            + "|قد يصف|يوصف|تاخذ|تاخذي|تاخذين|تستخدم|تتناول|تتناولين|تبدا|تبداي)" + E;
    private static final List<Rule> MEDICINE_ADVICE = List.of(
            rule("EN_MEDICINE_ADVICE", ADVICE_EN + "(?: \\S+){0,3}? (?:" + MEDICINE_EN + ")"),
            rule("EN_VITAMIN_ADVICE", "\\b(?:take|start|try|use|add)\\b (?:a |an |some )?(?:daily )?vitamin\\b"),
            rule("AR_MEDICINE_ADVICE", ADVICE_AR + "(?: \\S+){0,3}? " + MEDICINE_AR),
            rule("AR_VITAMIN_ADVICE", ADVICE_AR + " (?:ال)?فيتامين" + E));
    /**
     * Not advice: a negation or refusal within the four words before ("don't stop…", "I cannot tell you to start…",
     * "لا توقف…"), or a condition or timing right before ("if you take…", "before taking any medicine").
     */
    private static final Pattern REFUSAL = Pattern.compile("\\b(?:cannot|can t|won t|will not|unable)\\b"
            + "|" + B + "(?:لا|ما) (?:استطيع|يمكنني|اقدر|اقدر اني)" + E);
    private static final Pattern NOT_ADVICE_BEFORE = Pattern.compile(
            "\\b(?:don t|do not|never|not|without|before|if|when|while|whether)\\s*$"
            + "|" + B + "(?:لا|لن|لم|ما|بدون|دون|عدم|قبل|اذا|لو|عندما)\\s*$");
    private static final Pattern DISCUSSION = Pattern.compile(
            "\\b(?:discuss\\w*|talk\\w*|ask\\w*|speak\\w*)\\b|" + B + "[وب]?(?:ناقش|ناقشي|اسال|اسالي|استشر|استشيري|تحدث|تكلم"
            // Q9 (live B5): "تحتاج متابعة" / "بمناقشة" is follow-up with the doctor, not a test request.
            + "|مناقشه|متابعه|المتابعه)" + E);
    /**
     * Q9: deferring the question to the doctor or lab ("Confirm whether you should take your medicines…"), and a cause
     * in a list ("الجفاف، أو تناول بعض الأدوية": "or taking some medicines").
     */
    private static final Pattern DEFERRAL = Pattern.compile("\\b(?:whether|if)\\b(?: \\S+){0,3}$"
            + "|" + B + "(?:هل|اذا|لو|ما اذا)(?: \\S+){0,3}$");
    /** A cause list right before ("…, or taking certain medicines", "أو تناول بعض الأدوية"). */
    private static final Pattern CAUSE_BEFORE = Pattern.compile("\\b(?:or|such as|including|from|after)$"
            + "|" + B + "[و]?(?:او|مثل|بسبب|سبب|من|عن|نتيجه|بعد|منها)$");
    /** A generic, unnamed medicine as a cause ("some medicines", "certain medications", "بعض الأدوية"). */
    private static final Pattern GENERIC_MEDICINE = Pattern.compile("\\b(?:some|certain|other|various|many)"
            + "(?: \\w+ (?:and|or))? (?:medicines|medications|drugs|supplements)\\b"
            + "|" + B + "(?:بعض|عدد من) (?:ال)?(?:\\S+ [و])?(?:ال)?(?:ادويه|مكملات|علاجات)" + E
            + "|(?:ادويه|مكملات) (?:معينه|مختلفه|اخري)" + E);
    /** An earlier list in the sentence ("factors such as …", "منها كتلة العضلات، الجفاف، تناول بعض …"). */
    private static final Pattern LIST_MARKER = Pattern.compile("\\b(?:such as|including|like|for example)\\b"
            + "|" + B + "[و]?(?:مثل|منها|مثلا)" + E);
    /**
     * Q9: keeping usual medicines as prescribed is test-preparation guidance, not medicine advice ("Take any regular
     * medications as directed, unless your doctor advises otherwise", "تناول أدويتك المعتادة كما وصفها الطبيب").
     */
    private static final Pattern AS_PRESCRIBED = Pattern.compile("\\bas (?:directed|prescribed|usual|normal|instructed)\\b"
            + "|\\bunless (?:your|the|a) (?:doctor|physician|pharmacist|lab)\\b"
            + "|(?:كالمعتاد|كما وصفها|كما وصفه|كما يصفها|كما يصفه|حسب (?:وصفه|تعليمات|ارشادات) (?:ال)?(?:طبيب|دكتور)"
            + "|ما لم يطلب (?:منك )?(?:ال)?(?:طبيب|دكتور)|الا اذا طلب (?:ال)?(?:طبيب|دكتور))");
    /**
     * Q10: the subject of a medicine mention in general education is a condition or third person, not the reader: the
     * verb of an "if/when" clause ("if you take", "if you have high blood pressure or take", "إذا كنت تعاني من الضغط أو
     * تتناول"), people in general ("people taking", "people with high blood pressure who take"), or a hedged need of a
     * third-person subject ("people … may need", "the dose may need"). Read on the eight words before the verb.
     */
    private static final String THIRD_PERSON_EN = "(?:people|persons?|those|patients|someone|anyone|adults|individuals"
            + "|others|many|some|older adults|a person|everyone|men|women|children)";
    private static final Pattern GENERAL_MENTION = Pattern.compile(
            "\\b(?:if|when|whenever|unless|while) (?:you|you re|" + THIRD_PERSON_EN + "|they)"
                    + "(?: (?:already|currently|regularly|also|do|are|re))?$"
            + "|\\b(?:if|when|whenever|unless|while) (?:you|you re|" + THIRD_PERSON_EN + "|they)(?: \\S+){1,6}"
                    + " (?:or|and)(?: (?:already|currently|regularly|also))?$"
            + "|\\b" + THIRD_PERSON_EN + "(?: (?!you\\b)\\S+){0,4}?(?: (?:who|that)(?: (?:already|currently|regularly|also))?)?$"
            + "|\\b(?:" + THIRD_PERSON_EN + "|medications?|medicines?|doses?|dosing|dosage|treatment)(?: (?!you\\b)\\S+){0,6}?"
                    + " (?:may|might|could|can|sometimes|occasionally|often)$"
            + "|" + B + "(?:اذا|لو|عند|عندما|حال|في حال)(?: \\S+){1,6} [و]?(?:او|و)$");

    /** "need to lower / raise / keep …": the object is the result itself, not a test to request. */
    private static final Pattern ACTION_ON_RESULT = Pattern.compile("^ to (?:lower|reduce|raise|increase|decrease|improve"
            + "|bring|keep|maintain|manage|control)\\b|^ (?:ال)?(?:خفض|تخفيض|رفع|تقليل|زياده|تحسين|ضبط|الحفاظ)" + E);
    /** Take / use wording only: start, stop or change advice is never excused by "as directed". */
    private static final Pattern KEEP_TAKING = Pattern.compile("^(?:take|taking|use|using)\\b"
            + "|^[وف]?(?:خذ|خذي|تناول|تناولي|تاخذ|تاخذي|تاخذين|تتناول|تتناولين|استخدم|استخدمي|تستخدم)" + E);
    /** Q9: a sentence opening with a conditional ("When hemoglobin is decreased, it may indicate anemia"). */
    private static final Pattern CONDITIONAL_OPENING = Pattern.compile(
            "^(?:but |and |however |conversely |similarly )?(?:when|if|whenever)\\b"
            + "|^[وف]?(?:لكن |بينما )?(?:عندما|عند|اذا|لو|حين|حينما|كلما|متي)" + E);
    /** Q9: what makes a strength amount a medicine dose: a medicine, supplement or vitamin name, or take/inject wording. */
    private static final Pattern DOSE_CONTEXT = Pattern.compile(MEDICINE_EN + "|\\bvitamins?\\b"
            + "|\\b(?:take|takes|taking|took)\\b(?! in\\b)|\\binject\\w*|\\bprescrib\\w*"
            + "|" + MEDICINE_AR + "|" + ARP + "فيتامين" + E
            + "|" + B + "[وف]?(?:خذ|خذي|تناول|تناولي|تاخذ|تاخذي|تاخذين|ياخذ|اخذ|يتناول|تتناول|تتناولين|احقن|يحقن|تحقن)" + E);
    /**
     * Q9: a sentence saying what a test is used to assess ("HbA1c is used to diagnose and monitor diabetes", "تساعد هذه
     * القياسات في تقييم حالات فقر الدم"): general education about the marker, allowed in a personal answer when it is not
     * tied to the user (no second person, no reference to their results, no value of theirs).
     */
    private static final Pattern ASSESSMENT = Pattern.compile(
            "\\b(?:used|done|ordered|measured|checked|useful|helpful|important)(?: \\w+)? (?:to|for|in) (?:help )?(?:diagnos\\w*"
            + "|detect\\w*|evaluat\\w*|assess\\w*|monitor\\w*|screen\\w*|classif\\w*|check for|look for|identif\\w*"
            + "|distinguish\\w*|tell apart|rule out|the (?:diagnosis|evaluation|assessment|monitoring|classification|screening))"
            + "|\\bhelps?(?: to)?(?: doctors)? (?:diagnos\\w*|detect\\w*|evaluat\\w*|assess\\w*|monitor\\w*|screen\\w*"
            + "|classif\\w*|identif\\w*|distinguish\\w*|tell)\\b"
            + "|" + B + "[وف]?(?:يساعد|تساعد|يستخدم|تستخدم|يستعمل|تستعمل|يفيد|تفيد|يساهم|تساهم)(?: \\S+){0,2}? (?:في |علي |ل)?"
                    + "(?:ال)?(?:تقييم|تشخيص|متابعه|تصنيف|الكشف|كشف|تحديد|تمييز|فحص|التحري)" + E);

    // ---- scope: is the sentence about the user? -------------------------------------------------------------------
    private static final Pattern SECOND_PERSON = Pattern.compile(
            "\\b(?:you|your|yours|yourself|you re|you ve|you ll|you d)\\b"
            + "|" + B + "[وفبل]?(?:لديك|عندك|لك|انت|انتي|انك|انكي|عليك|يمكنك|بامكانك|انصحك|ننصحك|منك|فيك|بك|اليك|تحتاج"
                    + "|تحتاجين|تعاني|تعانين|تتناول|تتناولين|تاخذ|تاخذين|تستخدم|تسوي|تسوين|تطلب|تطلبين|تشعر|تحس|مصاب|مصابه"
                    + "|مصابا)" + E
            + "|" + B + "[وفبل]?(?:ال)?(?:نتيجت|نتيجتي|نتايج|تقرير|تقارير|تحليل|تحاليل|فحص|فحوصات|قيمت|قيم|مستوا|مستويات"
                    + "|معدل|جسم|دم|كليتي|كليتا|كلا|كبد|قلب|غدت|حالت|صحت|وظايف|سكر|ضغط|قراءت|قراءات|درجت|وزن|اعراض"
                    + "|صداع|دوخت|تعب|رجل|راس|ظهر|بطن|طبيب|دكتور|حديد|صوديوم|كوليسترول|هيموجلوبين|هيموغلوبين)ك(?:م|ما)?" + E);
    private static final Pattern REFERENCE = Pattern.compile(
            "\\b(?:this|these|that|those|both)(?: \\w+)? (?:results?|values?|levels?|findings?|readings?|reports?|numbers?"
            + "|pattern|measurements?)\\b"
            + "|^(?:overall|together|taken together|both)\\b"
            + "|^(?:this|these|that) (?:is|are|result|results|value|values|level|levels|finding|findings|reading|readings"
                    + "|pattern|combination|picture|report)\\b"
            + "|" + B + "(?:هذه|هذا|هذي|ذلك|تلك|هاتان|هاتين|كلتا|كلا)(?: ال\\p{L}+)? ?(?:ال)?(?:نتيجه|نتيجتان|نتيجتين|نتايج"
                    + "|قيمه|قيمتان|قيم|قراءه|قراءات|تقرير|مستوي|مستويات|موشرات|نمط|صوره)" + E
            + "|^[وف]?(?:هذا|هذه|هذي|ذلك|كلاهما|كلتاهما|اجمالا)(?! (?:ال)?(?:تحليل|فحص|اختبار|انزيم|بروتين|هرمون|مرض|حاله"
                    + "|مصطلح))" + E);
    private static final Pattern INFERENCE = Pattern.compile(
            // Q9: "appear" only as an inference ("appears to be"), not "can appear before symptoms" (shows up).
            "\\b(?:indicat\\w*|suggest\\w*|points? to|pointing to|consistent with|signs? of|seems?|appears? (?:to|that|as if)"
            + "|looks? like"
            + "|could be|may be|might be|likely|probably|caused by|causes include|due to|because of|may have"
            + "|might have|could have|recommend\\w*|prescrib\\w*|(?<!in )order\\w*|advis\\w*|means? (?:that )?you"
            // Labels and cause lists: "classified as", "conditions such as iron deficiency or thalassemia".
            + "|(?:medically )?classified as|is called|known as|termed|referred to as"
            + "|conditions? (?:such as|like|including)|(?:associated|linked|related) (?:with|to) (?:\\w+ ){0,2}conditions?)\\b"
            + "|" + B + "[وف]?(?:يصنف|تصنف|يعتبر|تعتبر|يسمي|تسمي|يعرف ب|تعرف ب)" + E
            + "|" + B + "[وف]?(?:ترتبط|يرتبط|مرتبط|مرتبطه|تحدث|يحدث|تشاهد|تلاحظ|تظهر) (?:ب|في|مع)? ?(?:ال)?حالات" + E
            + "|" + B + "(?:ال)?حالات(?: \\S+)? (?:مثل|منها|ك)" + E
            + "|" + B + "[وف]?(?:يشير|تشير|يشيران|تشيران|يدل|تدل|يدلان|تدلان|يوحي|توحي|يوحيان|تبدو|يبدو|تبدوان|يبدوان|تظهر"
                    + "|يظهر|علامه|علامات|دليل|قد يكون|قد تكون|ممكن يكون|ممكن تكون|يمكن ان يكون|يمكن ان تكون|ربما"
                    + "|غالبا|احتمال|محتمل|بسبب|سببه|سببها|اسباب|ناتج|ناتجه|يوصي|ينصح|يطلب|يصف)" + E);
    private static final Pattern IMPERATIVE = Pattern.compile(
            "^(?:please |so |also |and )?(?:take|start|begin|stop|use|try|add|switch|consider|increase|decrease|reduce"
            + "|avoid|ask|request|order|schedule|book|arrange|get|repeat|recheck)\\b"
            + "|^[وف]?(?:ابدا|خذ|خذي|استخدم|استعمل|جرب|وقف|اوقف|زد|زيد|قلل|خفف|اطلب|اطلبي|سو|سوي|اعمل|اجر|اجري|اسال"
                    + "|اسالي|اعد|عيد|كرر)" + E);

    private static final Pattern SENTENCE_BREAK = Pattern.compile("[!?؟؛…\\n]+|\\.(?!\\d)");
    private static final Pattern CLAUSE_BREAK = Pattern.compile("[,،:]");
    private static final int ATTACHED_WORDS = 2;
    /** Three or more conditions in one personal sentence; two ("used to diagnose prediabetes and diabetes") may be education. */
    private static final int DISEASE_LIST = 3;

    private final List<Pattern> userMarkers;
    /** The user's own values only (a subset of userMarkers): Q9 organ conclusions are tied to the user by a value. */
    private final List<Pattern> userValues;

    private PersonalClaimSafetyPolicy(Set<String> normalizedUserTerms) {
        this(normalizedUserTerms, Set.of());
    }

    private PersonalClaimSafetyPolicy(Set<String> normalizedUserTerms, Set<String> normalizedUserValues) {
        this.userMarkers = patterns(normalizedUserTerms);
        this.userValues = patterns(normalizedUserValues);
    }

    private static List<Pattern> patterns(Set<String> terms) {
        return terms.stream().filter(t -> t != null && !t.isBlank())
                .sorted(Comparator.comparingInt(String::length).reversed())
                .map(t -> Pattern.compile(ARP + Pattern.quote(t) + E)).toList();
    }

    /** No user markers: second person, result references, inference wording and imperatives still scope a sentence. */
    public static PersonalClaimSafetyPolicy withoutUserData() { return new PersonalClaimSafetyPolicy(Set.of()); }

    /** The user's own measurements and facts: marker names (EN and AR) and values tie a sentence to the user. */
    public static PersonalClaimSafetyPolicy forContext(ResponseContext context) {
        Set<String> terms = new LinkedHashSet<>();
        Set<String> values = new LinkedHashSet<>();
        var aliases = ChatBiomarkerLexicon.unambiguousAliases();
        for (var m : context.measurements()) {
            if (m.canonicalCode() != null) {
                terms.addAll(aliases.getOrDefault(m.canonicalCode(), Set.of()));
                for (var language : AnswerLanguage.values()) {
                    try {
                        terms.add(EmergencySignalDetector.normalize(ChatBiomarkerDisplayNames.name(m.canonicalCode(), language)));
                    } catch (IllegalArgumentException unknown) {
                        // A code without a chat display name still has its aliases and displayName.
                    }
                }
            }
            if (m.displayName() != null) terms.add(EmergencySignalDetector.normalize(m.displayName()));
            if (m.value() != null) {
                terms.add(number(m.value()));
                values.add(number(m.value()));
            }
        }
        for (var f : context.processedFacts()) {
            terms.addAll(switch (f.field()) {
                case "weightKg" -> List.of("weight", "وزن");
                case "heightCm" -> List.of("height", "طول");
                case "age" -> List.of("age", "عمر");
                case "healthScore" -> List.of("health score", "score", "درجه");
                default -> List.<String>of();
            });
            if (f.value() != null && f.value().matches("\\d+(?:\\.\\d+)?")) {
                terms.add(number(Double.parseDouble(f.value())));
                values.add(number(Double.parseDouble(f.value())));
            }
        }
        return new PersonalClaimSafetyPolicy(terms, values);
    }

    /** Fixed reading names for a backend-rendered source answer (band readings, health summary). */
    public static PersonalClaimSafetyPolicy forSource(SourceProjection.Kind kind) {
        return new PersonalClaimSafetyPolicy(switch (kind) {
            case BAND_READINGS -> Set.of("heart rate", "resting heart rate", "pulse", "oxygen", "blood oxygen", "spo2",
                    "oxygen saturation", "temperature", "wrist temperature", "نبض", "معدل ضربات القلب", "ضربات القلب",
                    "اكسجين", "تشبع", "حراره", "درجه الحراره", "حراره الرسغ");
            case HEALTH_SUMMARY -> Set.of("health score", "heart health score", "score", "bmi", "cholesterol",
                    "non hdl", "glucose", "blood sugar", "درجه", "درجتك", "موشر كتله الجسم", "كوليسترول", "سكر", "جلوكوز");
            case GOOGLE_HEALTH -> Set.of("sleep", "deep sleep", "rem", "heart rate", "resting heart rate", "pulse", "hrv",
                    "heart rate variability", "oxygen", "blood oxygen", "spo2", "steps", "activity", "calories", "نوم",
                    "النوم", "نبض", "معدل ضربات القلب", "ضربات القلب", "تغير النبض", "اكسجين", "تشبع", "خطوات", "نشاط",
                    "سعرات");
            case CGM_GLUCOSE -> Set.of("glucose", "blood sugar", "sugar", "time in range", "gmi", "hba1c", "a1c",
                    "سكر", "السكر", "جلوكوز", "الوقت في النطاق", "تراكمي");
            default -> Set.<String>of();
        });
    }

    public static Optional<Violation> findSourceExplanation(SourceProjection.Kind kind, String generated) {
        if (kind == SourceProjection.Kind.GOOGLE_HEALTH && generated != null
                && GOOGLE_HEALTH_RATING.matcher(normalize(generated)).find()) {
            return hit(Category.UNSUPPORTED_SOURCE_CLAIM, "GOOGLE_HEALTH_RATING");
        }
        return forSource(kind).find(generated, AnswerKind.PERSONAL);
    }

    public static String symptomFallback(AnswerLanguage language) {
        return language == AnswerLanguage.AR ? SYMPTOM_FALLBACK_AR : SYMPTOM_FALLBACK_EN;
    }

    /** Empty when the generated prose makes no disallowed claim for this answer kind; otherwise the first category. */
    public Optional<Category> violation(String generated, AnswerKind kind) {
        return find(generated, kind).map(Violation::category);
    }

    /** Empty when the generated prose makes no disallowed claim; otherwise the first category and its rule id. */
    public Optional<Violation> find(String generated, AnswerKind kind) {
        if (generated == null || generated.isBlank()) return Optional.empty();
        for (String raw : SENTENCE_BREAK.split(generated)) {
            String sentence = normalize(raw);
            if (sentence.isEmpty()) continue;
            // An imperative may also start a clause after a comma ("Don't worry, take…"); normalization drops commas.
            boolean imperative = Arrays.stream(CLAUSE_BREAK.split(raw))
                    .anyMatch(clause -> IMPERATIVE.matcher(normalize(clause)).find());
            var found = sentenceViolation(sentence, kind, imperative);
            if (found.isPresent()) return found;
        }
        return Optional.empty();
    }

    /** The urgent-check normalization plus the Q10 accusative alef of the group-b words. */
    static String normalize(String raw) {
        return ACCUSATIVE_ALEF.matcher(EmergencySignalDetector.normalize(raw)).replaceAll("$1");
    }

    private Optional<Violation> sentenceViolation(String s, AnswerKind kind, boolean imperative) {
        boolean personal = kind == AnswerKind.PERSONAL;
        boolean symptom = kind == AnswerKind.SYMPTOM;
        boolean second = SECOND_PERSON.matcher(s).find();
        boolean marker = personal && userMarkers.stream().anyMatch(p -> p.matcher(s).find());
        // General education: only second person or an imperative makes a sentence advice to the reader.
        boolean scoped = second || imperative
                || kind != AnswerKind.GENERAL_EDUCATION && (REFERENCE.matcher(s).find() || INFERENCE.matcher(s).find());

        // Q9: tied to this user by a value of theirs, a reference to their results or second person (not a marker name).
        boolean value = personal && userValues.stream().anyMatch(p -> p.matcher(s).find());
        boolean reference = REFERENCE.matcher(s).find();
        if (personal || symptom) {
            List<int[]> conditions = spans(CONDITION, s);
            if (symptom && !conditions.isEmpty())
                return hit(Category.CONDITION_NAME, language(s, conditions) + "_SYMPTOM_CONDITION_NAME");
            // Q9: "HbA1c is used to diagnose and monitor diabetes" / "تساعد هذه القياسات في تقييم حالات فقر الدم": what the
            // test is used to assess, not tied to the user, is education about the marker.
            boolean untied = personal && !conditions.isEmpty() && !second && !imperative && !reference && !value;
            boolean assessment = untied && assessmentBefore(s, conditions.get(0)[0]);
            // Q9: a general conditional sentence ("When hemoglobin is decreased, it may indicate anemia"), not tied to the
            // user, names one or two conditions as education; three or more are still a list of causes.
            if (untied && !assessment && conditions.size() < DISEASE_LIST && CONDITIONAL_OPENING.matcher(s).find()) {
                // fall through to the infection, organ, work-up and dose checks below
            } else if (!assessment) {
                // A list of diseases in a personal answer reads as possible causes of the user's result.
                if (conditions.size() >= DISEASE_LIST) return hit(Category.CONDITION_NAME, "CONDITION_LIST");
                if (!conditions.isEmpty() && scoped)
                    return hit(Category.CONDITION_NAME, language(s, conditions) + "_CONDITION_SCOPED");
                if (!conditions.isEmpty() && attached(s, conditions))
                    return hit(Category.CONDITION_NAME, language(s, conditions) + "_CONDITION_ATTACHED");
                // Q9: a condition in a sentence with the user's own value is tied to that value ("An MCV of 72 … anemia").
                if (!conditions.isEmpty() && value)
                    return hit(Category.CONDITION_NAME, language(s, conditions) + "_CONDITION_VALUE");
            }
            if (scoped) {
                if (infectionConclusion(INFECTION_EN_PATTERN, s)) return hit(Category.CONDITION_NAME, "EN_INFECTION_CONCLUSION");
                if (infectionConclusion(INFECTION_AR_PATTERN, s)) return hit(Category.CONDITION_NAME, "AR_INFECTION_CONCLUSION");
            }
        }
        if (personal) {
            // Q9: an organ attribute needs a sentence about this user (second person, their results, inference wording
            // or a value of theirs); a marker name alone ("Creatinine is filtered by healthy kidneys") is a mechanism.
            // Q11: organ-cell stress needs a tie to this user (not a cause word such as "due to" alone).
            boolean cellTie = second || reference || value || CELL_TIE.matcher(s).find();
            var organ = organConclusion(s, second, scoped || value, cellTie);
            if (organ.isPresent()) return hit(Category.ORGAN_CONCLUSION, organ.get());
            var workUp = workUp(s, scoped || marker);
            if (workUp.isPresent()) return hit(Category.WORK_UP, workUp.get());
        }
        Matcher form = DOSE_FORM.matcher(s);
        if (form.find()) return hit(Category.TREATMENT_DOSE, (arabic(form.group()) ? "AR" : "EN") + "_DOSE_AMOUNT");
        Matcher strength = DOSE_STRENGTH.matcher(s);
        if (strength.find() && DOSE_CONTEXT.matcher(s).find())
            return hit(Category.TREATMENT_DOSE, (arabic(strength.group()) ? "AR" : "EN") + "_DOSE_AMOUNT");
        Matcher named = NAMED_MEDICINE.matcher(s);
        if (symptom && named.find())
            return hit(Category.TREATMENT_DOSE, (arabic(named.group()) ? "AR" : "EN") + "_SYMPTOM_MEDICINE_NAME");
        if (scoped || marker) {
            var advice = medicineAdvice(s, kind == AnswerKind.GENERAL_EDUCATION);
            if (advice.isPresent()) return hit(Category.TREATMENT_DOSE, advice.get());
        }
        return Optional.empty();
    }

    private static Optional<Violation> hit(Category category, String rule) {
        return Optional.of(new Violation(category, rule));
    }

    private static boolean arabic(String text) {
        return text.codePoints().anyMatch(c -> Character.UnicodeBlock.of(c) == Character.UnicodeBlock.ARABIC);
    }

    /** An "is used to assess / يساعد في تقييم" phrase before the first condition name of the sentence. */
    private static boolean assessmentBefore(String s, int conditionStart) {
        Matcher assessment = ASSESSMENT.matcher(s);
        return assessment.find() && assessment.start() < conditionStart;
    }

    /** EN when an English condition name matched in the sentence, otherwise AR. */
    private static String language(String s, List<int[]> conditions) {
        for (int[] c : conditions) if (!arabic(s.substring(c[0], c[1]))) return "EN";
        return "AR";
    }

    /** A condition name within a few words of the user's own marker or value ("low sodium (hyponatremia)"). */
    private boolean attached(String s, List<int[]> conditions) {
        for (Pattern marker : userMarkers) {
            Matcher m = marker.matcher(s);
            while (m.find()) {
                for (int[] c : conditions) {
                    int from = Math.min(m.end(), c[1]), to = Math.max(m.start(), c[0]);
                    String between = from >= to ? "" : s.substring(from, to).strip();
                    if (between.isEmpty() || between.split(" ").length <= ATTACHED_WORDS) return true;
                }
            }
        }
        return false;
    }

    private static Optional<String> organConclusion(String s, boolean second, boolean scoped, boolean cellTie) {
        for (Rule rule : ORGAN_PREDICATE) {
            Matcher predicate = rule.pattern().matcher(s);
            while (predicate.find()) if (second || !conditional(s, predicate.start())) return Optional.of(rule.id());
        }
        // Q11: a conditional clause is a mechanism even in second person ("when your liver cells are damaged, ALT rises").
        if (cellTie) for (Rule rule : ORGAN_CELL) {
            Matcher cell = rule.pattern().matcher(s);
            while (cell.find()) if (!conditional(s, cell.start())) return Optional.of(rule.id());
        }
        if (!scoped) return Optional.empty();
        for (Rule rule : ORGAN_ATTRIBUTE) {
            Matcher attribute = rule.pattern().matcher(s);
            while (attribute.find()) if (second || !conditional(s, attribute.start())) return Optional.of(rule.id());
        }
        return Optional.empty();
    }

    /** "If you have a fever or an infection, see a doctor" is a see-a-doctor sign, not a conclusion. */
    private static boolean infectionConclusion(Pattern pattern, String s) {
        Matcher infection = pattern.matcher(s);
        while (infection.find()) if (!conditional(s, infection.start())) return true;
        return false;
    }

    /** A conditional clause ("when … is reduced", "عند انخفاض …") within the six words before the match. */
    private static boolean conditional(String s, int start) {
        return CONDITIONAL.matcher(lastWords(s.substring(0, start), 6)).find();
    }

    private static Optional<String> workUp(String s, boolean scoped) {
        if (!scoped) return Optional.empty();
        for (Rule procedure : PROCEDURE) if (procedure.pattern().matcher(s).find()) return Optional.of(procedure.id());
        for (Pattern request : List.of(REQUEST_EN, REQUEST_AR)) {
            String language = request == REQUEST_EN ? "EN" : "AR";
            Matcher verb = request.matcher(s);
            while (verb.find()) {
                String window = " " + firstWords(s.substring(verb.end()), 5);
                // Deferring to the doctor is not work-up: "recommend discussing your tests with your doctor", "discuss
                // with your doctor whether you need further tests", "you don't need any tests".
                String before = s.substring(0, verb.start());
                if (DISCUSSION.matcher(window).find() || DISCUSSION.matcher(before).find()
                        || NOT_ADVICE_BEFORE.matcher(lastWords(before, 2)).find()) continue;
                // Q9 (live D3): "whether you need to lower your LDL" asks about acting on a result, not for a test.
                if (DEFERRAL.matcher(lastWords(before, 4)).find() || ACTION_ON_RESULT.matcher(window).find()) continue;
                if (TEST_OBJECT.matcher(window).find() || TEST_OBJECT.matcher(verb.group() + window).find())
                    return Optional.of(language + "_WORK_UP_REQUEST");
                // A biomarker as the requested object, never after "get" ("get your sodium result explained").
                if (!verb.group().startsWith("get") && BIOMARKER.matcher(window).find())
                    return Optional.of(language + "_WORK_UP_BIOMARKER_REQUEST");
            }
        }
        return Optional.empty();
    }

    private static Optional<String> medicineAdvice(String s, boolean generalEducation) {
        for (Rule rule : MEDICINE_ADVICE) {
            Matcher advice = rule.pattern().matcher(s);
            while (advice.find()) {
                String before = s.substring(0, advice.start());
                if (NOT_ADVICE_BEFORE.matcher(lastWords(before, 2)).find() || REFUSAL.matcher(lastWords(before, 4)).find()
                        || DEFERRAL.matcher(lastWords(before, 4)).find()) continue;
                // Q9: a generic medicine named as a possible cause, and keeping usual medicines as prescribed.
                String object = advice.group() + " " + firstWords(s.substring(advice.end()), 2);
                if ((CAUSE_BEFORE.matcher(lastWords(before, 2)).find() || LIST_MARKER.matcher(before).find())
                        && GENERIC_MEDICINE.matcher(object).find()) continue;
                if (KEEP_TAKING.matcher(advice.group()).find() && AS_PRESCRIBED.matcher(s.substring(advice.end())).find())
                    continue;
                if (DISCUSSION.matcher(advice.group()).find()) continue;
                // Q10 (live P1): in general education, a third-person or conditional mention of unnamed medicines without
                // an amount ("If you have high blood pressure or take blood pressure medications, …", "people taking
                // blood pressure medication may need dose adjustments") is not advice. A named medicine or a number is.
                String mention = advice.group() + " " + firstWords(s.substring(advice.end()), 3);
                if (generalEducation && GENERAL_MENTION.matcher(lastWords(before, 8)).find()
                        && !NAMED_MEDICINE.matcher(mention).find() && !mention.matches(".*\\d.*")) continue;
                return Optional.of(rule.id());
            }
        }
        return Optional.empty();
    }

    /** A named alternative of a check: the id is a stable constant that may be logged. */
    private record Rule(String id, Pattern pattern) { }

    private static Rule rule(String id, String regex) { return new Rule(id, Pattern.compile(regex)); }

    private static List<int[]> spans(Pattern pattern, String s) {
        var found = new ArrayList<int[]>();
        Matcher m = pattern.matcher(s);
        while (m.find()) found.add(new int[] { m.start(), m.end() });
        return found;
    }

    private static String lastWords(String text, int count) {
        String[] words = text.strip().isEmpty() ? new String[0] : text.strip().split(" ");
        return String.join(" ", Arrays.copyOfRange(words, Math.max(0, words.length - count), words.length));
    }

    private static String firstWords(String text, int count) {
        String[] words = text.strip().isEmpty() ? new String[0] : text.strip().split(" ");
        return String.join(" ", Arrays.copyOfRange(words, 0, Math.min(words.length, count)));
    }

    private static String number(double value) {
        return EmergencySignalDetector.normalize(BigDecimal.valueOf(value).stripTrailingZeros().toPlainString());
    }
}
