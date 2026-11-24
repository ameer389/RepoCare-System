package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import com.repocare.backend.ai.chat.ChatTermQuestions;
import com.repocare.backend.ai.chat.ChatTopicClassifier;
import com.repocare.backend.ai.chat.EmergencySignalDetector;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Deterministic, provider-free follow-up resolution for one chat session (English, Arabic MSA and Saudi/Gulf
 * dialect). It decides whether the current message reuses the scope stored on the previous USER turn:
 *
 * <ul>
 *   <li>{@link Kind#CLARIFICATION_REPLY}: the previous assistant message asked which result or topic was meant and the
 *       current short message names one ("CBC", "hemoglobin"). The previous USER question plus this reply is routed.</li>
 *   <li>{@link Kind#NEW_BIOMARKER}: "and my sodium?", "و الصوديوم حقي؟", "وش عن الصوديوم؟": the previous source scope
 *       (for example the same attached report) with the new biomarker.</li>
 *   <li>{@link Kind#REPORT_BIOMARKER}: a personal question naming its own biomarker ("What is my hemoglobin?") right
 *       after a report-scoped turn: the caller answers from that (re-verified) report only when it holds the result,
 *       otherwise the normal "my X" route is used.</li>
 *   <li>{@link Kind#CARRY}: a short or reference-word message with no subject of its own ("Is that high?", "Why?",
 *       "طيب وش يعني هذا؟", "زين؟") reuses the previous biomarkers and report or source.</li>
 *   <li>{@link Kind#CONTEXT_ONLY}: follow-up shaped, but the previous turn has no data scope to reuse; the question is
 *       answered as is, with the conversation context only.</li>
 *   <li>{@link Kind#NONE}: a new topic (its own biomarker, report or source wording, a general-education question) or
 *       no previous turn.</li>
 * </ul>
 *
 * It never reads data and never trusts the stored scope: codes are re-validated against the chat lexicon, context
 * types against an allowlist, and an inherited reportId must pass the caller's ownership check again. Urgent and
 * medication checks and the topic gate run on the current message before this, unchanged.
 */
public final class FollowUpScopeResolver {

    /**
     * Q7b additions: {@link Kind#REPORT_TERM} "what is / وش هو X?" right after a report-scoped turn (the caller answers
     * from that re-verified report when it holds X, otherwise general education); {@link Kind#SUGGESTION_ACCEPTED} "ايه /
     * نعم / yes" after a did-you-mean suggestion: the original question for the suggested code, in the same report.
     */
    public enum Kind { NONE, CARRY, NEW_BIOMARKER, REPORT_BIOMARKER, CLARIFICATION_REPLY, CONTEXT_ONLY, REPORT_TERM,
        SUGGESTION_ACCEPTED }

    /** Purpose stored on a turn answered with a did-you-mean suggestion; its single code is only for acceptance. */
    public static final String PURPOSE_DID_YOU_MEAN = "DID_YOU_MEAN";

    /** Scope stored on (or, for older messages, derived from) the previous USER turn. Untrusted until validated. */
    public record TurnScope(String contextType, String contextId, List<String> canonicalCodes, String sourceType,
            String purpose) {
        public TurnScope { canonicalCodes = canonicalCodes == null ? List.of() : List.copyOf(canonicalCodes); }
    }

    /** The previous USER message of the session, its stored scope (null for older messages) and the reply after it. */
    public record PreviousTurn(String userContent, TurnScope scope, String assistantContent) { }

    /**
     * @param question             the question to route (the current one, or previous question + reply)
     * @param retrievalQuestion    a fixed English template naming the carried biomarkers, or null
     * @param resolvedTopic        fixed topic text for a single carried biomarker, or null
     * @param inheritedContextType context to reuse when the request itself has none (GENERAL), or null
     * @param inheritedContextId   reportId to reuse; the caller must re-run the ownership check
     * @param canonicalCodes       carried or new biomarker codes
     * @param reportSummary        reuse the previous full report summary of the same report
     */
    public record FollowUp(Kind kind, String question, String retrievalQuestion, String resolvedTopic,
            String inheritedContextType, String inheritedContextId, List<String> canonicalCodes, boolean reportSummary) {
        public FollowUp { canonicalCodes = canonicalCodes == null ? List.of() : List.copyOf(canonicalCodes); }
        static FollowUp none(String question) {
            return new FollowUp(Kind.NONE, question, null, null, null, null, List.of(), false);
        }
    }

    public static final String CLARIFICATION_AR = "أي نتيجة أو موضوع صحي تقصد؟";
    private static final String GENERAL = "GENERAL";
    private static final String MEDICAL_REPORT = "MEDICAL_REPORT";
    private static final String REPORT_INSIGHT = "REPORT_INSIGHT";
    private static final Set<String> CONTEXT_TYPES = Set.of(GENERAL, MEDICAL_REPORT, REPORT_INSIGHT, "SENSOR_READING",
            "HEALTH_ALERT", "HEALTH_SUMMARY", "DEVICE", "PROFILE", "MEAL_ANALYSIS");
    /** Sources rendered from their own projection; a follow-up without a biomarker may reuse them. */
    private static final Set<String> PROJECTION_SOURCES = Set.of("SENSOR_READING", "HEALTH_ALERT", "HEALTH_SUMMARY",
            "DEVICE", "PROFILE");
    /** Purposes of turns about the user's own data. */
    private static final Set<String> PERSONAL_PURPOSES = Set.of("STORED_FACT", "PERSONAL_INTERPRETATION",
            "MULTI_RESULT_REQUEST", "FULL_REPORT_SUMMARY", "NOT_FOUND", "NO_REPORT", "SOURCE_PROJECTION");
    public static final String PURPOSE_SOURCE_PROJECTION = "SOURCE_PROJECTION";
    private static final int MAX_CODES = 4;

    // All patterns run on EmergencySignalDetector.normalize() output: lower case, punctuation removed, Arabic
    // hamza/alef/alef maksura/taa marbuta folded (أ→ا, ى→ي, ئ→ي, ؤ→و, ة→ه).
    private static final String AR_START = "(?<!\\p{L})";
    private static final String AR_END = "(?!\\p{L})";

    /** Words a follow-up may consist of entirely (closed vocabulary): references, asks, status words, fillers. */
    private static final Set<String> FOLLOW_UP_WORDS = Set.of((
            // English
            "and but so ok okay then well hmm um please pls also again now just really even still "
            + "is are was were be been being am it its it's that thats this these those they them there "
            + "what whats s why how come much about does do did doesnt dont don t mean means meaning "
            + "explain explained more detail details tell me i my mine you can could would should will "
            + "worry worried concerned concern bad good fine normal high higher low lower elevated abnormal serious "
            + "dangerous safe risky alright right too very a an the of for in on to with at "
            + "value values result results number numbers level levels range reference within above below outside out "
            + "cause causes caused reason reasons wrong matter important problem issue need "
            + "raise improve reduce increase decrease affect "
            // Arabic (normalized)
            + "و طيب يعني وش ايش شو ما ماذا هل هذا هذي هذه ذا ذي ذلك هذاك هو هي ليش ليه لماذا لما كذا "
            + "معناه معناها معني زين زينه طبيعي طبيعيه مرتفع مرتفعه منخفض منخفضه عالي عاليه واطي واطيه "
            + "خطير خطيره خطر سليم سليمه تمام كويس كويسه عادي عندي حقي حقه لي اشرح اشرحلي وضح وضحلي فسر "
            + "اكثر زياده السبب سبب الاسباب اسباب كيف شلون مشكله فيه في فيها يا اقلق المفروض شي شيء "
            + "النتيجه نتيجه نتيجتي القيمه الرقم المستوي مستواي التحليل تحليل التقرير تقرير النتايج نتايج "
            + "نتايجي عن من علي الي كم بس اوكي يدل تدل ممكن تشرح توضح مو مب ولا او اذا كان صح اكيد عندك")
            .split(" "));

    /** A reference to the previous turn inside a slightly longer message. */
    private static final Pattern REFERENCE = Pattern.compile(
            "\\b(?:that|it|this|these|those|they|them|why|what about|how about|is it|is that)\\b"
                    + "|" + AR_START + "(?:و)?(?:هذا|هذي|هذه|ذا|ذي|ذلك|هذاك|ليش|ليه|لماذا|يعني|معناه|معناها)" + AR_END
                    + "|وش يعني");
    /** "Is it normal to feel tired…": a dummy "it" that starts a new general question. */
    private static final Pattern DUMMY_IT = Pattern.compile(
            "\\b(?:is it|it is|its)(?: \\S+)? (?:normal|ok|okay|safe|good|bad|possible|common|true|healthy|dangerous|better|worse)"
                    + " (?:to|for|if|when)\\b");
    /** "and my sodium?", "what about LDL?", "و الصوديوم حقي؟", "وش عن الصوديوم؟", "وعندي الصوديوم؟". */
    private static final Pattern AND_NEW = Pattern.compile(
            "^(?:(?:ok|okay|so|then|and) )?(?:and|what about|how about)\\b"
                    + "|^(?:طيب )?(?:وش عن|ايش عن|شو عن|ماذا عن|وعن|وحق|وعندي|و ?بالنسبه|بالنسبه|و(?= |ال|حق|عند|بال|لل))");
    /** Latest / last wording of its own: never answered from an inherited report. */
    private static final Pattern LATEST_WORD = Pattern.compile(
            "\\b(?:latest|last|most recent|newest|recent|current)\\b"
                    + "|" + AR_START + "(?:اخر|احدث|الاخير|الاخيره|الاحدث|الحالي|الحاليه)" + AR_END);
    /** Clarification replies are a subject, not a new question. */
    private static final Pattern QUESTION_START = Pattern.compile(
            "^(?:what|whats|how|is|are|was|why|can|could|explain|tell|show|do|does|did|when|which|who"
                    + "|وش|ايش|كم|هل|ليش|ليه|اشرح|وضح|ممكن|ما|ماذا|كيف|متي|مين)" + AR_END);
    /** Own band, alert, device, profile or health-summary wording: a source of its own. */
    private static final Pattern SOURCE_WORDS = Pattern.compile(
            "\\b(?:sensors?|readings?|band|bracelet|wristband|heart ?rate|pulse|spo2|blood oxygen|alerts?|devices?"
                    + "|profile|health score|score|summary|dashboard|meals?)\\b"
                    + "|نبض|سوار|اكسجين|حراره الرسغ|تنبيه|جهاز|اجهز|ملفي|درجتي|سكوري|ملخص|وجب");

    // Template selection for carried biomarkers (the provider still sees the user's own words).
    private static final Pattern FACT_ASK = Pattern.compile(
            "^(?:(?:and|so|ok|okay) )?(?:what about mine|how much(?: is it| was it)?|whats the value|what is the value"
                    + "|what was it|what number|which value)$"
                    + "|^(?:طيب |و)?(?:حقي )?كم(?: هو| هي| النتيجه| القيمه| حقي)?$|^(?:طيب )?و?(?:وش )?نتيجتي$|^وش القيمه$");
    private static final Pattern DANGER = Pattern.compile(
            "\\b(?:dangerous|serious|worry|worried|concerned|concerning|risky|safe|bad)\\b|خطير|خطر|اقلق|مقلق|سيء");
    private static final Pattern ACTION = Pattern.compile(
            "\\b(?:lower|raise|improve|reduce|increase|decrease|fix|bring (?:it|that) down)\\b(?! than)"
                    + "|" + AR_START + "(?:انزل|انزله|ارفع|ارفعه|احسن|اخفض|اخفضه|اقلل|اقلله|اعدل|اعدله)" + AR_END);
    private static final Pattern HIGH = Pattern.compile(
            "\\b(?:high|higher|elevated|above)\\b|مرتفع|عالي|ارتفاع|فوق");
    private static final Pattern LOW = Pattern.compile(
            "\\b(?:low|lower|below|decreased)\\b|منخفض|واطي|انخفاض|تحت");
    private static final Pattern NORMAL = Pattern.compile(
            "\\b(?:normal|ok|okay|fine|good|alright|within)\\b|طبيعي|زين|سليم|تمام|كويس|عادي");

    public FollowUp resolve(String question, String requestContextType, PreviousTurn previous) {
        return resolve(question, requestContextType, null, previous);
    }

    /**
     * @param requestContextId the request's own reportId, if any. A request with its own attached report reuses the
     *                         previous biomarkers or summary only when the previous turn was about that same report.
     */
    public FollowUp resolve(String question, String requestContextType, String requestContextId, PreviousTurn previous) {
        if (previous == null || question == null || question.isBlank()) return FollowUp.none(question);
        String text = EmergencySignalDetector.normalize(question);
        List<String> tokens = text.isBlank() ? List.of() : Arrays.asList(text.split(" "));
        if (tokens.isEmpty()) return FollowUp.none(question);
        TurnScope scope = sanitize(previous.scope(), previous.userContent());
        boolean general = requestContextType == null || GENERAL.equals(requestContextType);
        if (PURPOSE_DID_YOU_MEAN.equals(scope.purpose())) {
            // 0. "ايه / نعم / yes" after "Did you mean MCV?": the original question for that code, in the same report.
            //    Any other reply is routed normally, and the unconfirmed code is never carried.
            if (scope.canonicalCodes().size() == 1 && reportScope(scope) && ChatTermQuestions.affirmative(question)
                    && ChatTermQuestions.isSuggestion(previous.assistantContent())
                    && (general || scope.contextId().equals(requestContextId))) {
                String code = scope.canonicalCodes().get(0);
                return new FollowUp(Kind.SUGGESTION_ACCEPTED, ChatTermQuestions.acceptedQuestion(previous.userContent(), code),
                        null, null, general ? MEDICAL_REPORT : null, general ? scope.contextId() : null, List.of(code), false);
            }
            scope = new TurnScope(scope.contextType(), scope.contextId(), List.of(), scope.sourceType(), scope.purpose());
        }
        var own = ChatBiomarkerLexicon.match(question);
        var profile = MedicalQuestionProfile.analyze(question);
        boolean ownBiomarker = !own.codes().isEmpty() || own.ambiguous() || !profile.topicIds().isEmpty();
        boolean ownReport = profile.latestReportWording() || profile.namesPanel();
        boolean ownSource = profile.personalSource() != null || SOURCE_WORDS.matcher(text).find();

        // 1. Reply to "Which result or health topic are you referring to?": the missing subject of the last question.
        if (clarification(previous.assistantContent()) && previous.userContent() != null && !previous.userContent().isBlank()
                && tokens.size() <= 4 && !QUESTION_START.matcher(text).find()
                && ((!own.codes().isEmpty() && !own.ambiguous() && own.codes().size() <= MAX_CODES)
                    || profile.namesPanel() || !profile.topicIds().isEmpty())) {
            String combined = previous.userContent().strip() + " " + question.strip();
            boolean report = reportScope(scope);
            return new FollowUp(Kind.CLARIFICATION_REPLY, combined, null, null,
                    general && report ? MEDICAL_REPORT : null, general && report ? scope.contextId() : null,
                    List.copyOf(own.codes()), false);
        }

        // 2. Its own biomarker: a new topic, except "and my X?" which keeps the previous source scope, and a personal
        //    question right after a report-scoped turn, which that report answers when it holds the result.
        if (ownBiomarker) {
            if (own.ambiguous() || own.codes().isEmpty() || own.codes().size() > MAX_CODES || ownReport || ownSource)
                return FollowUp.none(question);
            if (tokens.size() > 6 || !AND_NEW.matcher(text).find()) {
                // Q7b: "What is hemoglobin?" / "طيب وش هو HGB" right after a report-scoped turn: the caller answers from
                // that re-verified report when it holds the result, otherwise with general education only.
                if (general && reportScope(scope) && own.codes().size() == 1
                        && ChatTermQuestions.definitionCode(question).filter(own.codes()::contains).isPresent())
                    return new FollowUp(Kind.REPORT_TERM, question, null, null, MEDICAL_REPORT, scope.contextId(),
                            List.copyOf(own.codes()), false);
                // "my latest hemoglobin" keeps the latest route; general education without report scope reads no data.
                if (!general || !reportScope(scope) || !profile.personal() || LATEST_WORD.matcher(text).find())
                    return FollowUp.none(question);
                return new FollowUp(Kind.REPORT_BIOMARKER, question, null, null, MEDICAL_REPORT, scope.contextId(),
                        List.copyOf(own.codes()), false);
            }
            List<String> codes = List.copyOf(own.codes());
            boolean personal = personal(scope, previous, question);
            String template = !personal ? "What is " + subject(codes) + "?"
                    : "PERSONAL_INTERPRETATION".equals(scope.purpose()) ? "Explain my " + subject(codes) + plural(codes, " result.", " results.")
                    : "What is my " + subject(codes) + "?";
            if (!roundTrips(template, codes)) return FollowUp.none(question);
            boolean report = general && reportScope(scope);
            return new FollowUp(Kind.NEW_BIOMARKER, question, template, topic(codes),
                    report ? MEDICAL_REPORT : null, report ? scope.contextId() : null, codes, false);
        }
        // Own report, panel or source wording selects its own scope; so does a test name the lexicon does not know,
        // written in capitals or with a digit ("what about HGM?", "MVC?"), which the caller resolves (Q7b).
        if (ownReport || ownSource || ChatTermQuestions.unknownTerms(question).strong()) return FollowUp.none(question);

        // 3. A follow-up with no subject of its own.
        boolean onlyFollowUpWords = tokens.stream().allMatch(FollowUpScopeResolver::followUpWord);
        boolean shaped = onlyFollowUpWords || (tokens.size() <= 8 && REFERENCE.matcher(text).find()
                && !DUMMY_IT.matcher(text).find() && !ChatTopicClassifier.healthVocabulary(question));
        if (!shaped) return FollowUp.none(question);
        // An attached request about another report (or a new attachment) routes on its own.
        if (!general && (requestContextId == null || !requestContextId.equals(scope.contextId()))) return FollowUp.none(question);
        List<String> codes = scope.canonicalCodes();
        if (!codes.isEmpty()) {
            boolean personal = personal(scope, previous, question);
            String template = template(text, codes, personal);
            if (!roundTrips(template, codes)) return contextOnly(question);
            boolean report = general && reportScope(scope);
            return new FollowUp(Kind.CARRY, question, template, topic(codes),
                    report ? MEDICAL_REPORT : null, report ? scope.contextId() : null, codes, false);
        }
        if ("FULL_REPORT_SUMMARY".equals(scope.purpose()) && (reportScope(scope) || !general)) {
            // "Why?" after a report summary: the same owned report again, with the user's own follow-up question.
            boolean report = general && reportScope(scope);
            return new FollowUp(Kind.CARRY, question, null, null, report ? MEDICAL_REPORT : null,
                    report ? scope.contextId() : null, List.of(), true);
        }
        if (PURPOSE_SOURCE_PROJECTION.equals(scope.purpose()) && PROJECTION_SOURCES.contains(scope.sourceType())) {
            return new FollowUp(Kind.CARRY, question, null, null, general ? scope.sourceType() : null, null, List.of(), false);
        }
        return contextOnly(question);
    }

    /** True when an assistant message is the fixed "which result or topic?" clarification, in either language. */
    public static boolean clarification(String assistantContent) {
        if (assistantContent == null) return false;
        String text = assistantContent.strip();
        return text.equals(AiChatSafetyPolicy.CLARIFICATION) || text.equals(CLARIFICATION_AR);
    }

    /**
     * The reportId of the previous turn's report scope (an attached or verified report), or null. Untrusted: the caller
     * must run the ownership check again before any read.
     */
    public static String reportScopeId(PreviousTurn previous) {
        if (previous == null) return null;
        TurnScope scope = sanitize(previous.scope(), previous.userContent());
        return reportScope(scope) ? scope.contextId() : null;
    }

    private static FollowUp contextOnly(String question) {
        return new FollowUp(Kind.CONTEXT_ONLY, question, null, null, null, null, List.of(), false);
    }

    /**
     * Stored scope is untrusted: unknown codes and context types are dropped, a contextId survives only for a report
     * context. Older messages have no stored scope; their biomarkers are derived from the stored question text.
     */
    static TurnScope sanitize(TurnScope stored, String previousQuestion) {
        if (stored == null) {
            var match = ChatBiomarkerLexicon.match(previousQuestion == null ? "" : previousQuestion);
            List<String> codes = match.ambiguous() || match.codes().size() > MAX_CODES ? List.of() : List.copyOf(match.codes());
            return new TurnScope(GENERAL, null, codes, null, null);
        }
        String type = stored.contextType() != null && CONTEXT_TYPES.contains(stored.contextType()) ? stored.contextType() : GENERAL;
        String id = (MEDICAL_REPORT.equals(type) || REPORT_INSIGHT.equals(type)) && stored.contextId() != null
                && !stored.contextId().isBlank() ? stored.contextId() : null;
        List<String> codes = stored.canonicalCodes().stream().filter(ChatBiomarkerLexicon.codes()::contains)
                .distinct().limit(MAX_CODES).toList();
        return new TurnScope(type, id, codes, stored.sourceType(), stored.purpose());
    }

    private static boolean reportScope(TurnScope scope) {
        return scope.contextId() != null && (MEDICAL_REPORT.equals(scope.contextType()) || REPORT_INSIGHT.equals(scope.contextType()));
    }

    private static boolean personal(TurnScope scope, PreviousTurn previous, String question) {
        boolean personalSource = scope.sourceType() != null && !"NONE".equals(scope.sourceType());
        return personalSource || (scope.purpose() != null && PERSONAL_PURPOSES.contains(scope.purpose()))
                || reportScope(scope) || ChatBiomarkerLexicon.personalWording(question)
                || (previous.scope() == null && previous.userContent() != null
                    && ChatBiomarkerLexicon.personalWording(previous.userContent()));
    }

    private static boolean followUpWord(String token) {
        if (FOLLOW_UP_WORDS.contains(token)) return true;
        // A joined Arabic conjunction: "وليش", "وهذا", "والسبب".
        return token.length() > 2 && token.startsWith("و") && FOLLOW_UP_WORDS.contains(token.substring(1));
    }

    /** Fixed English retrieval templates; only allowlisted catalog topic text, never history text, reaches them. */
    static String template(String text, List<String> codes, boolean personal) {
        String subject = subject(codes);
        String mine = personal ? "my " + subject + plural(codes, " result", " results") : subject;
        String verb = plural(codes, " is ", " are ");
        if (personal && FACT_ASK.matcher(text).find()) return "What is my " + subject + "?";
        if (DANGER.matcher(text).find()) return "Explain the health significance of " + mine + ".";
        if (ACTION.matcher(text).find()) return "Explain " + mine + ".";
        if (HIGH.matcher(text).find()) return "Explain whether " + mine + verb + "high.";
        if (LOW.matcher(text).find()) return "Explain whether " + mine + verb + "low.";
        if (NORMAL.matcher(text).find()) return "Explain whether " + mine + verb + "normal.";
        return "Explain " + mine + ".";
    }

    private static String subject(List<String> codes) {
        var names = new ArrayList<String>();
        codes.forEach(code -> names.add(ChatBiomarkerLexicon.topic(code)));
        if (names.size() == 1) return names.get(0);
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    private static String topic(List<String> codes) {
        return codes.size() == 1 ? ChatBiomarkerLexicon.topic(codes.get(0)) : null;
    }

    private static String plural(List<String> codes, String one, String many) { return codes.size() == 1 ? one : many; }

    /** The template must name exactly the carried biomarkers again, or nothing is carried. */
    private static boolean roundTrips(String template, List<String> codes) {
        var match = ChatBiomarkerLexicon.match(template);
        return !match.ambiguous() && match.codes().equals(new java.util.LinkedHashSet<>(codes));
    }
}
