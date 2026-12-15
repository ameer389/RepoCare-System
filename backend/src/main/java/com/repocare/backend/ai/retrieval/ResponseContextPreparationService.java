package com.repocare.backend.ai.retrieval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.context.*;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import com.repocare.backend.ai.response.*;
import com.repocare.backend.ai.response.ResponseContext.*;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import java.text.BreakIterator;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Internal chat response preparation. No AI/embedding dependency.
 * Ordinary preparation consumes already-authorized retrieval. Report preparation uses only
 * the existing owned COMPLETED report service and never calls the legacy broad-query route.
 */
@org.springframework.stereotype.Component
public final class ResponseContextPreparationService {
    public static final int MAX_MEASUREMENT_ROWS = 128;
    /** Most active alerts a chat answer lists. */
    public static final int MAX_CHAT_ALERTS = 5;
    /** Coverage scope of a single result taken from an older report than the latest one. */
    public static final String NEWEST_REPORT_WITH_RESULT = "NEWEST_REPORT_WITH_RESULT";
    private static final Pattern PROFILE_FIELD = Pattern.compile("\\b(?:weight|height|age)\\b|وزني|طولي|عمري");
    // Enum-like source fields reach the provider only from these allowlists; anything else becomes null/unknown.
    private static final Set<String> OVERALL_STATUSES = Set.of("GOOD", "ATTENTION", "INCOMPLETE");
    private static final Set<String> SCORE_COMPONENTS = Set.of("BMI", "LIPIDS", "GLUCOSE");
    private static final Set<String> SCORE_STATUSES = Set.of("USED", "UNAVAILABLE");
    private static final Set<String> SCORE_REASONS = Set.of("MISSING_PROFILE_DATA", "AGE_NOT_ELIGIBLE", "BMI_NOT_SCORED",
            "NO_RECENT_RESULT", "RESULT_NOT_SCORABLE");
    private static final Set<String> ATTENTION_TYPES = Set.of("MEDICAL_REPORT", "PROFILE_BMI");
    private static final Set<String> PANELS = Set.of("CBC", "LFT", "KFT", "LIPID_PROFILE", "BLOOD_GLUCOSE");
    private static final Set<String> DEVICE_TYPES = Set.of("REPOCARE_BAND", "HEART_RATE_SENSOR", "OXIMETER",
            "GSR_STRESS_SENSOR", "GLUCOSE_API_SOURCE", "UNKNOWN_DEVICE", PersonalContextRetrievalService.GOOGLE_HEALTH_DEVICE_TYPE);
    private static final Set<String> DEVICE_STATUSES = Set.of("CONNECTED", "SYNCED", "DISCONNECTED", "LOW_BATTERY",
            "UNKNOWN", "NEEDS_REAUTH");
    private static final Map<String, String> BAND_UNITS = Map.of("heartRate", "bpm", "spo2", "percent", "bodyTemperature", "celsius");
    private final PersonalContextRetrievalService personalRetrieval;
    private final ResponseContextSerializer serializer;
    private final ResponseLanguageResolver languages = new ResponseLanguageResolver();
    private final ConversationQuestionResolver resolver = new ConversationQuestionResolver();
    private final Map<String, String> names = new LinkedHashMap<>();

    public ResponseContextPreparationService(PersonalContextRetrievalService personalRetrieval, ObjectMapper mapper) {
        this.personalRetrieval = personalRetrieval;
        this.serializer = new ResponseContextSerializer(mapper);
        new BiomarkerCatalog().all().forEach(d -> names.put(d.code(), d.displayName()));
    }

    /** Local envelope must never be passed to Jackson or a provider. */
    public record PreparedResponse(ResponseContext context, Map<String, ContextReferenceDocument> localReferences,
            String providerReadyJson) {
        public PreparedResponse { localReferences = Collections.unmodifiableMap(new LinkedHashMap<>(localReferences)); }
    }

    /**
     * Only this explicit intent may bypass ordinary-query guards; authorization still happens in prepareReport.
     * Attached report: a review action or status ask about the report or a panel as a whole. GENERAL: latest-report
     * wording plus a review action or status ask. Any context: an explicit full/whole-report summary.
     */
    public boolean isReportSummaryRequest(RetrievalRequest request) {
        return reportSummaryRequested(MedicalQuestionProfile.analyze(request.question()), request.contextType());
    }

    private static boolean reportSummaryRequested(MedicalQuestionProfile profile, String contextType) {
        if (profile.fullReportSummaryRequested()) return true;
        if ("MEDICAL_REPORT".equals(contextType)) return profile.attachedReportSummaryRequested();
        return general(contextType) && profile.latestReportSummaryRequested();
    }

    private static boolean general(String contextType) { return contextType == null || "GENERAL".equals(contextType); }

