package com.repocare.backend.ai.embedding;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.HybridRetrievalManager;
import com.repocare.backend.ai.retrieval.MedicalQuestionProfileDiagnostics;
import com.repocare.backend.ai.retrieval.RetrievalMode;
import com.repocare.backend.ai.retrieval.RetrievalRequest;
import com.repocare.backend.ai.retrieval.RetrievalResult;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.mockito.Answers;
import org.mockito.Mockito;

/** Versioned test-classpath benchmark. Offline is the default; live r2 requires an explicit opt-in. */
public final class RagBenchmarkRunner {
    static final String DATASET = "ai/rag-benchmark/v1/benchmark-cases-v1.tsv";
    static final String INVENTORY = "ai/rag-benchmark/v1/canonical-inventory-v1.tsv";
    static final String LIVE_CONFIRMATION = "READ_ONLY_R2_APPROVED";
    static final int MAX_LIVE_QUESTIONS = 12;
    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("synthetic-benchmark-user", null, null, false);
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private RagBenchmarkRunner() { }

    public static void main(String[] args) throws Exception {
        Map<String, String> options = options(args);
        String mode = options.getOrDefault("mode", "offline");
        BenchmarkReport report = switch (mode) {
            case "offline" -> runOffline(loadCases());
            case "live" -> runLive(loadCases(), options, System.getenv());
            default -> throw new IllegalArgumentException("mode must be offline or live");
        };
        Path output = Path.of("target", "rag-benchmark", "v1", mode + "-report.json");
        Files.createDirectories(output.getParent());
        JSON.writeValue(output.toFile(), report);
        System.out.printf(Locale.ROOT,
                "mode=%s total=%d routing=%d/%d evidence=%d/%d unverified=%d report=%s%n",
                mode, report.totalQuestions(), report.routingCorrect(), report.routingEvaluated(),
                report.evidenceCorrect(), report.evidenceEvaluated(), report.unverifiedQuestions(), output);
    }

    static BenchmarkReport runOffline(List<BenchmarkCase> cases) {
        List<CaseResult> results = new ArrayList<>();
        for (BenchmarkCase benchmarkCase : cases) {
            List<MayoKnowledgeSearchResult> raw = fixtures(benchmarkCase.fixture());
            results.add(evaluate(benchmarkCase, raw, false, null));
        }
        return report("OFFLINE", cases, results);
    }

    static BenchmarkReport runLive(List<BenchmarkCase> allCases, Map<String, String> options,
            Map<String, String> environment) throws Exception {
        if (!LIVE_CONFIRMATION.equals(environment.get("REPOCARE_RAG_BENCHMARK_LIVE"))) {
            throw new IllegalStateException("Live benchmark requires explicit read-only r2 approval.");
        }
        if (environment.containsKey("FIRESTORE_EMULATOR_HOST")) {
            throw new IllegalStateException("Live benchmark does not run against an emulator.");
        }
        String key = environment.get("GEMINI_API_KEY");
        if (key == null || key.isBlank()) throw new IllegalStateException("GEMINI_API_KEY is required.");
        int limit = Integer.parseInt(options.getOrDefault("limit", "8"));
        if (limit < 1 || limit > MAX_LIVE_QUESTIONS) {
            throw new IllegalArgumentException("Live limit must be between 1 and " + MAX_LIVE_QUESTIONS + ".");
        }
        String batch = options.getOrDefault("batch", "A");
        List<BenchmarkCase> cases = liveBatch(allCases, batch).stream().limit(limit).toList();
        List<CaseResult> results = new ArrayList<>();
        try (Firestore firestore = MayoRetrievalEvaluator.openFirestore()) {
            MayoVectorKnowledgeRepository repository = MayoRetrievalEvaluator.searchOnlyR2Repository(firestore);
            MayoRetrievalEvaluator.contextRunner(key, repository).run(context -> {
                if (context.getStartupFailure() != null) throw new IllegalStateException("Live context failed.");
                EmbeddingProvider provider = context.getBean(EmbeddingProvider.class);
                for (BenchmarkCase benchmarkCase : cases) {
                    RecordingEmbedding recordingEmbedding = new RecordingEmbedding(provider);
                    RecordingRepository recordingRepository = new RecordingRepository(repository);
                    HybridRetrievalManager manager = new HybridRetrievalManager(
                            MayoRetrievalEvaluator.personalGuard(), recordingEmbedding, recordingRepository);
                    RetrievalResult retrieval = manager.retrieve(request(benchmarkCase));
                    results.add(classify(benchmarkCase, retrieval, recordingRepository.raw,
                            recordingEmbedding.preparedInput.get(), true));
                }
            });
        }
        return report("CONTROLLED_LIVE_R2_" + batch, cases, results);
    }

