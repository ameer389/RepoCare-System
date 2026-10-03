package com.repocare.backend.ai.embedding;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import com.fasterxml.jackson.core.json.JsonWriteFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.knowledge.mayo.persistence.FirestoreMayoVectorKnowledgeRepository;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeChunkDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.HybridRetrievalManager;
import com.repocare.backend.ai.retrieval.RetrievalManager;
import com.repocare.backend.ai.retrieval.RetrievalMode;
import com.repocare.backend.ai.retrieval.RetrievalRequest;
import com.repocare.backend.ai.retrieval.RetrievalResult;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.mockito.Answers;
import org.mockito.Mockito;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

/** Manual, test-classpath-only evaluator. Never run automatically or with personal questions. */
public final class MayoRetrievalEvaluator {
    private static final String PROJECT = "repocare-dev";
    private static final String DATABASE = "(default)";
    private static final int PREVIEW_CODE_POINTS = 400;
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(JsonWriteFeature.ESCAPE_NON_ASCII).build();

    private MayoRetrievalEvaluator() { }

    public static void main(String[] args) {
        // This dedicated process emits only our projection, never framework/transport diagnostics.
        LoggerContext logging = (LoggerContext) LoggerFactory.getILoggerFactory();
        logging.reset();
        logging.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).setLevel(Level.OFF);
        java.util.logging.LogManager.getLogManager().reset();
        java.util.logging.Logger.getLogger("").setLevel(java.util.logging.Level.OFF);
        if (args.length != 0) {
            System.out.println("{\"error\":\"STDIN_ONLY\",\"retrievalMode\":null}");
            System.exit(1);
            return;
        }
        System.exit(run(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)),
                System.out, System.getenv(), MayoRetrievalEvaluator::openFirestore));
    }

    // Factory injection lets automated tests prove preflight/cleanup without loading ADC.
    static int run(BufferedReader input, PrintStream output, Map<String, String> environment,
            Callable<Firestore> cloudFactory) {
        String stage = "INPUT_FAILURE";
        try {
            output.println("Enter one synthetic evaluation question:");
            String question = input.readLine();
            if (question == null || question.isBlank()) throw new Failure("EMPTY_INPUT");
            String key = environment.get("GEMINI_API_KEY");
            if (key == null || key.isBlank()) throw new Failure("CONFIGURATION_FAILURE");
            if (environment.containsKey("FIRESTORE_EMULATOR_HOST")) throw new Failure("EMULATOR_BLOCKED");
            stage = "CONFIGURATION_FAILURE";
            String projection;
            try (Firestore firestore = cloudFactory.call()) {
                verifyTarget(firestore.getOptions());
                MayoVectorKnowledgeRepository repository = searchOnlyR2Repository(firestore);
                AtomicReference<String> result = new AtomicReference<>();
                stage = "RETRIEVAL_FAILURE";
                contextRunner(key, repository).run(context -> {
                    if (context.getStartupFailure() != null) throw new Failure("CONFIGURATION_FAILURE");
                    RetrievalManager manager = context.getBean(RetrievalManager.class);
                    RetrievalRequest request = new RetrievalRequest(new AuthenticatedFirebasePrincipal(
                            "local-mayo-evaluation", null, null, false), question, null, null);
                    result.set(project(question, manager.retrieve(request)));
                });
                projection = result.get();
                if (projection == null) throw new Failure("INVALID_RESULT");
                stage = "CLEANUP_FAILURE";
            }
            output.println(projection);
            return 0;
        } catch (Exception exception) {
            // Only fixed categories escape; messages, causes and suppressed exceptions never do.
            output.println("{\"error\":\"" + category(exception, stage) + "\",\"retrievalMode\":null}");
            return 1;
        }
    }

    static Firestore openFirestore() throws Exception {
        GoogleCredentials credentials = GoogleCredentials.getApplicationDefault();
        FirestoreOptions options = FirestoreOptions.newBuilder().setCredentials(credentials)
                .setProjectId(PROJECT).setDatabaseId(DATABASE).build();
        verifyTarget(options);
        return options.getService();
    }

    private static void verifyTarget(FirestoreOptions options) {
        if (!PROJECT.equals(options.getProjectId()) || !DATABASE.equals(options.getDatabaseId())) {
            throw new Failure("TARGET_MISMATCH");
        }
        if (options.getEmulatorHost() != null) throw new Failure("EMULATOR_BLOCKED");
    }

    static ApplicationContextRunner contextRunner(String key, MayoVectorKnowledgeRepository repository) {
        return new ApplicationContextRunner()
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("mayo-eval"))
                .withPropertyValues("GEMINI_API_KEY=" + key)
                .withBean(RestClient.Builder.class, RestClient::builder)
                .withBean(PersonalContextRetrievalService.class, MayoRetrievalEvaluator::personalGuard)
                .withBean(MayoVectorKnowledgeRepository.class, () -> repository)
                .withUserConfiguration(GeminiEmbeddingConfiguration.class, HybridRetrievalManager.class);
    }

    static MayoVectorKnowledgeRepository searchOnlyR2Repository(Firestore firestore) {
        return new SearchOnlyRepository(new FirestoreMayoVectorKnowledgeRepository(
                firestore,
                FirestoreMayoVectorKnowledgeRepository.CollectionIdentity.VERIFIED_R2));
    }

    static PersonalContextRetrievalService personalGuard() {
        return Mockito.mock(PersonalContextRetrievalService.class, invocation -> {
            if (invocation.getMethod().getName().startsWith("retrieve")) {
                throw new Failure("PERSONAL_RETRIEVAL_BLOCKED");
            }
            return Answers.RETURNS_DEFAULTS.answer(invocation);
        });
    }

    static String project(String question, RetrievalResult result) throws Exception {
        if (result == null) throw new Failure("INVALID_RESULT");
        if (!result.personalContexts().isEmpty() || result.mode() == RetrievalMode.PERSONAL_ONLY
                || result.mode() == RetrievalMode.HYBRID) throw new Failure("PERSONAL_RETRIEVAL_BLOCKED");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (MayoKnowledgeSearchResult hit : result.mayoKnowledge()) {
            String text = hit.text();
            int count = text.codePointCount(0, text.length());
            int end = text.offsetByCodePoints(0, Math.min(count, PREVIEW_CODE_POINTS));
            rows.add(fields("rank", rows.size() + 1, "chunkId", hit.chunkId(), "source", hit.source(),
                    "sourceDocument", hit.sourceDocument().name(), "sourceVersion", hit.sourceVersion(),
                    "testId", hit.testId(), "testName", hit.testName(), "section", hit.section(),
                    "biomarkerCode", hit.biomarkerCode(), "panel", hit.panel(), "pageStart", hit.pageStart(),
                    "pageEnd", hit.pageEnd(), "vectorDistance", hit.vectorDistance(),
                    "textPreview", text.substring(0, end), "textTruncated", count > PREVIEW_CODE_POINTS));
        }
        return JSON.writeValueAsString(fields("requestedQuestion", question, "retrievalMode", result.mode().name(),
                "resultCount", rows.size(), "results", rows)).replace(String.valueOf((char) 127), "\\u007f");
    }

    private static Map<String, Object> fields(Object... pairs) {
        Map<String, Object> fields = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) fields.put((String) pairs[i], pairs[i + 1]);
        return fields;
    }

    private static String category(Exception exception, String fallback) {
        if (exception instanceof Failure failure) return failure.category;
        if (exception instanceof EmbeddingProviderException failure) {
            return failure.reason() == EmbeddingProviderException.Reason.CONFIGURATION
                    ? "CONFIGURATION_FAILURE" : "PROVIDER_FAILURE";
        }
        if (exception instanceof FirestorePersistenceException) return "RETRIEVAL_FAILURE";
        return fallback;
    }

    static final class Failure extends RuntimeException {
        private final String category;
        Failure(String category) { super(category); this.category = category; }
    }

    static final class SearchOnlyRepository implements MayoVectorKnowledgeRepository {
        private final MayoVectorKnowledgeRepository delegate;
        SearchOnlyRepository(MayoVectorKnowledgeRepository delegate) { this.delegate = delegate; }
        @Override public List<MayoKnowledgeSearchResult> findNearest(double[] vector, int topK) {
            return delegate.findNearest(vector, topK);
        }
        @Override public List<StoredChunkIdentity> listStoredChunkIdentities() {
            throw new Failure("REPOSITORY_OPERATION_BLOCKED");
        }
        @Override public Optional<MayoKnowledgeChunkDocument> findByChunkId(String id) {
            throw new Failure("REPOSITORY_OPERATION_BLOCKED");
        }
        @Override public MayoKnowledgeChunkDocument upsert(MayoKnowledgeChunkDocument document) {
            throw new Failure("REPOSITORY_OPERATION_BLOCKED");
        }
    }
}
