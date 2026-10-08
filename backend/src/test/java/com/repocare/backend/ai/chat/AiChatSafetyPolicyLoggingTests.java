package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.ai.AiProviderException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class AiChatSafetyPolicyLoggingTests {

    private final AiChatSafetyPolicy policy = new AiChatSafetyPolicy();

    @Test
    void tooLongResponseLogsReasonAndLengthWithoutContent(CapturedOutput output) {
        String response = "LONG-SENTINEL ".repeat(600);

        assertThatThrownBy(() -> policy.validateGeneratedResponse(response)).isInstanceOf(AiProviderException.class);

        assertThat(output.getOut()).containsPattern("WARN .*AI response rejected: reason=TOO_LONG length=8399");
        assertThat(output.getAll()).doesNotContain("LONG-SENTINEL");
    }

    @Test
    void internalLeakLogsReasonWithoutContent(CapturedOutput output) {
        assertThatThrownBy(() -> policy.validateGeneratedResponse("LEAK-SENTINEL ANTHROPIC_API_KEY=abc"))
                .isInstanceOf(AiProviderException.class);

        assertThat(output.getOut()).containsPattern("WARN .*AI response rejected: reason=INTERNAL_LEAK");
        assertThat(output.getAll()).doesNotContain("LEAK-SENTINEL", "ANTHROPIC_API_KEY=abc");
    }

    @Test
    void blankResponseLogsReason(CapturedOutput output) {
        assertThatThrownBy(() -> policy.validateGeneratedResponse("   ")).isInstanceOf(AiProviderException.class);

        assertThat(output.getOut()).containsPattern("WARN .*AI response rejected: reason=BLANK");
    }

    @Test
    void acceptedAndMedicalFallbackResponsesAreNotLogged(CapturedOutput output) {
        policy.validateGeneratedResponse("ACCEPTED-SENTINEL general information.");
        policy.validateGeneratedResponse("You have diabetes.");

        assertThat(output.getAll()).doesNotContain("AI response rejected", "ACCEPTED-SENTINEL", "diabetes");
    }
}
