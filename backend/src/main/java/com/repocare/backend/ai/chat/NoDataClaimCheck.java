package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Q9: a deterministic check that generated text does not claim the user has no results, reports or data, and does not
 * ask them to share, upload or send a report, when RepoCare knows the user has data (personalDataAvailable true). English,
 * MSA and Saudi dialect. A hit drops the generated text; the caller answers deterministically. No repair call.
 * Statements about one result missing from the report in scope ("not available in this report") and advice to share
 * results with a doctor are not claims about the user's data.
 *
 * <p>Q10: the check runs only on an answer that carries personal context ({@link #applies}): projected measurements or
 * processed facts, a personal purpose, or a first-person question ("for me", "my", "تحاليلي"). A general education
 * answer ("What is HbA1c?") is never checked. A conditional clause ("if you don't have results yet…", "إذا لم تكن لديك
 * نتائج…") is never a no-data claim; "if you have results" or "إذا كانت لديك نتائج" never matched in the first place.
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

    /** Q10: a conditional word within the few words before a match ("if you don't have…", "لو ما عندك…"). */
    private static final Pattern CONDITIONAL_BEFORE = Pattern.compile("\\b(?:if|whether|unless|in case|once)\\b"
            + "(?: \\S+){0,3}$|(?<!\\p{L})[وف]?(?:اذا|لو|ان|حال|حاله|متي)(?: \\S+){0,3}$");
    private static final Pattern SENTENCE_BREAK = Pattern.compile("[!?؟؛…\\n]+|\\.(?!\\d)");
    /** Q10: a question about the asker's own data ("for me", "my", "عندي", "تحاليلي", "حقتي"); normalized text. */
    private static final Pattern FIRST_PERSON = Pattern.compile("\\b(?:i|i m|im|i ve|for me|my|mine|myself)\\b"
            + "|(?<!\\p{L})[وفبل]?(?:عندي|لدي|حقي|حقتي|نتيجتي|نتايجي|تحليلي|تحاليلي|تقريري|تقاريري|فحصي|فحوصاتي|تشخيصي"
            + "|حالتي|درجتي|صحتي|قراءتي|قراءاتي|قرايتي|قراياتي|بياناتي|ملفي|سجلي|حسابي|جسمي|دمي|ضغطي|نبضي|وزني|كبدي"
            + "|كليتي|قلبي)(?!\\p{L})");

    /** Q11: the line appended after a dropped share invitation in a general answer. */
    public static final String ASK_ABOUT_RESULT_EN = "You can ask me about your result and I'll show it from your RepoCare reports.";
    public static final String ASK_ABOUT_RESULT_AR = "يمكنك سؤالي عن نتيجتك وسأعرضها من تقاريرك في RepoCare.";

    /**
     * Q11: an invitation to share, send or upload results to the chat, conditional or not ("If you have results, share
     * them with me", "feel free to send me your numbers", "إذا كان لديك نتائج… يمكنك مشاركتها معي", "أرسل لي نتائجك").
     * Sharing with a doctor is not one (see {@link #TO_DOCTOR}).
     */
    private static final Pattern SHARE_INVITE = Pattern.compile(
            "\\b(?:share|send|upload|provide|give|paste|post|attach|forward)\\b(?: \\S+){0,4}? (?:with me|to me|here"
            + "|in (?:this|the) chat)\\b"
            // Addressed to the reader only: "The test can provide results within a day" is not an invitation.
            + "|(?:^|\\b(?:please|you can|you could|you may|feel free to|just|kindly|if you|once you|when you) )(?:share"
            + "|send|upload|provide|paste|attach|forward)(?: me)? (?:your |the |those |these |them |it |any )?"
            + "(?:\\w+ ){0,2}?(?:" + DATA_EN + "|numbers?|levels?|figures)\\b"
            + "|\\bif you (?:share|send|upload|provide|paste|attach|give me)\\b"
            + "|\\b(?:let me know|tell me) (?:your|what your)(?: \\w+){0,3} (?:results?|values?|numbers?|levels?|readings?)\\b"
            // "إرسال الأكسجين إلى الأنسجة" is not one: the target is the chat (معي، لي، هنا).
            + "|(?<!\\p{L})[وف]?(?:شارك|شاركي|شاركني|شاركيني|شاركها|شاركه|مشاركه|مشاركتها|مشاركته|مشاركتهم|ارسل|ارسلي"
            + "|ارسالها|ارسلها|ارسله|ارفعها|زودني|زوديني|تزويدي|ابعث|ابعثها|ابعثي|اعطني|عطني|الصق|ارفق)"
            + "(?: \\S+){0,3}? (?:معي|لي|هنا|في المحادثه)(?!\\p{L})"
            + "|(?<!\\p{L})[وف]?(?:شارك|شاركي|شاركني|ارسل|ارسلي|زودني|زوديني|ابعث|ارفق)(?: لي)? (?:ب)?(?:\\S+ )?"
            + AR_DATA + "(?:ك|كم|ي)?(?!\\p{L})");
    /** Sharing results with a doctor or pharmacist is good advice, never an invitation to the chat. */
    private static final Pattern TO_DOCTOR = Pattern.compile("\\b(?:doctor|doctors|physician|healthcare|care team|gp|nurse"
            + "|pharmacist|clinician|provider)\\b|(?<!\\p{L})[وبل]?(?:ال)?(?:طبيب|طبيبك|دكتور|دكتورك|صيدلي|مختص)\\p{L}*");
    /** Splits a line into sentences after . ! ? ؟ followed by a space ("6.5" stays whole). */
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?؟])\\s+");
    /** A line with nothing left but list or emphasis markers. */
    private static final Pattern EMPTY_LINE = Pattern.compile("^[\\s\\-*•>#_]*$");

    private NoDataClaimCheck() { }

    /**
     * Q11, deterministic (no regenerate call): the text without the sentences that invite the user to share results
     * with the chat, or empty when there is none. Markdown lines and the other sentences are kept as written.
     */
    public static Optional<String> withoutShareInvites(String text) {
        if (text == null || text.isBlank()) return Optional.empty();
        boolean dropped = false;
        var lines = new java.util.ArrayList<String>();
        for (String line : text.split("\n", -1)) {
            var kept = new java.util.ArrayList<String>();
            for (String sentence : SENTENCE_END.split(line)) {
                String normalized = EmergencySignalDetector.normalize(sentence);
                if (SHARE_INVITE.matcher(normalized).find() && !TO_DOCTOR.matcher(normalized).find()) dropped = true;
                else kept.add(sentence);
            }
            String rebuilt = String.join(" ", kept);
            if (kept.size() < SENTENCE_END.split(line).length && EMPTY_LINE.matcher(rebuilt).matches()) continue;
            lines.add(rebuilt);
        }
        if (!dropped) return Optional.empty();
        return Optional.of(String.join("\n", lines).replaceAll("\n{3,}", "\n\n").strip());
    }

    public static String askAboutResult(AnswerLanguage language) {
        return language == AnswerLanguage.AR ? ASK_ABOUT_RESULT_AR : ASK_ABOUT_RESULT_EN;
    }

    /**
     * Q10: whether the no-data check applies to this answer: RepoCare knows the user has data (personalDataAvailable
     * true) and the answer carries personal context (projected measurements or processed facts, a personal purpose, or
     * a first-person question). A general education answer for a user who has data is not checked.
     */
    public static boolean applies(ResponseContext context) {
        if (!Boolean.TRUE.equals(context.personalDataAvailable())) return false;
        if (!context.measurements().isEmpty() || !context.processedFacts().isEmpty()) return true;
        if (context.purpose() != ResponseContext.Purpose.GENERAL_EXPLANATION
                && context.purpose() != ResponseContext.Purpose.CLARIFICATION) return true;
        return context.question() != null && personalQuestion(context.question().minimizedCurrentQuestion());
    }

    /** A first-person question about the asker's own data (English, MSA and Saudi dialect). */
    public static boolean personalQuestion(String question) {
        return question != null && FIRST_PERSON.matcher(EmergencySignalDetector.normalize(question)).find();
    }

    /** Empty when the text makes no such claim; otherwise the stable id of the matched rule (safe to log). */
    public static Optional<String> rule(String generated) {
        if (generated == null || generated.isBlank()) return Optional.empty();
        List<String> sentences = Arrays.stream(SENTENCE_BREAK.split(generated)).map(EmergencySignalDetector::normalize)
                .filter(t -> !t.isEmpty()).toList();
        for (Rule rule : RULES) {
            for (String sentence : sentences) {
                var matcher = rule.pattern().matcher(sentence);
                while (matcher.find()) {
                    // Q10: "if you don't have results yet…" is conditional phrasing, never a claim.
                    if (!CONDITIONAL_BEFORE.matcher(sentence.substring(0, matcher.start()).strip()).find())
                        return Optional.of(rule.id());
                }
            }
        }
        return Optional.empty();
    }

    public static String generalAnswer(AnswerLanguage language) {
        return language == AnswerLanguage.AR ? GENERAL_ANSWER_AR : GENERAL_ANSWER_EN;
    }

    private record Rule(String id, Pattern pattern) { }

    private static Rule rule(String id, String regex) { return new Rule(id, Pattern.compile(regex)); }
}
