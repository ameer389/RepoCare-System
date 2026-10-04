package com.repocare.backend.ai.embedding;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.MayoR2DiagnosticSupport;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Manual r2 diagnostics. They perform embeddings and vector reads only. */
public final class MayoR2DiagnosticRunner {
    static final String APPROVAL_VARIABLE = "MAYO_R2_DIAGNOSTIC_6_APPROVED";
    static final String APPROVAL_VALUE = "MAYO_R2_DIAGNOSTIC_6_APPROVED";
    static final int RAW_LIMIT = 12;
    static final int SELECTED_LIMIT = 5;
    static final int MAX_EMBEDDING_CALLS = 6;
    static final Path REPORT = Path.of("target", "mayo-r2-diagnostic", "phase9-six-case-report.json");
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    static final List<DiagnosticCase> CASES = List.of(
            new DiagnosticCase("ANC_DEFINITION", "What does absolute neutrophil count (ANC) mean?",
                    Set.of("NEUT_ABS"), "DEFINITION", false, "SOURCE_UNSUPPORTED",
                    "The corpus supplies absolute-count ranges but does not meaningfully define ANC."),
            new DiagnosticCase("RDW_CV_DEFINITION", "What does RDW-CV mean?",
                    Set.of("RDW_CV"), "DEFINITION", false, "SOURCE_UNSUPPORTED",
                    "The corpus discusses RDW and percent units but does not explicitly establish RDW-CV."),
            new DiagnosticCase("MCV_DEFINITION", "What does MCV mean?",
                    Set.of("MCV"), "DEFINITION", false, "SOURCE_SUPPORTED",
                    "The interpretive CBC source defines MCV as average red-cell size."),
            new DiagnosticCase("GGT_DEFINITION", "What does GGT mean?",
                    Set.of("GGT"), "DEFINITION", false, "SOURCE_SUPPORTED",
                    "Dedicated GGT material exists in both Mayo source documents."),
            new DiagnosticCase("FASTING_GLUCOSE_PREPARATION",
                    "Do I need to fast for a fasting glucose test, and what does the result mean?",
                    Set.of("GLUCOSE_FASTING"), "PREPARATION", false, "SOURCE_UNSUPPORTED",
                    "No dedicated fasting-glucose preparation source was found; FGHTP is unrelated Ghrelin evidence."),
            new DiagnosticCase("FASTING_VS_RANDOM_GLUCOSE",
                    "What is the difference between fasting glucose and random glucose?",
                    orderedSet("GLUCOSE_FASTING", "GLUCOSE_RANDOM"), "DEFINITION", true, "SOURCE_PARTIAL",
                    "Random glucose is directly supported; fasting glucose appears only indirectly in GLURA criteria."));

    private MayoR2DiagnosticRunner() { }

