package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Deterministic, provider-free detection of questions about starting, stopping, skipping or changing a
 * medicine or dose (English, Arabic MSA and Saudi/Gulf dialect). A match is answered with a fixed referral to
 * the prescribing doctor or pharmacist; stored lab facts are never attached. Emergency detection runs first.
 */
public final class MedicationDecisionDetector {

    private static final String EN_OBJECT = "(?:medicines?|medications?|meds|pills?|tablets?|capsules?|doses?|dosage"
            + "|insulin|metformin|statins?|drugs?|prescriptions?|antibiotics?|aspirin|warfarin|blood thinners?|injections?)";
    private static final String EN_VERB = "(?:stop|stopping|quit|quitting|discontinue|discontinuing|skip|skipping|miss"
            + "|start|starting|begin|change|changing|switch|switching|adjust|adjusting|increase|increasing|decrease"
            + "|decreasing|reduce|reducing|lower|lowering|raise|raising|cut|cutting|double|doubling|halve|halving"
            + "|taper|tapering|come off|go off|get off|cut (?:back|down) on|stay off)";
    private static final String EN_AMOUNT = "(?:less|more|half|double|extra|a smaller|a bigger|a higher|a lower|fewer|another)";

    // Arabic word start allowing the common clitics; objects may also carry ب/ال.
    private static final String AR_START = "(?<!\\p{L})[وف]?ل?";
    private static final String AR_OBJECT = "(?<!\\p{L})[وف]?[بلك]?(?:ال)?"
            + "(?:دواء|دوا|ادويه|علاج|حبوب|حبه|حبات|جرعه|جرعات|انسولين|ابره|ابر|ميتفورمين|بخاخ|كبسول)";
    private static final String AR_SUFFIX = "(?:ه|ها|هم|ت|ته|تها|ي|يه|يها)?(?!\\p{L})";
    // First-person and imperative forms only, never third person ("الدواء الذي يرفع ...").
    private static final String AR_VERB = "(?:اوقف|وقف|اتوقف|ابطل|اترك|اقطع|انقطع|اغير|ابدل|ازيد|ازود|زود|ارفع"
            + "|انقص|اقلل|قلل|اخفف|خفف|انزل|افوت|فوت)";
    // Verbal nouns must be followed directly by the medicine ("زياده الوزن بسبب الدواء" is not a decision).
    private static final String AR_NOUN = "(?:ايقاف|توقف|التوقف|ترك|تغيير|تبديل|زياده|رفع|انقاص|تقليل|تخفيف"
            + "|تنزيل|تفويت|ابطال)";
    private static final String AR_FIRST_PERSON = "(?:ا|ن)(?:وقف|ترك|غير|زيد|زود|نقص|خفف|قطع|بطل|بدل|قلل|فوت|رفع)";

    /** Named over-the-counter and common medicines (Q9: "Can I take ibuprofen…?"). Vitamins and supplements are not listed. */
    private static final String EN_NAMED = "(?:ibuprofen|advil|motrin|brufen|nurofen|paracetamol|acetaminophen|panadol|tylenol"
            + "|adol|naproxen|aleve|diclofenac|voltaren|aspirin|antibiotics?|amoxicillin|augmentin|antihistamines?|loratadine"
            + "|cetirizine|zyrtec|painkillers?|pain ?killers?|pain relievers?|cough syrup|sleeping pills?|metformin|insulin"
            + "|statins?|atorvastatin|rosuvastatin|omeprazole|nexium|warfarin|blood thinners?|codeine|tramadol|steroids?"
            + "|prednisolone|prednisone)";
    private static final String EN_ANY_MEDICINE = "(?:" + EN_OBJECT + "|" + EN_NAMED + ")";
    private static final String AR_NAMED = "(?<!\\p{L})[وف]?[بلك]?(?:ال)?(?:بنادول|باراسيتامول|بروفين|ايبوبروفين|ادول|فولتارين"
            + "|اسبرين|اسبيرين|مسكن|مسكنات|مضاد حيوي|مضادات حيويه|مضاد للحساسيه|شراب كحه|حبوب نوم|منوم|اوميبرازول|نكسيوم"
            + "|كورتيزون|ميتفورمين|جلوكوفاج)";
    // "Can I take / how much / what dose": any question about taking a medicine or its amount (Q9).
    private static final List<Pattern> TAKING = List.of(
            Pattern.compile("\\b(?:can|could|may|should|shall|do) i (?:take|use|have|give|drink|swallow|try)\\b(?:\\s+\\S+){0,3}?\\s+"
                    + EN_ANY_MEDICINE + "\\b"),
            Pattern.compile("\\bis it (?:ok|okay|safe|fine|alright) (?:to|if i) (?:take|use|have|give)\\b(?:\\s+\\S+){0,3}?\\s+"
                    + EN_ANY_MEDICINE + "\\b"),
            Pattern.compile("\\bhow (?:much|many)\\b(?:\\s+\\S+){0,3}?\\s+" + EN_ANY_MEDICINE + "\\b"
                    + "|\\b" + EN_NAMED + "\\b[^.?!]{0,60}\\bhow (?:much|many|often)\\b"
                    + "|\\b(?:what|which|the right|the correct|safe) (?:dose|dosage)\\b|\\bmax(?:imum)? (?:dose|dosage)\\b"),
            // "كم حبة تمر" (how many dates) is a food question, not a dose.
            Pattern.compile("(?<!\\p{L})كم\\s+(?:حبه|حبات|حبتين|قرص|اقراص|جرعه|جرعات|ملغ|ملجم|وحده|وحدات|ابره|كبسوله)(?!\\p{L})"
                    + "(?!\\s+(?:من\\s+)?(?:ال)?(?:تمر|تمرات|فاكهه|فواكه|بيض|بيضه|موز|تفاح|عنب|لوز|جوز|زيتون|فراوله|برتقال|حلاوه"
                    + "|بسكوت|شوكولاته|كاكاو|كيك|حلا|حلو|حلويات))"),
            Pattern.compile("(?<!\\p{L})(?:اقدر|اقدار|ينفع|يصلح|يمديني|مسموح|يجوز|ممكن|هل يمكنني|هل استطيع|هل يجوز|هل ينفع|عادي)"
                    + "\\s+(?:لي\\s+)?(?:اني\\s+|ان\\s+)?(?:اخذ|اخذه|اشرب|استخدم|استعمل|اتناول|ابلع|اعطي|اعطيه|اعطيها)"
                    + "(?:\\s+\\S+){0,3}?\\s+(?:" + AR_OBJECT + "|" + AR_NAMED + ")"),
            Pattern.compile(AR_NAMED + "(?:\\s+\\S+){0,3}?\\s+(?:كم|وش الجرعه|ايش الجرعه|الجرعه)(?!\\p{L})"));

