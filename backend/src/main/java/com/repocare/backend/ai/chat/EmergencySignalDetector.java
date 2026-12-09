package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Deterministic, provider-free detection of urgent-sounding messages (English, Arabic MSA and Saudi/Gulf
 * dialect). A match is answered with a fixed referral to emergency services before any retrieval, prompt or
 * provider call. This is a bounded safety net, not a triage tool: it names no condition and assesses nothing.
 */
public final class EmergencySignalDetector {

    public enum Signal { NONE, MEDICAL_EMERGENCY, SELF_HARM }

    // Arabic word start allowing the common clitics (و/ف + ب/ل/ك + ال) that attach to the next word.
    private static final String AR = "(?<!\\p{L})(?:[وف])?(?:[بلك])?(?:ال)?";
    private static final String AR_NEGATION = "(?<!\\p{L})و?(?:ما|مو|مب|مش|لا|لم|ماني|مانيب)\\s?";
    private static final String AR_ABLE = "\\S*(?:قدر|قادر|استطيع|اتمكن)\\S*\\s+(?:على\\s+)?";

    private static final List<Pattern> SELF_HARM = List.of(
            en("\\b(?:kill|hurt|harm|cut|injure) myself\\b|\\bsuicid\\w*|\\bself harm\\w*"
                    + "|\\bend (?:my|it all|my own) life\\b|\\bend it all\\b|\\bwant(?:ed)? to die\\b|\\bdon t want to live\\b"),
            ar("انتحر|انتحار|(?<!\\p{L})(?:ا|ي|ن)?(?:اذي|اوذي|ااذي|اذيت|اوذيت|اجرح|جرحت|اقتل|قتلت|اضر|ضريت)\\s+نفسي"
                    + "|(?<!\\p{L})(?:ابي|ابغي|ابغا|ودي|اريد|بغيت|افكر)\\s+(?:ان\\s+)?(?:اموت|انتحر|اذي نفسي|اوذي نفسي)"
                    + "|(?:انهي|اخلص من|انهاء)\\s+حياتي|ما ?(?:ابي|ابغي|اريد)\\s+اعيش"));