    // Fixed validated profiles; audit provenance is independent of retrieval and selector outcomes.
    static final List<DiagnosticCase> FINAL_CASES = List.of(
            verified("HCT", "REFERENCE", "What is the Mayo reference information for hematocrit?",
                    "CBC INTERPRETIVE pp1472-1473: named hematocrit reference subsection; no definition support."),
            verified("LYMPH_ABS", "REFERENCE", "What is the Mayo reference information for absolute lymphocyte count?",
                    "CBC INTERPRETIVE pp1477-1478: lymphocyte reference subsection with absolute-count units."),
            verified("MONO_ABS", "REFERENCE", "What is the Mayo reference information for absolute monocyte count?",
                    "CBC INTERPRETIVE p1478: monocyte reference subsection with absolute-count units."),
            verified("EOS_ABS", "REFERENCE", "What is the Mayo reference information for absolute eosinophil count?",
                    "CBC INTERPRETIVE pp1478-1479: eosinophil reference subsection with absolute-count units."),
            verified("BASO_ABS", "REFERENCE", "What is the Mayo reference information for absolute basophil count?",
                    "CBC INTERPRETIVE pp1479-1480: basophil reference subsection with absolute-count units."),
            verified("TOTAL_PROTEIN", "DEFINITION", "What does total serum protein measure?",
                    "TP INTERPRETIVE pp4635-4637: serum total protein clinical information, not individual fractions."),
            verified("BUN", "DEFINITION", "What does blood urea nitrogen (BUN) in serum measure?",
                    "BUN INTERPRETIVE pp828-829: blood urea nitrogen clinical information; not bare urea or ratios."),
            verified("URIC_ACID", "DEFINITION", "What is serum uric acid?",
                    "URIC INTERPRETIVE pp5600-5602: serum uric acid as a purine-metabolism product."),
            verified("SODIUM", "DEFINITION", "What is serum sodium?",
                    "NAS INTERPRETIVE pp5054-5055: serum sodium clinical information; extracellular cation."),
            verified("POTASSIUM", "DEFINITION", "What is serum potassium?",
                    "KS INTERPRETIVE pp4507-4508: serum potassium clinical information; intracellular cation."),
            verified("CHLORIDE", "DEFINITION", "What is serum chloride?",
                    "CL INTERPRETIVE pp1251-1252: serum chloride clinical information; not sweat, urine or salts."),
            verified("BICARBONATE", "DEFINITION", "What does serum bicarbonate measure?",
                    "HCO3 INTERPRETIVE pp780-782: serum bicarbonate; not blood-gas pressure or calculated subtype."),
            verified("CALCIUM", "DEFINITION", "What does total serum calcium measure?",
                    "CA INTERPRETIVE pp965-966: total serum calcium includes bound and ionized fractions."),
            verified("PHOSPHORUS", "DEFINITION", "What is inorganic phosphorus in serum?",
                    "PHOS INTERPRETIVE pp4373-4374: inorganic serum phosphate is the measured fraction."),
            verified("NON_HDL_C", "INTERPRETATION", "What is the clinical interpretation of non-HDL cholesterol?",
                    "LPSC1 INTERPRETIVE p3397: explicit non-HDL interpretation; not HDL/LDL/VLDL alone or ratios."));

    private static DiagnosticCase verified(String code, String intent, String question, String note) {
        return new DiagnosticCase(code + "_" + intent, question, Set.of(code), intent, false,
                "SOURCE_SUPPORTED", "MAYO_REMAINING_SELECTOR_GAPS_AUDIT.md: " + note);
    }

    enum Mode {
        BASELINE, SELECTOR_RETEST_3, SELECTOR_FINAL_15, RETRIEVAL_FINAL_3, GLUCOSE_FINAL_CLOSURE;

        List<DiagnosticCase> cases() {
            if (this == GLUCOSE_FINAL_CLOSURE) return List.of(CASES.get(5));
            if (this == BASELINE) return CASES;
            if (this == SELECTOR_FINAL_15) return FINAL_CASES;
            if (this == RETRIEVAL_FINAL_3) return List.of(
                    FINAL_CASES.stream().filter(c -> c.id().equals("SODIUM_DEFINITION")).findFirst().orElseThrow(),
                    FINAL_CASES.stream().filter(c -> c.id().equals("NON_HDL_C_INTERPRETATION")).findFirst().orElseThrow(),
                    CASES.stream().filter(c -> c.id().equals("FASTING_VS_RANDOM_GLUCOSE")).findFirst().orElseThrow());
            return List.of("MCV_DEFINITION", "GGT_DEFINITION", "RDW_CV_DEFINITION").stream()
                    .map(id -> CASES.stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow()).toList();
        }

