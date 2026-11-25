package com.repocare.backend.ai.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ConversationHistoryServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final String SESSION_ID = "session-1";

    private final ChatSessionRepository repository = mock(ChatSessionRepository.class);
    private final ConversationHistoryService service = new ConversationHistoryService(repository);

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void nullOrEmptyMessagesReturnImmutableEmptyHistory(boolean nullMessages) {
        stored(nullMessages ? null : List.of());

        var history = service.load(PRINCIPAL, SESSION_ID);

        assertThat(history).isEmpty();
        assertImmutable(history);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5, 8, 12})
    void returnsMostRecentEightValidMessagesInPersistedOrder(int count) {
        var messages = new ArrayList<ChatMessageDocument>();
        for (int index = 0; index < count; index++) {
            messages.add(message(index % 2 == 0 ? "USER" : "ASSISTANT", "message-" + index));
            messages.add(message("SYSTEM", "Excluded internal message"));
        }
        stored(messages);

        var history = service.load(PRINCIPAL, SESSION_ID);

        assertThat(history).extracting(ConversationHistoryMessage::content).containsExactlyElementsOf(
                IntStream.range(Math.max(0, count - 8), count).mapToObj(index -> "message-" + index).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "ASSISTANT"})
    void acceptsEitherVisibleRoleAloneAndStripsOnlySurroundingWhitespace(String role) {
        stored(List.of(message(role, "\u2003  First line.\n  Keep   internal spacing. \t\u2003")));

        assertThat(service.load(PRINCIPAL, SESSION_ID)).containsExactly(
                new ConversationHistoryMessage(role, "First line.\n  Keep   internal spacing."));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "SYSTEM", "UNKNOWN", "user", "assistant", " USER ", "ASSISTANT\t"})
    void skipsDisallowedOrMalformedRolesWithoutNormalizing(String role) {
        stored(List.of(message("USER", "Before"), message(role, "Must not enter history"),
                message("ASSISTANT", "After")));

        assertThat(service.load(PRINCIPAL, SESSION_ID)).containsExactly(
                new ConversationHistoryMessage("USER", "Before"),
                new ConversationHistoryMessage("ASSISTANT", "After"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "\t\n\u2003"})
    void skipsNullOrBlankContentAndNullMessageElements(String content) {
        stored(Arrays.asList(null, message("USER", content), message("ASSISTANT", "Valid")));

        assertThat(service.load(PRINCIPAL, SESSION_ID)).containsExactly(
                new ConversationHistoryMessage("ASSISTANT", "Valid"));
    }

    @Test
    void ignoresMetadataAndTimestampsWithoutSorting() {
        stored(List.of(
                new ChatMessageDocument("first", "USER", "First", null, Instant.parse("2026-09-07T12:00:00Z")),
                new ChatMessageDocument(null, "ASSISTANT", "Second", null, null),
                new ChatMessageDocument("third", "USER", "Third",
                        List.of(new ContextReferenceDocument("MEDICAL_REPORT", "old-report", "Old reference")),
                        Instant.parse("2026-09-01T12:00:00Z"))));

        assertThat(service.load(PRINCIPAL, SESSION_ID)).containsExactly(
                new ConversationHistoryMessage("USER", "First"),
                new ConversationHistoryMessage("ASSISTANT", "Second"),
                new ConversationHistoryMessage("USER", "Third"));
    }

    @Test
    void readsOnlyTheRequestedSessionUsingAuthenticatedUid() {
        stored(List.of(message("USER", "Owned session history")));

        assertThat(service.load(PRINCIPAL, SESSION_ID)).containsExactly(
                new ConversationHistoryMessage("USER", "Owned session history"));

        verify(repository).findByUidAndSessionId(PRINCIPAL.uid(), SESSION_ID);
        verifyNoMoreInteractions(repository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-session", "other-user-session"})
    void missingOrUnownedSessionPreservesNotFoundBehavior(String sessionId) {
        when(repository.findByUidAndSessionId(PRINCIPAL.uid(), sessionId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.load(PRINCIPAL, sessionId))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Chat session not found.");
        verify(repository).findByUidAndSessionId(PRINCIPAL.uid(), sessionId);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void nullPrincipalFailsBeforeRepositoryAccess() {
        assertThatThrownBy(() -> service.load(null, SESSION_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Authenticated principal with a UID is required.");
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t\n"})
    void missingUidFailsBeforeRepositoryAccess(String uid) {
        var principal = new AuthenticatedFirebasePrincipal(uid, null, null, false);

        assertThatThrownBy(() -> service.load(principal, SESSION_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Authenticated principal with a UID is required.");
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t\n"})
    void missingSessionIdFailsBeforeRepositoryAccess(String sessionId) {
        assertThatThrownBy(() -> service.load(PRINCIPAL, sessionId))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Chat session ID is required.");
        verifyNoInteractions(repository);
    }

    @Test
    void resultIsImmutableAndIndependentOfStoredList() {
        var messages = new ArrayList<>(List.of(message("USER", "Original")));
        stored(messages);

        var history = service.load(PRINCIPAL, SESSION_ID);
        assertImmutable(history);
        messages.clear();

        assertThat(history).containsExactly(new ConversationHistoryMessage("USER", "Original"));
    }

    @Test
    void characterBudgetDropsOldestUntilRecentContiguousWindowFitsWithoutBackfill() {
        String older = "a".repeat(3000);
        String middle = "b".repeat(3000);
        String newest = "c".repeat(3000);
        stored(List.of(message("USER", "Short oldest"), message("ASSISTANT", older),
                message("USER", middle), message("ASSISTANT", newest)));

        var history = service.load(PRINCIPAL, SESSION_ID);

        assertThat(history).containsExactly(new ConversationHistoryMessage("USER", middle),
                new ConversationHistoryMessage("ASSISTANT", newest));
        assertThat(history.stream().mapToInt(message -> message.content().length()).sum()).isEqualTo(6000);
    }

    @Test
    void exactlyEightThousandJavaCharactersFitAfterStripping() {
        // Supplementary characters count as two UTF-16 code units each, not one token/code point.
        String first = "\uD83D\uDE00".repeat(2000);
        String second = "b".repeat(4000);
        stored(List.of(message("USER", "  " + first + "\n"), message("ASSISTANT", second)));

        var history = service.load(PRINCIPAL, SESSION_ID);

        assertThat(history).containsExactly(new ConversationHistoryMessage("USER", first),
                new ConversationHistoryMessage("ASSISTANT", second));
        assertThat(history.stream().mapToInt(message -> message.content().length()).sum()).isEqualTo(8000);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void oversizedNewestSuffixIsExcludedThenPrecedingWindowIsBounded(int oversizedCount) {
        var messages = new ArrayList<ChatMessageDocument>();
        for (int index = 0; index < 10; index++) {
            messages.add(message("USER", String.valueOf(index).repeat(1100)));
        }
        for (int index = 0; index < oversizedCount; index++) {
            messages.add(message("ASSISTANT", "x".repeat(8001)));
        }
        stored(messages);

        var history = service.load(PRINCIPAL, SESSION_ID);

        // Drop the oversized newest suffix, take preceding newest eight (2..9),
        // then drop oldest 2 to fit: contiguous 3..9, with no partial message.
        assertThat(history).extracting(ConversationHistoryMessage::content).containsExactlyElementsOf(
                IntStream.range(3, 10).mapToObj(index -> String.valueOf(index).repeat(1100)).toList());
    }

    @Test
    void oversizedOnlyMessageReturnsEmptyWithoutTruncation() {
        stored(List.of(message("USER", "x".repeat(8001))));

        assertThat(service.load(PRINCIPAL, SESSION_ID)).isEmpty();
    }

    @Test
    void oversizedInteriorMessageIsABoundaryAndOlderMessagesAreNotBackfilled() {
        stored(List.of(message("USER", "Older text that would fit"),
                message("ASSISTANT", "x".repeat(8001)), message("USER", "Newest")));

        assertThat(service.load(PRINCIPAL, SESSION_ID)).containsExactly(
                new ConversationHistoryMessage("USER", "Newest"));
    }

    @Test
    void repositoryFailurePropagatesUnchangedWithoutRetry() {
        var failure = new FirestorePersistenceException("Synthetic read failure");
        when(repository.findByUidAndSessionId(PRINCIPAL.uid(), SESSION_ID)).thenThrow(failure);

        assertThatThrownBy(() -> service.load(PRINCIPAL, SESSION_ID)).isSameAs(failure);
        verify(repository).findByUidAndSessionId(PRINCIPAL.uid(), SESSION_ID);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void documentMappingFailureIsNotDisguisedAsEmptyHistory() {
        var failure = new DateTimeParseException("Synthetic legacy timestamp failure", "invalid", 0);
        when(repository.findByUidAndSessionId(PRINCIPAL.uid(), SESSION_ID)).thenThrow(failure);

        assertThatThrownBy(() -> service.load(PRINCIPAL, SESSION_ID)).isSameAs(failure);
        verify(repository).findByUidAndSessionId(PRINCIPAL.uid(), SESSION_ID);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void springWiresServiceWithOnlyMockedRepository() {
        stored(List.of());

        new ApplicationContextRunner()
                .withBean(ChatSessionRepository.class, () -> repository)
                .withUserConfiguration(ConversationHistoryService.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(ConversationHistoryService.class);
                    assertThat(context.getBean(ConversationHistoryService.class).load(PRINCIPAL, SESSION_ID)).isEmpty();
                });
        verify(repository).findByUidAndSessionId(PRINCIPAL.uid(), SESSION_ID);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void fromMessagesSelectsTheSameWindowAsLoadWithoutReadingTheRepository() {
        var messages = new ArrayList<ChatMessageDocument>();
        for (int index = 0; index < 12; index++) {
            messages.add(message(index % 2 == 0 ? "USER" : "ASSISTANT", String.valueOf(index).repeat(1100)));
        }
        messages.add(message("SYSTEM", "Excluded internal message"));
        messages.add(message("ASSISTANT", "x".repeat(8001)));
        stored(messages);
        var loaded = service.load(PRINCIPAL, SESSION_ID);
        org.mockito.Mockito.clearInvocations(repository);

        var built = service.fromMessages(messages);

        assertThat(built).isEqualTo(loaded).isNotEmpty();
        assertImmutable(built);
        assertThat(service.fromMessages(null)).isEmpty();
        verifyNoInteractions(repository);
    }

    private void stored(List<ChatMessageDocument> messages) {
        when(repository.findByUidAndSessionId(PRINCIPAL.uid(), SESSION_ID)).thenReturn(Optional.of(
                new ChatSessionDocument(SESSION_ID, PRINCIPAL.uid(), SESSION_ID, "Chat", null, null,
                        messages, null)));
    }

    private ChatMessageDocument message(String role, String content) {
        return new ChatMessageDocument(null, role, content, null, null);
    }

    private void assertImmutable(List<ConversationHistoryMessage> history) {
        assertThatThrownBy(() -> history.add(new ConversationHistoryMessage("USER", "Mutation")))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
