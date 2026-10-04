package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class EmbeddingInputHashTests {

    @Test
    void producesDeterministicSha256ForSamePreparedInput() {
        String preparedInput = "title: Creatinine - CLINICAL_INFORMATION | text: Sample text.";

        assertThat(EmbeddingInputHash.sha256(preparedInput))
                .isEqualTo(EmbeddingInputHash.sha256(preparedInput))
                .isEqualTo("721d77e90c453a7c4328c14e578116335ef32a67a5749dbea859560479a1e2cb");
    }

    @Test
    void producesDifferentHashesForDifferentPreparedInputs() {
        assertThat(EmbeddingInputHash.sha256("task: question answering | query: What is ALT?"))
                .isNotEqualTo(EmbeddingInputHash.sha256("task: question answering | query: What is AST?"));
    }

    @Test
    void rejectsBlankPreparedInput() {
        assertThatThrownBy(() -> EmbeddingInputHash.sha256(" \n\t "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Prepared embedding input");
    }
}
