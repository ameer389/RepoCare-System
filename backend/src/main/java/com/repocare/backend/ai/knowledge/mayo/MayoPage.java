package com.repocare.backend.ai.knowledge.mayo;

public record MayoPage(
        int pageNumber,
        String text
) {

    public MayoPage {
        if (pageNumber < 1) {
            throw new IllegalArgumentException("Page number must be 1-based.");
        }
        text = text == null ? "" : text;
    }
}
