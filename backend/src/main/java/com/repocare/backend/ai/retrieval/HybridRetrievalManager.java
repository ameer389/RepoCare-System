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
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.embedding.QueryEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!test")
public class HybridRetrievalManager implements RetrievalManager {

    private static final int MAYO_TOP_K = 5;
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
    private static final Pattern MEAL = words("meals?");
    private static final Pattern SENSOR = words("sensors?|readings?");
    private static final Pattern DEVICES = words("devices?");
    private static final Pattern ALERTS = words("alerts?");
    private static final Pattern HEALTH_PROFILE = words("profile");

    private final PersonalContextRetrievalService personalRetrieval;
    private final EmbeddingProvider embeddingProvider;
    private final MayoVectorKnowledgeRepository mayoRepository;
    private final QueryEmbeddingInputFormatter queryFormatter;

    @Autowired
    public HybridRetrievalManager(
            PersonalContextRetrievalService personalRetrieval,
            EmbeddingProvider embeddingProvider,
            MayoVectorKnowledgeRepository mayoRepository
    ) {
        this(personalRetrieval, embeddingProvider, mayoRepository, new QueryEmbeddingInputFormatter());
    }

    HybridRetrievalManager(
            PersonalContextRetrievalService personalRetrieval,
            EmbeddingProvider embeddingProvider,
            MayoVectorKnowledgeRepository mayoRepository,
            QueryEmbeddingInputFormatter queryFormatter
    ) {
        this.personalRetrieval = personalRetrieval;
        this.embeddingProvider = embeddingProvider;
        this.mayoRepository = mayoRepository;
        this.queryFormatter = queryFormatter;
    }

    @Override
    public RetrievalResult retrieve(RetrievalRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Retrieval request is required.");
        }
        validateHint(request);
        String question = request.question().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
        String personalHint = GENERAL.equals(request.contextType()) ? null : request.contextType();
        boolean healthTopic = HEALTH_TOPIC.matcher(question).find()
                || PERSONAL_MEASUREMENT.matcher(question).find();
        boolean personalTopic = healthTopic || PERSONAL_SOURCE.matcher(question).find();
        boolean personalQuestion = PERSONAL_WORDING.matcher(question).find()
                || CURRENT_RESOURCE.matcher(question).find();
        boolean personal = personalHint != null || (personalTopic && personalQuestion);
        boolean clinicalHint = MEDICAL_REPORT.equals(personalHint) || REPORT_INSIGHT.equals(personalHint)
                || HEALTH_SUMMARY.equals(personalHint) || HEALTH_ALERT.equals(personalHint)
                || SENSOR_READING.equals(personalHint);
        boolean mayo = (healthTopic || clinicalHint)
                && (EXPLANATION.matcher(question).find()
                        || (!personalQuestion && DEFINITION.matcher(question).find()));

        // Resolve owned personal resources first; failures must not trigger embedding or fallback.
        List<RetrievedPersonalContext> personalContexts = personal
                ? List.of(retrievePersonal(request, personalHint != null ? personalHint : selectSource(question)))
                : List.of();
        List<MayoKnowledgeSearchResult> mayoKnowledge = mayo ? retrieveMayo(request.question()) : List.of();
        RetrievalMode mode = personal
                ? (mayo ? RetrievalMode.HYBRID : RetrievalMode.PERSONAL_ONLY)
                : (mayo ? RetrievalMode.MAYO_ONLY : RetrievalMode.NONE);
        return new RetrievalResult(mode, personalContexts, mayoKnowledge);
    }

    private void validateHint(RetrievalRequest request) {
        if (request.contextType() == null) {
            return;
        }
        switch (request.contextType()) {
            case MEDICAL_REPORT, REPORT_INSIGHT -> {
                if (request.contextId() == null) {
                    throw new IllegalArgumentException(request.contextType() + " requires a nonblank reportId contextId.");
                }
            }
            case SENSOR_READING -> {
                if (request.contextId() != null) {
                    throw new IllegalArgumentException(
                            "SENSOR_READING contextId is unsupported and ambiguous; only latest readings are supported.");
                }
            }
            case HEALTH_SUMMARY, HEALTH_ALERT, MEAL_ANALYSIS, DEVICE, PROFILE, GENERAL -> { }
            default -> throw new IllegalArgumentException("Unknown contextType: " + request.contextType());
        }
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
            case REPORT_INSIGHT -> personalRetrieval.retrieveReportInsight(principal, id);
            case HEALTH_ALERT -> id == null
                    ? personalRetrieval.retrieveHealthAlerts(principal)
                    : personalRetrieval.retrieveHealthAlert(principal, id);
            case DEVICE -> id == null
                    ? personalRetrieval.retrieveDevices(principal)
                    : personalRetrieval.retrieveDevice(principal, id);
            case SENSOR_READING -> personalRetrieval.retrieveLatestSensorReadings(principal);
            case PROFILE -> personalRetrieval.retrieveHealthProfile(principal);
            case MEAL_ANALYSIS -> personalRetrieval.retrieveMealAnalysis(principal, id);
            default -> personalRetrieval.retrieveHealthSummary(principal);
        };
    }

    private List<MayoKnowledgeSearchResult> retrieveMayo(String question) {
        // The question may contain personal language. Never append RepoCare structured personal context.
        String preparedQuestion = queryFormatter.format(question);
        EmbeddingResult embedding = embeddingProvider.embed(preparedQuestion);
        return mayoRepository.findNearest(embedding.values(), MAYO_TOP_K);
    }

    private static Pattern words(String alternatives) {
        return Pattern.compile("\\b(?:" + alternatives + ")\\b");
    }
}