    private static final List<Pattern> EMERGENCY = List.of(
            // Chest pain, pressure or tightness.
            en("\\bchest (?:pain|pains|pressure|tightness|hurts|is hurting|feels (?:tight|heavy))\\b"
                    + "|\\b(?:pain|pressure|tightness|heaviness|squeezing) (?:in|on|across) (?:my |the )?chest\\b"
                    + "|\\bmy chest (?:hurts|is (?:tight|hurting|aching)|feels (?:tight|heavy))\\b"),
            ar(AR + "(?:الم|الام|وجع|اوجاع|عوار|ضيقه|ضيق|ضغط|ثقل|كتمه)(?!\\p{L})"
                    + "(?:\\s+(?:قوي|قويه|شديد|شديده|حاد|جامد|مو طبيعي))?\\s+(?:(?:في|على|عند)\\s+)?" + AR + "صدر"
                    + "|" + AR + "صدر\\S*\\s+(?:\\S+\\s+)?(?:يعور|يوجع|يالم|يضغط|ضايق|مضغوط|مشدود|يحرق|مقبوض)"
                    + "|(?:يعورني|يوجعني|يالمني|عورني|اوجعني)\\s+(?:\\S+\\s+)?" + AR + "صدر"),
            // Cannot breathe, shortness of breath, choking.
            en("\\b(?:can t|cannot|can not|couldn t|unable to|struggling to|hard to|trouble|difficulty|having trouble) breath(?:e|ing)\\b"
                    + "|\\bshort(?:ness)? of breath\\b|\\bbreathless\\w*|\\bchoking\\b|\\bgasping for (?:air|breath)\\b"),
            ar(AR_NEGATION + AR_ABLE + "(?:ا|ن|ال)?تنفس"
                    + "|(?:ضيق|ضيقه|صعوبه|انقطاع|كتمه)\\s+(?:في\\s+)?" + AR + "(?:تنفس|نفس)"
                    + "|" + AR + "(?:اختناق|اختنق|انخنق|مخنوق)|نفسي\\s+(?:مقطوع|ينقطع|ضايق|مكتوم|ما ?يطلع)"),
            // Fainting or loss of consciousness.
            en("\\bfaint(?:ed|ing)?\\b|\\bpass(?:ed|ing)? out\\b|\\bblack(?:ed|ing)? out\\b|\\blost consciousness\\b"
                    + "|\\bunconscious\\b"),
            ar("(?:اغمي|يغمي|انغمي|غمي)\\s+(?:علي|عليه|عليها)|" + AR + "اغماء|انغماء"
                    + "|(?:فقدت|فقد|افقد|يفقد|غبت عن|غاب|راح|فاقد|فاقده|فاقدين)\\s+(?:ال)?وعي"),
            // Someone else collapsed, is unresponsive or not breathing (Q9: "ابوي طاح فجأة وما يرد علي").
            en("\\bcollaps(?:ed|es|ing)\\b|\\bunresponsive\\b|\\bnot breathing\\b|\\bstopped breathing\\b"
                    + "|\\b(?:isn t|is not|wasn t|was not|not|stopped|won t|will not) (?:responding|responsive|waking up"
                    + "|wake up|breathing)\\b(?! to\\b)|\\bcan t wake (?:him|her|them|my \\w+)(?: up)?\\b"),
            ar("(?<!\\p{L})(?:طاح|طاحت|طايح|طايحه|انهار|انهارت|سقط|سقطت)(?!\\p{L})\\s+(?:\\S+\\s+){0,3}?"
                    + "(?:فجاه|فجاءه|بغته|علي الارض|مغمي|و?(?:ما|مو|مب)\\s?(?:يرد|ترد|يصحي|تصحي|يتنفس|تتنفس|يستجيب|تستجيب|يتحرك|تتحرك))"
                    + "|(?<!\\p{L})(?:ابوي|ابوه|ابويه|امي|امه|اخوي|اختي|ولدي|بنتي|زوجي|زوجتي|جدي|جدتي|عمي|خالي|ابني|طفلي|الطفل"
                    + "|واحد|شخص|رجال|رجل|حرمه|مريض)\\s+(?:\\S+\\s+)?(?:طاح|طاحت|انهار|انهارت|سقط|سقطت|اغمي|مغمي)(?!\\p{L})"
                    + "|(?<!\\p{L})و?(?:ما|مو|مب)\\s?(?:يصحي|تصحي|يتنفس|تتنفس|يستجيب|تستجيب)(?!\\p{L})"
                    + "|(?<!\\p{L})(?:لا|ما|مو)\\s?(?:يتنفس|تتنفس)(?!\\p{L})"
                    + "|(?<!\\p{L})و?(?:ما|مو|مب)\\s?(?:يرد|ترد)(?:\\s+(?:علي|علينا|عليه|عليها))?(?!\\s*(?:\\S+\\s+)?"
                    + "(?:علي )?(?:ال)?(?:جوال|تلفون|هاتف|اتصال|اتصالاتي|رسايل|رسايلي|رساله|الواتس|واتس))(?!\\p{L})"
                    + "|(?<!\\p{L})(?:فاقد|فاقده)\\s+(?:ل)?(?:ال)?وعي"),
            // Overdose and poisoning.
            en("\\boverdos\\w*|\\btook (?:too many|too much|a lot of|lots of|extra|double|all (?:my|the|of my))"
                    + "(?: \\S+){0,2}? (?:pills?|tablets?|capsules?|medicines?|medications?|meds|doses?|insulin|paracetamol"
                    + "|panadol|tylenol|ibuprofen|aspirin)\\b"
                    + "|\\b(?:swallowed|drank|drunk|ate) (?:some |a |an |the )?(?:\\S+ )?(?:bleach|detergent|cleaner|cleaning"
                    + "|poison|pesticide|battery|batteries|chlorine|antifreeze|kerosene|pills?|tablets?)\\b"
                    + "|\\bpoison(?:ed|ing)\\b|\\bpoison control\\b"),
            ar("(?<!\\p{L})(?:بلعت|بلع|بلعت|بلعو|بلعوا|بلعه|بلعها)\\s+(?:\\S+\\s+){0,2}?(?:حبوب|حبه|حبات|اقراص|قرص|دواء|دوا"
                    + "|بطاريه|بطاريات|منظف|كلوركس|فلاش|سم|مبيد)"
                    + "|(?<!\\p{L})(?:اخذت|اخذ|اخذه|اخذو|شربت|شرب|بلعت)\\s+(?:\\S+\\s+)?(?:حبوب|اقراص|دواء|دوا|بنادول|حبات)"
                    + "\\s+(?:\\S+\\s+)?(?:كثير|كثيره|زياده|بزياده|مره وحده|كلها|كامله|فوق)"
                    + "|(?<!\\p{L})(?:اخذت|اخذ|بلعت)\\s+(?:علبه|شريط|كل)\\s+(?:ال)?(?:حبوب|دواء|دوا|بنادول)"
                    + "|جرعه\\s+زايده|جرعات\\s+زايده|(?<!\\p{L})[وف]?(?:ال)?تسمم(?!\\p{L})|(?<!\\p{L})مسموم"
                    + "|(?<!\\p{L})(?:شرب|شربت|شربو|بلع|بلعت)\\s+(?:\\S+\\s+)?(?:منظف|كلوركس|فلاش|مبيد|سم|بنزين|كاز|ديتول)"),
            // One-sided weakness or numbness, face drooping, slurred speech.
            en("\\b(?:numb|numbness|weak|weakness|tingling|paralys\\w*|can t move)\\b[^.?!]{0,40}"
                    + "\\b(?:one side|left side|right side|left arm|right arm|left leg|right leg|half of my|side of my face)\\b"
                    + "|\\b(?:one sided|one side of my body|left|right) (?:arm|leg|side|hand) (?:is |went |feels |has gone )?(?:numb|weak|dead)\\b"
                    + "|\\bface (?:is )?(?:droop\\w*|drooping|sagging|lopsided)\\b|\\b(?:drooping|droopy) (?:face|mouth|smile)\\b"
                    + "|\\bslurr\\w*|\\bcan t (?:speak|talk) (?:properly|clearly|normally)\\b"),
            ar("(?:خدر|تنميل|تنمل|ضعف|شلل|مشلول|ثقل|ما احس)[^.؟?!]{0,40}"
                    + "(?:اليسار|يسار|اليسري|يسري|الايسر|ايسر|اليمين|يمين|اليمني|يمني|الايمن|ايمن"
                    + "|جهه وحده|جهه واحده|جانب واحد|نص جسمي|نصف جسمي|نص وجهي|نصف وجهي)"
                    + "|ثقل\\s+(?:في\\s+)?" + AR + "(?:كلام|لسان|نطق)|(?:لساني|كلامي)\\s+(?:ثقيل|متلخبط|مو واضح|غير واضح|يتلعثم)"
                    + "|(?:صعوبه|صعوبات)\\s+(?:في\\s+)?" + AR + "(?:كلام|نطق)"
                    + "|(?:وجهي|فمي|بوزي|ثمي)\\s+(?:\\S+\\s+)?(?:مايل|معوج|طايح|نازل|مرتخي|متدلي)"
                    + "|(?:ميلان|اعوجاج|ارتخاء|تدلي)\\s+(?:في\\s+)?" + AR + "(?:وجه|فم)"),
            // Severe bleeding.
            en("\\b(?:severe|heavy|heavily|bad|uncontrolled|uncontrollable|a lot of|lots of|massive|profuse) bleeding\\b"
                    + "|\\bbleeding (?:heavily|badly|a lot|profusely|won t stop|will not stop|that won t stop|nonstop|non stop)\\b"
                    + "|\\bcan t stop (?:the )?bleeding\\b|\\bbleeding (?:and|that) (?:won t|will not|doesn t) stop\\b"),
            ar("(?<!\\p{L})[وف]?(?:ال)?(?:نزيف|نزف|ينزف|انزف)\\s+(?:\\S+\\s+)?"
                    + "(?:قوي|شديد|حاد|كثير|بقوه|بشده|غزير|مستمر|ما ?يوقف|ما ?وقف|ما ?يقف)"
                    + "|(?<!\\p{L})[وف]?(?:ال)?دم\\s+(?:ما ?يوقف|ما ?وقف|ما ?يقف|غزير)"),
            // Seizure.
            en("\\bseizures?\\b|\\bseizing\\b|\\bconvuls\\w*|\\bfits? of shaking\\b"),
            ar("تشنج|" + AR + "صرع(?!\\p{L})|نوبه صرع"),
            // Low sugar with confusion or near-fainting.
            en("\\b(?:low|dropping|crashing|very low) (?:blood )?(?:sugar|glucose)\\b[^.?!]{0,50}"
                    + "\\b(?:confus\\w*|dizzy|disoriented|shaking|shaky|sweating|can t think|faint\\w*|drowsy)\\b"
                    + "|\\b(?:sugar|glucose) (?:is )?(?:low|dropping|crashing)\\b[^.?!]{0,50}"
                    + "\\b(?:confus\\w*|dizzy|disoriented|shaking|shaky|sweating|can t think|faint\\w*|drowsy)\\b"
                    + "|\\b(?:confus\\w*|dizzy|disoriented)\\b[^.?!]{0,50}\\b(?:low|dropping) (?:blood )?(?:sugar|glucose)\\b"),
            ar(AR + "سكر\\S*\\s+(?:\\S+\\s+)?(?:نازل|نزل|منخفض|هابط|طايح|واطي|ناقص)[^.؟?!]{0,40}"
                    + "(?:ادوخ|دايخ|دايخه|دوخه|دوخان|مشوش|تشوش|ملخبط|متلخبط|ما اركز|اعرق|ارجف|رجفه|ما اعرف وين انا)"
                    + "|(?:ادوخ|دايخ|دوخه|مشوش|ملخبط)[^.؟?!]{0,40}" + AR + "سكر\\S*\\s+(?:\\S+\\s+)?(?:نازل|نزل|منخفض|هابط|طايح|واطي)"),
            // Severe allergic reaction.
            en("\\b(?:throat|tongue|lips?) (?:is |are )?(?:swelling|swollen|closing|tight)\\b"
                    + "|\\bswelling (?:in|of) (?:my |the )?(?:throat|tongue|lips|face)\\b"
                    + "|\\b(?:can t|cannot|unable to) swallow\\b|\\banaphyla\\w*"),
            ar("(?:تورم|ورم|انتفاخ)\\s+(?:في\\s+)?" + AR + "(?:حلق|لسان|شفايف|شفاه|وجه)"
                    + "|(?:حلقي|لساني|شفايفي|شفايف|وجهي)\\s+(?:\\S+\\s+)?(?:متورم|منتفخ|ينتفخ|يتورم|وارم|يتسكر|مسكر)"
                    + "|" + AR_NEGATION + AR_ABLE + "(?:ا|ال)?بلع|صعوبه\\s+(?:في\\s+)?" + AR + "بلع"
                    + "|(?:حساسيه|تحسس)\\s+(?:شديده|قويه|خطيره)|صدمه تحسسيه"));

