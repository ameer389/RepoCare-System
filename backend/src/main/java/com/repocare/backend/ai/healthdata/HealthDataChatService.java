package com.repocare.backend.ai.healthdata;

import com.repocare.backend.ai.healthdata.HealthChatPeriod.Range;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.Clarification;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.Domain;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.Metric;
import com.repocare.backend.ai.healthdata.HealthChatQuestion.Parsed;
import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import com.repocare.backend.ai.response.SourceProjection;
import com.repocare.backend.ai.retrieval.FollowUpScopeResolver;
import com.repocare.backend.ai.chat.EmergencySignalDetector;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Google Health and CGM glucose as personal sources of the AI chat. The question is recognized locally, the caller's
 * own stored data is read (UID-scoped, read-only, no Google API call, no synchronization) and every number is computed
 * here. The result is a source projection for the chat's existing source-answer path, which shows the backend text and
 * may add the provider's explanation under the existing numeric, safety and claim checks. Each domain has its own
 * flag; a disabled domain is never recognized, so its questions keep their existing route.
 */
public class HealthDataChatService {

    public static final String SOURCE_GOOGLE_HEALTH = HealthDataTurns.GOOGLE_HEALTH;
    public static final String SOURCE_CGM_GLUCOSE = HealthDataTurns.CGM_GLUCOSE;
    public static final String PURPOSE_CLARIFICATION = "HEALTH_DATA_CLARIFICATION";
    public static final String PURPOSE_UNAVAILABLE = "HEALTH_DATA_UNAVAILABLE";
    /** "Lab test or sensor?": a reply naming the sensor ("من الحساس") answers the pending glucose question. */
    public static final String PURPOSE_GLUCOSE_SOURCE_CLARIFICATION = "GLUCOSE_SOURCE_CLARIFICATION";

    private static final Pattern SENSOR_REPLY = Pattern.compile(
            "(?:(?:and|from|the|my|yes|من|ومن|طيب|ايوه|ايه|نعم) )*"
            + "(?:[وفب]?ال)?(?:حساس|مستشعر|cgm|sensor|nightscout|carelink|نايت ?سكاوت|كير ?لينك|كيرلنك|ليبري|libre|dexcom|ديكسكوم)");
    private static final Pattern LAB_REPLY = Pattern.compile(
            "(?:(?:and|from|the|my|yes|من|ومن|طيب|ايوه|ايه|نعم) )*"
            + "(?:lab(?: report| test)?|blood test|report|(?:[وفب]?ال)?(?:مختبر|تحليل|تقرير))");
    private static final Pattern ASSESSMENT_FOLLOW_UP = Pattern.compile(
            "(?:is (?:this|that|it|[0-9][0-9 ]{0,10}) (?:normal|good|bad|ok|okay)"
            + "|هل (?:هذا|هاذا|هالشي|ذلك|هي|[0-9][0-9 ]{0,10}) طبيعي)");
    private static final Pattern EXPLANATION_FOLLOW_UP = Pattern.compile(
            "(?:what (?:does|do) (?:this|that|it|these (?:numbers|readings)|[0-9][0-9 ]{0,10}) mean"
            + "|اشرح لي اكثر|وضح لي اكثر|وش تعني هذي القراءات|ايش تعني هذي الارقام)");

    // Enum names only: never question text, values or identifiers.
    private static final Logger LOGGER = LoggerFactory.getLogger(HealthDataChatService.class);

    /**
     * kind and data are set for a data answer (rendered through the source projection), null for a fixed
     * clarification. question: what the answer explains (the current question, or the combined one after "من الحساس").
     */
    public record Reply(String text, String sourceType, String purpose, SourceProjection.Kind kind,
            SourceProjection.HealthData data, String question) {
        public boolean dataAnswer() { return kind != null && data != null; }
    }

    private record Rendered(String text, boolean hasData) { }

    private final GoogleHealthChatRetriever googleHealth;
    private final GlucoseChatRetriever glucose;
    private final boolean googleHealthEnabled;
    private final boolean glucoseEnabled;
    private final boolean providerAllowed;
    private final Clock clock;
    private final ZoneId zone;

