package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class RetrievalRequestTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("test-user", null, null, true);

    @Test
    void principalIsRequired() {
        assertThatThrownBy(() -> new RetrievalRequest(null, "Hello", null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("principal");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t\n "})
    void uidIsRequired(String uid) {
        var principal = new AuthenticatedFirebasePrincipal(uid, null, null, true);
        assertThatThrownBy(() -> new RetrievalRequest(principal, "Hello", null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("UID");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t\n "})
    void questionIsRequired(String question) {
        assertThatThrownBy(() -> new RetrievalRequest(PRINCIPAL, question, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Question");
    }

    @Test
    void optionalBlankHintsBecomeAbsentAndCurrentQuestionIsPreserved() {
        String question = "  What is ALT?\n";
        RetrievalRequest request = new RetrievalRequest(PRINCIPAL, question, " \t", " \n");

        assertThat(request.principal()).isSameAs(PRINCIPAL);
        assertThat(request.question()).isEqualTo(question);
        assertThat(request.contextType()).isNull();
        assertThat(request.contextId()).isNull();
    }

    @Test
    void trimsHintsWithoutChangingTheirCaseOrMeaning() {
        RetrievalRequest request = new RetrievalRequest(PRINCIPAL, "Hello", " MEDICAL_REPORT ", " rep-1 ");

        assertThat(request.contextType()).isEqualTo("MEDICAL_REPORT");
        assertThat(request.contextId()).isEqualTo("rep-1");
    }
}