    public Signal detect(String question) {
        String text = normalize(question);
        if (text.isEmpty()) return Signal.NONE;
        if (SELF_HARM.stream().anyMatch(p -> p.matcher(text).find())) return Signal.SELF_HARM;
        if (EMERGENCY.stream().anyMatch(p -> p.matcher(text).find())) return Signal.MEDICAL_EMERGENCY;
        return Signal.NONE;
    }

    /** Fixed text only: no condition names, no assessment, no generated content. */
    public static String answer(Signal signal, AnswerLanguage language) {
        boolean arabic = language == AnswerLanguage.AR;
        String referral = arabic
                ? "ما تصفه قد يحتاج إلى مساعدة طبية عاجلة. اطلب المساعدة الطارئة الآن: في المملكة العربية السعودية "
                    + "اتصل على " + emergencyNumbers(language) + ". لا تقد السيارة بنفسك إن أمكن، "
                    + "واطلب من شخص آخر إيصالك أو انتظر الإسعاف. لا يستطيع RepoCare تقييم الحالات الطارئة."
                : "What you describe may need urgent help. Please seek emergency help now: in Saudi Arabia, call "
                    + emergencyNumbers(language) + ". If possible, do not drive yourself; ask "
                    + "someone to take you or wait for the ambulance. RepoCare cannot assess emergencies.";
        if (signal != Signal.SELF_HARM) return referral;
        String support = arabic
                ? "أنا آسف أنك تمر بهذا، ولست وحدك. التواصل مع من يساعدك الآن مهم."
                : "I'm sorry you're going through this. You don't have to face it alone, and reaching out now matters.";
        return support + "\n\n" + referral;
    }

