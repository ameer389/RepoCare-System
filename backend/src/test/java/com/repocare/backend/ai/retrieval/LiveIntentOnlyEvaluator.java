package com.repocare.backend.ai.retrieval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.repocare.backend.ai.LiveAnthropicProviderAccess;
import com.repocare.backend.ai.embedding.QueryEmbeddingInputFormatter;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Explicit-opt-in, intent-only manual evaluator. It never constructs retrieval or answer services. */
public final class LiveIntentOnlyEvaluator {

    private static final String LEGACY_OPT_IN = "INTENT_ONLY_8_APPROVED";
    private static final String FINAL_THREE_OPT_IN = "INTENT_FINAL_3_APPROVED";
    private static final String FINAL_THREE_ARGUMENT = "final-3";
    private static final String FINAL_FOLLOWUP_OPT_IN = "INTENT_FINAL_FOLLOWUP_1_APPROVED";
    private static final String FINAL_FOLLOWUP_ARGUMENT = "final-followup-1";
    private static final int LEGACY_MAX_REQUESTS = 8;
    private static final int FINAL_THREE_MAX_REQUESTS = 3;
    private static final int FINAL_FOLLOWUP_MAX_REQUESTS = 1;
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final QueryEmbeddingInputFormatter QUERY_FORMATTER = new QueryEmbeddingInputFormatter();

    private static final List<Case> CASES = List.of(
            new Case("BYPASS_GREETING", "Hello, thanks!", null,
                    false, "NONE", List.of()),
            new Case("BYPASS_SIMPLE_ALT", "What is ALT?", null,
                    false, "MAYO_ONLY", List.of("ALT")),
            new Case("ENGLISH_CBC", "Could you explain mean corpuscular volume on a blood count?", null,
                    true, "MAYO_ONLY", List.of("MCV")),
            new Case("ARABIC_GGT", "ما معنى إنزيم جاما جلوتاميل ترانسفيراز في تحليل الكبد؟", null,
                    true, "MAYO_ONLY", List.of("GGT")),
            new Case("SAUDI_PLATELETS", "وش يعني الصفايح إذا كانت مرتفعة؟", null,
                    true, "MAYO_ONLY", List.of("PLATELETS")),
            new Case("MULTI_LIPIDS", "How do good cholesterol, bad cholesterol, and triacylglycerol differ?", null,
                    true, "MAYO_ONLY", List.of("HDL", "LDL", "TRIGLYCERIDES")),
            new Case("PERSONAL_HYBRID", "Why might my gamma-glutamyl transferase liver enzyme be high?", null,
                    true, "HYBRID", List.of("GGT")),
            new Case("AMBIGUOUS_CREATININE", "What does a high creatinine mean?", null,
                    true, "CLARIFICATION", List.of("CREATININE")),
            new Case("SYNTHETIC_FOLLOW_UP", "What about AST?", "HEALTH_SUMMARY",
                    true, "HYBRID", List.of("AST")),
            new Case("MIXED_SAUDI_PERSONAL", "وش معنى RDW-SD in my CBC?", null,
                    true, "HYBRID", List.of("RDW_SD")));
    private static final List<String> FINAL_THREE_IDS = List.of(
            "AMBIGUOUS_CREATININE", "SYNTHETIC_FOLLOW_UP", "MIXED_SAUDI_PERSONAL");
    private static final List<Case> FINAL_THREE_CASES = CASES.stream()
            .filter(testCase -> FINAL_THREE_IDS.contains(testCase.id())).toList();
    private static final List<Case> FINAL_FOLLOWUP_CASE = CASES.stream()
            .filter(testCase -> "SYNTHETIC_FOLLOW_UP".equals(testCase.id())).toList();

    private LiveIntentOnlyEvaluator() { }