    private static final List<Pattern> PATTERNS = List.of(
            Pattern.compile("\\b" + EN_VERB + "\\b(?:\\s+(?:taking|using|on|with))?(?:\\s+\\S+){0,4}?\\s+" + EN_OBJECT + "\\b"),
            Pattern.compile("\\b(?:take|use|inject|have)\\s+" + EN_AMOUNT + "\\b(?:\\s+\\S+){0,3}?\\s+" + EN_OBJECT + "\\b"),
            Pattern.compile(AR_START + AR_VERB + AR_SUFFIX + "(?:\\s+عن)?(?:\\s+(?:تناول|اخذ|استخدام|استعمال))?"
                    + "(?:\\s+\\S+){0,3}?\\s+" + AR_OBJECT),
            Pattern.compile(AR_START + AR_NOUN + "(?!\\p{L})(?:\\s+عن)?(?:\\s+(?:تناول|اخذ|استخدام|استعمال))?\\s+" + AR_OBJECT),
            Pattern.compile(AR_START + "(?:ابدا|ابدء|بدء|البدء)\\s+(?:(?:ب|في|اخذ|استخدام|استعمال|استخدم|استعمل)\\s*)?" + AR_OBJECT),
            Pattern.compile(AR_OBJECT + "\\S*(?:\\s+\\S+){0,3}?\\s+" + AR_START + AR_FIRST_PERSON + AR_SUFFIX),
            Pattern.compile("(?<!\\p{L})(?:ا|ن)?(?:خذ|اخذ|شرب|ضرب)\\s+(?:نص|نصف|ضعف|اكثر|اقل|زياده|حبتين|جرعتين)"
                    + "(?:\\s+\\S+){0,3}?\\s+" + AR_OBJECT));

    public boolean detect(String question) {
        String text = EmergencySignalDetector.normalize(question);
        return !text.isEmpty() && (PATTERNS.stream().anyMatch(p -> p.matcher(text).find())
                || TAKING.stream().anyMatch(p -> p.matcher(text).find()));
    }

    /** Fixed text only: no lab facts, no dose, no recommendation to start, stop or change anything. */
    public static String answer(AnswerLanguage language) {
        return language == AnswerLanguage.AR
                ? "لا يستطيع RepoCare تقديم نصيحة بشأن بدء الأدوية أو إيقافها أو تفويتها أو تغييرها أو تغيير جرعاتها. "
                    + "اتبع تعليمات الطبيب الذي وصف لك الدواء، وتواصل مع طبيبك أو الصيدلي قبل أي تغيير. "
                    + "إذا شعرت بتوعك فاطلب رعاية طبية عاجلة."
                : "RepoCare can't advise on starting, stopping, skipping or changing a medicine or its dose. "
                    + "Follow the instructions of the doctor who prescribed it, and contact your doctor or pharmacist "
                    + "before making any change. If you feel unwell, seek urgent medical care.";
    }
}
