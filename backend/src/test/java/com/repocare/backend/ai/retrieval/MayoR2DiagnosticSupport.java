package com.repocare.backend.ai.retrieval;

import com.repocare.backend.ai.embedding.QueryEmbeddingInputFormatter;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Test-classpath bridge to the package-private profile and selector used by production retrieval. */
public final class MayoR2DiagnosticSupport {
    private MayoR2DiagnosticSupport() { }

    public static List<String> plannedQueries(PreparedCase prepared) {
        return MayoRetrievalPlanner.queries(prepared.profile, new QueryEmbeddingInputFormatter());
    }

    public static RetrievalDiagnostic retrieve(PreparedCase prepared,
            com.repocare.backend.ai.embedding.EmbeddingProvider embedding,
            com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository repository) {
        var result = MayoRetrievalPlanner.retrieve(prepared.profile, new QueryEmbeddingInputFormatter(), embedding, repository);
        return new RetrievalDiagnostic(result.candidates(), result.queries().stream()
                .map(q -> new QueryDiagnostic(q.sanitizedQuery(), q.candidates())).toList());
    }

    public record QueryDiagnostic(String sanitizedEmbeddingQuery, List<MayoKnowledgeSearchResult> candidates) { }
    public record RetrievalDiagnostic(List<MayoKnowledgeSearchResult> candidates, List<QueryDiagnostic> queries) { }

    public static PreparedCase prepare(String question, Set<String> canonicalIdentities,
            String intent, boolean comparison) {
        MedicalQuestionProfile profile = MedicalQuestionProfile.fromValidated(question, canonicalIdentities,
                MedicalQuestionProfile.Intent.valueOf(intent), false, null, comparison);
        String query = new QueryEmbeddingInputFormatter().format(profile.genericEmbeddingQuery());
        return new PreparedCase(profile, query, canonicalIdentities.stream().toList());
    }

    public static SelectionDiagnostic select(PreparedCase prepared, List<MayoKnowledgeSearchResult> raw) {
        MayoEvidenceSelector selector = new MayoEvidenceSelector();
        List<MayoKnowledgeSearchResult> selected = selector.select(prepared.profile, raw);
        List<CandidateDecision> decisions = selector.diagnose(prepared.profile, raw).stream()
                .map(value -> new CandidateDecision(value.candidate(), value.accepted(), value.reason(),
                        prepared.expectedCanonicalIdentities.stream()
                                .filter(identity -> diagnosticallySupports(identity, prepared.profile.intent(), value.candidate())).toList(),
                        prepared.expectedCanonicalIdentities.size() == 1
                                ? MayoFinal15EvidenceAudit.reason(prepared.expectedCanonicalIdentities.get(0),
                                        prepared.profile.intent(), value.candidate()) : null))
                .toList();
        return new SelectionDiagnostic(selected, decisions);
    }

    /* Evaluation-only relevance labels for the six approved identities; never used to select evidence. */
    private static boolean diagnosticallySupports(String identity, MedicalQuestionProfile.Intent intent,
            MayoKnowledgeSearchResult candidate) {
        String audited = MayoFinal15EvidenceAudit.reason(identity, intent, candidate);
        if (audited != null) return "AUDIT_BOUNDARY_MATCH".equals(audited);
        String value = ((candidate.testId() == null ? "" : candidate.testId()) + " " + candidate.testName() + " "
                + (candidate.biomarkerCode() == null ? "" : candidate.biomarkerCode()) + " "
                + (candidate.panel() == null ? "" : candidate.panel()) + " " + candidate.text())
                .toLowerCase(Locale.ROOT);
        return switch (identity) {
            case "NEUT_ABS" -> containsAny(value, "absolute neutrophil", "neutrophil absolute") || token(value, "anc");
            case "RDW_CV" -> containsAny(value, "rdw-cv", "rdw cv", "red cell distribution width");
            case "MCV" -> token(value, "mcv") || containsAny(value, "mean corpuscular volume", "mean cell volume");
            case "GGT" -> token(value, "ggt") || token(value, "ggtp")
                    || containsAny(value, "gamma-glutamyl transferase", "gamma glutamyl transferase");
            // Incidental fasting in Ghrelin or random-glucose criteria is not dedicated fasting support.
            case "GLUCOSE_FASTING" -> glucose(candidate, true);
            case "GLUCOSE_RANDOM" -> glucose(candidate, false);
            default -> false;
        };
    }

    private static boolean glucose(MayoKnowledgeSearchResult hit, boolean fasting) {
        String name = hit.testName().toLowerCase(Locale.ROOT);
        String text = hit.text().toLowerCase(Locale.ROOT);
        return hit.sourceDocument() == com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument.INTERPRETIVE
                && Set.of("CLINICAL_INFORMATION", "INTERPRETATION", "USEFUL_FOR").contains(hit.section())
                && name.contains("glucose") && name.contains(fasting ? "fasting" : "random")
                && !name.contains(fasting ? "random" : "fasting")
                && containsAny(name, "serum", "plasma", "blood")
                && !containsAny(name, "urine", "fluid", "csf", "spinal", "saliva", "sweat", "tissue", "ghrelin")
                && text.contains("glucose");
    }

    private static boolean token(String text, String token) {
        return java.util.regex.Pattern.compile("(?:^|[^a-z0-9])" + java.util.regex.Pattern.quote(token)
                + "(?:$|[^a-z0-9])").matcher(text).find();
    }

    private static boolean containsAny(String text, String... values) {
        for (String value : values) if (text.contains(value)) return true;
        return false;
    }

    public static final class PreparedCase {
        private final MedicalQuestionProfile profile;
        private final String sanitizedEmbeddingQuery;
        private final List<String> expectedCanonicalIdentities;

        private PreparedCase(MedicalQuestionProfile profile, String sanitizedEmbeddingQuery,
                List<String> expectedCanonicalIdentities) {
            this.profile = profile;
            this.sanitizedEmbeddingQuery = sanitizedEmbeddingQuery;
            this.expectedCanonicalIdentities = List.copyOf(expectedCanonicalIdentities);
        }

        public String sanitizedEmbeddingQuery() { return sanitizedEmbeddingQuery; }
        public List<String> expectedCanonicalIdentities() { return expectedCanonicalIdentities; }
    }

    public record CandidateDecision(MayoKnowledgeSearchResult candidate, boolean accepted,
            String rejectionReason, List<String> matchedCanonicalIdentities, String auditEvidenceReason) { }

    public record SelectionDiagnostic(List<MayoKnowledgeSearchResult> selected,
            List<CandidateDecision> decisions) { }
}