    private static CaseResult evaluate(BenchmarkCase benchmarkCase, List<MayoKnowledgeSearchResult> raw,
            boolean live, String preparedInput) {
        AtomicReference<String> input = new AtomicReference<>(preparedInput);
        EmbeddingProvider embedding = text -> {
            input.set(text);
            return new EmbeddingResult("offline-synthetic", 1536, new double[1536]);
        };
        MayoVectorKnowledgeRepository repository = Mockito.mock(MayoVectorKnowledgeRepository.class);
        Mockito.when(repository.findNearest(Mockito.any(double[].class), Mockito.anyInt())).thenReturn(raw);
        HybridRetrievalManager manager = new HybridRetrievalManager(personalFixture(), embedding, repository);
        try {
            RetrievalResult retrieval = manager.retrieve(request(benchmarkCase));
            return classify(benchmarkCase, retrieval, raw, input.get(), live);
        } catch (com.repocare.backend.ai.retrieval.IntentClarificationRequiredException clarification) {
            // Keep the locked gold unchanged: clarification is an observed outcome, not fabricated source support.
            return new CaseResult(benchmarkCase.questionId(), benchmarkCase.panel(), benchmarkCase.biomarkerCode(),
                    benchmarkCase.question(), benchmarkCase.language(), benchmarkCase.intent(), benchmarkCase.isHoldout(),
                    benchmarkCase.expectedRetrievalMode(), "CLARIFICATION", false,
                    MedicalQuestionProfileDiagnostics.describe(benchmarkCase.question(), RetrievalMode.NONE,
                            !benchmarkCase.contextType().isBlank()), null, List.of(), List.of(), false, true,
                    "ROUTING_FAILURE", benchmarkCase.goldVerificationStatus(), live);
        }
    }

    private static RetrievalRequest request(BenchmarkCase benchmarkCase) {
        String context = blankToNull(benchmarkCase.contextType());
        return new RetrievalRequest(PRINCIPAL, benchmarkCase.question(), context,
                context == null ? null : "synthetic-owned-context");
    }

