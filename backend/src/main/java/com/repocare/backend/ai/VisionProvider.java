package com.repocare.backend.ai;

public interface VisionProvider {

    String generateFromImage(
            String systemPrompt,
            String userPrompt,
            byte[] imageBytes,
            String mediaType);
}
