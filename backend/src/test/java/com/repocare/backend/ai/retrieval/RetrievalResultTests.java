package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RetrievalResultTests {

    @Test
    void defensivelyCopiesBothListsAndExposesImmutableLists() {
        RetrievedPersonalContext personal = RetrievedPersonalContext.available(
                "HEALTH_SUMMARY", "healthSummary", "Summary", "Synthetic safe context");
        MayoKnowledgeSearchResult mayo = new MayoKnowledgeSearchResult(
                "chunk-1", "MAYO", MayoSourceDocument.INTERPRETIVE, "v1", "ALT", "ALT",
                "INTERPRETATION", 1, 1, 1, "ALT", null, "Synthetic text", "hash", 0.8);
        List<RetrievedPersonalContext> personalInput = new ArrayList<>(List.of(personal));
        List<MayoKnowledgeSearchResult> mayoInput = new ArrayList<>(List.of(mayo));

        RetrievalResult result = new RetrievalResult(RetrievalMode.HYBRID, personalInput, mayoInput);
        personalInput.clear();
        mayoInput.clear();

        assertThat(result.personalContexts()).containsExactly(personal);
        assertThat(result.mayoKnowledge()).containsExactly(mayo);
        assertThatThrownBy(() -> result.personalContexts().add(personal)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> result.mayoKnowledge().add(mayo)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void rejectsNullModeAndLists() {
        assertThatThrownBy(() -> new RetrievalResult(null, List.of(), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RetrievalResult(RetrievalMode.NONE, null, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RetrievalResult(RetrievalMode.NONE, List.of(), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "NONE, false, false, true",
            "NONE, false, true, false",
            "NONE, true, false, false",
            "NONE, true, true, false",
            "PERSONAL_ONLY, false, false, false",
            "PERSONAL_ONLY, false, true, false",
            "PERSONAL_ONLY, true, false, true",
            "PERSONAL_ONLY, true, true, false",
            "MAYO_ONLY, false, false, true",
            "MAYO_ONLY, false, true, true",
            "MAYO_ONLY, true, false, false",
            "MAYO_ONLY, true, true, false",
            "HYBRID, false, false, false",
            "HYBRID, false, true, false",
            "HYBRID, true, false, true",
            "HYBRID, true, true, true"
    })
    void enforcesModeAndListInvariants(
            RetrievalMode mode, boolean hasPersonal, boolean hasMayo, boolean valid
    ) {
        List<RetrievedPersonalContext> personal = hasPersonal
                ? List.of(RetrievedPersonalContext.unsupported("MEAL_ANALYSIS", null, "Meal", "Unsupported"))
                : List.of();
        List<MayoKnowledgeSearchResult> mayo = hasMayo
                ? List.of(new MayoKnowledgeSearchResult(
                        "chunk-1", "MAYO", MayoSourceDocument.INTERPRETIVE, "v1", "ALT", "ALT",
                        "INTERPRETATION", 1, 1, 1, "ALT", null, "Synthetic text", "hash", 0.8))
                : List.of();

        if (valid) {
            RetrievalResult result = new RetrievalResult(mode, personal, mayo);
            assertThat(result.mode()).isEqualTo(mode);
            assertThat(result.personalContexts()).containsExactlyElementsOf(personal);
            assertThat(result.mayoKnowledge()).containsExactlyElementsOf(mayo);
        } else {
            assertThatThrownBy(() -> new RetrievalResult(mode, personal, mayo))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(mode.name());
        }
    }
}