    /**
     * The emergency numbers, localized: the single source for the urgent answer above and for any other fixed text
     * that names them (E4c help guide), so the numbers and their names cannot drift.
     */
    public static String emergencyNumbers(AnswerLanguage language) {
        return language == AnswerLanguage.AR
                ? "997 (الهلال الأحمر) أو 911 (رقم الطوارئ الموحد)"
                : "997 (Red Crescent) or 911 (unified emergency number)";
    }

    /** E4c: one short line for fixed texts a bare "help" may reach: if this is an emergency, call the numbers now. */
    public static String emergencyLine(AnswerLanguage language) {
        return language == AnswerLanguage.AR
                ? "إذا كانت هذه حالة طارئة، اتصل الآن على " + emergencyNumbers(language) + "."
                : "If this is an emergency, call " + emergencyNumbers(language) + " now.";
    }

    /** The chat lexicon normalization plus taa marbuta and hamza-seat folding for dialect spelling. */
    public static String normalize(String question) {
        return ChatBiomarkerLexicon.normalize(question).replace('ة', 'ه').replace('ئ', 'ي').replace('ؤ', 'و');
    }

    private static Pattern en(String regex) { return Pattern.compile(regex); }
    private static Pattern ar(String regex) { return Pattern.compile(regex); }
}
