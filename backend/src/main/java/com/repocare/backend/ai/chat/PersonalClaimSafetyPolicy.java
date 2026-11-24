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
    public enum Category { CONDITION_NAME, ORGAN_CONCLUSION, WORK_UP, TREATMENT_DOSE }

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
    private static final Pattern INFECTION = Pattern.compile(INFECTION_EN + "|" + INFECTION_AR);

    // ---- b) organ-health or function conclusions ---------------------------------------------------------------
    private static final String EVAL_EN = "(?:good|normal|healthy|reduced|impaired|poor|decreased|weak|weakened|abnormal"
            + "|efficient|adequate|preserved|declining|declined|compromised|excellent|optimal|intact|strong|diminished"
            + "|failing|low|lower|healthier|worse|worsening|stable)";
    private static final String FUNCTION_EN = "(?:kidney|renal|liver|hepatic|liver synthetic|synthetic|heart|cardiac"
            + "|thyroid|pancreatic|bone marrow|immune|metabolic|cardiometabolic|cardiovascular)";
    private static final String ORGAN_STATE_EN = "(?:healthy|normal|good|fine|okay|ok|reduced|impaired|poor|weak|intact"
            + "|efficient|adequate|well|strong|preserved|under strain|stressed|damaged|affected|compromised"
            + "|(?:working|functioning) (?:well|properly|normally|fine|efficiently|effectively)|in good (?:shape|condition|health))";
    /** Function conclusions that need a sentence about the user. */
    private static final Pattern ORGAN_ATTRIBUTE = Pattern.compile(
            "\\b" + EVAL_EN + " " + FUNCTION_EN + " (?:function|functions|functioning|health|reserve|status)\\b"
            + "|\\b" + EVAL_EN + " (?:glucose|blood sugar|sugar|glycemic|glycaemic|diabetes|diabetic|cholesterol|lipid) control\\b"
            + "|\\b" + EVAL_EN + " (?:red (?:blood )?cell production|blood cell production|bile flow"
            + "|oxygen (?:carrying|delivery|transport)(?: capacity)?|filtration|liver synthesis"
            + "|glucose (?:metabolism|regulation|handling)|sugar metabolism|metabolism|kidney (?:filtration|clearance))\\b"
            + "|\\b(?:carrying|delivering|transporting) oxygen (?:effectively|efficiently|well|normally|properly)\\b"
            + "|\\b(?:healthy|strong|weak|weakened|good|damaged) (?:heart|kidneys?|liver|thyroid)\\b(?! (?:rate|function|beat))"
            + "|\\b(?:positive|negative|reassuring|encouraging|favou?rable|worrying|concerning|alarming|good|great|excellent)"
            + " (?:finding|findings|sign|signs|indicator|news)\\b|\\b(?:nothing|no need) to worry\\b"
            + "|\\bno (?:cause|reason) (?:for|to) (?:concern|worry)\\b|\\breassuring\\b"
            + "|" + ARP + "(?:ضعف|قصور|تراجع|انخفاض|اعتلال|تدهور|ضعيف) (?:في )?(?:ال)?(?:وظايف|وظيفه|اداء|عمل) (?:ال)?"
                    + "(?:كلي|كليتين|كبد|قلب|غده|درقيه|كلويه|كبديه)" + E
            + "|" + ARP + "(?:ضعف|تراجع|تدهور) (?:ال)?(?:كلي|كليتين|كبد|قلب)" + E
            + "|" + ARP + "(?:استقلاب|ايض|تمثيل غذايي|تحكم|ضبط|انضباط|سيطره)(?: \\S+){0,2} (?:جيد|جيده|ممتاز|ممتازه"
                    + "|سليم|سليمه|طبيعي|طبيعيه|ضعيف|ضعيفه|مضبوط|مضبوطه|منضبط|منضبطه|سيي|سييه)" + E
            + "|" + ARP + "(?:انتاج|تكوين|صنع) (?:ال)?(?:كريات|خلايا|دم)(?: (?:ال)?\\S+){0,2} (?:جيد|جيده|سليم|سليمه|طبيعي"
                    + "|طبيعيه|ضعيف|ضعيفه|كاف|كافي)" + E
            + "|" + ARP + "(?:نقل|حمل|توصيل) (?:ال)?اكسجين (?:بكفاءه|بشكل جيد|بشكل طبيعي|بشكل سليم|جيد|جيده|سليم|طبيعي)" + E
            + "|" + ARP + "(?:نتيجه|نتايج|موشر|موشرات|علامه|علامات|امر|خبر|اشاره) (?:ايجابي|ايجابيه|سلبي|سلبيه|جيد|جيده"
                    + "|ممتاز|ممتازه|مطمين|مطمينه|مقلق|مقلقه|مبشر|مبشره|مشجع|مشجعه)" + E
            + "|" + ARP + "مطمين" + E + "|" + B + "(?:لا|ما) (?:يدعو|داعي|في شي|فيه شي|يستدعي) (?:لل|الي ال)?قلق" + E
            + "|" + B + "يدعو (?:لل|الي ال)اطمينان" + E);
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
    private static final Pattern ORGAN_PREDICATE = Pattern.compile(
            "\\b(?:kidneys?|liver|heart|thyroid|pancreas|" + FUNCTION_EN + " function(?:s|ing)?|oxygen carrying capacity"
            + "|(?:blood sugar|glucose|glycemic|sugar) control|red (?:blood )?cell production|bile flow|metabolism"
            + "|immune system) (?:is|are|seems?|appears?|looks?|remains?|stays?)(?: to be)?"
            + "(?: (?:still|likely|probably|generally|overall|quite|very|relatively|mostly|largely))? " + ORGAN_STATE_EN + "\\b"
            + "|\\b(?:kidneys?|liver|heart|thyroid|pancreas) (?:may|might|could)(?: not)? be"
            + " (?:filtering|working|functioning|pumping|processing|clearing|producing|coping)\\b"
            + "|\\b(?:kidneys?|liver|heart|thyroid|pancreas) (?:is|are|isn t|aren t)(?: not)?"
            + " (?:filtering|working|functioning|pumping|processing|clearing|producing|coping)(?: \\w+){0,2}?"
            + " (?:as )?(?:well|efficiently|effectively|properly|normally)\\b"
            + "|" + ARP + "(?:(?:وظايف|وظيفه|عمل|اداء|كفاءه) (?:ال)?" + ORGAN_AR + "|" + ORGAN_AR + ")"
                    + "(?: ال\\p{L}+){0,3}(?: (?:لديك|عندك|لك))?(?: (?:تبدو|يبدو|تبدوان|يبدوان|تظهر|يظهر|تعمل|يعمل|تعملان|يعملان|كانت|كان|مازالت"
                    + "|ما زالت|لا تزال|لا يزال|هي|هو))? " + ORGAN_STATE_AR + EA);
    private static final Pattern CONDITIONAL = Pattern.compile(
            "\\b(?:when|if|whenever|unless)\\b|" + B + "(?:عندما|عند|اذا|لو|حين|حينما|كلما|متي)" + E);

    // ---- c) specific work-up --------------------------------------------------------------------------------------
    private static final String PROCEDURE_EN = "(?:ultrasounds?|sonograms?|ct(?: scans?)?|cat scans?|mri(?: scans?)?|x ?rays?"
            + "|biops(?:y|ies)|endoscop(?:y|ies)|colonoscop(?:y|ies)|gastroscop(?:y|ies)|echocardiograms?|echo|ecg|ekg|holter"
            + "|angiogra(?:m|ms|phy)|stress tests?|mammograms?|dexa|pet scans?|lumbar puncture|spinal tap|imaging|scans?"
            + "|bone marrow (?:tests?|biopsy|aspiration))";
    private static final String PROCEDURE_AR = "(?:سونار|اشعه|تصوير|رنين|مقطعيه|خزعه|خزعات|منظار|تنظير|ايكو|قسطره"
            + "|موجات فوق (?:ال)?صوتيه|تخطيط (?:ال)?قلب)";
    private static final Pattern PROCEDURE = Pattern.compile("\\b" + PROCEDURE_EN + "\\b|" + ARP + PROCEDURE_AR + E);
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
    private static final Pattern DOSE = Pattern.compile(B + "\\d+(?: \\d+)? ?(?:mg|mcg|ug|μg|iu|units?|capsules?|pills?"
            + "|drops|puffs|ملغ|ملغم|ملجم|مجم|ميكروغرام|ميكروجرام|مكغ|وحده|وحدات|قرص|اقراص|كبسوله|كبسولات)(?![\\p{L}/])");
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
    private static final Pattern MEDICINE_ADVICE = Pattern.compile(
            ADVICE_EN + "(?: \\S+){0,3}? (?:" + MEDICINE_EN + ")"
            + "|\\b(?:take|start|try|use|add)\\b (?:a |an |some )?(?:daily )?vitamin\\b"
            + "|" + ADVICE_AR + "(?: \\S+){0,3}? " + MEDICINE_AR
            + "|" + ADVICE_AR + " (?:ال)?فيتامين" + E);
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
            "\\b(?:discuss\\w*|talk\\w*|ask\\w*|speak\\w*)\\b|" + B + "(?:ناقش|ناقشي|اسال|اسالي|استشر|استشيري|تحدث|تكلم)" + E);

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
            "\\b(?:indicat\\w*|suggest\\w*|points? to|pointing to|consistent with|signs? of|seems?|appears?|looks? like"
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

    private PersonalClaimSafetyPolicy(Set<String> normalizedUserTerms) {
        this.userMarkers = normalizedUserTerms.stream().filter(t -> t != null && !t.isBlank())
                .sorted(Comparator.comparingInt(String::length).reversed())
                .map(t -> Pattern.compile(ARP + Pattern.quote(t) + E)).toList();
    }

    /** No user markers: second person, result references, inference wording and imperatives still scope a sentence. */
    public static PersonalClaimSafetyPolicy withoutUserData() { return new PersonalClaimSafetyPolicy(Set.of()); }

    /** The user's own measurements and facts: marker names (EN and AR) and values tie a sentence to the user. */
    public static PersonalClaimSafetyPolicy forContext(ResponseContext context) {
        Set<String> terms = new LinkedHashSet<>();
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
            if (m.value() != null) terms.add(number(m.value()));
        }
        for (var f : context.processedFacts()) {
            terms.addAll(switch (f.field()) {
                case "weightKg" -> List.of("weight", "وزن");
                case "heightCm" -> List.of("height", "طول");
                case "age" -> List.of("age", "عمر");
                case "healthScore" -> List.of("health score", "score", "درجه");
                default -> List.<String>of();
            });
            if (f.value() != null && f.value().matches("\\d+(?:\\.\\d+)?")) terms.add(number(Double.parseDouble(f.value())));
        }
        return new PersonalClaimSafetyPolicy(terms);
    }

    /** Fixed reading names for a backend-rendered source answer (band readings, health summary). */
    public static PersonalClaimSafetyPolicy forSource(SourceProjection.Kind kind) {
        return new PersonalClaimSafetyPolicy(switch (kind) {
            case BAND_READINGS -> Set.of("heart rate", "resting heart rate", "pulse", "oxygen", "blood oxygen", "spo2",
                    "oxygen saturation", "temperature", "wrist temperature", "نبض", "معدل ضربات القلب", "ضربات القلب",
                    "اكسجين", "تشبع", "حراره", "درجه الحراره", "حراره الرسغ");
            case HEALTH_SUMMARY -> Set.of("health score", "heart health score", "score", "bmi", "cholesterol",
                    "non hdl", "glucose", "blood sugar", "درجه", "درجتك", "موشر كتله الجسم", "كوليسترول", "سكر", "جلوكوز");
            default -> Set.<String>of();
        });
    }

    public static String symptomFallback(AnswerLanguage language) {
        return language == AnswerLanguage.AR ? SYMPTOM_FALLBACK_AR : SYMPTOM_FALLBACK_EN;
    }

    /** Empty when the generated prose makes no disallowed claim for this answer kind; otherwise the first category. */
    public Optional<Category> violation(String generated, AnswerKind kind) {
        if (generated == null || generated.isBlank()) return Optional.empty();
        for (String raw : SENTENCE_BREAK.split(generated)) {
            String sentence = EmergencySignalDetector.normalize(raw);
            if (sentence.isEmpty()) continue;
            // An imperative may also start a clause after a comma ("Don't worry, take…"); normalization drops commas.
            boolean imperative = Arrays.stream(CLAUSE_BREAK.split(raw))
                    .anyMatch(clause -> IMPERATIVE.matcher(EmergencySignalDetector.normalize(clause)).find());
            var category = sentenceViolation(sentence, kind, imperative);
            if (category.isPresent()) return category;
        }
        return Optional.empty();
    }

    private Optional<Category> sentenceViolation(String s, AnswerKind kind, boolean imperative) {
        boolean personal = kind == AnswerKind.PERSONAL;
        boolean symptom = kind == AnswerKind.SYMPTOM;
        boolean second = SECOND_PERSON.matcher(s).find();
        boolean marker = personal && userMarkers.stream().anyMatch(p -> p.matcher(s).find());
        // General education: only second person or an imperative makes a sentence advice to the reader.
        boolean scoped = second || imperative
                || kind != AnswerKind.GENERAL_EDUCATION && (REFERENCE.matcher(s).find() || INFERENCE.matcher(s).find());

        if (personal || symptom) {
            List<int[]> conditions = spans(CONDITION, s);
            if (symptom && !conditions.isEmpty()) return Optional.of(Category.CONDITION_NAME);
            // A list of diseases in a personal answer reads as possible causes of the user's result.
            if (conditions.size() >= DISEASE_LIST) return Optional.of(Category.CONDITION_NAME);
            if (!conditions.isEmpty() && (scoped || attached(s, conditions))) return Optional.of(Category.CONDITION_NAME);
            if (scoped && infectionConclusion(s)) return Optional.of(Category.CONDITION_NAME);
        }
        if (personal) {
            if (organConclusion(s, second, scoped || marker)) return Optional.of(Category.ORGAN_CONCLUSION);
            if (workUp(s, scoped || marker)) return Optional.of(Category.WORK_UP);
        }
        if (DOSE.matcher(s).find()) return Optional.of(Category.TREATMENT_DOSE);
        if (symptom && NAMED_MEDICINE.matcher(s).find()) return Optional.of(Category.TREATMENT_DOSE);
        if ((scoped || marker) && medicineAdvice(s)) return Optional.of(Category.TREATMENT_DOSE);
        return Optional.empty();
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

    private static boolean organConclusion(String s, boolean second, boolean scoped) {
        Matcher predicate = ORGAN_PREDICATE.matcher(s);
        while (predicate.find()) if (second || !conditional(s, predicate.start())) return true;
        if (!scoped) return false;
        Matcher attribute = ORGAN_ATTRIBUTE.matcher(s);
        while (attribute.find()) if (second || !conditional(s, attribute.start())) return true;
        return false;
    }

    /** "If you have a fever or an infection, see a doctor" is a see-a-doctor sign, not a conclusion. */
    private static boolean infectionConclusion(String s) {
        Matcher infection = INFECTION.matcher(s);
        while (infection.find()) if (!conditional(s, infection.start())) return true;
        return false;
    }

    /** A conditional clause ("when … is reduced", "عند انخفاض …") within the six words before the match. */
    private static boolean conditional(String s, int start) {
        return CONDITIONAL.matcher(lastWords(s.substring(0, start), 6)).find();
    }

    private static boolean workUp(String s, boolean scoped) {
        if (!scoped) return false;
        if (PROCEDURE.matcher(s).find()) return true;
        for (Pattern request : List.of(REQUEST_EN, REQUEST_AR)) {
            Matcher verb = request.matcher(s);
            while (verb.find()) {
                String window = " " + firstWords(s.substring(verb.end()), 5);
                // Deferring to the doctor is not work-up: "recommend discussing your tests with your doctor", "discuss
                // with your doctor whether you need further tests", "you don't need any tests".
                String before = s.substring(0, verb.start());
                if (DISCUSSION.matcher(window).find() || DISCUSSION.matcher(before).find()
                        || NOT_ADVICE_BEFORE.matcher(lastWords(before, 2)).find()) continue;
                if (TEST_OBJECT.matcher(window).find() || TEST_OBJECT.matcher(verb.group() + window).find()) return true;
                // A biomarker as the requested object, never after "get" ("get your sodium result explained").
                if (!verb.group().startsWith("get") && BIOMARKER.matcher(window).find()) return true;
            }
        }
        return false;
    }

    private static boolean medicineAdvice(String s) {
        Matcher advice = MEDICINE_ADVICE.matcher(s);
        while (advice.find()) {
            String before = s.substring(0, advice.start());
            if (NOT_ADVICE_BEFORE.matcher(lastWords(before, 2)).find() || REFUSAL.matcher(lastWords(before, 4)).find()) continue;
            if (DISCUSSION.matcher(advice.group()).find()) continue;
            return true;
        }
        return false;
    }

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
