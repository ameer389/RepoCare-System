package com.repocare.backend.insight.knowledge;

public record SharedInsightTexts(
        LocalizedText normal,
        LocalizedText noFlag,
        LocalizedText noDirectionText,
        LocalizedText fallbackNote,
        LocalizedText fallbackNormal,
        LocalizedText fallbackOutside,
        LocalizedText followUp,
        LocalizedText sourceAttribution
) {
}