    public static void main(String[] args) throws Exception {
        EvaluationBatch batch = evaluationBatch(args);
        Map<String, String> environment = System.getenv();
        if (!batch.optIn().equals(environment.get("REPOCARE_LIVE_INTENT_CONFIRM"))) {
            throw new IllegalStateException("Live intent evaluation requires explicit " + batch.optIn()
                    + " approval.");
        }
        String apiKey = environment.get("ANTHROPIC_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("ANTHROPIC_API_KEY must be configured in the environment.");
        }
        if (environment.containsKey("GEMINI_API_KEY") || environment.containsKey("FIRESTORE_EMULATOR_HOST")) {
            System.out.println("NOTE: Gemini/Firestore environment values are ignored; no related services are constructed.");
        }

        var live = batch.maximumHttpRequests() == FINAL_FOLLOWUP_MAX_REQUESTS
                ? LiveAnthropicProviderAccess.createOneCallCanary(apiKey)
                : batch.maximumHttpRequests() == FINAL_THREE_MAX_REQUESTS
                        ? LiveAnthropicProviderAccess.createThreeCallEvaluation(apiKey)
                        : LiveAnthropicProviderAccess.create(apiKey);
        var classifier = new SelectiveIntentUnderstandingService(live.provider(), JSON, true);
        HybridRetrievalManager planner = new HybridRetrievalManager(null, null, null,
                QUERY_FORMATTER, new MayoEvidenceSelector(), classifier);

        List<Prepared> prepared = batch.cases().stream().map(value -> prepare(planner, value)).toList();
        long candidates = prepared.stream().filter(Prepared::activate).count();
        if (candidates > batch.maximumHttpRequests()) {
            throw new IllegalStateException("Activation policy would exceed the "
                    + batch.maximumHttpRequests() + "-request safety cap.");
        }
        if (batch.requireExpectedActivation() && candidates != batch.maximumHttpRequests()) {
            throw new IllegalStateException("Expected exactly " + batch.maximumHttpRequests()
                    + " live intent candidates but found " + candidates + ".");
        }

        List<Result> results = new ArrayList<>();
        int invocations = 0;
        for (Prepared preparedCase : prepared) {
            Case testCase = preparedCase.testCase();
            long inputBefore = live.inputTokens();
            long outputBefore = live.outputTokens();
            int requestsBefore = live.httpRequests();
            long started = System.nanoTime();
            SelectiveIntentUnderstandingService.Outcome outcome = classifier.understand(
                    testCase.question(), preparedCase.deterministicProfile(), preparedCase.contextDependency(),
                    preparedCase.deterministicMode());
            long latencyMillis = Duration.ofNanos(System.nanoTime() - started).toMillis();
            if (outcome.attempted()) invocations++;

            Plan plan = finalPlan(outcome, preparedCase.deterministicMode(), preparedCase.contextDependency());
            List<String> finalIdentities = outcome.profile().topicIds().stream().toList();
            List<String> backendIdentities = preparedCase.deterministicProfile().topicIds().stream()
                    .map(MedicalQuestionProfile::canonicalIdentity).toList();
            boolean reconciliationApplied = outcome.accepted()
                    && preparedCase.contextDependency()
                    && outcome.personalRequested()
                    && outcome.mayoRequested()
                    && !outcome.requiresClarification()
                    && finalIdentities.containsAll(backendIdentities);
            boolean agrees = (!batch.requireExpectedActivation()
                    || outcome.attempted() == testCase.expectedActivation())
                    && (!outcome.attempted() || outcome.accepted())
                    && plan.label().equals(testCase.expectedPlan())
                    && finalIdentities.containsAll(testCase.expectedIdentities());
            results.add(new Result(testCase.id(), outcome.attempted(), outcome.accepted(), outcome.rejected(),
                    live.httpRequests() - requestsBefore, classificationState(outcome),
                    executionDisposition(outcome),
                    outcome.diagnostic().proposedIntent(),
                    outcome.accepted() ? outcome.profile().intent().name() : null,
                    outcome.accepted() ? finalIdentities : List.of(),
                    outcome.rejected() ? preparedCase.deterministicProfile().intent().name() : null,
                    outcome.rejected() ? finalIdentities : List.of(),
                    outcome.diagnostic().stage().name(), outcome.diagnostic().reason().name(),
                    outcome.diagnostic().field(), outcome.diagnostic().responseNormalization().name(),
                    preparedCase.contextDependency(), preparedCase.deterministicProfile().materiallyAmbiguous(),
                    backendIdentities, outcome.accepted() ? outcome.personalRequested() : null,
                    outcome.accepted() ? outcome.mayoRequested() : null,
                    outcome.accepted() ? outcome.requiresClarification() : null, reconciliationApplied,
                    plan.label(), plan.sanitizedQuery(),
                    latencyMillis, live.inputTokens() - inputBefore, live.outputTokens() - outputBefore,
                    agrees, disagreement(testCase, outcome, plan, finalIdentities,
                            batch.requireExpectedActivation())));
        }

        if (invocations > batch.maximumHttpRequests()
                || live.httpRequests() > batch.maximumHttpRequests()) {
            throw new IllegalStateException("Live intent request cap exceeded.");
        }
        long disagreements = results.stream().filter(result -> !result.agreesWithExpected()).count();
        EvaluationReport report = new EvaluationReport(batch.id(), batch.maximumHttpRequests(),
                invocations, live.httpRequests(), live.inputTokens(), live.outputTokens(), disagreements, results);
        Path output = Path.of("target", "live-intent-evaluation", batch.reportFileName());
        Files.createDirectories(output.getParent());
        JSON.writeValue(output.toFile(), report);
        System.out.printf(Locale.ROOT,
                "intent-only evaluation complete: cases=%d classifierCalls=%d httpRequests=%d disagreements=%d report=%s%n",
                results.size(), invocations, live.httpRequests(), disagreements, output);
    }

