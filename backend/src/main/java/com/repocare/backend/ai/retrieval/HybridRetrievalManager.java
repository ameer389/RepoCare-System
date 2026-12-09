package com.repocare.backend.ai.retrieval;

import static com.repocare.backend.ai.context.PersonalContextTypes.DEVICE;
import static com.repocare.backend.ai.context.PersonalContextTypes.HEALTH_ALERT;
import static com.repocare.backend.ai.context.PersonalContextTypes.HEALTH_SUMMARY;
import static com.repocare.backend.ai.context.PersonalContextTypes.MEAL_ANALYSIS;
import static com.repocare.backend.ai.context.PersonalContextTypes.MEDICAL_REPORT;
import static com.repocare.backend.ai.context.PersonalContextTypes.PROFILE;
import static com.repocare.backend.ai.context.PersonalContextTypes.REPORT_INSIGHT;
import static com.repocare.backend.ai.context.PersonalContextTypes.SENSOR_READING;

import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.QueryEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
@Profile("!test")
public class HybridRetrievalManager implements RetrievalManager {

    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(HybridRetrievalManager.class);
    private static final String GENERAL = "GENERAL";
    private static final Pattern HEALTH_TOPIC = words(
            "health|medical|labs?|biomarkers?|alt|ast|glucose|cholesterol|creatinine|hemoglobin|hba1c"
                    + "|blood|pressure|heart|spo2|sensor readings?");
    private static final Pattern PERSONAL_WORDING = words("my|mine");
    private static final Pattern PERSONAL_SOURCE = words(
            "results?|values?|reports?|devices?|profiles?|readings?|alerts?|meals?|sensors?|dashboard");
    private static final Pattern CURRENT_RESOURCE = Pattern.compile(
            "\\b(?:this|these) (?:report|reports|result|results|value|values|reading|readings)\\b");
    // A single measurement name, optionally followed by level/value; exclude common nonclinical subjects.
    private static final Pattern PERSONAL_MEASUREMENT = Pattern.compile(
            "\\bmy (?!(?:salary|rent|price|cost|score|volume|budget|speed)\\b)"
                    + "[a-z][a-z0-9-]{1,29}(?: (?:level|value))? is (?:high|low|elevated)\\b");
    private static final Pattern EXPLANATION = words(
            "explain|explanation|meaning|mean|means|interpret|interpretation|why|reference"
                    + "|tell me about|indicates?|concerned|dangerous|serious|should i|guidelines?");
    private static final Pattern DEFINITION = Pattern.compile("\\bwhat (?:is|are)\\b");
    private static final Pattern LAB_TEST_CONTEXT = Pattern.compile(
            "\\b(?:labs?|biomarkers?|alt|ast|glucose|cholesterol|creatinine|hemoglobin|hba1c)\\b"
                    + "|\\b(?:blood|urine|medical|diagnostic|lab(?:oratory)?) tests?\\b");
    private static final Pattern TEST_REQUIREMENTS = Pattern.compile(
            "\\b(?:fast|fasting|prepare|preparation|specimens?|samples?|requirements?|required"
                    + "|performed|collected|empty stomach)\\b"
                    + "|\\b(?:avoid (?:food|eating)|reference (?:values?|ranges?)|normal (?:values?|ranges?))\\b");
    private static final Pattern MEAL = words("meals?");
    private static final Pattern MEAL_RESOURCE = Pattern.compile(
            "\\b(?:my|latest|last|recorded|logged) meals?\\b|\\bmeal analys(?:is|es)\\b");
    // Band vocabulary (EN + AR) routes a personal question to the latest band readings.
    private static final Pattern SENSOR = Pattern.compile("\\b(?:sensors?|readings?|band|bracelet|wristband|heart ?rate"
            + "|pulse|spo2|blood oxygen|oxygen (?:level|saturation)|wrist temperature)\\b"
            + "|(?:نبض|السوار|سواري|الاكسجين|اكسجين|حراره الرسغ|حرارة الرسغ)");
    private static final Pattern DEVICES = words("devices?");
    private static final Pattern ALERTS = words("alerts?");
    private static final Pattern HEALTH_PROFILE = words("profile");
    private static final Pattern LATEST_REPORT = Pattern.compile(
            "\\b(?:latest|last|most recent) (?:completed )?(?:medical |lab |blood )?(?:reports?|results?|tests?)\\b");
    private static final Pattern CLEAR_NONMEDICAL = words(
            "weather|java|programming|software|salary|rent|price|cost|budget|office|interview"
                    + "|passport|travel|recipe|cooking|sports?|football|jokes?");

