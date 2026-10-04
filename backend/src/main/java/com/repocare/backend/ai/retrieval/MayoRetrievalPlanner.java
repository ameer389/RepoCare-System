package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.QueryEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Bounded retrieval only. Neither a source-support oracle nor a replacement for the selector. */
final class MayoRetrievalPlanner {
    static final int MAX_QUERIES = 4;
    static final int TOP_K = 12;
    static final int MAX_CANDIDATES = MAX_QUERIES * TOP_K;

    static List<String> queries(MedicalQuestionProfile profile, QueryEmbeddingInputFormatter formatter) {
        if (profile.topicIds().size() > MAX_QUERIES)
            throw new IllegalArgumentException("Mayo retrieval identity budget exceeded.");
        if (profile.topicIds().size() <= 1) return List.of(formatter.format(profile.genericEmbeddingQuery()));
        return profile.topicIds().stream().sorted()
                .map(profile::genericEmbeddingQueryForTopic).map(formatter::format).toList();
    }

    static Retrieval retrieve(MedicalQuestionProfile profile, QueryEmbeddingInputFormatter formatter,
            EmbeddingProvider embedding, MayoVectorKnowledgeRepository repository) {
        // Resolve and validate the whole plan before any embedding/search is sent. No retries/fallback queries.
        List<String> queries = queries(profile, formatter);
        List<QueryCandidates> results = new ArrayList<>();
        for (String query : queries) {
            var vector = embedding.embed(query);
            var raw = repository.findNearest(vector.values(), TOP_K).stream().limit(TOP_K).toList();
            results.add(new QueryCandidates(query, raw));
        }
        return new Retrieval(List.copyOf(results), merge(results));
    }

    static List<MayoKnowledgeSearchResult> merge(List<QueryCandidates> queries) {
        if (queries.size() > MAX_QUERIES) throw new IllegalArgumentException("Mayo retrieval query budget exceeded.");
        // Round-robin ranks prevent one query from taking every leading slot. Keep provenance intact;
        // collapse repeated evidence only within the same source document/version/test/section.
        var merged = new LinkedHashMap<EvidenceKey, MayoKnowledgeSearchResult>();
        for (int rank = 0; rank < TOP_K; rank++) for (var query : queries) {
            if (query.candidates().size() <= rank) continue;
            var hit = query.candidates().get(rank);
            var key = new EvidenceKey(hit.source(), hit.sourceDocument().name(), hit.sourceVersion(),
                    hit.testId(), hit.testName(), hit.section(), hit.biomarkerCode(), hit.panel(),
                    hit.text().replaceAll("\\s+", " ").strip());
            merged.merge(key, hit, (old, next) -> score(next) > score(old) ? next : old);
        }
        return List.copyOf(merged.values());
    }

    private static double score(MayoKnowledgeSearchResult hit) {
        return hit.vectorDistance() == null ? Double.NEGATIVE_INFINITY : hit.vectorDistance();
    }
    private record EvidenceKey(String source, String document, String version, String test,
            String name, String section, String biomarker, String panel, String text) { }
    record QueryCandidates(String sanitizedQuery, List<MayoKnowledgeSearchResult> candidates) { }
    record Retrieval(List<QueryCandidates> queries, List<MayoKnowledgeSearchResult> candidates) { }
}