        boolean usesPlanner() { return this == RETRIEVAL_FINAL_3 || this == GLUCOSE_FINAL_CLOSURE; }
        boolean preservesReport() { return usesPlanner() || this == SELECTOR_FINAL_15; }
        int maximumCalls() { return this == GLUCOSE_FINAL_CLOSURE ? 2 : this == RETRIEVAL_FINAL_3 ? 4 : this == SELECTOR_FINAL_15 ? 15 : this == BASELINE ? 6 : 3; }
        String approval() { return this == GLUCOSE_FINAL_CLOSURE ? "MAYO_R2_GLUCOSE_FINAL_CLOSURE_APPROVED"
                : this == RETRIEVAL_FINAL_3 ? "MAYO_R2_RETRIEVAL_FINAL_3_APPROVED"
                : this == SELECTOR_FINAL_15 ? "MAYO_R2_SELECTOR_FINAL_15_APPROVED"
                : this == BASELINE ? APPROVAL_VARIABLE : "MAYO_R2_SELECTOR_RETEST_3_APPROVED"; }
        Path reportPath() { return this == GLUCOSE_FINAL_CLOSURE ? Path.of("target", "mayo-r2-diagnostic", "glucose-final-closure.json")
                : this == BASELINE ? REPORT
                : this == RETRIEVAL_FINAL_3 ? Path.of("target", "mayo-r2-diagnostic", "retrieval-final-three.json")
                : this == SELECTOR_FINAL_15 ? Path.of("target", "mayo-r2-diagnostic", "selector-final-fifteen.json")
                : Path.of("target", "mayo-r2-diagnostic", "selector-retest-three.json"); }
    }

    static Mode mode(String[] args) {
        if (args.length == 0) return Mode.BASELINE;
        if (args.length == 1 && "glucose-final-closure".equals(args[0])) return Mode.GLUCOSE_FINAL_CLOSURE;
        if (args.length == 1 && "selector-retest-3".equals(args[0])) return Mode.SELECTOR_RETEST_3;
        if (args.length == 1 && "selector-final-15".equals(args[0])) return Mode.SELECTOR_FINAL_15;
        if (args.length == 1 && "retrieval-final-3".equals(args[0])) return Mode.RETRIEVAL_FINAL_3;
        throw new IllegalArgumentException("Expected no arguments, selector-retest-3, selector-final-15 retrieval-final-3 or glucose-final-closure.");
    }

    // Explicit embedding-only configuration: no component scan, retrieval manager, or personal service.
    static org.springframework.boot.test.context.runner.ApplicationContextRunner embeddingContext(String key) {
        return new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withPropertyValues("GEMINI_API_KEY=" + key)
                .withBean(org.springframework.web.client.RestClient.Builder.class,
                        org.springframework.web.client.RestClient::builder)
                .withUserConfiguration(GeminiEmbeddingConfiguration.class);
    }