    public HealthDataChatService(GoogleHealthChatRetriever googleHealth, GlucoseChatRetriever glucose,
            boolean googleHealthEnabled, boolean glucoseEnabled, Clock clock, ZoneId zone) {
        this(googleHealth, glucose, googleHealthEnabled, glucoseEnabled, false, clock, zone);
    }

    /** providerAllowed: the provider may see the minimized projection for an explanation. */
    public HealthDataChatService(GoogleHealthChatRetriever googleHealth, GlucoseChatRetriever glucose,
            boolean googleHealthEnabled, boolean glucoseEnabled, boolean providerAllowed, Clock clock, ZoneId zone) {
        this.googleHealth = googleHealth;
        this.glucose = glucose;
        this.googleHealthEnabled = googleHealthEnabled && googleHealth != null;
        this.glucoseEnabled = glucoseEnabled && glucose != null;
        this.providerAllowed = providerAllowed;
        this.clock = clock;
        this.zone = zone;
    }

    public boolean enabled() {
        return googleHealthEnabled || glucoseEnabled;
    }

    /** True only when the provider may process this data; false keeps it entirely in the backend. */
    public boolean providerAllowed() {
        return providerAllowed;
    }

    public static boolean explanationFollowUp(String question) {
        String normalized = EmergencySignalDetector.normalize(question);
        return FollowUpScopeResolver.withoutOwnSubject(question)
                || ASSESSMENT_FOLLOW_UP.matcher(normalized).matches()
                || EXPLANATION_FOLLOW_UP.matcher(normalized).matches();
    }

    public static boolean glucoseLabReply(String question, FollowUpScopeResolver.PreviousTurn previous) {
        return previous != null && previous.scope() != null
                && PURPOSE_GLUCOSE_SOURCE_CLARIFICATION.equals(previous.scope().purpose())
                && LAB_REPLY.matcher(EmergencySignalDetector.normalize(question)).matches();
    }

    public static boolean dependsOnHealthData(String question, FollowUpScopeResolver.PreviousTurn previous) {
        return explanationFollowUp(question) || sensorReply(question)
                || HealthChatQuestion.isPeriodFollowUp(question)
                || HealthChatQuestion.parse(question, List.of(previous.userContent()), true, true)
                    .filter(p -> p.followUp() || source(p).equals(HealthDataTurns.source(previous))).isPresent();
    }

    /** A safety answer needs no data read, but the triggering question may contain restricted data. */
    public static String safetyTurnSource(HealthDataChatService service, String question,
            FollowUpScopeResolver.PreviousTurn previous) {
        if (previous != null && dependsOnHealthData(question, previous)) return HealthDataTurns.source(previous);
        if (service == null) return null;
        return HealthChatQuestion.parse(question, List.of(), service.googleHealthEnabled, service.glucoseEnabled)
                .map(HealthDataChatService::source).orElse(null);
    }

    public static Reply unavailableFollowUp(String source, AnswerLanguage language) {
        String text = language == AnswerLanguage.AR ? "لا أستطيع متابعة شرح هذه القراءات حاليًا."
                : "I can’t continue explaining these readings right now.";
        return new Reply(text, source, PURPOSE_UNAVAILABLE, null, null, null);
    }

