package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.*;

import com.repocare.backend.firebase.document.ChatMessageDocument;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ChatSessionCapacityPolicyTests {
    private final ChatSessionCapacityPolicy policy = new ChatSessionCapacityPolicy();

    @Test
    void permitsExactlyOneHundredMessagesWithoutTrimming() {
        var messages = Collections.nCopies(98, message("x"));
        policy.checkExchange(messages, "u", "a");
        assertThat(messages).hasSize(98);
    }

    @ParameterizedTest
    @ValueSource(ints = {99, 100})
    void rejectsFullCountIncludingNonHistoryRoles(int count) {
        assertThatThrownBy(() -> policy.precheck(Collections.nCopies(count, message("")), "u"))
                .isInstanceOf(AiChatValidationException.class);
    }

    @Test
    void byteBoundaryIncludesCompleteExchange() {
        var stored = List.of(message("x".repeat(262140)));
        policy.checkExchange(stored, "u", "aa");
        policy.checkExchange(stored, "u", "aaa");
        assertThatThrownBy(() -> policy.checkExchange(stored, "u", "aaaa"))
                .isInstanceOf(AiChatValidationException.class);
    }

    @Test
    void countsMultibyteUtf8RatherThanJavaCharacters() {
        var stored = List.of(message("é".repeat(131071)));
        policy.checkExchange(stored, "u", "a");
        assertThatThrownBy(() -> policy.checkExchange(stored, "u", "é"))
                .isInstanceOf(AiChatValidationException.class);
    }

    @Test
    void precheckReservesMinimumNonblankAssistantByte() {
        policy.precheck(List.of(message("x".repeat(262142))), "u");
        assertThatThrownBy(() -> policy.precheck(List.of(message("x".repeat(262143))), "u"))
                .isInstanceOf(AiChatValidationException.class);
        policy.precheck(null, "u");
    }

    private ChatMessageDocument message(String text) {
        return new ChatMessageDocument("legacy", "SYSTEM", text, List.of(), Instant.EPOCH);
    }
}
