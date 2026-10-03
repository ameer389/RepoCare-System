package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.VectorQuery;
import com.google.cloud.firestore.VectorQuerySnapshot;
import com.google.api.core.ApiFutures;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.*;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MayoRetrievalEvaluatorTests {
    private static final Map<String, String> ENV = Map.of("GEMINI_API_KEY", "synthetic-key-secret");
    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("local-mayo-evaluation", null, null, false);

    @ParameterizedTest
    @ValueSource(strings = {"", "\n", "  \t\n"})
    void emptyInputNeverInitializesCloud(String input) {
        var output = new ByteArrayOutputStream();
        assertThat(run(input, ENV, () -> { throw new AssertionError("Cloud must not initialize"); }, output))
                .isEqualTo(1);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("EMPTY_INPUT");
    }

    @Test
    void missingKeyAndEmulatorStopBeforeCloud() {
        Callable<Firestore> forbidden = () -> { throw new AssertionError("Cloud must not initialize"); };
        var output = new ByteArrayOutputStream();
        assertThat(run("What is ALT?", Map.of(), forbidden, output)).isEqualTo(1);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("CONFIGURATION_FAILURE");
        output.reset();
        assertThat(run("What is ALT?", Map.of("GEMINI_API_KEY", "secret", "FIRESTORE_EMULATOR_HOST", ""),
                forbidden, output)).isEqualTo(1);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("EMULATOR_BLOCKED").doesNotContain("secret");
    }

    @Test
    void adcFailuresNeverPrintExceptionDetails() {
        var output = new ByteArrayOutputStream();
        assertThat(run("What is ALT?", ENV, () -> { throw new Exception("credential-path token SECRET"); }, output))
                .isEqualTo(1);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("CONFIGURATION_FAILURE")
                .doesNotContain("credential-path", "token", "SECRET", "synthetic-key-secret", "Exception");
    }

    @ParameterizedTest
    @ValueSource(strings = {"project", "database", "emulator"})
    void wrongTargetClosesClientWithoutReading(String mismatch) throws Exception {
        Firestore cloud = cloud();
        FirestoreOptions options = cloud.getOptions();
        if (mismatch.equals("project")) when(options.getProjectId()).thenReturn("wrong-project");
        if (mismatch.equals("database")) when(options.getDatabaseId()).thenReturn("wrong-database");
        if (mismatch.equals("emulator")) when(options.getEmulatorHost()).thenReturn("localhost:8080");
        var output = new ByteArrayOutputStream();
        assertThat(run("What is ALT?", ENV, () -> cloud, output)).isEqualTo(1);
        assertThat(output.toString(StandardCharsets.UTF_8))
                .contains(mismatch.equals("emulator") ? "EMULATOR_BLOCKED" : "TARGET_MISMATCH");
        verify(cloud, atLeastOnce()).getOptions();
        verify(cloud).close();
        verifyNoMoreInteractions(cloud);
    }

    @Test
    void readsOnlyOneLineAndNoneIsSuccessfulWithoutCloudOperations() throws Exception {
        Firestore cloud = cloud();
        var output = new ByteArrayOutputStream();
        assertThat(run("Hello\nWhat is ALT?", ENV, () -> cloud, output)).isZero();
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("\"retrievalMode\":\"NONE\"",
                "\"requestedQuestion\":\"Hello\"", "\"resultCount\":0")
                .doesNotContain("What is ALT?", "synthetic-key-secret");
        verify(cloud, atLeastOnce()).getOptions();
        verify(cloud).close();
        verifyNoMoreInteractions(cloud);
    }

    @Test
    void personalRouteInActualContextFailsBeforeAnyNetworkOperationAndCloses() throws Exception {
        Firestore cloud = cloud();
        var output = new ByteArrayOutputStream();
        assertThat(run("My ALT is high. What does that mean?", ENV, () -> cloud, output)).isEqualTo(1);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("PERSONAL_RETRIEVAL_BLOCKED",
                "\"retrievalMode\":null").doesNotContain("synthetic-key-secret");
        verify(cloud, atLeastOnce()).getOptions();
        verify(cloud).close();
        verifyNoMoreInteractions(cloud);
    }

    @Test
    void everyPersonalRetrievalMethodIsBlockedWithoutCallingRealCode() throws Exception {
        PersonalContextRetrievalService guard = MayoRetrievalEvaluator.personalGuard();
        for (var method : PersonalContextRetrievalService.class.getDeclaredMethods()) {
            if (!method.getName().startsWith("retrieve")) continue;
            Object[] arguments = new Object[method.getParameterCount()];
            arguments[0] = PRINCIPAL;
            assertThatThrownBy(() -> method.invoke(guard, arguments))
                    .hasCauseInstanceOf(MayoRetrievalEvaluator.Failure.class)
                    .hasRootCauseMessage("PERSONAL_RETRIEVAL_BLOCKED");
        }
    }

    @Test
    void personalRoutingCannotReachEmbeddingOrVectorRepository() {
        var embedding = mock(EmbeddingProvider.class);
        var repository = mock(MayoVectorKnowledgeRepository.class);
        var manager = new HybridRetrievalManager(MayoRetrievalEvaluator.personalGuard(), embedding, repository);
        for (String question : List.of("Show my dashboard", "My ALT is high. What does that mean?")) {
            assertThatThrownBy(() -> manager.retrieve(new RetrievalRequest(PRINCIPAL, question, null, null)))
                    .hasMessage("PERSONAL_RETRIEVAL_BLOCKED");
        }
        verifyNoInteractions(embedding, repository);
    }

    @Test
    void repositoryAdapterBlocksAllOtherOperationsAndDelegatesSearchUnchanged() {
        var delegate = mock(MayoVectorKnowledgeRepository.class);
        var guarded = new MayoRetrievalEvaluator.SearchOnlyRepository(delegate);
        assertThatThrownBy(() -> guarded.upsert(null)).hasMessage("REPOSITORY_OPERATION_BLOCKED");
        assertThatThrownBy(() -> guarded.findByChunkId("id")).hasMessage("REPOSITORY_OPERATION_BLOCKED");
        assertThatThrownBy(guarded::listStoredChunkIdentities).hasMessage("REPOSITORY_OPERATION_BLOCKED");
        verifyNoInteractions(delegate);
        double[] vector = new double[1536];
        List<MayoKnowledgeSearchResult> hits = List.of(hit("text"));
        when(delegate.findNearest(vector, 5)).thenReturn(hits);
        assertThat(guarded.findNearest(vector, 5)).isSameAs(hits);
        verify(delegate).findNearest(same(vector), eq(5));
        verifyNoMoreInteractions(delegate);
    }

    @Test
    void evaluatorRepositorySearchesVerifiedR2Collection() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        VectorQuery query = mock(VectorQuery.class);
        VectorQuerySnapshot snapshot = mock(VectorQuerySnapshot.class);
        when(firestore.collection("mayoKnowledgeChunks_r2")).thenReturn(collection);
        when(collection.findNearest(eq("embedding"), any(double[].class), eq(5),
                eq(VectorQuery.DistanceMeasure.DOT_PRODUCT), any())).thenReturn(query);
        when(query.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.getDocuments()).thenReturn(List.of());

        MayoVectorKnowledgeRepository repository = MayoRetrievalEvaluator.searchOnlyR2Repository(firestore);

        assertThat(repository.findNearest(new double[1536], 5)).isEmpty();
        verify(firestore).collection("mayoKnowledgeChunks_r2");
        verify(firestore, never()).collection("mayoKnowledgeChunks");
    }

    @Test
    void contextContainsRealRetrievalBeansButNoAnthropicOrWebContext() {
        var repository = mock(MayoVectorKnowledgeRepository.class);
        MayoRetrievalEvaluator.contextRunner("synthetic-key", repository).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(RetrievalManager.class)
                    .hasSingleBean(EmbeddingProvider.class).doesNotHaveBean(AiProvider.class);
            assertThat(context.getEnvironment().getActiveProfiles()).containsExactly("mayo-eval");
            assertThat(context.getBean(RetrievalManager.class)).isInstanceOf(HybridRetrievalManager.class);
            assertThat(context.getBean(EmbeddingProvider.class)).isInstanceOf(GeminiEmbeddingProvider.class);
            assertThat(context.getSourceApplicationContext())
                    .isNotInstanceOf(org.springframework.web.context.WebApplicationContext.class);
            assertThat(List.of(context.getBeanDefinitionNames())).noneMatch(name ->
                    name.toLowerCase().matches(".*(anthropic|aichat|bulkindex|ingestion|firebaseadmin).*"));
        });
        verifyNoInteractions(repository);
    }

    @Test
    void projectionIsAllowlistedPreservesMetadataAndBoundsUnicodePreview() throws Exception {
        String source = "\uD83D\uDE00".repeat(399) + "\n" + "HIDDEN_FULL_TEXT";
        String json = MayoRetrievalEvaluator.project("What is ALT?\u001b", new RetrievalResult(
                RetrievalMode.MAYO_ONLY, List.of(), List.of(hit(source))));
        JsonNode root = new ObjectMapper().readTree(json);
        JsonNode row = root.path("results").get(0);
        assertThat(root.size()).isEqualTo(4);
        assertThat(row.size()).isEqualTo(15);
        assertThat(row.path("rank").asInt()).isEqualTo(1);
        assertThat(row.path("sourceVersion").asText()).isEqualTo("2026-09-04-0052-CDT");
        assertThat(row.path("sourceDocument").asText()).isEqualTo("INTERPRETIVE");
        assertThat(row.path("testId").asText()).isEqualTo("ALT");
        assertThat(row.path("panel").isNull()).isTrue();
        assertThat(row.path("vectorDistance").isNull()).isTrue();
        assertThat(row.path("pageStart").asInt()).isEqualTo(10);
        assertThat(row.path("pageEnd").asInt()).isEqualTo(11);
        String preview = row.path("textPreview").asText();
        assertThat(preview.codePointCount(0, preview.length())).isEqualTo(400);
        assertThat(row.path("textTruncated").asBoolean()).isTrue();
        assertThat(json).doesNotContain("HIDDEN_FULL_TEXT", "contentHash", "embedding", "INTERNAL_HASH", "\u001b", "\n");
    }

    @Test
    void emptyMayoAndShortTextAreRepresentableButPersonalResultIsRejected() throws Exception {
        assertThat(MayoRetrievalEvaluator.project("What is ALT?",
                new RetrievalResult(RetrievalMode.MAYO_ONLY, List.of(), List.of())))
                .contains("\"resultCount\":0");
        assertThat(MayoRetrievalEvaluator.project("What is ALT?",
                new RetrievalResult(RetrievalMode.MAYO_ONLY, List.of(), List.of(hit("short")))))
                .contains("\"textTruncated\":false");
        var personal = RetrievedPersonalContext.unsupported("MEAL_ANALYSIS", null, "meal", "unsupported");
        assertThatThrownBy(() -> MayoRetrievalEvaluator.project("question",
                new RetrievalResult(RetrievalMode.PERSONAL_ONLY, List.of(personal), List.of())))
                .hasMessage("PERSONAL_RETRIEVAL_BLOCKED");
    }

    @Test
    void cleanupFailureIsSanitizedAndNeverPrintsSuccessfulResult() throws Exception {
        Firestore cloud = cloud();
        doThrow(new Exception("SECRET cleanup details")).when(cloud).close();
        var output = new ByteArrayOutputStream();
        assertThat(run("Hello", ENV, () -> cloud, output)).isEqualTo(1);
        assertThat(output.toString(StandardCharsets.UTF_8)).contains("CLEANUP_FAILURE")
                .doesNotContain("SECRET", "requestedQuestion");
    }

    private static MayoKnowledgeSearchResult hit(String text) {
        return new MayoKnowledgeSearchResult("chunk-1", "MAYO_CLINIC_LABORATORIES",
                MayoSourceDocument.INTERPRETIVE, "2026-09-04-0052-CDT", "ALT", "ALT test", "INTERPRETATION",
                1, 10, 11, "ALT", null, text, "INTERNAL_HASH", null);
    }

    private static Firestore cloud() {
        Firestore cloud = mock(Firestore.class);
        FirestoreOptions options = mock(FirestoreOptions.class);
        when(cloud.getOptions()).thenReturn(options);
        when(options.getProjectId()).thenReturn("repocare-dev");
        when(options.getDatabaseId()).thenReturn("(default)");
        return cloud;
    }

    private static int run(String input, Map<String, String> env, Callable<Firestore> factory,
            ByteArrayOutputStream output) {
        return MayoRetrievalEvaluator.run(new BufferedReader(new StringReader(input)),
                new PrintStream(output, true, StandardCharsets.UTF_8), env, factory);
    }
}
