package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

public class MayoClosureSourceTests {
    public static List<MayoKnowledgeSearchResult> source(String test) {
        try (var input = MayoClosureSourceTests.class.getResourceAsStream("/ai/mayo-retrieval-closure-source.json")) {
            var rows = new ObjectMapper().readTree(input);
            var hits = new ArrayList<MayoKnowledgeSearchResult>();
            for (var row : rows) if (test.equals(row.path("testId").asText())) {
                hits.add(new MayoKnowledgeSearchResult("offline-" + hits.size(), "MAYO", MayoSourceDocument.INTERPRETIVE,
                        "offline-corrected-manifest", test, row.path("testName").asText(), row.path("section").asText(),
                        row.path("chunkPart").asInt(), row.path("pageStart").asInt(), row.path("pageEnd").asInt(),
                        null, null, row.path("text").asText(), "offline", hits.isEmpty() ? 0.702680102907702 : 0.6702270520261933));
            }
            return List.copyOf(hits);
        } catch (Exception ex) { throw new AssertionError(ex); }
    }

    @Test void exactManifestNonHdlSectionsAreSinglePartsAndContainNonHdlNotRatios() {
        var hits = source("LPSC1");
        assertThat(hits).hasSize(2).allSatisfy(hit -> {
            assertThat(hit.chunkPart()).isEqualTo(1);
            assertThat(hit.text()).contains("non-HDL cholesterol", "concentration");
            assertThat(hit.text().toLowerCase()).contains("ratio"); // substring collision, not a ratio analyte
            assertThat(hit.text().toLowerCase()).doesNotContain(" ratio", " ratios");
        });
        var prepared = MayoR2DiagnosticSupport.prepare("interpret non-HDL cholesterol", Set.of("NON_HDL_C"), "INTERPRETATION", false);
        var diagnostic = MayoR2DiagnosticSupport.select(prepared, hits);
        assertThat(diagnostic.selected()).hasSize(2);
        assertThat(diagnostic.decisions()).allSatisfy(d -> {
            assertThat(d.matchedCanonicalIdentities()).containsExactly("NON_HDL_C");
            assertThat(d.auditEvidenceReason()).isEqualTo("AUDIT_BOUNDARY_MATCH");
        });
    }

    @Test void sodiumObservedSelectionIsTwoRelevantChunksOnlyOneDefinesTheAnalyte() {
        var prepared = MayoR2DiagnosticSupport.prepare("What is serum sodium?", Set.of("SODIUM"), "DEFINITION", false);
        var diagnostic = MayoR2DiagnosticSupport.select(prepared, source("NAS"));
        assertThat(diagnostic.selected()).hasSize(2);
        assertThat(diagnostic.decisions().get(0).auditEvidenceReason()).isEqualTo("AUDIT_BOUNDARY_MATCH");
        assertThat(diagnostic.decisions().get(1).auditEvidenceReason()).isEqualTo("AUDIT_SUPPORTING_CONTEXT");
    }
}