    private static CaseResult classify(BenchmarkCase c, RetrievalResult result,
            List<MayoKnowledgeSearchResult> raw, String preparedInput, boolean live) {
        RetrievalMode expectedMode = RetrievalMode.valueOf(c.expectedRetrievalMode());
        boolean routingCorrect = result.mode() == expectedMode;
        Set<String> expectedIds = values(c.expectedSelectedTestIds());
        Set<String> selectedIds = result.mayoKnowledge().stream()
                .map(MayoKnowledgeSearchResult::testId).collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> rawIds = raw.stream().map(MayoKnowledgeSearchResult::testId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        boolean hasFixture = !c.fixture().isBlank();
        boolean evidenceEvaluated = hasFixture && routingCorrect;
        boolean evidenceCorrect = !evidenceEvaluated || (expectedIds.isEmpty()
                ? selectedIds.isEmpty() : selectedIds.containsAll(expectedIds)
                        && selectedIds.stream().allMatch(expectedIds::contains));
        String classification;
        if (!routingCorrect) classification = "ROUTING_FAILURE";
        else if (!hasFixture) classification = "OFFLINE_ROUTING_ONLY";
        else if (!expectedIds.isEmpty() && !rawIds.containsAll(expectedIds)) classification = "CANDIDATE_RETRIEVAL_FAILURE";
        else if (!evidenceCorrect) classification = "EVIDENCE_SELECTION_FAILURE";
        else if (expectedIds.isEmpty()) classification = "EXPECTED_SAFE_ABSTENTION";
        else classification = "PASS";
        return new CaseResult(c.questionId(), c.panel(), c.biomarkerCode(), c.question(), c.language(), c.intent(),
                c.isHoldout(), c.expectedRetrievalMode(), result.mode().name(), routingCorrect,
                MedicalQuestionProfileDiagnostics.describe(c.question(), result.mode(), !c.contextType().isBlank()),
                preparedInput,
                raw.stream().map(RagBenchmarkRunner::diagnosticRow).toList(),
                result.mayoKnowledge().stream().map(RagBenchmarkRunner::diagnosticRow).toList(),
                evidenceEvaluated, evidenceCorrect, classification, c.goldVerificationStatus(), live);
    }

    private static BenchmarkReport report(String mode, List<BenchmarkCase> cases, List<CaseResult> results) {
        int routingCorrect = (int) results.stream().filter(CaseResult::routingCorrect).count();
        int evidenceEvaluated = (int) results.stream().filter(CaseResult::evidenceEvaluated).count();
        int evidenceCorrect = (int) results.stream().filter(r -> r.evidenceEvaluated() && r.evidenceCorrect()).count();
        int fixtureCases = (int) cases.stream().filter(c -> !c.fixture().isBlank()).count();
        int unverified = (int) cases.stream().filter(c -> !Set.of("VERIFIED", "SYNTHETIC", "NOT_APPLICABLE")
                .contains(c.goldVerificationStatus())).count();
        Map<String, MetricSlice> byPanel = slices(cases, results, BenchmarkCase::panel);
        Map<String, MetricSlice> byLanguage = slices(cases, results, BenchmarkCase::language);
        Map<String, MetricSlice> byIntent = slices(cases, results, BenchmarkCase::intent);
        Map<String, MetricSlice> bySource = slices(cases, results, BenchmarkCase::expectedSourceDocuments);
        int wrongSelected = (int) results.stream().filter(r -> r.evidenceEvaluated() && !r.evidenceCorrect()
                && !r.selectedCandidates().isEmpty()).count();
        List<Integer> positiveIndexes = new ArrayList<>();
        for (int i = 0; i < cases.size(); i++) if (results.get(i).evidenceEvaluated()
                && !values(cases.get(i).expectedSelectedTestIds()).isEmpty()) positiveIndexes.add(i);
        int hitNumerator = 0;
        double reciprocalRankSum = 0;
        double precisionSum = 0;
        double recallSum = 0;
        int zeroResults = 0;
        for (int index : positiveIndexes) {
            Set<String> expected = values(cases.get(index).expectedSelectedTestIds());
            List<String> selected = results.get(index).selectedCandidates().stream()
                    .map(row -> (String) row.get("testId")).toList();
            int first = -1;
            int relevant = 0;
            for (int i = 0; i < Math.min(5, selected.size()); i++) if (expected.contains(selected.get(i))) {
                relevant++;
                if (first < 0) first = i + 1;
            }
            if (first > 0) { hitNumerator++; reciprocalRankSum += 1.0 / first; }
            if (selected.isEmpty()) zeroResults++;
            precisionSum += selected.isEmpty() ? 0 : (double) relevant / Math.min(5, selected.size());
            recallSum += (double) selected.stream().filter(expected::contains).distinct().count() / expected.size();
        }
        int abstentionDenominator = 0;
        int abstentionNumerator = 0;
        for (int i = 0; i < cases.size(); i++) if (results.get(i).evidenceEvaluated()
                && values(cases.get(i).expectedSelectedTestIds()).isEmpty()) {
            abstentionDenominator++;
            if (results.get(i).selectedCandidates().isEmpty()) abstentionNumerator++;
        }
        Map<String, SourceCoverage> sourceCoverage = loadInventory().stream().collect(Collectors.groupingBy(
                InventoryRow::panel, LinkedHashMap::new, Collectors.collectingAndThen(Collectors.toList(), rows ->
                        new SourceCoverage(rows.size(), countStatus(rows, true, "SOURCE_SUPPORTED"),
                                countStatus(rows, true, "SOURCE_AMBIGUOUS"), countStatus(rows, true, "SOURCE_NOT_FOUND"),
                                countStatus(rows, false, "SOURCE_SUPPORTED"), countStatus(rows, false, "SOURCE_AMBIGUOUS"),
                                countStatus(rows, false, "SOURCE_NOT_FOUND")))));
        Map<String, List<Integer>> paraphraseGroups = new LinkedHashMap<>();
        for (int i = 0; i < cases.size(); i++) {
            BenchmarkCase c = cases.get(i);
            if (c.biomarkerCode().isBlank()) continue;
            paraphraseGroups.computeIfAbsent(c.biomarkerCode() + "|" + c.intent() + "|" + c.expectedRetrievalMode(),
                    ignored -> new ArrayList<>()).add(i);
        }
        List<List<Integer>> repeatedGroups = paraphraseGroups.values().stream().filter(group -> group.size() > 1).toList();
        int consistentGroups = (int) repeatedGroups.stream().filter(group -> group.stream()
                .allMatch(index -> results.get(index).routingCorrect())).count();
        return new BenchmarkReport("1.0.0", mode, Instant.now().toString(), cases.size(), cases.size(), unverified,
                cases.size(), routingCorrect, fixtureCases, evidenceEvaluated, evidenceCorrect, wrongSelected,
                rate(hitNumerator, positiveIndexes.size()), rate(reciprocalRankSum, positiveIndexes.size()),
                rate(precisionSum, positiveIndexes.size()), rate(recallSum, positiveIndexes.size()),
                rate(zeroResults, positiveIndexes.size()), rate(abstentionNumerator, abstentionDenominator),
                rate(consistentGroups, repeatedGroups.size()), sourceCoverage, byPanel, byLanguage, byIntent,
                bySource, results);
    }

    private static int countStatus(List<InventoryRow> rows, boolean standard, String status) {
        return (int) rows.stream().filter(row -> status.equals(standard ? row.standardStatus() : row.interpretiveStatus())).count();
    }

    private static RateMetric rate(double numerator, int denominator) {
        return new RateMetric(numerator, denominator, denominator == 0 ? null : numerator / denominator);
    }

    private static Map<String, MetricSlice> slices(List<BenchmarkCase> cases, List<CaseResult> results,
            java.util.function.Function<BenchmarkCase, String> classifier) {
        Map<String, MetricSlice> slices = new LinkedHashMap<>();
        for (int i = 0; i < cases.size(); i++) {
            String key = classifier.apply(cases.get(i));
            if (key == null || key.isBlank()) key = "UNSCOPED";
            MetricSlice prior = slices.getOrDefault(key, new MetricSlice(0, 0, 0, 0));
            CaseResult result = results.get(i);
            slices.put(key, new MetricSlice(prior.total() + 1,
                    prior.routingCorrect() + (result.routingCorrect() ? 1 : 0),
                    prior.evidenceEvaluated() + (result.evidenceEvaluated() ? 1 : 0),
                    prior.evidenceCorrect() + (result.evidenceEvaluated() && result.evidenceCorrect() ? 1 : 0)));
        }
        return Map.copyOf(slices);
    }

    private static Map<String, Object> diagnosticRow(MayoKnowledgeSearchResult hit) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("chunkId", hit.chunkId());
        row.put("sourceDocument", hit.sourceDocument().name());
        row.put("testId", hit.testId());
        row.put("testName", hit.testName());
        row.put("section", hit.section());
        row.put("pageStart", hit.pageStart());
        row.put("pageEnd", hit.pageEnd());
        row.put("textPreview", hit.text().substring(0, Math.min(240, hit.text().length())));
        return Map.copyOf(row);
    }