    /**
     * @param priorQuestions this session's earlier health-data USER questions, newest first (local only; used to read a
     *                       short follow-up such as "وأمس؟")
     * @param pendingGlucoseQuestion the previous question when the previous answer asked "lab test or sensor?", else null
     * @return empty when the question is not a health-data question this service handles
     */
    public Optional<Reply> answer(AuthenticatedFirebasePrincipal principal, String question, List<String> priorQuestions,
            String pendingGlucoseQuestion, AnswerLanguage language) {
        if (principal == null || principal.uid() == null || principal.uid().isBlank() || question == null)
            return Optional.empty();
        String asked = question;
        if (pendingGlucoseQuestion != null && sensorReply(question)) asked = pendingGlucoseQuestion + " " + question;
        var parsed = HealthChatQuestion.parse(asked, priorQuestions, googleHealthEnabled, glucoseEnabled);
        if (parsed.isEmpty()) return Optional.empty();
        Parsed p = parsed.get();
        var format = formatter(language);
        String source = source(p);
        if (p.clarification() != Clarification.NONE) {
            LOGGER.info("AI chat health data: outcome=CLARIFICATION reason={} domain={} followUp={}",
                    p.clarification(), p.domain(), p.followUp());
            String purpose = p.clarification() == Clarification.LAB_OR_CGM
                    ? PURPOSE_GLUCOSE_SOURCE_CLARIFICATION : PURPOSE_CLARIFICATION;
            return Optional.of(new Reply(format.clarification(p.clarification()), source, purpose, null, null, asked));
        }
        return Optional.of(dataReply(principal, p, asked, format, source));
    }

    /**
     * A follow-up the chat's follow-up resolver tied to an earlier health-data answer ("why?", "is that good?", "explain
     * more simply"): the same data again, computed from the newest earlier question that names a metric, so the
     * explanation answers the follow-up. Empty when no earlier question can be read.
     */
    public Optional<Reply> followUp(AuthenticatedFirebasePrincipal principal, String followUpQuestion,
            List<String> priorQuestions, AnswerLanguage language) {
        if (principal == null || principal.uid() == null || principal.uid().isBlank() || priorQuestions == null)
            return Optional.empty();
        for (int i = 0; i < priorQuestions.size(); i++) {
            var parsed = HealthChatQuestion.parse(priorQuestions.get(i),
                    priorQuestions.subList(i + 1, priorQuestions.size()), googleHealthEnabled, glucoseEnabled);
            if (parsed.isPresent() && parsed.get().clarification() == Clarification.NONE) {
                var format = formatter(language);
                return Optional.of(dataReply(principal, parsed.get(), followUpQuestion, format, source(parsed.get())));
            }
        }
        return Optional.empty();
    }

    private Reply dataReply(AuthenticatedFirebasePrincipal principal, Parsed p, String question,
            HealthDataAnswerFormatter format, String source) {
        SourceProjection.Kind kind = p.domain() == Domain.GLUCOSE
                ? SourceProjection.Kind.CGM_GLUCOSE : SourceProjection.Kind.GOOGLE_HEALTH;
        LocalDate today = LocalDate.now(clock.withZone(zone));
        Range a = HealthChatPeriod.resolve(p.period(), today);
        Range b = p.period().compare() ? HealthChatPeriod.previous(a) : null;
        boolean defaulted = !p.period().stated();
        Rendered rendered;
        try {
            rendered = p.domain() == Domain.GLUCOSE
                    ? glucoseAnswer(principal.uid(), p, a, b, defaulted, format)
                    : googleHealthAnswer(principal, p, a, b, defaulted, format);
            LOGGER.info("AI chat health data: outcome={} domain={} metric={} period={} days={} compare={} followUp={}",
                    rendered.hasData() ? "ANSWERED" : "NO_DATA", p.domain(), p.metric(), a.kind(), a.days(), b != null,
                    p.followUp());
        } catch (RuntimeException failure) {
            // Fail closed: a fixed message, no provider call. Only the exception type is logged.
            LOGGER.warn("AI chat health data: outcome=READ_FAILED domain={} metric={} error={}", p.domain(), p.metric(),
                    failure.getClass().getSimpleName());
            rendered = new Rendered(format.unavailable(p.domain()), false);
        }
        String text = rendered.text();
        if (rendered.hasData() && ASSESSMENT_FOLLOW_UP.matcher(EmergencySignalDetector.normalize(question)).matches())
            text += "\n\n" + format.assessmentLimit();
        return new Reply(text, source, FollowUpScopeResolver.PURPOSE_SOURCE_PROJECTION, kind,
                new SourceProjection.HealthData(text, facts(rendered.text()), rendered.hasData()), question);
    }