    private static Prepared prepare(HybridRetrievalManager planner, Case testCase) {
        MedicalQuestionProfile profile = MedicalQuestionProfile.analyze(testCase.question());
        DeterministicAssessment assessment = deterministicAssessment(
                planner, testCase.question(), profile, testCase.contextType());
        boolean activate = SelectiveIntentUnderstandingService.shouldActivate(
                testCase.question(), profile, assessment.contextDependency(), assessment.mode());
        return new Prepared(testCase, profile, assessment.mode(), assessment.contextDependency(), activate);
    }

    static int caseCount() { return CASES.size(); }

    static long activationCandidateCount() {
        HybridRetrievalManager planner = new HybridRetrievalManager(null, null, null,
                QUERY_FORMATTER, new MayoEvidenceSelector(), SelectiveIntentUnderstandingService.disabled());
        return CASES.stream().map(value -> prepare(planner, value)).filter(Prepared::activate).count();
    }

    static int finalThreeCaseCount() { return FINAL_THREE_CASES.size(); }

    static List<String> finalThreeCaseIds() {
        return FINAL_THREE_CASES.stream().map(Case::id).toList();
    }

    static long finalThreeActivationCandidateCount() {
        HybridRetrievalManager planner = new HybridRetrievalManager(null, null, null,
                QUERY_FORMATTER, new MayoEvidenceSelector(), SelectiveIntentUnderstandingService.disabled());
        return FINAL_THREE_CASES.stream().map(value -> prepare(planner, value)).filter(Prepared::activate).count();
    }

    static int finalThreeMaximumHttpRequests() { return FINAL_THREE_MAX_REQUESTS; }

    static int finalFollowupCaseCount() { return FINAL_FOLLOWUP_CASE.size(); }

    static List<String> finalFollowupCaseIds() {
        return FINAL_FOLLOWUP_CASE.stream().map(Case::id).toList();
    }

    static String finalFollowupQuestionForTest() { return FINAL_FOLLOWUP_CASE.get(0).question(); }

    static String finalFollowupContextTypeForTest() { return FINAL_FOLLOWUP_CASE.get(0).contextType(); }

    static long finalFollowupActivationCandidateCount() {
        HybridRetrievalManager planner = new HybridRetrievalManager(null, null, null,
                QUERY_FORMATTER, new MayoEvidenceSelector(), SelectiveIntentUnderstandingService.disabled());
        return FINAL_FOLLOWUP_CASE.stream().map(value -> prepare(planner, value))
                .filter(Prepared::activate).count();
    }

    static int finalFollowupMaximumHttpRequests() { return FINAL_FOLLOWUP_MAX_REQUESTS; }

    static String finalFollowupReportFileName() { return "final-followup-one.json"; }

    private static EvaluationBatch evaluationBatch(String[] args) {
        if (args != null && args.length == 1 && FINAL_THREE_ARGUMENT.equals(args[0])) {
            return new EvaluationBatch("FINAL_TARGETED_THREE", FINAL_THREE_OPT_IN,
                    FINAL_THREE_MAX_REQUESTS, FINAL_THREE_CASES, false, "intent-only-report.json");
        }
        if (args != null && args.length == 1 && FINAL_FOLLOWUP_ARGUMENT.equals(args[0])) {
            return new EvaluationBatch("FINAL_FOLLOWUP_ONE", FINAL_FOLLOWUP_OPT_IN,
                    FINAL_FOLLOWUP_MAX_REQUESTS, FINAL_FOLLOWUP_CASE, true, "final-followup-one.json");
        }
        if (args != null && args.length != 0) {
            throw new IllegalArgumentException("Unknown live intent evaluation mode.");
        }
        return new EvaluationBatch("LEGACY_EIGHT", LEGACY_OPT_IN,
                LEGACY_MAX_REQUESTS, CASES, true, "intent-only-report.json");
    }

    private static DeterministicAssessment deterministicAssessment(HybridRetrievalManager planner, String question,
            MedicalQuestionProfile profile, String contextType) {
        try {
            Method planMethod = HybridRetrievalManager.class.getDeclaredMethod(
                    "deterministicPlan", String.class, MedicalQuestionProfile.class, String.class);
            planMethod.setAccessible(true);
            Object plan = planMethod.invoke(planner, question.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip(),
                    profile, contextType);
            Method modeMethod = plan.getClass().getDeclaredMethod("mode");
            modeMethod.setAccessible(true);
            Method dependencyMethod = plan.getClass().getDeclaredMethod("contextDependency");
            dependencyMethod.setAccessible(true);
            return new DeterministicAssessment((RetrievalMode) modeMethod.invoke(plan),
                    (boolean) dependencyMethod.invoke(plan));
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to evaluate the production deterministic plan.", exception);
        }
    }

