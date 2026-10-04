package com.repocare.backend.ai.retrieval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.repocare.backend.ai.LiveAnthropicProviderAccess;
import com.repocare.backend.ai.embedding.QueryEmbeddingInputFormatter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** One-call structural canary. It records no prompt or raw provider text. */
public final class LiveIntentShapeCanary {

    private static final String OPT_IN = "INTENT_SHAPE_1_APPROVED";
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final String QUESTION = "Could you explain mean corpuscular volume on a blood count?";

    private LiveIntentShapeCanary() { }

    public static void main(String[] args) throws Exception {
        Map<String, String> environment = System.getenv();
        if (!OPT_IN.equals(environment.get("REPOCARE_LIVE_INTENT_CANARY_CONFIRM"))) {
            throw new IllegalStateException("One-call intent-shape canary requires separate explicit approval.");
        }
        String apiKey = environment.get("ANTHROPIC_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("ANTHROPIC_API_KEY must be configured in the environment.");
        }

        var live = LiveAnthropicProviderAccess.createOneCallCanary(apiKey);
        var classifier = new SelectiveIntentUnderstandingService(live.provider(), JSON, true);
        MedicalQuestionProfile deterministic = MedicalQuestionProfile.analyze(QUESTION);
        long inputBefore = live.inputTokens();
        long outputBefore = live.outputTokens();
        long started = System.nanoTime();
        var outcome = classifier.understand(QUESTION, deterministic, false, RetrievalMode.NONE);
        long latencyMillis = Duration.ofNanos(System.nanoTime() - started).toMillis();

        if (live.httpRequests() > 1) throw new IllegalStateException("One-call canary request cap exceeded.");
        RetrievalMode mode = outcome.accepted() && outcome.mayoRequested()
                ? (outcome.personalRequested() ? RetrievalMode.HYBRID : RetrievalMode.MAYO_ONLY)
                : RetrievalMode.NONE;
        String query = outcome.accepted() && (mode == RetrievalMode.MAYO_ONLY || mode == RetrievalMode.HYBRID)
                ? new QueryEmbeddingInputFormatter().format(outcome.profile().genericEmbeddingQuery()) : null;
        CanaryReport report = new CanaryReport(
                live.httpRequests(), outcome.accepted(), outcome.rejected(), outcome.diagnostic().stage().name(),
                outcome.diagnostic().reason().name(), outcome.diagnostic().field(),
                outcome.diagnostic().responseNormalization().name(),
                outcome.accepted() ? "ACCEPTED" : "SAFE_FALLBACK",
                outcome.diagnostic().proposedIntent(),
                outcome.accepted() ? outcome.profile().intent().name() : null,
                outcome.accepted() ? outcome.profile().topicIds().stream().toList() : List.of(),
                outcome.requiresClarification() ? "CLARIFICATION" : mode.name(), query, latencyMillis,
                live.inputTokens() - inputBefore, live.outputTokens() - outputBefore);
        Path output = Path.of("target", "live-intent-evaluation", "one-call-shape-canary.json");
        Files.createDirectories(output.getParent());
        JSON.writeValue(output.toFile(), report);
        System.out.println("One-call structural canary complete; report=" + output);
    }

    private record CanaryReport(int providerHttpRequests, boolean outputAccepted, boolean outputRejected,
            String validationStage, String safeRejectionReason, String structuralDetail, String responseNormalization,
            String executionDisposition, String proposedIntent,
            String validatedIntent, List<String> validatedIdentities, String retrievalPlan,
            String sanitizedQuery, long latencyMillis, long inputTokens, long outputTokens) { }
}