    public static void main(String[] args) throws Exception {
        // Standalone manual process only: transport/framework diagnostics must not expose requests or credentials.
        var logging = (ch.qos.logback.classic.LoggerContext) org.slf4j.LoggerFactory.getILoggerFactory();
        logging.reset();
        logging.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).setLevel(ch.qos.logback.classic.Level.OFF);
        java.util.logging.LogManager.getLogManager().reset();
        java.util.logging.Logger.getLogger("").setLevel(java.util.logging.Level.OFF);
        Mode mode = mode(args);
        Map<String, String> environment = System.getenv();
        preflight(environment, mode);
        if (mode.preservesReport() && Files.exists(mode.reportPath())) {
            throw new IllegalStateException("Report already exists; preserve it before another run.");
        }
        System.out.printf("Maximum calls: Gemini=%d Firestore vector searches=%d; topK=%d; report=%s%n",
                mode.maximumCalls(), mode.maximumCalls(), RAW_LIMIT, mode.reportPath());
        DiagnosticReport report;
        try (Firestore firestore = MayoRetrievalEvaluator.openFirestore()) {
            MayoVectorKnowledgeRepository repository = MayoRetrievalEvaluator.searchOnlyR2Repository(firestore);
            var result = new java.util.concurrent.atomic.AtomicReference<DiagnosticReport>();
            embeddingContext(environment.get("GEMINI_API_KEY")).run(context -> {
                if (context.getStartupFailure() != null) throw new IllegalStateException("Embedding context failed.");
                result.set(run(context.getBean(EmbeddingProvider.class), repository, mode));
            });
            report = result.get();
        }
        if (report == null) throw new IllegalStateException("Diagnostic did not produce a report.");
        Files.createDirectories(mode.reportPath().getParent());
        if (mode.preservesReport()) {
            try (var output = Files.newOutputStream(mode.reportPath(), java.nio.file.StandardOpenOption.CREATE_NEW)) {
                JSON.writeValue(output, report);
            }
        } else JSON.writeValue(mode.reportPath().toFile(), report);
        System.out.printf("cases=%d embeddingCalls=%d report=%s%n",
                report.cases().size(), report.actualGeminiEmbeddingCalls(), mode.reportPath());
    }

    static void preflight(Map<String, String> environment) {
        preflight(environment, Mode.BASELINE);
    }

    static void preflight(Map<String, String> environment, Mode mode) {
        if (!mode.approval().equals(environment.get(mode.approval()))) {
            throw new IllegalStateException("Explicit " + mode.approval() + " approval is required.");
        }
        if (environment.containsKey("FIRESTORE_EMULATOR_HOST")) {
            throw new IllegalStateException("The r2 diagnostic does not run against an emulator.");
        }
        if (environment.getOrDefault("GEMINI_API_KEY", "").isBlank()) {
            throw new IllegalStateException("GEMINI_API_KEY is required.");
        }
        if (mode.cases().size() != (mode == Mode.GLUCOSE_FINAL_CLOSURE ? 1 : mode == Mode.RETRIEVAL_FINAL_3 ? 3 : mode.maximumCalls())) {
            throw new IllegalStateException("The approved batch has an invalid case count.");
        }
        if (mode == Mode.SELECTOR_FINAL_15) validateFinalCases();
        if (mode.usesPlanner() && mode.cases().stream().mapToInt(c ->
                MayoR2DiagnosticSupport.plannedQueries(MayoR2DiagnosticSupport.prepare(c.question(),
                        c.expectedCanonicalIdentities(), c.intent(), c.comparison())).size()).sum() != mode.maximumCalls())
            throw new IllegalStateException("Final retrieval plan exceeds the approved budget.");
    }

    static void validateFinalCases() {
        Set<String> expected = Set.of("HCT", "LYMPH_ABS", "MONO_ABS", "EOS_ABS", "BASO_ABS",
                "TOTAL_PROTEIN", "BUN", "URIC_ACID", "SODIUM", "POTASSIUM", "CHLORIDE",
                "BICARBONATE", "CALCIUM", "PHOSPHORUS", "NON_HDL_C");
        Set<String> actual = new LinkedHashSet<>();
        for (var c : FINAL_CASES) {
            if (c.expectedCanonicalIdentities().size() != 1 || c.comparison()
                    || !c.sourceSupportStatus().equals("SOURCE_SUPPORTED")) throw new IllegalStateException("Invalid final case.");
            String code = c.expectedCanonicalIdentities().iterator().next();
            String intent = Set.of("HCT", "LYMPH_ABS", "MONO_ABS", "EOS_ABS", "BASO_ABS").contains(code)
                    ? "REFERENCE" : code.equals("NON_HDL_C") ? "INTERPRETATION" : "DEFINITION";
            if (!actual.add(code) || !c.intent().equals(intent) || !c.id().equals(code + "_" + intent))
                throw new IllegalStateException("Duplicate or unsupported final case boundary.");
        }
        if (!actual.equals(expected)) throw new IllegalStateException("Final identity set differs from audit.");
    }

    static DiagnosticReport run(EmbeddingProvider provider, MayoVectorKnowledgeRepository repository) {
        return run(provider, repository, Mode.BASELINE);
    }

    static DiagnosticReport run(EmbeddingProvider provider, MayoVectorKnowledgeRepository repository, Mode mode) {
        CountingEmbedding embedding = new CountingEmbedding(provider, mode.maximumCalls());
        CountingSearch searches = new CountingSearch(repository, mode.maximumCalls());
        List<CaseReport> reports = new ArrayList<>();
        for (DiagnosticCase diagnosticCase : mode.cases()) {
            MayoR2DiagnosticSupport.PreparedCase prepared = MayoR2DiagnosticSupport.prepare(
                    diagnosticCase.question(), diagnosticCase.expectedCanonicalIdentities(),
                    diagnosticCase.intent(), diagnosticCase.comparison());
            List<MayoKnowledgeSearchResult> raw;
            List<String> queries;
            if (mode.usesPlanner()) {
                var retrieval = MayoR2DiagnosticSupport.retrieve(prepared, embedding, searches);
                raw = retrieval.candidates();
                queries = retrieval.queries().stream().map(MayoR2DiagnosticSupport.QueryDiagnostic::sanitizedEmbeddingQuery).toList();
            } else {
                EmbeddingResult vector = embedding.embed(prepared.sanitizedEmbeddingQuery());
                raw = searches.findNearest(vector.values(), RAW_LIMIT).stream().limit(RAW_LIMIT).toList();
                queries = List.of(prepared.sanitizedEmbeddingQuery());
            }
            MayoR2DiagnosticSupport.SelectionDiagnostic selection = MayoR2DiagnosticSupport.select(prepared, raw);
            reports.add(caseReport(diagnosticCase, prepared, raw, selection, queries));
        }
        return new DiagnosticReport("mayo-r2-phase9-v1", Instant.now().toString(),
                "mayoKnowledgeChunks_r2", 42_664, mode.maximumCalls(), embedding.calls,
                mode.maximumCalls(), searches.calls,
                "READ_ONLY_VECTOR_SEARCH", false, false, List.copyOf(reports));
    }

    private static CaseReport caseReport(DiagnosticCase diagnosticCase,
            MayoR2DiagnosticSupport.PreparedCase prepared, List<MayoKnowledgeSearchResult> raw,
            MayoR2DiagnosticSupport.SelectionDiagnostic selection, List<String> queries) {
        Map<MayoKnowledgeSearchResult, MayoR2DiagnosticSupport.CandidateDecision> decisions = new LinkedHashMap<>();
        for (var decision : selection.decisions()) decisions.put(decision.candidate(), decision);
        List<CandidateRow> rawRows = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) rawRows.add(row(i + 1, raw.get(i), decisions.get(raw.get(i))));
        List<CandidateRow> selectedRows = new ArrayList<>();
        for (int i = 0; i < selection.selected().size(); i++) {
            MayoKnowledgeSearchResult selected = selection.selected().get(i);
            selectedRows.add(row(i + 1, selected, decisions.get(selected)));
        }
        Set<String> rawCoverage = coverage(selection.decisions());
        Set<String> selectedCoverage = new LinkedHashSet<>();
        for (var decision : selection.decisions()) if (decision.accepted()) {
            selectedCoverage.addAll(decision.matchedCanonicalIdentities());
        }
        String classification = classify(diagnosticCase, rawCoverage, selectedCoverage);
        String multiStatus = diagnosticCase.comparison()
                ? multiStatus(diagnosticCase.expectedCanonicalIdentities(), rawCoverage, selectedCoverage) : null;
        String retrievalOutcome = rawCoverage.isEmpty() ? "EXPECTED_IDENTITY_NOT_RETRIEVED"
                : rawCoverage.containsAll(diagnosticCase.expectedCanonicalIdentities())
                        ? "RAW_COMPLETE" : "RAW_PARTIAL";
        String selectorOutcome = selectedCoverage.isEmpty() ? "NO_EVIDENCE_SELECTED"
                : selectedCoverage.containsAll(diagnosticCase.expectedCanonicalIdentities())
                        ? "SELECTED_COMPLETE" : "SELECTED_PARTIAL";
        String evidenceAdequacy = diagnosticCase.sourceSupportStatus().equals("SOURCE_UNSUPPORTED")
                ? "INADEQUATE_SOURCE_SUPPORT"
                : diagnosticCase.sourceSupportStatus().equals("SOURCE_PARTIAL") ? "PARTIAL_SOURCE_SUPPORT"
                : selectedCoverage.containsAll(diagnosticCase.expectedCanonicalIdentities())
                        ? "ADEQUATE" : "INCOMPLETE";
        boolean outsideBoundary = selection.decisions().stream().anyMatch(d -> d.accepted()
                && d.auditEvidenceReason() != null
                && !Set.of("AUDIT_BOUNDARY_MATCH", "AUDIT_SUPPORTING_CONTEXT").contains(d.auditEvidenceReason()));
        if (outsideBoundary) {
            evidenceAdequacy = "INADEQUATE_SELECTED_BOUNDARY";
            selectorOutcome = "SELECTED_OUTSIDE_AUDITED_BOUNDARY";
            classification = "SELECTED_BUT_INCOMPLETE";
        }
        if (selectedCoverage.isEmpty() && !selection.selected().isEmpty() && !outsideBoundary)
            selectorOutcome = "SELECTED_INSUFFICIENT_FOR_QUESTION";
        if (diagnosticCase.sourceSupportStatus().equals("SOURCE_PARTIAL") && "MULTI_COMPLETE".equals(multiStatus))
            multiStatus = "MULTI_PARTIAL";
        String canonical = diagnosticCase.expectedCanonicalIdentities().size() == 1
                ? diagnosticCase.expectedCanonicalIdentities().iterator().next() : null;
        return new CaseReport(diagnosticCase.id(), diagnosticCase.question(), queries.size() == 1 ? queries.get(0) : null,
                List.copyOf(diagnosticCase.expectedCanonicalIdentities()), diagnosticCase.sourceSupportStatus(),
                diagnosticCase.sourceSupportNote(), List.copyOf(rawCoverage), List.copyOf(selectedCoverage),
                rawRows.stream().limit(RAW_LIMIT).toList(), selectedRows, selection.selected().size(), classification, multiStatus,
                retrievalOutcome, selectorOutcome, evidenceAdequacy, canonical, panel(canonical), diagnosticCase.intent(),
                queries, List.copyOf(rawRows));
    }

    private static String panel(String code) {
        if (code == null) return null;
        if (Set.of("HCT", "LYMPH_ABS", "MONO_ABS", "EOS_ABS", "BASO_ABS").contains(code)) return "CBC";
        if (code.equals("TOTAL_PROTEIN")) return "LFT";
        if (code.equals("NON_HDL_C")) return "LIPID_PROFILE";
        return FINAL_CASES.stream().anyMatch(c -> c.expectedCanonicalIdentities().contains(code)) ? "KFT" : null;
    }

    private static String classify(DiagnosticCase diagnosticCase, Set<String> raw, Set<String> selected) {
        if (diagnosticCase.sourceSupportStatus().equals("SOURCE_UNSUPPORTED")) return "SOURCE_UNSUPPORTED";
        if (diagnosticCase.sourceSupportStatus().equals("SOURCE_PARTIAL")) return "SOURCE_PARTIAL";
        if (raw.isEmpty()) return "INDEXED_BUT_NOT_RETRIEVED";
        if (selected.isEmpty()) return "RETRIEVED_BUT_REJECTED";
        if (!selected.containsAll(diagnosticCase.expectedCanonicalIdentities())) return "SELECTED_BUT_INCOMPLETE";
        return "SUCCESS";
    }

    private static String multiStatus(Set<String> expected, Set<String> raw, Set<String> selected) {
        if (raw.containsAll(expected) && selected.containsAll(expected)) return "MULTI_COMPLETE";
        if (!raw.isEmpty() || !selected.isEmpty()) return "MULTI_PARTIAL";
        return "MULTI_MISSING";
    }

    private static Set<String> coverage(List<MayoR2DiagnosticSupport.CandidateDecision> decisions) {
        Set<String> result = new LinkedHashSet<>();
        for (var decision : decisions) result.addAll(decision.matchedCanonicalIdentities());
        return result;
    }

    private static CandidateRow row(int rank, MayoKnowledgeSearchResult hit,
            MayoR2DiagnosticSupport.CandidateDecision decision) {
        return new CandidateRow(rank, hit.testId(), hit.testName(), hit.sourceDocument().name(), hit.section(),
                hit.panel(), hit.biomarkerCode(), hit.vectorDistance(), decision != null && decision.accepted(),
                decision == null ? "OTHER_SELECTOR_REJECTION" : decision.rejectionReason(),
                decision == null ? List.of() : decision.matchedCanonicalIdentities(),
                decision == null ? null : decision.auditEvidenceReason());
    }

    private static Set<String> orderedSet(String... values) {
        return java.util.Collections.unmodifiableSet(new LinkedHashSet<>(List.of(values)));
    }

    record DiagnosticCase(String id, String question, Set<String> expectedCanonicalIdentities,
            String intent, boolean comparison, String sourceSupportStatus, String sourceSupportNote) { }

    record CandidateRow(int rank, String testId, String testName, String sourceDocument, String section,
            String panel, String biomarkerCode, Double similarityScore, boolean selectorAccepted,
            String selectorReason, List<String> matchedCanonicalIdentities, String auditEvidenceReason) { }

    record CaseReport(String caseId, String question, String sanitizedEmbeddingQuery,
            List<String> expectedCanonicalIdentities, String sourceSupportStatus, String sourceSupportNote,
            List<String> rawIdentityCoverage, List<String> selectedIdentityCoverage,
            List<CandidateRow> rawTop12Candidates, List<CandidateRow> selectedTop5Evidence,
            int finalEvidenceCount, String classification, String multiMeasurementStatus,
            String retrievalOutcome, String selectorOutcome, String evidenceAdequacy,
            String canonicalIdentity, String panel, String supportedQuestionType,
            List<String> sanitizedEmbeddingQueries, List<CandidateRow> rawMergedCandidates) { }

    record DiagnosticReport(String diagnosticVersion, String generatedAt, String collection,
            int completedCorpusChunks, int maximumExpectedGeminiEmbeddingCalls, int actualGeminiEmbeddingCalls,
            int maximumExpectedFirestoreSearches, int actualFirestoreSearches,
            String firestoreAccess, boolean anthropicConstructed, boolean finalAnswerGenerated,
            List<CaseReport> cases) { }

    static final class CountingEmbedding implements EmbeddingProvider {
        private final EmbeddingProvider delegate;
        private final int limit;
        private int calls;
        CountingEmbedding(EmbeddingProvider delegate, int limit) { this.delegate = delegate; this.limit = limit; }
        @Override public EmbeddingResult embed(String preparedText) {
            if (++calls > limit) throw new IllegalStateException("Embedding call budget exceeded.");
            return delegate.embed(preparedText);
        }
    }

    static final class CountingSearch implements MayoVectorKnowledgeRepository {
        private final MayoVectorKnowledgeRepository delegate;
        private final int limit;
        private int calls;
        CountingSearch(MayoVectorKnowledgeRepository delegate, int limit) { this.delegate = delegate; this.limit = limit; }
        @Override public List<MayoKnowledgeSearchResult> findNearest(double[] vector, int topK) {
            if (topK != RAW_LIMIT || ++calls > limit) throw new IllegalStateException("Vector search budget exceeded.");
            return delegate.findNearest(vector, topK);
        }
        @Override public List<StoredChunkIdentity> listStoredChunkIdentities() { throw new IllegalStateException("SEARCH_ONLY"); }
        @Override public java.util.Optional<com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument>
                findByChunkId(String id) { throw new IllegalStateException("SEARCH_ONLY"); }
        @Override public com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument upsert(
                com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument document) {
            throw new IllegalStateException("SEARCH_ONLY");
        }
    }
}