    private Rendered googleHealthAnswer(AuthenticatedFirebasePrincipal principal, Parsed p, Range a, Range b,
            boolean defaulted, HealthDataAnswerFormatter format) {
        return switch (p.metric()) {
            case SLEEP -> {
                var current = googleHealth.sleep(principal, a);
                var earlier = b == null ? null : googleHealth.sleep(principal, b);
                yield new Rendered(format.sleep(current, earlier, p.stage(), defaulted),
                        !current.nights().isEmpty() || earlier != null && !earlier.nights().isEmpty());
            }
            case HEART_RATE -> {
                var current = googleHealth.heartRate(principal, a);
                var earlier = b == null ? null : googleHealth.heartRate(principal, b);
                yield new Rendered(format.heartRate(current, earlier, defaulted),
                        current.readings() > 0 || earlier != null && earlier.readings() > 0);
            }
            case ACTIVITY -> {
                var current = googleHealth.activity(principal, a);
                var earlier = b == null ? null : googleHealth.activity(principal, b);
                yield new Rendered(format.activity(current, earlier, defaulted), activity(current) || activity(earlier));
            }
            default -> {
                String key = dailyKey(p.metric());
                var current = googleHealth.daily(principal, key, a);
                var earlier = b == null ? null : googleHealth.daily(principal, key, b);
                yield new Rendered(format.daily(p.metric(), current, earlier, defaulted),
                        !current.days().isEmpty() || earlier != null && !earlier.days().isEmpty());
            }
        };
    }

    private static boolean activity(GoogleHealthChatRetriever.ActivitySummary s) {
        return s != null && (!s.activeMinutes().days().isEmpty() || s.exerciseSessions() > 0);
    }

    private Rendered glucoseAnswer(String uid, Parsed p, Range a, Range b, boolean defaulted,
            HealthDataAnswerFormatter format) {
        if (b != null) {
            var compared = glucose.compare(uid, a, p.glucoseSource());
            if (compared.isEmpty()) return new Rendered(format.glucoseComparisonUnsupported(a), false);
            var r = compared.get();
            return new Rendered(format.glucoseComparison(r, a, b, defaulted, p.glucoseSource()), r.source() != null
                    && (readings(r.a() == null ? null : r.a().metrics()) || readings(r.b() == null ? null : r.b().metrics())));
        }
        var r = glucose.analyze(uid, a, p.glucoseSource());
        return new Rendered(format.glucose(r, a, p.metric() == Metric.GLUCOSE_PATTERNS, defaulted, p.glucoseSource()),
                r.source() != null && readings(r.metrics()));
    }

    private static boolean readings(com.repocare.backend.glucose.analytics.GlucoseAnalyticsDtos.Metrics m) {
        return m != null && m.readings() > 0;
    }

    /** The answer's lines without markup or direction marks: what a provider may see when allowed. */
    static List<String> facts(String text) {
        List<String> facts = new ArrayList<>();
        for (String line : text.split("\n")) {
            String fact = line.replaceAll("[\\u2066-\\u2069*_]", "").replaceFirst("^\\s*•\\s*", "").strip();
            if (!fact.isEmpty()) facts.add(fact);
        }
        return facts;
    }

    static boolean sensorReply(String question) {
        return SENSOR_REPLY.matcher(EmergencySignalDetector.normalize(question)).matches();
    }

    private HealthDataAnswerFormatter formatter(AnswerLanguage language) {
        return new HealthDataAnswerFormatter(zone, LocalDate.now(clock.withZone(zone)), language);
    }

    private static String source(Parsed p) {
        return p.domain() == Domain.GLUCOSE ? SOURCE_CGM_GLUCOSE : SOURCE_GOOGLE_HEALTH;
    }

    static String dailyKey(Metric metric) {
        return switch (metric) {
            case RESTING_HEART_RATE -> "resting_heart_rate";
            case HRV -> "hrv";
            case SPO2 -> "spo2";
            case STEPS -> "steps";
            case DISTANCE -> "distance";
            case TOTAL_CALORIES -> "total_calories";
            case ACTIVE_CALORIES -> "active_calories";
            default -> throw new IllegalArgumentException("Not a daily metric.");
        };
    }
}
