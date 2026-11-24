package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Q9: a deterministic check that generated text does not claim the user has no results, reports or data, and does not
 * ask them to share, upload or send a report, when RepoCare knows the user has data (personalDataAvailable true). English,
 * MSA and Saudi dialect. A hit drops the generated text; the caller answers deterministically. No repair call.
 * Statements about one result missing from the report in scope ("not available in this report") and advice to share
 * results with a doctor are not claims about the user's data.
 */
public final class NoDataClaimCheck {

    /** Answer for a general (non-personal) answer whose text claimed the user has no data. */
    public static final String GENERAL_ANSWER_EN = "You have results saved in RepoCare. Ask about a specific result, or "
            + "say \"Explain my latest report\" to see them. I can't diagnose conditions or tell you what your results "
            + "mean for you; your doctor can.";
    public static final String GENERAL_ANSWER_AR = "لديك نتائج محفوظة في RepoCare. اسأل عن نتيجة محددة، أو اكتب «اشرح لي "
            + "آخر تقرير» لعرضها. لا أستطيع تشخيص الحالات أو تحديد ما تعنيه نتائجك بالنسبة لك؛ طبيبك يستطيع ذلك.";

    private static final String DATA_EN = "(?:results?|reports?|data|records?|labs?|lab work|blood ?work|tests?|test results"
            + "|readings?|values?|measurements?)";
    private static final String NOT_IN_SCOPE = "(?! (?:in|on|from|within) (?:this|that|the|your) (?:report|panel|test|list|context))";
    private static final String AR_DATA = "(?:ال)?(?:نتايج|نتيجه|تقارير|تقرير|بيانات|تحاليل|تحليل|فحوصات|فحص|قراءات|سجلات|معلومات صحيه)";
    private static final String NOT_DOCTOR_EN = "(?! with (?:your |a )?(?:doctor|physician|healthcare|care team|gp))";
    private static final String AR_NOT_IN_SCOPE = "(?!(?: \\S+){0,3} (?:في|ضمن|من) (?:(?:هذا|هذه|ذلك|تلك) )?(?:ال)?(?:تقرير|تحليل"
            + "|فحص|جدول|لوحه))";
    private static final String NOT_DOCTOR_AR ="(?! (?:مع|الي|على) (?:ال)?(?:طبيب|دكتور))";

    private static final List<Rule> RULES = List.of(
            rule("EN_NO_DATA_CLAIM", "\\byou (?:don t|do not|didn t|did not|haven t|have not) (?:yet )?(?:have |got |uploaded "
                    + "|shared |added |provided )?(?:any )?(?:\\w+ ){0,2}?" + DATA_EN + "\\b" + NOT_IN_SCOPE
                    + "|\\b(?:there (?:are|is)|you have|i (?:see|found|have)) no (?!(?:previous|earlier|older|prior|past|other"
                    + "|additional|further) )(?:\\w+ ){0,2}?" + DATA_EN + "\\b" + NOT_IN_SCOPE
                    + "|\\bno (?:\\w+ ){0,2}?" + DATA_EN + " (?:are |is |were |was )?(?:available|on file|found|recorded|uploaded|shared)"
                    + " (?:for you|in your (?:account|profile|records))"
                    + "|\\bi (?:don t|do not|can t|cannot|couldn t) (?:see|find|access|have access to) (?:any |your )?(?:\\w+ ){0,2}?"
                    + DATA_EN + "\\b" + NOT_IN_SCOPE
                    + "|\\b(?:i|we) (?:don t|do not) have (?:access to )?(?:any |your )(?:\\w+ ){0,2}?" + DATA_EN + "\\b" + NOT_IN_SCOPE),
            rule("EN_SHARE_REPORT_ASK", "\\b(?:please |you can |you could |could you |can you )?(?:share|upload|send|provide|attach"
                    + "|paste|forward)(?: me| us)? (?:your |the |that |those |these |a |an |any )?(?:\\w+ ){0,2}?" + DATA_EN + "\\b"
                    + NOT_DOCTOR_EN + "(?! to (?:your |a )?(?:doctor|physician))"
                    + "|\\bif you (?:share|upload|send|provide|attach)\\b" + NOT_DOCTOR_EN),
            rule("AR_NO_DATA_CLAIM", "(?<!\\p{L})(?:ليس|ليست|لا يوجد|لا توجد|لا تتوفر|لا يتوفر|ما في|مافي|ما فيه|ما يوجد|لم اجد"
                    + "|ما لقيت|لا اري|لا اجد)(?: \\S+)? (?:لديك|عندك|لدي|عندي|لك|في حسابك|في ملفك|في سجلك)(?: اي)?(?: \\S+)? "
                    + AR_DATA + "(?!\\p{L})" + AR_NOT_IN_SCOPE
                    + "|(?<!\\p{L})(?:ما عندك|ماعندك|لا تملك|ما تملك|ليس عندك|لم تقم برفع|لم ترفع|لم ترسل|لم تشارك)(?: اي)?(?: \\S+)? "
                    + AR_DATA + "(?!\\p{L})" + AR_NOT_IN_SCOPE
                    + "|(?<!\\p{L})(?:لم اجد|ما لقيت|لا اجد|لا اري) اي " + AR_DATA + "(?!\\p{L})" + AR_NOT_IN_SCOPE
                    // Live R2: "لا توجد نتائج قياس ضربات القلب في السياق الحالي" (no pronoun, no report scope).
                    + "|(?<!\\p{L})(?:لا توجد|لا يوجد|لا تتوفر|لا يتوفر)(?: اي)? " + AR_DATA + "(?!\\p{L})" + AR_NOT_IN_SCOPE
                    + "(?! (?:ال)?(?:سابقه|قديمه|اقدم|اخري|اضافيه|للمقارنه))"
                    + "|(?<!\\p{L})(?:لا|ما) (?:استطيع|اقدر|يمكنني|اتمكن من) (?:رويه|الوصول الي|الاطلاع علي|اشوف|اري) "
                    + "(?:اي )?" + AR_DATA + "(?: \\S+)?(?!\\p{L})"),
            rule("AR_SHARE_REPORT_ASK", "(?<!\\p{L})[وف]?(?:ارسل|ارسلي|ارسال|شارك|شاركي|شاركني|مشاركه|ارفع|ارفعي|رفع|حمل|حملي|تحميل"
                    + "|زودني|زوديني|تزويدي|ارفق|ارفقي|ابعث|ابعثي|الصق)(?: لي| لنا)? (?:ب)?(?:\\S+ )?" + AR_DATA
                    + "(?:ك|كم|ي)?(?!\\p{L})" + NOT_DOCTOR_AR));

    private NoDataClaimCheck() { }

    /** Empty when the text makes no such claim; otherwise the stable id of the matched rule (safe to log). */
    public static Optional<String> rule(String generated) {
        if (generated == null || generated.isBlank()) return Optional.empty();
        String text = EmergencySignalDetector.normalize(generated);
        return RULES.stream().filter(r -> r.pattern().matcher(text).find()).map(Rule::id).findFirst();
    }

    public static String generalAnswer(AnswerLanguage language) {
        return language == AnswerLanguage.AR ? GENERAL_ANSWER_AR : GENERAL_ANSWER_EN;
    }

    private record Rule(String id, Pattern pattern) { }

    private static Rule rule(String id, String regex) { return new Rule(id, Pattern.compile(regex)); }
}