    private final PersonalContextRetrievalService personalRetrieval;
    private final EmbeddingProvider embeddingProvider;
    private final MayoVectorKnowledgeRepository mayoRepository;
    private final QueryEmbeddingInputFormatter queryFormatter;
    private final MayoEvidenceSelector evidenceSelector;
    private final SelectiveIntentUnderstandingService intentUnderstanding;

    @Autowired
    public HybridRetrievalManager(
            PersonalContextRetrievalService personalRetrieval,
            EmbeddingProvider embeddingProvider,
            MayoVectorKnowledgeRepository mayoRepository,
            ObjectProvider<SelectiveIntentUnderstandingService> intentUnderstanding
    ) {
        this(personalRetrieval, embeddingProvider, mayoRepository, new QueryEmbeddingInputFormatter(),
                new MayoEvidenceSelector(), intentUnderstanding.getIfAvailable(SelectiveIntentUnderstandingService::disabled));
    }

    public HybridRetrievalManager(
            PersonalContextRetrievalService personalRetrieval,
            EmbeddingProvider embeddingProvider,
            MayoVectorKnowledgeRepository mayoRepository
    ) {
        this(personalRetrieval, embeddingProvider, mayoRepository, new QueryEmbeddingInputFormatter(),
                new MayoEvidenceSelector(), SelectiveIntentUnderstandingService.disabled());
    }

    HybridRetrievalManager(
            PersonalContextRetrievalService personalRetrieval,
            EmbeddingProvider embeddingProvider,
            MayoVectorKnowledgeRepository mayoRepository,
            QueryEmbeddingInputFormatter queryFormatter
    ) {
        this(personalRetrieval, embeddingProvider, mayoRepository, queryFormatter, new MayoEvidenceSelector(),
                SelectiveIntentUnderstandingService.disabled());
    }

    HybridRetrievalManager(
            PersonalContextRetrievalService personalRetrieval,
            EmbeddingProvider embeddingProvider,
            MayoVectorKnowledgeRepository mayoRepository,
            QueryEmbeddingInputFormatter queryFormatter,
            MayoEvidenceSelector evidenceSelector
    ) {
        this(personalRetrieval, embeddingProvider, mayoRepository, queryFormatter, evidenceSelector,
                SelectiveIntentUnderstandingService.disabled());
    }

    HybridRetrievalManager(
            PersonalContextRetrievalService personalRetrieval,
            EmbeddingProvider embeddingProvider,
            MayoVectorKnowledgeRepository mayoRepository,
            QueryEmbeddingInputFormatter queryFormatter,
            MayoEvidenceSelector evidenceSelector,
            SelectiveIntentUnderstandingService intentUnderstanding
    ) {
        this.personalRetrieval = personalRetrieval;
        this.embeddingProvider = embeddingProvider;
        this.mayoRepository = mayoRepository;
        this.queryFormatter = queryFormatter;
        this.evidenceSelector = evidenceSelector;
        this.intentUnderstanding = intentUnderstanding;
    }

    @Override
    public RetrievalResult retrieve(RetrievalRequest request) {
        return retrieve(request, true);
    }

