package com.repocare.backend.ai.embedding;

public record EmbeddingResult(
        String model,
        int dimensions,
        double[] values
) {

    public EmbeddingResult {
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("Embedding model is required.");
        }
        if (dimensions < 1) {
            throw new IllegalArgumentException("Embedding dimensions must be positive.");
        }
        if (values == null || values.length == 0) {
            throw new IllegalArgumentException("Embedding values are required.");
        }
        if (values.length != dimensions) {
            throw new IllegalArgumentException("Embedding value count must match dimensions.");
        }
        for (double value : values) {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("Embedding values must be finite.");
            }
        }
        values = values.clone();
    }

    @Override
    public double[] values() {
        return values.clone();
    }
}
