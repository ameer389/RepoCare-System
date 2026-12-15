package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import com.repocare.backend.ai.chat.ChatTermQuestions;
import com.repocare.backend.ai.chat.ChatTopicClassifier;
import com.repocare.backend.ai.chat.EmergencySignalDetector;
import com.repocare.backend.ai.chat.RephraseRequests;
import com.repocare.backend.ai.response.ResponseStyle;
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
        SUGGESTION_ACCEPTED,
        /**
         * E3: "explain it more simply", "in short", "باختصار", "وضح أكثر": the previous answer again in the style
         * {@link FollowUp#responseStyle()}, regenerated from the same scope and source data. A REPHRASE with a null
         * style means there is no answer to rephrase; the caller asks what to explain.
         */
        REPHRASE }

    /** Purpose stored on a turn answered with a did-you-mean suggestion; its single code is only for acceptance. */
    public static final String PURPOSE_DID_YOU_MEAN = "DID_YOU_MEAN";
    /** E3: purpose stored on the "which answer should I explain differently?" reply (no answer to rephrase). */
    public static final String PURPOSE_REPHRASE_PROMPT = "REPHRASE_PROMPT";
    /**
     * E4c: purpose stored on the fixed help guide. It is not an answer about a subject: nothing is carried or rephrased
     * from it; only "explain it" ("طيب اشرحه") after a guide about an attached report becomes that report's summary.
     */
    public static final String PURPOSE_HELP_GUIDE = "HELP_GUIDE";

    /**
     * E3: the fixed safety or decline text a turn was answered with. Stored on the turn (safetyResponse) so a follow-up
     * without its own subject gets the same category again, localized, with no provider call.
     */
    public enum SafetyResponse {
        EMERGENCY, SELF_HARM, MEDICATION_DECISION, MEDICAL_FALLBACK, NON_HEALTH;

        /** The stored value of an untrusted turn scope; anything else is no category. */
        public static java.util.Optional<SafetyResponse> parse(String value) {
            if (value == null) return java.util.Optional.empty();
            for (SafetyResponse category : values()) if (category.name().equals(value)) return java.util.Optional.of(category);
            return java.util.Optional.empty();
        }
    }

    /** Scope stored on (or, for older messages, derived from) the previous USER turn. Untrusted until validated. */
    public record TurnScope(String contextType, String contextId, List<String> canonicalCodes, String sourceType,
            String purpose, String responseStyle, String safetyResponse) {
        public TurnScope { canonicalCodes = canonicalCodes == null ? List.of() : List.copyOf(canonicalCodes); }
        public TurnScope(String contextType, String contextId, List<String> canonicalCodes, String sourceType,
                String purpose) {
            this(contextType, contextId, canonicalCodes, sourceType, purpose, null, null);
        }
    }

    /**
     * The previous USER message of the session, its stored scope (null for older messages) and the reply after it.
     *
     * @param rephraseRoot E3: the question a chain of REPHRASE turns started from (the newest USER message before them
     *                     without a responseStyle; the previous message itself when it is not a REPHRASE), or null when
     *                     it is unknown or must not be forwarded (a typed report name)
     */
    public record PreviousTurn(String userContent, TurnScope scope, String assistantContent, String rephraseRoot) {
        public PreviousTurn(String userContent, TurnScope scope, String assistantContent) {
            this(userContent, scope, assistantContent, userContent);
        }
    }

    /**
     * @param question             the question to route (the current one, or previous question + reply)
     * @param retrievalQuestion    a fixed English template naming the carried biomarkers, or null
     * @param resolvedTopic        fixed topic text for a single carried biomarker, or null
     * @param inheritedContextType context to reuse when the request itself has none (GENERAL), or null
     * @param inheritedContextId   reportId to reuse; the caller must re-run the ownership check
     * @param canonicalCodes       carried or new biomarker codes
     * @param reportSummary        reuse the previous full report summary of the same report
     * @param responseStyle        E3 REPHRASE only: the requested style; null on a REPHRASE with nothing to rephrase
     */
    public record FollowUp(Kind kind, String question, String retrievalQuestion, String resolvedTopic,
            String inheritedContextType, String inheritedContextId, List<String> canonicalCodes, boolean reportSummary,
            ResponseStyle responseStyle) {
        public FollowUp { canonicalCodes = canonicalCodes == null ? List.of() : List.copyOf(canonicalCodes); }
        public FollowUp(Kind kind, String question, String retrievalQuestion, String resolvedTopic,
                String inheritedContextType, String inheritedContextId, List<String> canonicalCodes, boolean reportSummary) {
            this(kind, question, retrievalQuestion, resolvedTopic, inheritedContextType, inheritedContextId, canonicalCodes,
                    reportSummary, null);
        }
        static FollowUp none(String question) {
            return new FollowUp(Kind.NONE, question, null, null, null, null, List.of(), false);
        }
        /** E3: a REPHRASE request with an answer to rephrase (otherwise the caller asks what to explain). */
        public boolean rephraseAvailable() { return kind == Kind.REPHRASE && responseStyle != null; }
    }

    private static final String GENERAL = "GENERAL";
    private static final String MEDICAL_REPORT = "MEDICAL_REPORT";
    private static final String REPORT_INSIGHT = "REPORT_INSIGHT";
    private static final Set<String> CONTEXT_TYPES = Set.of(GENERAL, MEDICAL_REPORT, REPORT_INSIGHT, "SENSOR_READING",
            "HEALTH_ALERT", "HEALTH_SUMMARY", "DEVICE", "PROFILE", "MEAL_ANALYSIS");
    /**
     * Sources rendered from their own projection; a follow-up without a biomarker may reuse them. GOOGLE_HEALTH and
     * CGM_GLUCOSE are answered by the chat's health-data source (the caller), never by personal-context retrieval.
     */
    private static final Set<String> PROJECTION_SOURCES = Set.of("SENSOR_READING", "HEALTH_ALERT", "HEALTH_SUMMARY",
            "DEVICE", "PROFILE", "GOOGLE_HEALTH", "CGM_GLUCOSE");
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
            + "خطير خطيره خطر سليم سليمه تمام كويس كويسه عادي عندي حقي حقه حقتي حقنا حقتنا لي اشرح اشرحلي وضح وضحلي فسر "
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
        if (question == null || question.isBlank()) return FollowUp.none(question);
        // E3: the deterministic fallback for "explain it more simply" / "باختصار" (used while intent understanding does
        // not supply the request); the whole message must be the request, so no new subject is lost.
        var style = RephraseRequests.detect(question);
        if (style.isPresent()) return rephrase(question, requestContextType, requestContextId, previous, style.get());
        if (previous == null) return FollowUp.none(question);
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
        if (PURPOSE_HELP_GUIDE.equals(scope.purpose())) {
            // E4c: "طيب اشرحه" / "explain it" after the guide about an attached report: that report's summary (the
            // existing route; the caller re-runs the ownership check). Anything else after a guide routes on its own.
            if (reportScope(scope) && (general || scope.contextId().equals(requestContextId))
                    && com.repocare.backend.ai.chat.HelpRequests.explainAfterGuide(question))
                return new FollowUp(Kind.CARRY, question, null, null, general ? MEDICAL_REPORT : null,
                        general ? scope.contextId() : null, List.of(), true);
            return FollowUp.none(question);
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
            return newBiomarkerFrom(question, general, scope, previous, List.copyOf(own.codes()));
        }
        // Own report, panel or source wording selects its own scope; so does a test name the lexicon does not know,
        // written in capitals or with a digit ("what about HGM?", "MVC?"), which the caller resolves (Q7b).
        if (ownReport || ownSource || ChatTermQuestions.unknownTerms(question).strong()) return FollowUp.none(question);

        // 3. A follow-up with no subject of its own.
        boolean onlyFollowUpWords = tokens.stream().allMatch(FollowUpScopeResolver::followUpWord);
        boolean shaped = onlyFollowUpWords || (tokens.size() <= 8 && REFERENCE.matcher(text).find()
                && !DUMMY_IT.matcher(text).find() && !ChatTopicClassifier.healthVocabulary(question));
        if (!shaped) return FollowUp.none(question);
        return carryFrom(question, general, requestContextId, scope, previous);
    }

    /** "and my X?": the previous source scope with the new biomarkers (a fixed template naming them). */
    private static FollowUp newBiomarkerFrom(String question, boolean general, TurnScope scope, PreviousTurn previous,
            List<String> codes) {
        boolean personal = personal(scope, previous, question);
        String template = !personal ? "What is " + subject(codes) + "?"
                : "PERSONAL_INTERPRETATION".equals(scope.purpose()) ? "Explain my " + subject(codes) + plural(codes, " result.", " results.")
                : "What is my " + subject(codes) + "?";
        if (!roundTrips(template, codes)) return FollowUp.none(question);
        boolean report = general && reportScope(scope);
        return new FollowUp(Kind.NEW_BIOMARKER, question, template, topic(codes),
                report ? MEDICAL_REPORT : null, report ? scope.contextId() : null, codes, false);
    }

    /** A follow-up with no subject of its own: the previous biomarkers, report summary or source again. */
    private static FollowUp carryFrom(String question, boolean general, String requestContextId, TurnScope scope,
            PreviousTurn previous) {
        String text = EmergencySignalDetector.normalize(question);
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

    // ---- E4: entry points for a validated intent reading ------------------------------------------------------

    /** The previous turn's validated scope; a did-you-mean turn's unconfirmed code is never carried. */
    private static TurnScope scopeFor(PreviousTurn previous) {
        TurnScope scope = sanitize(previous.scope(), previous.userContent());
        if (PURPOSE_DID_YOU_MEAN.equals(scope.purpose()))
            scope = new TurnScope(scope.contextType(), scope.contextId(), List.of(), scope.sourceType(), scope.purpose());
        return scope;
    }

    /**
     * E4: CARRY proposed by intent understanding for a message the resolver did not read as follow-up shaped: the same
     * route the deterministic CARRY takes (templates from the carried codes, report summary or projection source).
     * Anything else (no reusable scope) is CONTEXT_ONLY or NONE, which the caller treats as a rejected reading.
     */
    public static FollowUp carry(String question, String requestContextType, String requestContextId, PreviousTurn previous) {
        if (question == null || question.isBlank() || previous == null) return FollowUp.none(question);
        boolean general = requestContextType == null || GENERAL.equals(requestContextType);
        return carryFrom(question, general, requestContextId, scopeFor(previous), previous);
    }

    /**
     * E4: NEW_BIOMARKER proposed by intent understanding: the "and my X?" route with the proposed codes, which the
     * message itself must name (the lexicon finds them). NONE otherwise.
     */
    public static FollowUp newBiomarker(String question, String requestContextType, String requestContextId,
            PreviousTurn previous, List<String> codes) {
        if (question == null || question.isBlank() || previous == null || codes == null || codes.isEmpty()
                || codes.size() > MAX_CODES) return FollowUp.none(question);
        var own = ChatBiomarkerLexicon.match(question);
        if (own.ambiguous() || !own.codes().containsAll(codes)) return FollowUp.none(question);
        TurnScope scope = scopeFor(previous);
        boolean general = requestContextType == null || GENERAL.equals(requestContextType);
        if (!general && (requestContextId == null || !requestContextId.equals(scope.contextId()))) return FollowUp.none(question);
        return newBiomarkerFrom(question, general, scope, previous, List.copyOf(new java.util.LinkedHashSet<>(codes)));
    }

    /**
     * E4: a CARRY the resolver reached only through a reference word inside a longer message ("dumb it down please",
     * "wait, is that bad?"), not through follow-up words alone. Intent understanding may turn only such a CARRY into
     * a REPHRASE.
     */
    public static boolean carryByReferenceOnly(String question) {
        String text = EmergencySignalDetector.normalize(question == null ? "" : question);
        return !text.isBlank() && !Arrays.stream(text.split(" ")).allMatch(FollowUpScopeResolver::followUpWord);
    }

    /**
     * E4 activation, message part: a short message without a confident subject of its own. Report, panel, latest,
     * source or unknown-test wording, an ambiguous name, a health topic without a known biomarker, and a "what is X"
     * question are their own subject. A known biomarker is allowed only in a message of at most eight words that does
     * not start as a question of its own ("what is my X?", "وش يعني ارتفاع X عندي؟"); the model may read it as
     * NEW_BIOMARKER, and the codes must still be named by the message.
     */
    public static boolean intentCandidate(String question) {
        if (question == null || question.isBlank() || question.length() > 200) return false;
        String text = EmergencySignalDetector.normalize(question);
        List<String> tokens = text.isBlank() ? List.of() : Arrays.asList(text.split(" "));
        if (tokens.isEmpty()) return false;
        var own = ChatBiomarkerLexicon.match(question);
        var profile = MedicalQuestionProfile.analyze(question);
        if (own.ambiguous() || profile.latestReportWording() || profile.namesPanel() || profile.personalSource() != null
                || SOURCE_WORDS.matcher(text).find() || ChatTermQuestions.unknownTerms(question).strong()) return false;
        // "What is diabetes?" names its own subject; "what is that?" refers to the previous turn.
        if (own.codes().isEmpty()) return profile.topicIds().isEmpty()
                && ChatTermQuestions.definitionSubject(question).filter(s -> !REFERENCE.matcher(s).find()).isEmpty();
        return own.codes().size() <= MAX_CODES && tokens.size() <= 8 && !QUESTION_START.matcher(text).find()
                && ChatTermQuestions.definitionCode(question).isEmpty();
    }

    /**
     * E4: the previous turn as sent to intent understanding: allowlisted context (a report scope is MEDICAL_REPORT,
     * a projection source its type, otherwise GENERAL), validated codes, purpose, style, whether an answer exists and
     * the safety category the caller derived from stored state. Never the contextId, a report name or assistant text.
     */
    public static FollowUpIntent.PreviousTurnSummary intentSummary(PreviousTurn previous, SafetyResponse safety) {
        TurnScope scope = scopeFor(previous);
        String context = reportScope(scope) ? MEDICAL_REPORT
                : PURPOSE_SOURCE_PROJECTION.equals(scope.purpose()) && PROJECTION_SOURCES.contains(scope.sourceType())
                    ? scope.sourceType() : GENERAL;
        boolean answered = previous.assistantContent() != null && !previous.assistantContent().isBlank();
        return new FollowUpIntent.PreviousTurnSummary(context, scope.canonicalCodes(), scope.purpose(),
                scope.responseStyle(), answered, safety == null ? null : safety.name());
    }

    /** Routes whose answer can be generated again from the same scope in another style. */
    private static final Set<String> REPHRASABLE = Set.of("STORED_FACT", "PERSONAL_INTERPRETATION", "MULTI_RESULT_REQUEST",
            "FULL_REPORT_SUMMARY", "GENERAL_EXPLANATION", PURPOSE_SOURCE_PROJECTION);

    /**
     * E3, the single entry point for a REPHRASE follow-up: the deterministic fallback above calls it, and intent
     * understanding can call it with its own validated style. It reuses the previous turn's validated scope exactly
     * (context, an inherited reportId the caller re-checks for ownership, codes, purpose, report-summary flag). The
     * question routed again is the chain's first question, or a fixed template naming the carried biomarkers; never
     * the previous answer. A backend-rendered value line asked SHORTER is the same value line again; asked SIMPLER or
     * MORE_DETAIL it becomes the interpretation of the same result.
     *
     * <p>No answer to rephrase (none yet, or a clarification, did-you-mean, unknown-term, not-found or safety reply):
     * a REPHRASE with a null style, unless the request attaches its own context, which then routes as a new question.
     * The caller answers fixed safety and decline turns before this.
     */
    public static FollowUp rephrase(String question, String requestContextType, String requestContextId,
            PreviousTurn previous, ResponseStyle style) {
        boolean general = requestContextType == null || GENERAL.equals(requestContextType);
        if (previous == null || previous.assistantContent() == null || previous.assistantContent().isBlank())
            return general ? nothingToRephrase(question) : FollowUp.none(question);
        TurnScope scope = sanitize(previous.scope(), previous.userContent());
        String purpose = scope.purpose();
        if (scope.safetyResponse() != null || previous.scope() != null && (purpose == null || !REPHRASABLE.contains(purpose))
                || PURPOSE_SOURCE_PROJECTION.equals(purpose) && !PROJECTION_SOURCES.contains(scope.sourceType()))
            return nothingToRephrase(question);
        // An attached request about another report (or a new attachment) routes on its own.
        if (!general && (requestContextId == null || !requestContextId.equals(scope.contextId()))) return FollowUp.none(question);
        boolean report = reportScope(scope);
        String inheritedType = general && report ? MEDICAL_REPORT : null;
        String inheritedId = general && report ? scope.contextId() : null;
        String root = previous.rephraseRoot();
        if ("FULL_REPORT_SUMMARY".equals(purpose)) {
            // The same owned report's summary; the caller asks it with a fixed question in the answer language.
            if (report) return new FollowUp(Kind.REPHRASE, question, null, null, inheritedType, inheritedId, List.of(),
                    true, style);
            return root == null ? nothingToRephrase(question)
                    : new FollowUp(Kind.REPHRASE, root, null, null, null, null, List.of(), false, style);
        }
        List<String> codes = scope.canonicalCodes();
        if (!codes.isEmpty()) {
            String routed;
            if ("STORED_FACT".equals(purpose) || "MULTI_RESULT_REQUEST".equals(purpose)) {
                routed = style == ResponseStyle.SHORTER ? "What is my " + subject(codes) + "?"
                        : "Explain my " + subject(codes) + plural(codes, " result.", " results.");
            } else if (root != null && namesExactly(root, codes) && !(scope.responseStyle() != null
                    && "PERSONAL_INTERPRETATION".equals(purpose))) {
                // Inside a chain the stored purpose may differ from the first question's own route (a value line
                // asked SIMPLER became an interpretation): the template below keeps the chain's route.
                routed = root;
            } else {
                routed = template(EmergencySignalDetector.normalize(root == null ? "" : root), codes,
                        personal(scope, previous, root == null ? "" : root));
            }
            if (!routed.equals(root) && !roundTrips(routed, codes)) return nothingToRephrase(question);
            return new FollowUp(Kind.REPHRASE, routed, routed, topic(codes), inheritedType, inheritedId, codes, false, style);
        }
        if (root == null) return nothingToRephrase(question);
        if (PURPOSE_SOURCE_PROJECTION.equals(purpose))
            return new FollowUp(Kind.REPHRASE, root, null, null, general ? scope.sourceType() : null, null, List.of(),
                    false, style);
        // General education without a biomarker (or an older message without scope): the same question, no report.
        return new FollowUp(Kind.REPHRASE, root, null, null, null, null, List.of(), false, style);
    }

    private static FollowUp nothingToRephrase(String question) {
        return new FollowUp(Kind.REPHRASE, question, null, null, null, null, List.of(), false, null);
    }

    /** The question names exactly the carried biomarkers itself, so it routes to the same scope on its own. */
    private static boolean namesExactly(String question, List<String> codes) {
        var match = ChatBiomarkerLexicon.match(question);
        return !match.ambiguous() && match.codes().equals(new java.util.LinkedHashSet<>(codes));
    }

    /** "what should I do?", "وش أسوي؟": a next-step ask with no subject of its own. */
    private static final Pattern NEXT_STEP = Pattern.compile(
            "\\b(?:what (?:should|do|can|could) i do|what now|now what|what next|then what)\\b"
                    + "|" + AR_START + "(?:(?:وش|ايش|شو|ماذا|كيف) (?:اسوي|افعل|اعمل|اتصرف)|شسوي|وش المفروض|(?:وش|ايش|ما) الحل)"
                    + AR_END);

    /**
     * E3: true when the message is a follow-up without a subject of its own: a rephrase request, a follow-up shaped
     * message ("why?", "ليش؟", "is it serious?", "طيب وش يعني هذا؟") or a short next-step ask ("what should I do?", "طيب
     * وش أسوي؟"). False when it names a biomarker, health topic, report, panel or personal source, or a test name the
     * lexicon does not know. After a fixed safety or decline answer, such a message gets the same fixed answer again.
     */
    public static boolean withoutOwnSubject(String question) {
        if (question == null || question.isBlank()) return false;
        if (RephraseRequests.detect(question).isPresent()) return true;
        String text = EmergencySignalDetector.normalize(question);
        List<String> tokens = text.isBlank() ? List.of() : Arrays.asList(text.split(" "));
        if (tokens.isEmpty()) return false;
        var own = ChatBiomarkerLexicon.match(question);
        var profile = MedicalQuestionProfile.analyze(question);
        if (!own.codes().isEmpty() || own.ambiguous() || !profile.topicIds().isEmpty()) return false;
        if (profile.latestReportWording() || profile.namesPanel() || profile.personalSource() != null
                || SOURCE_WORDS.matcher(text).find() || ChatTermQuestions.unknownTerms(question).strong()) return false;
        boolean healthWords = ChatTopicClassifier.healthVocabulary(question);
        if (tokens.size() <= 6 && NEXT_STEP.matcher(text).find() && !healthWords) return true;
        return tokens.stream().allMatch(FollowUpScopeResolver::followUpWord)
                || tokens.size() <= 8 && REFERENCE.matcher(text).find() && !DUMMY_IT.matcher(text).find() && !healthWords;
    }

    /** True when an assistant message is the fixed "which result or topic?" clarification, in either language. */
    public static boolean clarification(String assistantContent) {
        if (assistantContent == null) return false;
        String text = assistantContent.strip();
        return text.equals(AiChatSafetyPolicy.CLARIFICATION) || text.equals(AiChatSafetyPolicy.CLARIFICATION_AR);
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
        return new TurnScope(type, id, codes, stored.sourceType(), stored.purpose(),
                ResponseStyle.parse(stored.responseStyle()).map(Enum::name).orElse(null),
                SafetyResponse.parse(stored.safetyResponse()).map(Enum::name).orElse(null));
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
