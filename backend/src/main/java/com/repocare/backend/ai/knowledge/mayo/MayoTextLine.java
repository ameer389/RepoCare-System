package com.repocare.backend.ai.knowledge.mayo;

record MayoTextLine(
        String text,
        int pageNumber
) {

    MayoTextLine {
        if (pageNumber < 1) {
            throw new IllegalArgumentException("Line page number must be 1-based.");
        }
        text = text == null ? "" : text;
    }
}