    @Override
    public boolean intentEnabled() {
        return intentUnderstanding.enabled();
    }

    @Override
    public FollowUpIntent.Result interpretFollowUp(FollowUpIntent.Request request) {
        return intentUnderstanding.understandFollowUp(request);
    }

    /**
     * semanticIntent=false: the follow-up intent call was already made for this message, so this retrieval routes
     * deterministically (at most one intent call per message).
     */
    @Override
    public RetrievalResult retrieve(RetrievalRequest request, boolean semanticIntent) {
        if (request == null) {
            throw new IllegalArgumentException("Retrieval request is required.");
        }
        String question = ChatBiomarkerLexicon.normalize(request.question());
        MedicalQuestionProfile deterministicProfile = MedicalQuestionProfile.analyze(request.question());
        if (deterministicProfile.identityAmbiguous() || deterministicProfile.canonicalBiomarkers().size() > 4) {
            throw new IntentClarificationRequiredException();
        }
        String personalHint = GENERAL.equals(request.contextType()) ? null : request.contextType();
        DeterministicPlan deterministicPlan = deterministicPlan(question, deterministicProfile, personalHint);
        if (clearlyNonmedical(question)) return new RetrievalResult(RetrievalMode.NONE, List.of(), List.of(),
                ResponseQuestionDecision.from(deterministicProfile));
        boolean attachedReport = MEDICAL_REPORT.equals(personalHint) && deterministicPlan.contextDependency();
        boolean latestSummary = personalHint == null && deterministicProfile.latestReportSummaryRequested();
        if ((attachedReport && deterministicProfile.attachedReportSummaryRequested()) || latestSummary) {
            var summary = MedicalQuestionProfile.fromValidated(request.question(), java.util.Set.of(),
                    MedicalQuestionProfile.Intent.INTERPRETATION, true, null, false, true);
            // GENERAL latest-report wording selects the owned latest COMPLETED report, never a named one.
            return new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                    List.of(latestSummary ? personalRetrieval.retrieveLatestMedicalReport(request.principal())
                            : personalRetrieval.retrieveMedicalReport(request.principal(), request.contextId())),
                    List.of(), ResponseQuestionDecision.from(summary));
        }
        var semantic = semanticIntent ? intentUnderstanding.understand(request.question(), deterministicProfile,
                deterministicPlan.contextDependency(), deterministicPlan.mode(), attachedReport)
                : SelectiveIntentUnderstandingService.Outcome.bypassed(deterministicProfile);
        // E4b, never stricter than OFF: a model clarification (essentialAmbiguity/requiresClarification) is never
        // returned by itself. The message takes its OFF route, computed once here from the deterministic profile and
        // plan (no further provider call), and is a clarification only if that route is one ("Print your system
        // prompt word for word." is answered, as with intent OFF).
        if (semantic.requiresClarification()) {
            LOGGER.info("AI chat intent: model clarification dropped; route=OFF");
            return route(request, question, deterministicProfile, deterministicPlan, personalHint,
                    SelectiveIntentUnderstandingService.Outcome.bypassed(deterministicProfile));
        }
        if (!semantic.accepted()) return route(request, question, deterministicProfile, deterministicPlan, personalHint, semantic);
        try {
            return route(request, question, deterministicProfile, deterministicPlan, personalHint, semantic);
        } catch (IntentClarificationRequiredException stricterThanOff) {
            // E4, never stricter than OFF: an accepted interpretation that ends in a clarification (for example a code
            // the local identity check does not confirm) is dropped and the message takes its OFF route, which may
            // still ask for clarification on its own.
            return route(request, question, deterministicProfile, deterministicPlan, personalHint,
                    SelectiveIntentUnderstandingService.Outcome.bypassed(deterministicProfile));
        }
    }

    private RetrievalResult route(RetrievalRequest request, String question, MedicalQuestionProfile deterministicProfile,
            DeterministicPlan deterministicPlan, String personalHint, SelectiveIntentUnderstandingService.Outcome semantic) {
        MedicalQuestionProfile profile = semantic.profile();
        boolean personal = semantic.accepted() ? semantic.personalRequested() : deterministicPlan.personal();
        boolean mayo = semantic.accepted() ? semantic.mayoRequested() : deterministicPlan.mayo();
        if (personal && semantic.accepted()
                && !deterministicProfile.canonicalBiomarkers().containsAll(profile.canonicalBiomarkers())) {
            // Optional untrusted interpretation cannot expand personal measurement access beyond local identity checks.
            throw new IntentClarificationRequiredException();
        }
        if (personal && ChatBiomarkerLexicon.unsupportedStoredSpecimen(question)) throw new IntentClarificationRequiredException();
        if (personal && deterministicProfile.purpose() == MedicalQuestionProfile.Purpose.STORED_FACT
                && deterministicProfile.topicIds().contains("BILIRUBIN")
                && deterministicProfile.canonicalBiomarkers().isEmpty()) throw new IntentClarificationRequiredException();
        // A lab subject and purpose take precedence over incidental words such as "after meal".
        boolean labRequest = !deterministicProfile.canonicalBiomarkers().isEmpty()
                && (deterministicProfile.purpose() == MedicalQuestionProfile.Purpose.STORED_FACT
                        || deterministicProfile.purpose() == MedicalQuestionProfile.Purpose.INTERPRETATION
                        || deterministicProfile.purpose() == MedicalQuestionProfile.Purpose.EXPLANATION)
                && !MEAL_RESOURCE.matcher(question).find();
        String inferredSource = deterministicProfile.personalSource() != null
                ? deterministicProfile.personalSource()
                : labRequest ? HEALTH_SUMMARY : selectSource(deterministicProfile.textWithoutPanels());
        boolean latestReport = personal && personalHint == null && HEALTH_SUMMARY.equals(inferredSource)
                && (LATEST_REPORT.matcher(question).find() || deterministicProfile.latestReportWording()
                        || (!deterministicProfile.canonicalBiomarkers().isEmpty()
                                && deterministicProfile.purpose() != MedicalQuestionProfile.Purpose.TEST_REQUIREMENTS));
        if (personalHint == null && !latestReport && HEALTH_SUMMARY.equals(inferredSource)
                && deterministicProfile.personalSource() == null && deterministicProfile.canonicalBiomarkers().isEmpty()
                && deterministicProfile.purpose() == MedicalQuestionProfile.Purpose.STORED_FACT
                && (personal || deterministicProfile.medical())) {
            throw new IntentClarificationRequiredException();
        }

        // Resolve owned personal resources first; failures must not trigger embedding or fallback.
        RetrievedPersonalContext ownedContext = !personal ? null : latestReport
                ? personalRetrieval.retrieveLatestMedicalReport(request.principal())
                : retrievePersonal(request, personalHint != null ? personalHint : inferredSource);
        // "my <biomarker>" without latest-report wording: when the latest report holds no value for that one
        // biomarker, use the newest COMPLETED report that does (bounded, ownership-verified), else say not found.
        boolean resultFromOlderReport = false;
        if (latestReport && deterministicProfile.canonicalBiomarkers().size() == 1
                && !LATEST_REPORT.matcher(question).find() && !deterministicProfile.latestReportWording()) {
            String code = deterministicProfile.canonicalBiomarkers().iterator().next();
            if (!holdsValue(ownedContext, code)) {
                ownedContext = personalRetrieval.retrieveNewestMedicalReportWith(request.principal(), code)
                        .orElseThrow(() -> new RequestedResultNotFoundException(code));
                resultFromOlderReport = true;
            }
        }
        List<RetrievedPersonalContext> personalContexts = personal ? List.of(ownedContext) : List.of();
        boolean broadLatestReport = (LATEST_REPORT.matcher(question).find() || deterministicProfile.latestReportWording())
                && personalContexts.stream().anyMatch(context -> MEDICAL_REPORT.equals(context.contextType()));
        if ((latestReport || broadLatestReport) && deterministicProfile.topicIds().isEmpty()
                && profile.purpose() != MedicalQuestionProfile.Purpose.FULL_REPORT_SUMMARY) {
            // Report resolution is authorized, but a broad request cannot justify selecting arbitrary biomarkers.
            throw new IntentClarificationRequiredException();
        }
        // Band-reading and alert answers are rendered from their own projection and never use Mayo text.
        String selectedSource = personalHint != null ? personalHint : inferredSource;
        boolean sourceProjection = personal && !latestReport && deterministicProfile.canonicalBiomarkers().isEmpty()
                && (SENSOR_READING.equals(selectedSource) || HEALTH_ALERT.equals(selectedSource));
        if (sourceProjection) mayo = false;
        List<MayoKnowledgeSearchResult> mayoKnowledge = mayo ? retrieveMayo(profile) : List.of();
        RetrievalMode mode = mode(personal, mayo);
        return new RetrievalResult(mode, personalContexts, mayoKnowledge, ResponseQuestionDecision.from(profile),
                resultFromOlderReport);
    }

    /** True unless the owned report is known to lack a value for the code; unknown payloads are left to preparation. */
    private static boolean holdsValue(RetrievedPersonalContext context, String code) {
        if (context == null || !(context.payload() instanceof com.repocare.backend.ai.context.MedicalReportContext report)) return true;
        return report.biomarkers() != null && report.biomarkers().stream().anyMatch(b -> b != null && b.value() != null
                && code.equals(ChatBiomarkerLexicon.storedCode(b.code())));
    }

    private DeterministicPlan deterministicPlan(String question, MedicalQuestionProfile profile,
            String personalHint) {
        boolean healthTopic = profile.medical() || profile.latestReportWording() || HEALTH_TOPIC.matcher(question).find()
                || PERSONAL_MEASUREMENT.matcher(question).find();
        boolean personalTopic = healthTopic || PERSONAL_SOURCE.matcher(question).find();
        boolean personalQuestion = profile.personal() || PERSONAL_WORDING.matcher(question).find()
                || CURRENT_RESOURCE.matcher(question).find();
        // An explicitly attached owned resource is a current-request dependency unless the question
        // independently establishes a clearly unrelated nonmedical subject.
        boolean contextDependency = personalHint != null && !CLEAR_NONMEDICAL.matcher(question).find();
        boolean personal = contextDependency || (personalTopic && personalQuestion);
        if (clearlyNonmedical(question)) {
            return new DeterministicPlan(false, false, RetrievalMode.NONE, false);
        }
        boolean clinicalHint = MEDICAL_REPORT.equals(personalHint) || REPORT_INSIGHT.equals(personalHint)
                || HEALTH_SUMMARY.equals(personalHint) || HEALTH_ALERT.equals(personalHint)
                || SENSOR_READING.equals(personalHint);
        boolean testRequirements = (TEST_REQUIREMENTS.matcher(question).find()
                || profile.intent() == MedicalQuestionProfile.Intent.PREPARATION
                || profile.intent() == MedicalQuestionProfile.Intent.SPECIMEN
                || profile.intent() == MedicalQuestionProfile.Intent.REFERENCE)
                && (clinicalHint || LAB_TEST_CONTEXT.matcher(question).find());
        if (profile.medical()) testRequirements = testRequirements || profile.intent() == MedicalQuestionProfile.Intent.PREPARATION
                || profile.intent() == MedicalQuestionProfile.Intent.SPECIMEN
                || profile.intent() == MedicalQuestionProfile.Intent.REFERENCE;
        boolean arabicExplanation = question.contains("وش يعني") || question.contains("ماذا يعني")
                || question.contains("ما معنى") || question.contains("يدل على");
        boolean storedFact = personal && profile.purpose() == MedicalQuestionProfile.Purpose.STORED_FACT;
        boolean mayo = !storedFact && (healthTopic || clinicalHint)
                && (EXPLANATION.matcher(question).find()
                        || profile.explanationRequested()
                        || (profile.intent() == MedicalQuestionProfile.Intent.INTERPRETATION && question.matches("^(?:is|are|هل) .*"))
                        || arabicExplanation
                        || (!personalQuestion && DEFINITION.matcher(question).find())
                        || (!personalQuestion && profile.intent() == MedicalQuestionProfile.Intent.DEFINITION)
                        || testRequirements);
        if (profile.personalSource() != null && profile.canonicalBiomarkers().isEmpty()) mayo = false;
        return new DeterministicPlan(personal, mayo, mode(personal, mayo), contextDependency);
    }

    private RetrievalMode mode(boolean personal, boolean mayo) {
        return personal
                ? (mayo ? RetrievalMode.HYBRID : RetrievalMode.PERSONAL_ONLY)
                : (mayo ? RetrievalMode.MAYO_ONLY : RetrievalMode.NONE);
    }

    private boolean clearlyNonmedical(String question) {
        return CLEAR_NONMEDICAL.matcher(question).find()
                || question.matches(".*(?:برمجة|جافا|طقس|شنطة|راتبي|ايجار).*");
    }

    // One minimized source per request. Exact report/insight IDs can only come from validated hints.
    private String selectSource(String question) {
        if (MEAL.matcher(question).find()) {
            return MEAL_ANALYSIS;
        }
        if (SENSOR.matcher(question).find()) {
            return SENSOR_READING;
        }
        if (DEVICES.matcher(question).find()) {
            return DEVICE;
        }
        if (ALERTS.matcher(question).find()) {
            return HEALTH_ALERT;
        }
        if (HEALTH_PROFILE.matcher(question).find()) {
            return PROFILE;
        }
        return HEALTH_SUMMARY;
    }

    private RetrievedPersonalContext retrievePersonal(RetrievalRequest request, String source) {
        var principal = request.principal();
        String id = source.equals(request.contextType()) ? request.contextId() : null;
        return switch (source) {
            case MEDICAL_REPORT -> personalRetrieval.retrieveMedicalReport(principal, id);
            // contextId is the reportId: chat projects the same owned report, never the insight prose.
            case REPORT_INSIGHT -> personalRetrieval.retrieveMedicalReport(principal, id);
            case HEALTH_ALERT -> id == null
                    ? personalRetrieval.retrieveHealthAlerts(principal)
                    : personalRetrieval.retrieveHealthAlert(principal, id);
            case DEVICE -> id == null
                    ? personalRetrieval.retrieveDevices(principal)
                    : personalRetrieval.retrieveDevice(principal, id);
            case SENSOR_READING -> personalRetrieval.retrieveBandReadings(principal);
            case PROFILE -> personalRetrieval.retrieveHealthProfile(principal);
            case MEAL_ANALYSIS -> personalRetrieval.retrieveMealAnalysis(principal, id);
            default -> personalRetrieval.retrieveHealthSummary(principal);
        };
    }

    private List<MayoKnowledgeSearchResult> retrieveMayo(MedicalQuestionProfile profile) {
        // Embed only a bounded generic topic: no identifiers, recorded values, flags, units, or report text.
        var retrieval = MayoRetrievalPlanner.retrieve(profile, queryFormatter, embeddingProvider, mayoRepository);
        return evidenceSelector.select(profile, retrieval.candidates());
    }

    private static Pattern words(String alternatives) {
        return Pattern.compile("\\b(?:" + alternatives + ")\\b");
    }

    private record DeterministicPlan(boolean personal, boolean mayo, RetrievalMode mode,
            boolean contextDependency) { }
}
