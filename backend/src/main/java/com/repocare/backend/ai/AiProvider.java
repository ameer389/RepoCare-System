package com.repocare.backend.ai;

public interface AiProvider {

    String generateText(String systemPrompt, String userPrompt);
}