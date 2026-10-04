package com.repocare.backend.ai.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class EmbeddingResultTests {

    @Test
    void defensivelyCopiesValuesOnCreateAndRead() {
        double[] original = {0.1, 0.2};

        EmbeddingResult result = new EmbeddingResult("model", 2, original);

        original[0] = 9.9;
        assertThat(result.values()).containsExactly(0.1, 0.2);

        double[] returned = result.values();
        returned[1] = 8.8;
        assertThat(result.values()).containsExactly(0.1, 0.2);
    }

    @Test
    void validatesResultShape() {
        assertThatThrownBy(() -> new EmbeddingResult(" ", 2, new double[] {0.1, 0.2}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("model");
        assertThatThrownBy(() -> new EmbeddingResult("model", 0, new double[] {0.1}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dimensions");
        assertThatThrownBy(() -> new EmbeddingResult("model", 2, new double[] {0.1}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("value count");
        assertThatThrownBy(() -> new EmbeddingResult("model", 1, new double[] {Double.NaN}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("finite");
    }
}