    static List<BenchmarkCase> loadCases() { return load(DATASET, BenchmarkCase::from); }
    static List<InventoryRow> loadInventory() { return load(INVENTORY, InventoryRow::from); }

    private static <T> List<T> load(String resource, java.util.function.Function<String[], T> mapper) {
        InputStream stream = RagBenchmarkRunner.class.getClassLoader().getResourceAsStream(resource);
        if (stream == null) throw new IllegalStateException("Missing benchmark resource: " + resource);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            List<String> lines = reader.lines().filter(line -> !line.isBlank()).toList();
            if (lines.size() < 2) throw new IllegalStateException("Empty benchmark resource: " + resource);
            int columns = lines.get(0).split("\\t", -1).length;
            List<T> result = new ArrayList<>();
            for (int i = 1; i < lines.size(); i++) {
                String[] values = lines.get(i).split("\\t", -1);
                if (values.length < columns) values = Arrays.copyOf(values, columns);
                for (int column = 0; column < values.length; column++) if (values[column] == null) values[column] = "";
                if (values.length != columns) throw new IllegalStateException(
                        resource + " line " + (i + 1) + " has " + values.length + " columns; expected " + columns);
                result.add(mapper.apply(values));
            }
            return List.copyOf(result);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read benchmark resource: " + resource, exception);
        }
    }

    private static List<BenchmarkCase> liveBatch(List<BenchmarkCase> cases, String batch) {
        return cases.stream().filter(c -> c.expectedRetrievalMode().equals("MAYO_ONLY"))
                .filter(c -> switch (batch) {
                    case "A" -> c.questionId().startsWith("DEV-") && Set.of("ALT", "MCV", "CREATININE", "LDL_C", "HBA1C")
                            .contains(c.biomarkerCode());
                    case "B" -> c.questionId().startsWith("REG-");
                    case "C" -> c.expectedSourceDocuments().contains("STANDARD")
                            || c.expectedSourceDocuments().contains("INTERPRETIVE");
                    case "D" -> c.isHoldout() && !c.language().equals("EN");
                    case "E" -> c.goldVerificationStatus().equals("AMBIGUOUS");
                    default -> false;
                }).toList();
    }

    private static Map<String, String> options(String[] args) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String argument : args) {
            if (!argument.startsWith("--") || !argument.contains("=")) {
                throw new IllegalArgumentException("Arguments must use --name=value.");
            }
            String[] pair = argument.substring(2).split("=", 2);
            result.put(pair[0], pair[1]);
        }
        return Map.copyOf(result);
    }

    private static PersonalContextRetrievalService personalFixture() {
        return Mockito.mock(PersonalContextRetrievalService.class, invocation -> {
            if (invocation.getMethod().getName().startsWith("retrieve")) {
                return RetrievedPersonalContext.unsupported("MEDICAL_REPORT", "synthetic-owned-context",
                        "Synthetic benchmark context", "Synthetic context intentionally contains no patient data.");
            }
            return Answers.RETURNS_DEFAULTS.answer(invocation);
        });
    }

    static List<MayoKnowledgeSearchResult> fixtures(String fixture) {
        return switch (fixture) {
            case "" -> List.of();
            case "ALT_DIRECT" -> List.of(hit("alt-clinical", "ALT", "Alanine Aminotransferase (ALT), Serum",
                    "CLINICAL_INFORMATION", "Alanine aminotransferase ALT clinical information."),
                    hit("ast", "AST", "Aspartate Aminotransferase, Serum", "CLINICAL_INFORMATION", "AST information."));
            case "ALT_SPECIMEN" -> List.of(hit("alt-specimen", "ALT", "Alanine Aminotransferase (ALT), Serum",
                    "SPECIMEN_REQUIREMENTS", "Specimen requirements: serum."));
            case "ALT_HANDLING_ONLY" -> List.of(hit("alt-handling", "ALT", "Alanine Aminotransferase (ALT), Serum",
                    "COLLECTION_INSTRUCTIONS", "Centrifuge and aliquot serum into a plastic vial."));
            case "FGHTP_ONLY" -> List.of(hit("fghtp", "FGHTP", "Ghrelin Total (Plasma)",
                    "PATIENT_PREPARATION", "Patient preparation: fasting is required; glucose is mentioned incidentally."));
            case "FASTING_GLUCOSE_DIRECT" -> List.of(hit("fglu", "FGLU", "Fasting Blood Glucose",
                    "PATIENT_PREPARATION", "Patient preparation: fasting for 8 hours is required for fasting glucose."));
            case "CREATININE_MIXED" -> List.of(
                    hit("serum", "CRTS1", "Creatinine with eGFR, Serum", "INTERPRETATION", "Serum creatinine interpretation."),
                    hit("urine", "CARU", "Creatinine, Random, Urine", "INTERPRETATION", "Urine creatinine interpretation."),
                    hit("clearance", "CRDPS", "Creatinine Clearance", "INTERPRETATION", "Creatinine clearance information."));
            case "SERUM_CREATININE" -> List.of(
                    hit("clearance", "CRDPS", "Creatinine Clearance", "REFERENCE_VALUES", "Creatinine clearance values."),
                    hit("serum-interpretation", "CRTS1", "Creatinine with eGFR, Serum", "INTERPRETATION",
                            "Interpretation of elevated serum creatinine."),
                    hit("serum-reference", "CRTS1", "Creatinine with eGFR, Serum", "REFERENCE_VALUES",
                            "Serum creatinine reference values."),
                    hit("urine", "CARU", "Creatinine, Random, Urine", "REFERENCE_VALUES", "Urine creatinine values."));
            case "ANC_VS_PERCENT" -> List.of(
                    hit("percent", "NEUTP", "Neutrophils, Percent", "CLINICAL_INFORMATION", "Neutrophils reported as a percentage."),
                    hit("absolute", "CBC", "Complete Blood Count (CBC)", "CLINICAL_INFORMATION", "The absolute neutrophil count reports absolute neutrophils."));
            case "RDW_GENERIC" -> List.of(hit("cbc-generic", "CBC", "Complete Blood Count (CBC)",
                    "CLINICAL_INFORMATION", "A CBC includes red blood cells, white blood cells, and platelets."));
            case "LDL_HDL" -> List.of(
                    hit("tg", "TG", "Triglycerides", "CLINICAL_INFORMATION", "Triglycerides are a lipid measurement."),
                    hit("ldl", "LDL", "Low-Density Lipoprotein (LDL) Cholesterol", "CLINICAL_INFORMATION", "LDL cholesterol information."),
                    hit("hdl", "HDL", "High-Density Lipoprotein (HDL) Cholesterol", "CLINICAL_INFORMATION", "HDL cholesterol information."));
            case "LDL_ONLY" -> List.of(hit("ldl", "LDL", "Low-Density Lipoprotein (LDL) Cholesterol",
                    "INTERPRETATION", "Interpretation of high LDL cholesterol."));
            case "GLUCOSE_COMPARISON" -> List.of(hit("glura", "GLURA", "Glucose, Random, Serum",
                    "CLINICAL_INFORMATION", "Fasting glucose and random glucose are different measurements."));
            case "DIRECT_BILI" -> List.of(
                    hit("total", "BILIT", "Bilirubin, Total, Serum", "CLINICAL_INFORMATION", "Total bilirubin information."),
                    hit("direct", "BILID", "Direct Bilirubin, Serum", "CLINICAL_INFORMATION", "Direct bilirubin information."));
            default -> throw new IllegalArgumentException("Unknown fixture: " + fixture);
        };
    }

    private static MayoKnowledgeSearchResult hit(String chunk, String testId, String testName, String section, String text) {
        return new MayoKnowledgeSearchResult(chunk, "MAYO_CLINIC_LABORATORIES", MayoSourceDocument.INTERPRETIVE,
                "synthetic-offline-v1", testId, testName, section, 1, 1, 1, null, null, text, "synthetic", null);
    }

    private static Set<String> values(String input) {
        if (input == null || input.isBlank()) return Set.of();
        return Arrays.stream(input.split("\\|" )).filter(value -> !value.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String blankToNull(String value) { return value == null || value.isBlank() ? null : value; }

    record BenchmarkCase(String questionId, String panel, String biomarkerCode, String question, String language,
            String phrasingCategory, String intent, String expectedRetrievalMode, String expectedMeasurementIdentity,
            String expectedSpecimen, String expectedSourceDocuments, String expectedTestIds, String expectedSections,
            String expectedEvidenceReferences, String expectedBehavior, String sourceSupportStatus,
            String goldVerificationStatus, boolean isHoldout, String fixture, String expectedSelectedTestIds,
            String contextType) {
        static BenchmarkCase from(String[] v) {
            return new BenchmarkCase(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10],
                    v[11], v[12], v[13], v[14], v[15], v[16], Boolean.parseBoolean(v[17]), v[18], v[19], v[20]);
        }
    }

    record InventoryRow(String code, String panel, String displayName, String acceptedAliases,
            String standardStatus, String interpretiveStatus, String expectedTestIds, String standardSections,
            String interpretiveSections, String sourcePages, String supportedQuestionTypes,
            String measurementDistinctions, String evidenceNote) {
        static InventoryRow from(String[] v) {
            return new InventoryRow(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], v[12]);
        }
    }

    record CaseResult(String questionId, String panel, String biomarkerCode, String question, String language,
            String intent, boolean holdout, String expectedMode, String actualMode, boolean routingCorrect,
            Map<String, Object> questionProfile, String sanitizedEmbeddingInput,
            List<Map<String, Object>> rawCandidates, List<Map<String, Object>> selectedCandidates,
            boolean evidenceEvaluated, boolean evidenceCorrect, String classification,
            String goldVerificationStatus, boolean live) { }

    record MetricSlice(int total, int routingCorrect, int evidenceEvaluated, int evidenceCorrect) { }

    record RateMetric(double numerator, int denominator, Double value) { }

    record SourceCoverage(int biomarkers, int standardSupported, int standardAmbiguous, int standardNotFound,
            int interpretiveSupported, int interpretiveAmbiguous, int interpretiveNotFound) { }

    record BenchmarkReport(String benchmarkVersion, String mode, String generatedAt, int totalQuestions,
            int routingEvaluated, int unverifiedQuestions, int routingDenominator, int routingCorrect,
            int candidateFixtureCases, int evidenceEvaluated, int evidenceCorrect, int wrongTestSelections,
            RateMetric hitAt5, RateMetric meanReciprocalRank, RateMetric precisionAt5, RateMetric recallAtK,
            RateMetric supportedQuestionZeroResultRate, RateMetric appropriateAbstentionRate,
            RateMetric paraphraseConsistency,
            Map<String, SourceCoverage> sourceCoverage, Map<String, MetricSlice> byPanel,
            Map<String, MetricSlice> byLanguage, Map<String, MetricSlice> byIntent,
            Map<String, MetricSlice> byExpectedSourceDocuments, List<CaseResult> cases) { }

    private static final class RecordingEmbedding implements EmbeddingProvider {
        private final EmbeddingProvider delegate;
        private final AtomicReference<String> preparedInput = new AtomicReference<>();
        private RecordingEmbedding(EmbeddingProvider delegate) { this.delegate = delegate; }
        @Override public EmbeddingResult embed(String preparedText) {
            preparedInput.set(preparedText);
            return delegate.embed(preparedText);
        }
    }

    private static final class RecordingRepository implements MayoVectorKnowledgeRepository {
        private final MayoVectorKnowledgeRepository delegate;
        private List<MayoKnowledgeSearchResult> raw = List.of();
        private RecordingRepository(MayoVectorKnowledgeRepository delegate) { this.delegate = delegate; }
        @Override public List<MayoKnowledgeSearchResult> findNearest(double[] vector, int topK) {
            raw = List.copyOf(delegate.findNearest(vector, topK));
            return raw;
        }
        @Override public List<StoredChunkIdentity> listStoredChunkIdentities() { throw new UnsupportedOperationException(); }
        @Override public java.util.Optional<com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument>
                findByChunkId(String id) { throw new UnsupportedOperationException(); }
        @Override public com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument upsert(
                com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument document) {
            throw new UnsupportedOperationException();
        }
    }
}