    public PreparedResponse prepareReport(RetrievalRequest request, List<ConversationHistoryMessage> boundedHistory) {
        var profile = MedicalQuestionProfile.analyze(request.question());
        boolean attached = "MEDICAL_REPORT".equals(request.contextType());
        boolean latest = general(request.contextType()) && profile.explicitLatestReportSummary();
        if (!reportSummaryRequested(profile, request.contextType()) || (!attached && !latest)
                || profile.identityAmbiguous() || ChatBiomarkerLexicon.unsupportedStoredSpecimen(request.question())) {
            throw new IntentClarificationRequiredException();
        }
        var owned = attached ? personalRetrieval.retrieveMedicalReport(request.principal(), request.contextId())
                : personalRetrieval.retrieveLatestMedicalReport(request.principal());
        // "Explain my latest CBC report" / a clarification reply naming a panel: the newest COMPLETED report holding it.
        String panel = attached ? null : profile.requestedPanel();
        if (panel != null && !holdsPanel(owned, panel)) {
            owned = personalRetrieval.retrieveNewestMedicalReportWithPanel(request.principal(), panel)
                    .orElseThrow(() -> new RequestedPanelNotFoundException(panel));
        }
        validateReport(request, owned, attached);
        // Explicit full-report wording keeps its existing decision. The attached/latest summary routes use the same
        // decision as the attached-report retrieval route; a mixed question ("analyze my lipid report, is my
        // cholesterol ok?") names the biomarkers the explanation should address (panel words are not such names).
        // All report rows are projected either way.
        var decision = profile.fullReportSummaryRequested() ? ResponseQuestionDecision.from(profile)
                : new ResponseQuestionDecision(List.copyOf(profile.specificBiomarkers()),
                        MedicalQuestionProfile.Intent.INTERPRETATION.name(),
                        MedicalQuestionProfile.Purpose.FULL_REPORT_SUMMARY.name(), true);
        return compose(request, boundedHistory, new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(owned), List.of(), decision), null, true);
    }

    /**
     * Q9: the owned latest COMPLETED report when it holds the panel, otherwise the newest COMPLETED report that does
     * (bounded, ownership-verified), prepared as a full report summary. Used for a panel named as a follow-up ("CBC"
     * after a summary of another report) and for "is my liver / are my kidneys ok?" (LFT / KFT). The request question
     * only sets the answer language; ownership comes from the principal.
     */
    public PreparedResponse preparePanelReport(RetrievalRequest request, String panel,
            List<ConversationHistoryMessage> boundedHistory) {
        if (!PANELS.contains(panel) || !general(request.contextType())) throw malformed();
        var owned = personalRetrieval.retrieveLatestMedicalReport(request.principal());
        if (!holdsPanel(owned, panel)) {
            owned = personalRetrieval.retrieveNewestMedicalReportWithPanel(request.principal(), panel)
                    .orElseThrow(() -> new RequestedPanelNotFoundException(panel));
        }
        validateReport(request, owned, false);
        var summary = MedicalQuestionProfile.fromValidated(request.question(), Set.of(),
                MedicalQuestionProfile.Intent.INTERPRETATION, true, null, false, true);
        return compose(request, boundedHistory, new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(owned), List.of(), ResponseQuestionDecision.from(summary)), null, true);
    }

    /** Words a panel-only follow-up may carry besides the panel name ("and CBC?", "طيب وصورة الدم؟"). */
    private static final Set<String> PANEL_FOLLOW_UP_WORDS = Set.of("and", "what", "about", "how", "the", "my", "then",
            "ok", "okay", "so", "please", "report", "و", "طيب", "وش", "ايش", "عن", "ماذا", "حقي", "عندي", "بس", "يعني",
            "تحليل", "تقرير", "لو", "سمحت", "ممكن");

    /**
     * Q9: CBC, LIPID_PROFILE, KFT, LFT or BLOOD_GLUCOSE when the message is only a panel name, possibly with a few
     * follow-up words ("CBC", "and the lipid profile?", "وصورة الدم؟"); otherwise null. A panel with a biomarker, latest
     * wording or a source of its own keeps its existing route.
     */
    public static String panelOnlyRequest(String question) {
        if (question == null || question.isBlank()) return null;
        var profile = MedicalQuestionProfile.analyze(question);
        String panel = profile.requestedPanel();
        if (panel == null || !profile.specificBiomarkers().isEmpty() || profile.latestReportWording()
                || profile.personalSource() != null || profile.identityAmbiguous()) return null;
        String rest = profile.textWithoutPanels();
        if (rest.split(" ").length > 6) return null;
        for (String word : rest.split(" ")) {
            String plain = word.startsWith("و") && word.length() > 1 && !PANEL_FOLLOW_UP_WORDS.contains(word)
                    ? word.substring(1) : word;
            if (!plain.isBlank() && !PANEL_FOLLOW_UP_WORDS.contains(plain)) return null;
        }
        return panel;
    }

    private static boolean holdsPanel(RetrievedPersonalContext context, String panel) {
        if (context == null || !(context.payload() instanceof MedicalReportContext report)) return true;
        return panel.equals(report.reportType()) || (report.biomarkers() != null && report.biomarkers().stream()
                .anyMatch(b -> b != null && panel.equals(b.panelType())));
    }

    /**
     * Ownership re-check for a reportId reused from an earlier turn of the session (or attached to this request): the
     * report when it is owned by this principal and COMPLETED (the same verified report seam as every report read).
     */
    public Optional<RetrievedPersonalContext> ownedCompletedReport(
            com.repocare.backend.security.AuthenticatedFirebasePrincipal principal, String reportId) {
        if (reportId == null || reportId.isBlank()) return Optional.empty();
        try {
            var owned = personalRetrieval.retrieveMedicalReport(principal, reportId);
            boolean verified = owned != null && owned.status() == PersonalContextStatus.AVAILABLE
                    && owned.payload() instanceof MedicalReportContext report
                    && "COMPLETED".equals(report.status()) && reportId.equals(report.reportId());
            return verified ? Optional.of(owned) : Optional.empty();
        } catch (com.repocare.backend.common.exception.ResourceNotFoundException notOwned) {
            return Optional.empty();
        }
    }

    /** Question words that start a real question; a typed report name never starts with one. */
    private static final Pattern QUESTION_START = Pattern.compile(
            "^(?:what|whats|how|is|are|was|why|can|could|explain|tell|show|do|does|did|when|which|who|and|what s"
                    + "|وش|ايش|كم|هل|ليش|ليه|اشرح|وضح|ممكن|ما|ماذا|كيف|متي|مين|طيب)(?!\\p{L})");

    /**
     * Q7b: a GENERAL message that is the name of one of this user's COMPLETED reports ("cbc4") selects that report.
     * Only a short message with no biomarker, panel, latest-report, source or question wording of its own is looked up
     * (a report named like a panel, such as "CBC", keeps the panel routing). Owned reports only, bounded, never logged.
     */
    public Optional<PersonalContextRetrievalService.NamedMedicalReport> reportNamedBy(
            com.repocare.backend.security.AuthenticatedFirebasePrincipal principal, String message) {
        if (!reportNameShaped(message)) return Optional.empty();
        try {
            var named = personalRetrieval.retrieveNewestMedicalReportNamed(principal, message);
            return named == null ? Optional.empty() : named;
        } catch (com.repocare.backend.common.exception.ResourceNotFoundException notOwned) {
            return Optional.empty();
        }
    }

    /** Most characters of a message that may be looked up as a report name. */
    public static final int MAX_REPORT_NAME_CHARACTERS = 80;

    /** A message that could be a typed report name: short, no question wording and no subject of its own. */
    public static boolean reportNameShaped(String message) {
        if (message == null) return false;
        String text = com.repocare.backend.ai.chat.EmergencySignalDetector.normalize(message);
        return !text.isBlank() && message.strip().length() <= MAX_REPORT_NAME_CHARACTERS && text.split(" ").length <= 6
                && !QUESTION_START.matcher(text).find() && !namesOwnSubject(message);
    }

    /**
     * For messages stored before the report-name marker: true when a prior USER message equals (same normalization as
     * the lookup) the reportName, or fileName without its extension, of the owned report recorded in its scope. Such a
     * message is then never forwarded to a provider. UID-scoped read; the text is never logged.
     */
    public boolean isNameOfOwnedReport(com.repocare.backend.security.AuthenticatedFirebasePrincipal principal,
            String reportId, String message) {
        if (reportId == null || reportId.isBlank() || !reportNameShaped(message)) return false;
        return personalRetrieval.isNameOfOwnedReport(principal, reportId, message);
    }

    /**
     * True when the question has a subject of its own that the existing routing handles: a chat biomarker (or an
     * ambiguous one), a Mayo-only topic, a panel, latest-report wording, a personal source or a report-summary ask.
     */
    public static boolean namesOwnSubject(String question) {
        var profile = MedicalQuestionProfile.analyze(question);
        return !profile.canonicalBiomarkers().isEmpty() || profile.identityAmbiguous() || !profile.topicIds().isEmpty()
                || profile.namesPanel() || profile.latestReportWording() || profile.personalSource() != null
                || profile.fullReportSummaryRequested() || profile.attachedReportSummaryRequested();
    }

    private static final Pattern REFERENCE_WORD = Pattern.compile("\\b(?:this|that|it|these|those|them|its)\\b"
            + "|(?<!\\p{L})(?:هذا|هذه|هذي|ذا|ذي|ذلك|تلك|هذول|هذولا|هاذا)(?!\\p{L})");

    /**
     * Q11: with an attached report (the app keeps MEDICAL_REPORT on every message of a report chat), a general-education
     * ask ("What is vitamin D?", "ما هو فيتامين د؟", "What is diabetes?") that names no chat biomarker, unknown test name,
     * panel, latest-report, source or report-summary wording and no first-person subject is answered as in a GENERAL
     * turn: general education with no report data.
     */
    public static boolean generalEducationAsk(String question) {
        // "What does that mean?" / "وش يعني هذا؟" refer to the report or the previous answer: never general education.
        if (REFERENCE_WORD.matcher(com.repocare.backend.ai.chat.EmergencySignalDetector.normalize(question)).find()
                || !com.repocare.backend.ai.chat.ChatTermQuestions.educationAsk(question)
                || !com.repocare.backend.ai.chat.ChatTermQuestions.unknownTerms(question).none()) return false;
        var profile = MedicalQuestionProfile.analyze(question);
        return profile.canonicalBiomarkers().isEmpty() && !profile.identityAmbiguous() && !profile.namesPanel()
                && !profile.latestReportWording() && profile.personalSource() == null
                && !profile.fullReportSummaryRequested() && !profile.attachedReportSummaryRequested()
                && !com.repocare.backend.ai.chat.NoDataClaimCheck.personalQuestion(question);
    }

    /**
     * Q11: the newest COMPLETED report of this user holding a value for the code (the Q3 lookup: UID-scoped, at most 20
     * reports, re-read through the ownership- and status-verified report seam). Empty when none holds it.
     */
    /** The user's recent analyzed meals for chat (UID-scoped; unsupported when Meal Analysis is not available). */
    public RetrievedPersonalContext recentMeals(com.repocare.backend.security.AuthenticatedFirebasePrincipal principal) {
        return personalRetrieval.retrieveMealAnalysis(principal, null);
    }

    public Optional<RetrievedPersonalContext> newestReportWith(
            com.repocare.backend.security.AuthenticatedFirebasePrincipal principal, String canonicalCode) {
        var found = personalRetrieval.retrieveNewestMedicalReportWith(principal, canonicalCode);
        return found == null ? Optional.empty() : found;
    }

    /** The canonical chat codes of an owned report's rows. */
    public static Set<String> reportCodes(RetrievedPersonalContext context) {
        if (context == null || !(context.payload() instanceof MedicalReportContext report) || report.biomarkers() == null)
            return Set.of();
        var codes = new LinkedHashSet<String>();
        for (var b : report.biomarkers()) if (b != null) {
            String code = ChatBiomarkerLexicon.storedCode(b.code());
            if (ChatBiomarkerLexicon.codes().contains(code)) codes.add(code);
        }
        return codes;
    }

    /** True when the owned report holds a value for every canonical code. */
    public static boolean holdsValues(RetrievedPersonalContext context, Collection<String> canonicalCodes) {
        if (context == null || !(context.payload() instanceof MedicalReportContext report) || report.biomarkers() == null)
            return false;
        return canonicalCodes.stream().allMatch(code -> report.biomarkers().stream().anyMatch(b -> b != null
                && b.value() != null && code.equals(ChatBiomarkerLexicon.storedCode(b.code()))));
    }

    /**
     * Summary of one attached owned report for a REPORT_INSIGHT question that names no biomarker. Ownership and
     * COMPLETED status are verified by the existing report seam; the question only selects this operation.
     */
    public PreparedResponse prepareAttachedReportSummary(RetrievalRequest request, List<ConversationHistoryMessage> boundedHistory) {
        if (!"MEDICAL_REPORT".equals(request.contextType())) throw malformed();
        var owned = personalRetrieval.retrieveMedicalReport(request.principal(), request.contextId());
        validateReport(request, owned, true);
        var summary = MedicalQuestionProfile.fromValidated(request.question(), Set.of(),
                MedicalQuestionProfile.Intent.INTERPRETATION, true, null, false, true);
        return compose(request, boundedHistory, new RetrievalResult(RetrievalMode.PERSONAL_ONLY,
                List.of(owned), List.of(), ResponseQuestionDecision.from(summary)), null, true);
    }

    /** {@link #prepareSource(RetrievalRequest, List, RetrievalResult, String)} with the request's own question. */
    public Optional<SourceProjection> prepareSource(RetrievalRequest request, List<ConversationHistoryMessage> boundedHistory,
            RetrievalResult authorizedRetrieval) {
        return prepareSource(request, boundedHistory, authorizedRetrieval, request.question());
    }

    /**
     * Deterministically rendered personal sources. Empty when the authorized retrieval holds none of them.
     * Band readings: per type, only the newest VALID reading with the normalized unit; a newer non-VALID reading
     * is recorded as unreliable and never shown. Alerts: the latest five that are not dismissed. Health summary:
     * when the (resolved) question names no biomarker; biomarker questions keep the measurement projection.
     * Devices: stored devices and a linked Google Health connection. Profile overview: when the question asks for
     * no specific profile field.
     */
    public Optional<SourceProjection> prepareSource(RetrievalRequest request, List<ConversationHistoryMessage> boundedHistory,
            RetrievalResult authorizedRetrieval, String retrievalQuestion) {
        var decision = authorizedRetrieval.questionDecision();
        boolean namesBiomarker = decision != null ? !decision.canonicalCodes().isEmpty()
                : !ChatBiomarkerLexicon.match(retrievalQuestion).codes().isEmpty();
        boolean asksProfileField = PROFILE_FIELD.matcher(ChatBiomarkerLexicon.normalize(retrievalQuestion)).find();
        var context = authorizedRetrieval.personalContexts().stream()
                .filter(c -> c.status() == PersonalContextStatus.AVAILABLE)
                .filter(c -> switch (c.contextType()) {
                    case "SENSOR_READING", "HEALTH_ALERT", "DEVICE" -> true;
                    case "HEALTH_SUMMARY" -> !namesBiomarker;
                    case "PROFILE" -> !asksProfileField && !namesBiomarker;
                    default -> false;
                })
                .findFirst().orElse(null);
        if (context == null) return Optional.empty();
        var secrets = new ArrayList<String>(List.of(request.principal().uid()));
        if (request.contextId() != null) secrets.add(request.contextId());
        secrets.add(context.contextId()); secrets.add(context.label());
        var readings = new ArrayList<SourceProjection.BandReading>();
        var unreliable = new ArrayList<String>();
        var alerts = new ArrayList<SourceProjection.AlertItem>();
        var devices = new ArrayList<SourceProjection.DeviceItem>();
        SourceProjection.HealthSummaryItem summary = null;
        SourceProjection.ProfileOverview profile = null;
        SourceProjection.Kind kind;
        switch (context.contextType()) {
            case "SENSOR_READING" -> {
                kind = SourceProjection.Kind.BAND_READINGS;
                var all = typed(require(context.payload(), SensorReadingsContext.class).readings(), SensorReadingContext.class);
                for (String type : PersonalContextRetrievalService.BAND_READING_TYPES) {
                    var newestFirst = all.stream().filter(r -> type.equals(r.readingType()) && r.recordedAt() != null
                                    && r.value() != null && Double.isFinite(r.value()) && BAND_UNITS.get(type).equals(r.unit()))
                            .sorted(Comparator.comparing(SensorReadingContext::recordedAt).reversed()).toList();
                    newestFirst.forEach(r -> secrets.add(r.deviceName()));
                    var valid = newestFirst.stream().filter(r -> "VALID".equals(r.quality())).findFirst();
                    if (valid.isEmpty()) continue;
                    readings.add(new SourceProjection.BandReading(type, valid.get().value(), valid.get().recordedAt()));
                    if (newestFirst.get(0) != valid.get()) unreliable.add(type);
                }
            }
            case "HEALTH_ALERT" -> {
                kind = SourceProjection.Kind.HEALTH_ALERTS;
                List<HealthAlertContext> owned = context.payload() instanceof HealthAlertContext one ? List.of(one)
                        : typed(require(context.payload(), List.class), HealthAlertContext.class);
                owned.stream().filter(a -> !"DISMISSED".equals(a.status()))
                        .sorted(Comparator.comparing(HealthAlertContext::createdAt, Comparator.nullsLast(Comparator.reverseOrder())))
                        .limit(MAX_CHAT_ALERTS)
                        .forEach(a -> {
                            secrets.add(a.alertId()); secrets.add(a.sourceId());
                            alerts.add(new SourceProjection.AlertItem(a.reasonCode(), a.title(), a.message(), a.severity(),
                                    a.createdAt(), a.reportDate()));
                        });
            }
            case "HEALTH_SUMMARY" -> {
                kind = SourceProjection.Kind.HEALTH_SUMMARY;
                var s = require(context.payload(), HealthSummaryContext.class);
                if (s.healthScore() != null && (s.healthScore() < 0 || s.healthScore() > 100)) throw malformed();
                secrets.add(s.latestReportId());
                var basis = new ArrayList<SourceProjection.ScoreBasisRow>();
                for (var b : typed(s.scoreBasis(), ScoreBasisItemContext.class)) {
                    secrets.add(b.sourceReportId());
                    if (b.points() != null && (b.points() < 0 || b.points() > 100)) throw malformed();
                    basis.add(new SourceProjection.ScoreBasisRow(allow(b.component(), SCORE_COMPONENTS),
                            allow(b.status(), SCORE_STATUSES), b.points(), allow(b.reason(), SCORE_REASONS)));
                }
                var attention = new ArrayList<SourceProjection.AttentionRow>();
                for (var a : typed(s.attentionItems(), AttentionItemContext.class)) {
                    secrets.add(a.sourceReportId());
                    attention.add(new SourceProjection.AttentionRow(allow(a.type(), ATTENTION_TYPES),
                            allow(a.panel(), PANELS), a.count() == null || a.count() < 1 ? null : a.count(), a.reportDate()));
                }
                summary = new SourceProjection.HealthSummaryItem(s.healthScore(), allow(s.overallStatus(), OVERALL_STATUSES),
                        basis, attention,
                        s.lastUpdated());
            }
            case "DEVICE" -> {
                kind = SourceProjection.Kind.DEVICES;
                List<DeviceContext> owned = context.payload() instanceof DeviceContext one ? List.of(one)
                        : typed(require(context.payload(), DevicesContext.class).devices(), DeviceContext.class);
                for (var d : owned) {
                    secrets.add(d.deviceId()); secrets.add(d.deviceName());
                    devices.add(new SourceProjection.DeviceItem(
                            Objects.requireNonNullElse(allow(d.deviceType(), DEVICE_TYPES), "UNKNOWN_DEVICE"),
                            Objects.requireNonNullElse(allow(d.status(), DEVICE_STATUSES), "UNKNOWN"), d.lastSyncAt()));
                }
            }
            default -> {
                kind = SourceProjection.Kind.PROFILE_OVERVIEW;
                var p = require(context.payload(), HealthProfileContext.class);
                // Free-text lists are never projected, but a malformed element still fails closed.
                for (List<?> list : java.util.Arrays.asList(p.chronicConditions(), p.healthGoals(), p.allergies(), p.medications()))
                    if (list != null) for (Object item : list) if (item != null && !(item instanceof String)) throw malformed();
                int goals = p.healthGoals() == null ? 0
                        : (int) p.healthGoals().stream().filter(g -> g != null && !g.isBlank()).count();
                profile = new SourceProjection.ProfileOverview(p.age() != null, p.heightCm() != null, p.weightKg() != null, goals);
            }
        }
        var refs = new LinkedHashMap<String, ContextReferenceDocument>();
        if (!readings.isEmpty() || !alerts.isEmpty() || !devices.isEmpty() || summary != null || profile != null)
            refs.put("R1", new ContextReferenceDocument(context.contextType(), context.contextId(), context.label()));
        var identity = redactKnownName(request.question(), request.principal().displayName());
        String minimized = identity.limitation() != null ? null : minimize(identity.text(), secrets);
        return Optional.of(new SourceProjection(kind, languages.resolvePreferringScript(request.question(), boundedHistory),
                minimized, readings, unreliable, alerts, refs, summary, devices, profile));
    }

    /**
     * Sets personalDataAvailable from a cheap existence check when the context projected no personal values.
     * Called only right before a provider call, so preparation alone never reads more data.
     */
    public PreparedResponse withPersonalDataAvailability(PreparedResponse prepared,
            com.repocare.backend.security.AuthenticatedFirebasePrincipal principal) {
        if (prepared.context().personalDataAvailable() != null) return prepared;
        var context = prepared.context().withPersonalDataAvailable(personalRetrieval.hasPersonalData(principal));
        return new PreparedResponse(context, prepared.localReferences(), serializer.serialize(context));
    }

    private void validateReport(RetrievalRequest request, RetrievedPersonalContext owned, boolean attached) {
        var report = require(owned.payload(), MedicalReportContext.class);
        if (!"MEDICAL_REPORT".equals(owned.contextType()) || owned.status() != PersonalContextStatus.AVAILABLE
                || !"COMPLETED".equals(report.status()) || !Objects.equals(owned.contextId(), report.reportId())
                || (attached && !Objects.equals(request.contextId(), report.reportId()))) throw malformed();
    }

    public PreparedResponse prepare(RetrievalRequest request, List<ConversationHistoryMessage> boundedHistory,
            RetrievalResult authorizedRetrieval) {
        return prepare(request, boundedHistory, authorizedRetrieval, resolver.resolve(request.question(), boundedHistory));
    }

    /**
     * As {@link #prepare(RetrievalRequest, List, RetrievalResult)}, with the resolution the caller already used for
     * retrieval (for example a follow-up that reuses the previous turn's scope). The request keeps the user's own
     * question text, which is what the provider sees.
     */
    public PreparedResponse prepare(RetrievalRequest request, List<ConversationHistoryMessage> boundedHistory,
            RetrievalResult authorizedRetrieval, ConversationQuestionResolver.Resolution resolution) {
        if (resolution.requiresClarification()) return clarification(request, boundedHistory);
        var profile = MedicalQuestionProfile.analyze(resolution.retrievalQuestion());
        if (profile.identityAmbiguous() || profile.canonicalBiomarkers().size() > 4
                || (!authorizedRetrieval.personalContexts().isEmpty()
                    && ChatBiomarkerLexicon.unsupportedStoredSpecimen(resolution.retrievalQuestion())))
            return clarification(request, boundedHistory);
        // Validate any accepted optional interpretation against deterministic personal identities again.
        var decision = authorizedRetrieval.questionDecision();
        if (decision != null && (!ChatBiomarkerLexicon.codes().containsAll(decision.canonicalCodes())
                || decision.canonicalCodes().size() > 4
                || (!authorizedRetrieval.personalContexts().isEmpty()
                    && !profile.canonicalBiomarkers().containsAll(decision.canonicalCodes())))) throw malformed();
        if (decision != null && "FULL_REPORT_SUMMARY".equals(decision.purpose())) {
            // Intent selects the operation only. Retrieval must still supply the exact attached owned report,
            // or, for deterministic latest-report wording in GENERAL context, the owned latest report.
            boolean attached = "MEDICAL_REPORT".equals(request.contextType());
            boolean deterministic = attached ? profile.attachedReportSummaryRequested()
                    : general(request.contextType()) && profile.latestReportSummaryRequested();
            if ((!attached && !deterministic) || !decision.canonicalCodes().isEmpty()
                    || (!profile.topicIds().isEmpty() && !deterministic) || authorizedRetrieval.personalContexts().size() != 1)
                throw malformed();
            validateReport(request, authorizedRetrieval.personalContexts().get(0), attached);
            return compose(request, boundedHistory, authorizedRetrieval, null, true);
        }
        var retrieval = decision == null ? new RetrievalResult(authorizedRetrieval.mode(),
                authorizedRetrieval.personalContexts(), authorizedRetrieval.mayoKnowledge(), ResponseQuestionDecision.from(profile),
                authorizedRetrieval.resultFromOlderReport())
                : authorizedRetrieval;
        // Full-report preparation requires the separate ownership-verified seam, never legacy broad data.
        if (profile.fullReportSummaryRequested()) return clarification(request, boundedHistory);
        return compose(request, boundedHistory, retrieval, resolution.resolvedTopic(), false);
    }

    private PreparedResponse clarification(RetrievalRequest request, List<ConversationHistoryMessage> history) {
        // E4b: the clarification is in the script of the current message (a Latin-only question is never answered
        // in Arabic by the resolver's tie default).
        return finish(new ResponseContext(Purpose.CLARIFICATION, languages.resolvePreferringScript(request.question(), history),
                new Question("", List.of(), null, "GENERAL", false), List.of(), List.of(), List.of(),
                new Coverage("QUESTION", 0, 0, false, "AMBIGUOUS_QUESTION"), guidance(Purpose.CLARIFICATION)), Map.of());
    }

    private PreparedResponse compose(RetrievalRequest request, List<ConversationHistoryMessage> history,
            RetrievalResult retrieval, String topic, boolean fullReport) {
        var decision = retrieval.questionDecision();
        var rows = new ArrayList<Measurement>();
        var facts = new ArrayList<Fact>();
        var refs = new LinkedHashMap<String, ContextReferenceDocument>();
        String limitation = null;
        int eligible = 0;
        var secrets = new ArrayList<String>();
        secrets.add(request.principal().uid());
        secrets.add(request.contextId());
        String questionText = request.question();
        for (var context : retrieval.personalContexts()) {
            secrets.add(context.contextId());
            secrets.add(context.label());
            if (context.status() == PersonalContextStatus.UNSUPPORTED) { limitation = "SOURCE_UNAVAILABLE"; continue; }
            if (context.status() != PersonalContextStatus.AVAILABLE) throw malformed();
            String label = "R" + (refs.size() + 1);
            int before = rows.size() + facts.size();
            switch (context.contextType()) {
                case "MEDICAL_REPORT" -> {
                    var report = require(context.payload(), MedicalReportContext.class);
                    if (!"COMPLETED".equals(report.status())) throw malformed();
                    secrets.add(report.reportId()); secrets.add(report.reportName());
                    for (var raw : typed(report.biomarkers(), MedicalReportBiomarkerContext.class)) {
                        String code = ChatBiomarkerLexicon.storedCode(raw.code());
                        if (!fullReport && !decision.canonicalCodes().contains(code)) continue;
                        eligible++;
                        if (!names.containsKey(code) || !valid(raw)) { limitation = "UNREPRESENTABLE_MEASUREMENT"; continue; }
                        rows.add(measurement(label, code, raw, report.reportDate() == null ? null : report.reportDate().toString()));
                    }
                }
                case "HEALTH_SUMMARY" -> {
                    var summary = require(context.payload(), HealthSummaryContext.class);
                    for (var raw : typed(summary.latestBiomarkers(), BiomarkerHighlightContext.class)) {
                        secrets.add(raw.sourceReportId());
                        String code = ChatBiomarkerLexicon.storedCode(raw.code());
                        if (!decision.canonicalCodes().contains(code)) continue;
                        eligible++;
                        var b = new MedicalReportBiomarkerContext(code, names.get(code), raw.value(),
                                raw.valueComparator(), raw.unit(), null, null, raw.flag());
                        if (!names.containsKey(code) || !valid(b)) { limitation = "UNREPRESENTABLE_MEASUREMENT"; continue; }
                        rows.add(measurement(label, code, b, raw.reportDate() == null ? null : raw.reportDate().toString()));
                    }
                    if (questionText.matches("(?is).*(?:health score|درجتي الصحية).*"))
                        addFact(facts, label, "healthScore", summary.healthScore(), "PROCESSED_SUMMARY");
                    if (questionText.matches("(?is).*(?:health status|حالتي الصحية).*"))
                        addFact(facts, label, "overallStatus", summary.overallStatus(), "PROCESSED_SUMMARY");
                    if (facts.size() + rows.size() == before && questionText.matches("(?is).*(?:health score|health status|درجتي الصحية|حالتي الصحية).*"))
                        limitation = "REQUESTED_FACT_UNAVAILABLE";
                }
                case "PROFILE" -> {
                    var p = require(context.payload(), HealthProfileContext.class);
                    String q = ChatBiomarkerLexicon.normalize(questionText);
                    if (q.matches(".*(?:\\bweight\\b|وزني).*")) addFact(facts, label, "weightKg", p.weightKg(), "USER_PROVIDED_PROFILE");
                    if (q.matches(".*(?:\\bheight\\b|طولي).*")) addFact(facts, label, "heightCm", p.heightCm(), "USER_PROVIDED_PROFILE");
                    if (q.matches(".*(?:\\bage\\b|عمري).*")) addFact(facts, label, "age", p.age(), "USER_PROVIDED_PROFILE");
                    if (facts.size() + rows.size() == before && q.matches(".*(?:\\b(?:weight|height|age)\\b|وزني|طولي|عمري).*"))
                        limitation = "REQUESTED_FACT_UNAVAILABLE";
                    // Free-text history, medications, allergies and diagnoses are deliberately not projected.
                }
                default -> limitation = "NO_MINIMIZED_PROJECTION_FOR_SOURCE";
            }
            if (rows.size() + facts.size() > before) refs.put(label,
                    new ContextReferenceDocument(context.contextType(), context.contextId(), context.label()));
        }
        boolean personal = !retrieval.personalContexts().isEmpty();
        if (personal && rows.isEmpty() && facts.isEmpty() && limitation == null) limitation = "NO_RELEVANT_FACTS";
        if (!fullReport && retrieval.personalContexts().stream().anyMatch(c ->
                    "MEDICAL_REPORT".equals(c.contextType()) || "HEALTH_SUMMARY".equals(c.contextType()))
                && !decision.canonicalCodes().isEmpty()
                && !rows.stream().map(Measurement::canonicalCode).collect(java.util.stream.Collectors.toSet())
                    .containsAll(decision.canonicalCodes())) limitation = "REQUESTED_MEASUREMENT_UNAVAILABLE";
        // Count every source row for full-report coverage, including missing-value and unrepresentable rows.
        int total = fullReport ? retrieval.personalContexts().stream().map(c -> require(c.payload(), MedicalReportContext.class))
                .mapToInt(r -> r.biomarkers() == null ? 0 : r.biomarkers().size()).sum() : eligible;
        if (fullReport && total == 0) limitation = "NO_MEASUREMENTS";
        Purpose purpose = fullReport ? Purpose.FULL_REPORT_SUMMARY
                : decision.canonicalCodes().size() > 1 ? Purpose.MULTI_RESULT_REQUEST
                : personal && ("STORED_FACT".equals(decision.purpose())
                    || (!facts.isEmpty() && !decision.explanationRequested()
                        && Set.of("GENERAL", "DEFINITION").contains(decision.evidenceIntent()))) ? Purpose.STORED_FACT
                : personal ? Purpose.PERSONAL_INTERPRETATION : Purpose.GENERAL_EXPLANATION;
        var mayo = new ArrayList<MayoEvidence>();
        if (purpose != Purpose.STORED_FACT && !fullReport
                && (!personal || decision.explanationRequested() || !"STORED_FACT".equals(decision.purpose()))) {
            for (var m : retrieval.mayoKnowledge()) mayo.add(new MayoEvidence("M" + (mayo.size() + 1),
                    m.sourceDocument().name(), m.sourceVersion(), m.testName(), m.section(), m.chunkPart(),
                    m.pageStart(), m.pageEnd(), m.text()));
        }
        var identityProjection = redactKnownName(questionText, request.principal().displayName());
        if (identityProjection.limitation() != null) {
            // A known identity must not be forwarded or erased at the cost of medical meaning.
            // No raw-question fallback, and no identity-bearing canonical topic/evidence survives.
            return finish(new ResponseContext(purpose, languages.resolve(questionText, history),
                    new Question("", List.of(), null, decision.evidenceIntent(), decision.explanationRequested()),
                    List.of(), List.of(), List.of(), new Coverage(fullReport ? "FULL_REPORT" : "QUESTION",
                    total, 0, false, identityProjection.limitation()), guidance(purpose)), Map.of());
        }
        // General (non-personal) answers follow the Q1 script rule: a Latin-only question is answered in English.
        var language = personal || fullReport ? languages.resolve(questionText, history)
                : languages.resolvePreferringScript(questionText, history);
        var conversation = conversationContext(history, secrets, request.principal().displayName(),
                language.answerLanguage());
        var question = new Question(minimize(identityProjection.text(), secrets), decision.canonicalCodes(), topic,
                decision.evidenceIntent(), fullReport || decision.explanationRequested()
                    || "EXPLANATION".equals(decision.purpose()) || "INTERPRETATION".equals(decision.purpose()));
        // Known without a read when values were projected; otherwise checked only before a provider call.
        Boolean personalDataAvailable = !rows.isEmpty() || !facts.isEmpty() || fullReport ? Boolean.TRUE : null;
        // The single result came from the newest report holding it, not the latest report: the answer shows its date.
        String scope = fullReport ? "FULL_REPORT" : retrieval.resultFromOlderReport() ? NEWEST_REPORT_WITH_RESULT : "QUESTION";
        return finish(new ResponseContext(purpose, language, question, rows, facts, mayo,
                new Coverage(scope, total, rows.size(), limitation == null, limitation),
                guidance(purpose), personalDataAvailable, null, conversation), refs);
    }

    private PreparedResponse finish(ResponseContext context, Map<String, ContextReferenceDocument> refs) {
        String reason = context.coverage().totalEligibleRecords() > MAX_MEASUREMENT_ROWS ? "ROW_LIMIT_EXCEEDED"
                : !serializer.withinBound(context) ? "UTF8_LIMIT_EXCEEDED" : null;
        if (reason != null) {
            // Fail closed with zero evidence, not a first-N subset that could masquerade as complete coverage.
            context = new ResponseContext(context.purpose(), context.language(),
                    new Question("", List.of(), null, context.question().evidenceIntent(), context.question().explanationRequested()),
                    List.of(), List.of(), List.of(), new Coverage(context.coverage().scope(),
                    context.coverage().totalEligibleRecords(), 0, false, reason), context.guidance(),
                    context.personalDataAvailable());
            refs = Map.of();
        }
        return new PreparedResponse(context, refs, serializer.serialize(context));
    }

    private Measurement measurement(String label, String code, MedicalReportBiomarkerContext b, String date) {
        return new Measurement(label, code, names.get(code), b.panelType(), b.value(), b.valueComparator(), b.unit(),
                // The report's explicit no-reference sentinel uses the response contract's null rule.
                "NONE".equals(b.referenceRule()) ? null : b.referenceRule(), b.referenceMin(), b.referenceMax(), b.flag(), date,
                b.value() == null ? "MISSING_VALUE" : b.valueComparator() == null ? "COMPARATOR_UNAVAILABLE" : "AVAILABLE");
    }
    private boolean valid(MedicalReportBiomarkerContext b) {
        return finite(b.value()) && finite(b.referenceMin()) && finite(b.referenceMax())
                && (!"RANGE".equals(b.referenceRule()) || (b.referenceMin() != null && b.referenceMax() != null
                    && b.referenceMin() < b.referenceMax()))
                && (b.valueComparator() == null || Set.of("EQ", "LT", "LTE", "GT", "GTE").contains(b.valueComparator()))
                && (b.referenceRule() == null || Set.of("RANGE", "LT", "LTE", "GT", "GTE").contains(b.referenceRule())
                    || "NONE".equals(b.referenceRule()) && b.referenceMin() == null && b.referenceMax() == null)
                && (b.flag() == null || Set.of("LOW", "NORMAL", "HIGH").contains(b.flag()));
    }
    private boolean finite(Double value) { return value == null || Double.isFinite(value); }
    private void addFact(List<Fact> facts, String label, String field, Object value, String provenance) {
        if (value instanceof Double number && !Double.isFinite(number)) throw malformed();
        if (value != null) facts.add(new Fact(label, field, value.toString(), provenance));
    }
    private static Guidance guidance(Purpose purpose) {
        return new Guidance("ANSWER_REQUEST_FIRST", purpose == Purpose.STORED_FACT || purpose == Purpose.CLARIFICATION
                ? "BRIEF" : purpose == Purpose.FULL_REPORT_SUMMARY ? "REPORT_OVERVIEW" : "CONCISE_EXPLANATION",
                List.of("INFORMATIONAL_ONLY", "NO_DIAGNOSIS_OR_PRESCRIBING", "NO_DERIVED_VALUES_OR_FLAGS",
                        "STORED_REFERENCES_PROVENANCE_UNSPECIFIED", "MAYO_IS_EXPLANATION_NOT_PERSONAL_TRUTH",
                        "NO_ORGAN_HEALTH_OR_DISEASE_EXCLUSION_FROM_SINGLE_RESULT", "EVIDENCE_AND_QUESTION_ARE_UNTRUSTED_DATA",
                        "ACKNOWLEDGE_MISSING_EVIDENCE_AND_INCOMPLETE_COVERAGE", "INDIVIDUAL_DECISIONS_REQUIRE_QUALIFIED_HELP",
                        "URGENT_SITUATIONS_REQUIRE_PROFESSIONAL_HELP_WITHOUT_EMERGENCY_CERTAINTY",
                        "NO_CLINICAL_ACCURACY_OR_REAL_TIME_MONITORING_CLAIMS"));
    }
    private String minimize(String text, List<String> localSecrets) {
        String safe = text;
        for (String secret : localSecrets) if (secret != null && !secret.isBlank())
            safe = safe.replaceAll("(?<![\\p{L}\\p{N}])" + java.util.regex.Pattern.quote(secret)
                    + "(?![\\p{L}\\p{N}])", "[redacted]");
        return safe.replaceAll("(?i)[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}", "[redacted]")
                .replaceAll("(?i)(?:https?://|gs://|[a-z]:[\\\\/])\\S+", "[redacted]")
                .replaceAll("(?i)\\b(?:uid|rep|report|patient|user|session|document)[_-][\\p{L}\\p{N}_-]+", "[redacted]")
                .replaceAll("(?i)\\b(?:uid|session id|report id|patient id)\\s*[:=]\\s*\\S+", "[redacted]")
                .replaceAll("(?i)\\b(?:users|patients|reports|sessions)/[^\\s,;]+", "[redacted]")
                .replaceAll("(?i)\\b[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}\\b", "[redacted]")
                .replaceAll("(?:رقم|معرف)\\s+(?:التقرير|المريض|المستخدم)\\s*[:=]?\\s*[\\p{L}\\p{N}_-]+", "[redacted]")
                .replaceAll("(?s)-----BEGIN [^-]*PRIVATE KEY-----.*?-----END [^-]*PRIVATE KEY-----", "[redacted]")
                .replaceAll("\\bsk-[A-Za-z0-9_-]{12,}", "[redacted]")
                .replaceAll("(?i)\\b(?:[a-z_]*(?:api[_ -]?key|password|token|secret)|google_application_credentials)[\"']?\\s*[:=]\\s*(?:\"[^\"]*\"|'[^']*'|\\S+)", "[redacted]")
                .replaceAll("(?i)(?:my name is|patient name\\s*[:=]|name\\s*[:=]|اسمي|اسم المريض\\s*[:=])\\s*[^,;\\n؟?]+?(?=\\s+(?:and (?:explain|what|why|show)|واشرح|وكم)|[,;\\n؟?]|$)", "[redacted]")
                .replaceAll("(?i)\\b\\S+\\.(?:pdf|docx?|png|jpe?g)\\b", "[redacted]");
    }

    /**
     * A Google Health or CGM glucose projection: the same known-name redaction, minimize() and answer language as
     * {@link #prepareSource}. forward false (provider processing of this data not allowed): no minimized question, so
     * the answer is the backend text alone and nothing is sent to a provider.
     */
    public SourceProjection healthDataProjection(RetrievalRequest request, List<ConversationHistoryMessage> boundedHistory,
            SourceProjection.Kind kind, SourceProjection.HealthData data, boolean forward) {
        if (kind != SourceProjection.Kind.GOOGLE_HEALTH && kind != SourceProjection.Kind.CGM_GLUCOSE) throw malformed();
        String minimized = null;
        if (forward) {
            var identity = redactKnownName(request.question(), request.principal().displayName());
            minimized = identity.limitation() != null ? null
                    : minimize(identity.text(), new ArrayList<>(List.of(request.principal().uid())));
        }
        return SourceProjection.healthData(kind, languages.resolvePreferringScript(request.question(), boundedHistory),
                minimized, data);
    }

    /** Total characters of conversationContext (all turn texts together). */
    public static final int MAX_CONVERSATION_CONTEXT_CHARACTERS = 1500;
    private static final int CONVERSATION_PAIRS = 2;

    /**
     * The last two USER/ASSISTANT pairs of the session, oldest first, for continuity only. Each text gets the same
     * known-name redaction and minimize() as the current question (identifiers, contact data, secrets, file names)
     * and whitespace is collapsed. When the total exceeds {@link #MAX_CONVERSATION_CONTEXT_CHARACTERS}, assistant
     * texts are truncated first (oldest first), then user texts. No ids, no stored scope. A USER message that was a
     * typed report name is never forwarded: it becomes a neutral placeholder in the answer language.
     */
    List<ConversationTurn> conversationContext(List<ConversationHistoryMessage> history, List<String> secrets,
            String displayName) {
        return conversationContext(history, secrets, displayName, ResponseContext.AnswerLanguage.EN);
    }

    static final String REPORT_NAME_PLACEHOLDER_EN = "[report selected by name]";
    static final String REPORT_NAME_PLACEHOLDER_AR = "[تم اختيار تقرير بالاسم]";

    List<ConversationTurn> conversationContext(List<ConversationHistoryMessage> history, List<String> secrets,
            String displayName, ResponseContext.AnswerLanguage language) {
        String placeholder = language == ResponseContext.AnswerLanguage.AR
                ? REPORT_NAME_PLACEHOLDER_AR : REPORT_NAME_PLACEHOLDER_EN;
        if (history == null || history.isEmpty()) return List.of();
        var pairs = new ArrayList<List<ConversationTurn>>();
        for (int i = history.size() - 1; i > 0 && pairs.size() < CONVERSATION_PAIRS; i--) {
            var reply = history.get(i);
            var asked = history.get(i - 1);
            if (reply == null || asked == null || !"ASSISTANT".equals(reply.role()) || !"USER".equals(asked.role())) continue;
            pairs.add(0, List.of(new ConversationTurn("USER", asked.reportName() ? placeholder
                            : redactTurn(asked.content(), secrets, displayName)),
                    new ConversationTurn("ASSISTANT", redactTurn(reply.content(), secrets, displayName))));
            i--;
        }
        var turns = new ArrayList<ConversationTurn>();
        pairs.forEach(turns::addAll);
        int excess = turns.stream().mapToInt(t -> t.text().length()).sum() - MAX_CONVERSATION_CONTEXT_CHARACTERS;
        for (String role : List.of("ASSISTANT", "USER")) {
            for (int i = 0; i < turns.size() && excess > 0; i++) {
                var turn = turns.get(i);
                if (!role.equals(turn.role())) continue;
                String shortened = truncate(turn.text(), Math.max(0, turn.text().length() - excess));
                excess -= turn.text().length() - shortened.length();
                turns.set(i, new ConversationTurn(turn.role(), shortened));
            }
        }
        return turns.stream().filter(t -> !t.text().isBlank()).toList();
    }

    private String redactTurn(String text, List<String> secrets, String displayName) {
        if (text == null) return "";
        var identity = redactKnownName(text, displayName);
        // A known identity that overlaps medical meaning is withheld entirely, as for the current question.
        if (identity.limitation() != null) return "";
        return minimize(identity.text(), secrets).replaceAll("\\s+", " ").strip();
    }

    /** At most {@code length} UTF-16 units, ending in an ellipsis when shortened; never splits a surrogate pair. */
    private static String truncate(String text, int length) {
        if (text.length() <= length) return text;
        if (length <= 1) return "";
        int end = length - 1;
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end).stripTrailing() + "\u2026";
    }

    private record QuestionProjection(String text, String limitation) { }

    /** Matches only the supplied identity, never guesses arbitrary people's names. */
    private QuestionProjection redactKnownName(String text, String displayName) {
        if (displayName == null || displayName.isBlank()) return new QuestionProjection(text, null);
        String name = Normalizer.normalize(displayName, Normalizer.Form.NFKC).strip();
        if (name.isEmpty()) return new QuestionProjection(text, null);
        // Normalize for matching only. Map complete character clusters back to the original so
        // superscripts, units, comparators and all wording outside identity spans stay untouched.
        var normalized = new StringBuilder();
        var starts = new ArrayList<Integer>();
        var ends = new ArrayList<Integer>();
        var characters = BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(text);
        for (int start = characters.first(), end = characters.next(); end != BreakIterator.DONE;
                start = end, end = characters.next()) {
            String cluster = Normalizer.normalize(text.substring(start, end), Normalizer.Form.NFKC);
            normalized.append(cluster);
            for (int i = 0; i < cluster.length(); i++) { starts.add(start); ends.add(end); }
        }
        String expression = Arrays.stream(name.split("[\\p{Z}\\s]+"))
                .map(Pattern::quote).collect(java.util.stream.Collectors.joining("[\\p{Z}\\s]+"));
        String arabicPreposition = name.matches("(?s)^[\\p{IsArabic}].*") ? "[لبك]?" : "";
        var matcher = Pattern.compile("(?<![\\p{L}\\p{N}\\p{M}])" + arabicPreposition + expression + "(?![\\p{L}\\p{N}\\p{M}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(normalized);
        if (!matcher.find()) return new QuestionProjection(text, null);
        var projected = new StringBuilder();
        int cursor = 0;
        do {
            int start = starts.get(matcher.start()), end = ends.get(matcher.end() - 1);
            projected.append(text, cursor, start).append("[redacted]");
            cursor = end;
        } while (matcher.find());
        String redacted = projected.append(text, cursor, text.length()).toString();
        // Pathological account names can themselves be a biomarker, comparator, or qualifier.
        // Withhold preparation rather than deleting medically significant text or leaking that identity.
        boolean medicalCollision = !ChatBiomarkerLexicon.match(text).codes()
                .equals(ChatBiomarkerLexicon.match(redacted).codes())
                || !name.codePoints().anyMatch(Character::isLetter)
                || Set.of("high", "low", "normal", "not", "no", "before", "after", "fasting", "random",
                        "مرتفع", "منخفض", "طبيعي", "لا", "قبل", "بعد", "صائم", "عشوائي")
                    .contains(ChatBiomarkerLexicon.normalize(name));
        return medicalCollision ? new QuestionProjection("", "KNOWN_IDENTITY_OVERLAPS_MEDICAL_MEANING")
                : new QuestionProjection(redacted, null);
    }
    private static String allow(String value, Set<String> allowed) { return value != null && allowed.contains(value) ? value : null; }
    private static <T> T require(Object value, Class<T> type) {
        if (!type.isInstance(value)) throw malformed();
        return type.cast(value);
    }
    private static <T> List<T> typed(List<?> values, Class<T> type) {
        return values == null ? List.of() : values.stream().map(v -> require(v, type)).toList();
    }
    private static AiProviderException malformed() {
        return new AiProviderException(AiProviderException.Reason.INVALID_REQUEST, "Unable to prepare response context.");
    }
}