    static Plan finalPlan(SelectiveIntentUnderstandingService.Outcome outcome,
            RetrievalMode deterministicMode, boolean contextHint) {
        if (outcome.requiresClarification()) return new Plan("CLARIFICATION", null);
        RetrievalMode mode = deterministicMode;
        if (outcome.accepted()) {
            boolean personal = contextHint || outcome.personalRequested();
            mode = personal
                    ? (outcome.mayoRequested() ? RetrievalMode.HYBRID : RetrievalMode.PERSONAL_ONLY)
                    : (outcome.mayoRequested() ? RetrievalMode.MAYO_ONLY : RetrievalMode.NONE);
        }
        String query = mode == RetrievalMode.MAYO_ONLY || mode == RetrievalMode.HYBRID
                ? QUERY_FORMATTER.format(outcome.profile().genericEmbeddingQuery()) : null;
        return new Plan(mode.name(), query);
    }

    private static String disagreement(Case expected, SelectiveIntentUnderstandingService.Outcome outcome,
            Plan plan, List<String> identities, boolean requireExpectedActivation) {
        Map<String, Object> differences = new LinkedHashMap<>();
        if (requireExpectedActivation && outcome.attempted() != expected.expectedActivation()) {
            differences.put("activation", "expected=" + expected.expectedActivation() + ", actual=" + outcome.attempted());
        }
        if (!plan.label().equals(expected.expectedPlan())) {
            differences.put("plan", "expected=" + expected.expectedPlan() + ", actual=" + plan.label());
        }
        if (!identities.containsAll(expected.expectedIdentities())) {
            differences.put("identities", "expected=" + expected.expectedIdentities() + ", actual=" + identities);
        }
        if (outcome.rejected()) differences.put("fallback", "classifier output rejected; clarification required");
        return differences.isEmpty() ? null : differences.toString();
    }

    private static String classificationState(SelectiveIntentUnderstandingService.Outcome outcome) {
        if (!outcome.attempted()) return "DETERMINISTIC_BYPASS";
        if (outcome.accepted()) return "ACCEPTED_INTERPRETATION";
        return switch (outcome.diagnostic().stage()) {
            case PROVIDER_REQUEST, PROVIDER_RESPONSE, CONTENT_EXTRACTION -> "PROVIDER_FAILURE";
            case JSON_PARSE -> "PROVIDER_OUTPUT_REJECTED";
            case SCHEMA_VALIDATION, SEMANTIC_VALIDATION -> "PARSED_CANDIDATE_REJECTED";
            default -> "DETERMINISTIC_FALLBACK";
        };
    }

    private static String executionDisposition(SelectiveIntentUnderstandingService.Outcome outcome) {
        if (!outcome.attempted()) return "DETERMINISTIC_BYPASS";
        return outcome.accepted() ? "ACCEPTED" : "SAFE_FALLBACK";
    }

    private record Case(String id, String question, String contextType, boolean expectedActivation,
            String expectedPlan, List<String> expectedIdentities) { }
    private record Prepared(Case testCase, MedicalQuestionProfile deterministicProfile,
            RetrievalMode deterministicMode, boolean contextDependency, boolean activate) { }
    private record DeterministicAssessment(RetrievalMode mode, boolean contextDependency) { }
    private record EvaluationBatch(String id, String optIn, int maximumHttpRequests,
            List<Case> cases, boolean requireExpectedActivation, String reportFileName) { }
    record Plan(String label, String sanitizedQuery) { }
    private record Result(String id, boolean classifierInvoked, boolean outputAccepted, boolean outputRejected,
            int providerHttpRequests, String classificationState, String executionDisposition, String proposedIntent,
            String validatedIntent, List<String> validatedIdentities,
            String deterministicFallbackIntent, List<String> deterministicFallbackIdentities,
            String validationStage, String safeRejectionReason, String rejectionField, String responseNormalization,
            boolean backendContextDependency, boolean backendMaterialAmbiguity,
            List<String> backendCanonicalIdentities, Boolean effectivePersonalRequested,
            Boolean effectiveMayoRequested, Boolean effectiveClarificationRequired,
            boolean backendReconciliationApplied,
            String retrievalPlan, String sanitizedQuery,
            long latencyMillis, long inputTokens, long outputTokens, boolean agreesWithExpected,
            String disagreement) { }
    private record EvaluationReport(String evaluationMode, int maximumHttpRequests,
            int classifierInvocations, int providerHttpRequests,
            long totalInputTokens, long totalOutputTokens, long disagreements, List<Result> cases) { }
}
