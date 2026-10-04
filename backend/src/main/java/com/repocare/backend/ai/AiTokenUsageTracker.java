package com.repocare.backend.ai;

import java.util.concurrent.atomic.LongAdder;

final class AiTokenUsageTracker {

    private final LongAdder inputTokens = new LongAdder();
    private final LongAdder outputTokens = new LongAdder();

    void record(int inputTokenCount, int outputTokenCount) {
        inputTokens.add(inputTokenCount);
        outputTokens.add(outputTokenCount);
    }

    long inputTokens() {
        return inputTokens.sum();
    }

    long outputTokens() {
        return outputTokens.sum();
    }
}
