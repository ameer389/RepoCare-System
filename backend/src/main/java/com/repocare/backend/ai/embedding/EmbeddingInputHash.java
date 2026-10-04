package com.repocare.backend.ai.embedding;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class EmbeddingInputHash {

    private EmbeddingInputHash() {
    }

    public static String sha256(String preparedEmbeddingInput) {
        if (preparedEmbeddingInput == null || preparedEmbeddingInput.isBlank()) {
            throw new IllegalArgumentException("Prepared embedding input is required.");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(preparedEmbeddingInput.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(hashed.length * 2);
            for (byte item : hashed) {
                builder.append(String.format("%02x", item));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}
