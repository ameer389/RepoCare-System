package com.repocare.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class LiveAnthropicProviderAccessTests {

    @Test
    void capsAllHttpAttemptsIncludingProviderRetriesAtEight() {
        AtomicInteger requests = new AtomicInteger();
        for (int index = 0; index < 8; index++) LiveAnthropicProviderAccess.claimRequest(requests);

        assertThat(requests).hasValue(8);
        assertThatThrownBy(() -> LiveAnthropicProviderAccess.claimRequest(requests))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Live intent HTTP request cap exceeded.");
        assertThat(requests).hasValue(8);
    }

    @Test
    void oneCallCanaryCapBlocksProviderRetryBeforeSecondHttpRequest() {
        AtomicInteger requests = new AtomicInteger();
        LiveAnthropicProviderAccess.claimRequest(requests, 1);
        assertThatThrownBy(() -> LiveAnthropicProviderAccess.claimRequest(requests, 1))
                .isInstanceOf(IllegalStateException.class);
        assertThat(requests).hasValue(1);
    }

    @Test
    void targetedEvaluationCapCountsRetriesAndBlocksFourthHttpRequest() {
        AtomicInteger requests = new AtomicInteger();
        for (int index = 0; index < 3; index++) {
            LiveAnthropicProviderAccess.claimRequest(requests, 3);
        }

        assertThatThrownBy(() -> LiveAnthropicProviderAccess.claimRequest(requests, 3))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Live intent HTTP request cap exceeded.");
        assertThat(requests).hasValue(3);
    }
}
