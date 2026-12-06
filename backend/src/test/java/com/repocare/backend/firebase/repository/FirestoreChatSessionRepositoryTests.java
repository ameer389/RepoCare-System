package com.repocare.backend.firebase.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;
import com.google.cloud.firestore.WriteResult;
import com.google.cloud.Timestamp;
import com.repocare.backend.aichat.AiChatValidationException;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.time.Instant;
import java.util.Collections;
import java.util.concurrent.ExecutionException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class FirestoreChatSessionRepositoryTests {

    private static final String UID = "uid-123";

    @Test
    void createUsesFirestoreGeneratedDocumentIdAndWritesChatSessionFields() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference documentReference = mock(DocumentReference.class);
        FirestoreChatSessionRepository repository = new FirestoreChatSessionRepository(firestore);

        when(firestore.collection("chatSessions")).thenReturn(collection);
        when(collection.document()).thenReturn(documentReference);
        when(documentReference.getId()).thenReturn("generated-session-id");
        when(documentReference.set(anyMap())).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));

        ChatSessionDocument created = repository.create(new ChatSessionDocument(
                null,
                UID,
                null,
                "New chat",
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse("2026-07-04T12:00:00Z"),
                List.of(),
                List.of()));

        assertThat(created.firestoreDocumentId()).isEqualTo("generated-session-id");
        assertThat(created.sessionId()).isEqualTo("generated-session-id");
        assertThat(created.uid()).isEqualTo(UID);
        verify(documentReference).set(org.mockito.ArgumentMatchers.argThat(data ->
                UID.equals(data.get("uid"))
                        && "generated-session-id".equals(data.get("sessionId"))
                        && "New chat".equals(data.get("title"))
                        && List.of().equals(data.get("messages"))
                        && List.of().equals(data.get("contextReferences"))
                        && data.get("createdAt") instanceof Timestamp
                        && data.get("updatedAt") instanceof Timestamp));
    }

    @Test
    void createThrowsWhenFirestoreWriteFails() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference documentReference = mock(DocumentReference.class);
        FirestoreChatSessionRepository repository = new FirestoreChatSessionRepository(firestore);

        when(firestore.collection("chatSessions")).thenReturn(collection);
        when(collection.document()).thenReturn(documentReference);
        when(documentReference.getId()).thenReturn("generated-session-id");
        when(documentReference.set(anyMap())).thenReturn(ApiFutures.immediateFailedFuture(
                new ExecutionException("write failed", new RuntimeException("boom"))));

        assertThatThrownBy(() -> repository.create(new ChatSessionDocument(
                null,
                UID,
                null,
                "New chat",
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse("2026-07-04T12:00:00Z"),
                List.of(),
                List.of())))
                .isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to create chat session.");
    }

    @Test
    void findByUidQueriesByUidOnlyAndSortsByUpdatedAtDescendingInJava() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreChatSessionRepository repository = new FirestoreChatSessionRepository(firestore);

        when(firestore.collection("chatSessions")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        List<QueryDocumentSnapshot> documents = List.of(
                snapshot("old-session", sessionData("old-session", "Old", "2026-07-04T12:00:00Z")),
                snapshot("new-session", sessionData("new-session", "New", "2026-07-04T12:30:00Z")));
        when(querySnapshot.getDocuments()).thenReturn(documents);

        List<ChatSessionDocument> sessions = repository.findByUidOrderByUpdatedAtDesc(UID);

        assertThat(sessions).extracting("sessionId").containsExactly("new-session", "old-session");
        verify(collection).whereEqualTo("uid", UID);
        verify(uidQuery, never()).orderBy(anyString(), any(Query.Direction.class));
    }

    // findByUidAndSessionId (bounded by-ID read) is covered in FirestoreBoundedReadTests.

    @Test
    void mapsMessagesAndContextReferencesFromFirestore() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreChatSessionRepository repository = new FirestoreChatSessionRepository(firestore);

        when(firestore.collection("chatSessions")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        Map<String, Object> data = sessionData("session-1", "With messages", "2026-07-04T12:30:00Z");
        data.put("messages", List.of(messageData()));
        data.put("contextReferences", List.of(contextReferenceData()));
        List<QueryDocumentSnapshot> documents = List.of(snapshot("session-1", data));
        when(querySnapshot.getDocuments()).thenReturn(documents);

        ChatSessionDocument session = repository.findByUidOrderByUpdatedAtDesc(UID).get(0);

        assertThat(session.messages()).hasSize(1);
        assertThat(session.messages().get(0).messageId()).isEqualTo("msg-1");
        assertThat(session.messages().get(0).contextReferences()).hasSize(1);
        assertThat(session.contextReferences()).hasSize(1);
    }

    @Test
    void deleteUsesFirestoreDocumentId() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference documentReference = mock(DocumentReference.class);
        FirestoreChatSessionRepository repository = new FirestoreChatSessionRepository(firestore);

        when(firestore.collection("chatSessions")).thenReturn(collection);
        when(collection.document("firestore-doc-id")).thenReturn(documentReference);
        when(documentReference.delete()).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));

        repository.delete(new ChatSessionDocument(
                "firestore-doc-id",
                UID,
                "session-1",
                "Chat title",
                Instant.parse("2026-07-04T12:00:00Z"),
                Instant.parse("2026-07-04T12:30:00Z"),
                List.of(),
                List.of()));

        verify(collection).document("firestore-doc-id");
        verify(documentReference).delete();
    }

    private QueryDocumentSnapshot snapshot(String id, Map<String, Object> data) {
        QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.getData()).thenReturn(data);
        return snapshot;
    }

    private Map<String, Object> sessionData(String sessionId, String title, String updatedAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", UID);
        data.put("sessionId", sessionId);
        data.put("title", title);
        data.put("createdAt", timestamp("2026-07-04T12:00:00Z"));
        data.put("updatedAt", timestamp(updatedAt));
        data.put("messages", List.of());
        data.put("contextReferences", List.of());
        return data;
    }

    private Map<String, Object> messageData() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("messageId", "msg-1");
        data.put("role", "USER");
        data.put("content", "Explain my latest CBC report.");
        data.put("contextReferences", List.of(contextReferenceData()));
        data.put("createdAt", timestamp("2026-07-04T12:10:00Z"));
        return data;
    }

    private Map<String, Object> contextReferenceData() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("contextType", "MEDICAL_REPORT");
        data.put("contextId", "rep-1");
        data.put("label", "Latest report");
        return data;
    }

    private Timestamp timestamp(String value) {
        Instant instant = Instant.parse(value);
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }
    @Test
    void transactionAppendsToLatestArrayAndPreservesConcurrentMessagesAndUnrelatedFields() throws Exception {
        var fixture = new TransactionFixture();
        fixture.data.put("messages", List.of(messageData(), messageDataWithId("concurrent")));
        fixture.data.put("unrelated", "preserve-me");
        var result = fixture.append();
        assertThat(result.messages()).extracting(ChatMessageDocument::messageId)
                .containsExactly("msg-1", "concurrent", "new-user", "new-assistant");
        assertThat(result.messages()).extracting(ChatMessageDocument::role)
                .containsExactly("USER", "USER", "USER", "ASSISTANT");
        assertThat(result.messages().get(0).contextReferences()).hasSize(1);
        assertThat(result.createdAt()).isEqualTo(Instant.parse("2026-07-04T12:00:00Z"));
        assertThat(result.contextReferences()).containsExactlyElementsOf(fixture.assistant.contextReferences());
        ArgumentCaptor<Map<String, Object>> captured = ArgumentCaptor.forClass(Map.class);
        verify(fixture.transaction).get(fixture.reference);
        verify(fixture.transaction).update(eq(fixture.reference), captured.capture());
        assertThat(captured.getValue()).containsOnlyKeys("messages", "contextReferences", "title", "updatedAt");
        assertThat(captured.getValue().get("contextReferences")).isEqualTo(List.of(Map.of(
                "contextType", "PROFILE", "contextId", "profile", "label", "Profile")));
        assertThatThrownBy(() -> result.messages().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "Preserve title"})
    void transactionNormalizesOnlyLegacyBlankTitles(String title) {
        var fixture = new TransactionFixture();
        fixture.data.put("title", title);
        assertThat(fixture.append().title()).isEqualTo(title == null || title.isBlank() ? "New chat" : title);
    }

    @Test
    void transactionUpdatedAtNeverMovesBackward() {
        var fixture = new TransactionFixture();
        fixture.data.put("updatedAt", timestamp("2030-01-01T00:00:00Z"));
        assertThat(fixture.append().updatedAt()).isEqualTo(Instant.parse("2030-01-01T00:00:00Z"));
        fixture.data.put("updatedAt", null);
        assertThat(fixture.append().updatedAt()).isEqualTo(fixture.assistant.createdAt());
    }

    @Test
    void deletedSessionIsNotRecreated() throws Exception {
        var fixture = new TransactionFixture();
        when(fixture.snapshot.exists()).thenReturn(false);
        assertThatThrownBy(fixture::append).isInstanceOf(ResourceNotFoundException.class);
        verify(fixture.transaction, never()).update(any(DocumentReference.class), any(Map.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"uid", "sessionId"})
    void transactionRechecksOwnerAndSessionIdentity(String field) throws Exception {
        var fixture = new TransactionFixture();
        fixture.data.put(field, "other");
        assertThatThrownBy(fixture::append).isInstanceOf(ResourceNotFoundException.class);
        verify(fixture.transaction, never()).update(any(DocumentReference.class), any(Map.class));
    }

    @Test
    void definitiveCapacityCatchesConcurrentGrowth() throws Exception {
        var fixture = new TransactionFixture();
        fixture.data.put("messages", Collections.nCopies(99, messageData()));
        assertThatThrownBy(fixture::append).isInstanceOf(AiChatValidationException.class);
        verify(fixture.transaction, never()).update(any(DocumentReference.class), any(Map.class));
    }

    @Test
    void transactionEnforcesUtf8ByteCapacity() {
        var fixture = new TransactionFixture();
        var large = messageData();
        large.put("content", "é".repeat(131072));
        fixture.data.put("messages", List.of(large));
        assertThatThrownBy(fixture::append).isInstanceOf(AiChatValidationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"new-user", "new-assistant"})
    void conflictingIdsFailAsPersistenceErrors(String id) {
        var fixture = new TransactionFixture();
        fixture.data.put("messages", List.of(messageDataWithId(id)));
        assertThatThrownBy(fixture::append).isInstanceOf(FirestorePersistenceException.class);
    }

    @Test
    void callbackRetriesReuseExactMessagesAndReadLatestStateAgain() throws Exception {
        var fixture = new TransactionFixture();
        when(fixture.firestore.runTransaction(any())).thenAnswer(call -> {
            Transaction.Function<ChatSessionDocument> callback = call.getArgument(0);
            var firstAttempt = callback.updateCallback(fixture.transaction);
            fixture.data.put("messages", List.of(messageDataWithId("concurrent")));
            var secondAttempt = callback.updateCallback(fixture.transaction);
            assertThat(firstAttempt.messages().get(0)).isSameAs(fixture.user);
            assertThat(secondAttempt.messages().get(1)).isSameAs(fixture.user);
            assertThat(secondAttempt.messages().get(2)).isSameAs(fixture.assistant);
            return ApiFutures.immediateFuture(secondAttempt);
        });
        assertThat(fixture.append().messages()).extracting(ChatMessageDocument::messageId)
                .containsExactly("concurrent", "new-user", "new-assistant");
        verify(fixture.transaction, org.mockito.Mockito.times(2)).get(fixture.reference);
    }

    @Test
    void transportFailureIsSanitizedPersistenceFailure() {
        var fixture = new TransactionFixture();
        when(fixture.firestore.runTransaction(any())).thenReturn(
                ApiFutures.immediateFailedFuture(new IllegalStateException("transport detail")));
        assertThatThrownBy(fixture::append).isInstanceOf(FirestorePersistenceException.class)
                .hasMessage("Failed to append chat exchange.");
    }

    @Test
    void wrappedBusinessExceptionsKeepTheirSafeStatus() {
        var fixture = new TransactionFixture();
        var notFound = new ResourceNotFoundException("Chat session not found.");
        when(fixture.firestore.runTransaction(any())).thenReturn(ApiFutures.immediateFailedFuture(
                new ExecutionException(new IllegalStateException(notFound))));
        assertThatThrownBy(fixture::append).isSameAs(notFound);
        var capacity = new AiChatValidationException("sessionId", "This chat has reached its limit. Start a new chat.");
        when(fixture.firestore.runTransaction(any())).thenReturn(ApiFutures.immediateFailedFuture(new ExecutionException(capacity)));
        assertThatThrownBy(fixture::append).isSameAs(capacity);
    }

    @Test
    void interruptedWaitRestoresInterruptFlag() throws Exception {
        var fixture = new TransactionFixture();
        com.google.api.core.ApiFuture<ChatSessionDocument> future = mock(com.google.api.core.ApiFuture.class);
        when(fixture.firestore.<ChatSessionDocument>runTransaction(any())).thenReturn(future);
        when(future.get()).thenThrow(new InterruptedException());
        try {
            assertThatThrownBy(fixture::append).isInstanceOf(FirestorePersistenceException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    private Map<String, Object> messageDataWithId(String id) {
        var data = messageData();
        data.put("messageId", id);
        return data;
    }

    private class TransactionFixture {
        final Firestore firestore = mock(Firestore.class);
        final CollectionReference collection = mock(CollectionReference.class);
        final DocumentReference reference = mock(DocumentReference.class);
        final Transaction transaction = mock(Transaction.class);
        final DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        final Map<String, Object> data = sessionData("session-1", "Title", "2026-07-04T12:30:00Z");
        final ChatMessageDocument user = new ChatMessageDocument("new-user", "USER", "Question", List.of(),
                Instant.parse("2026-09-01T00:00:00Z"));
        final ChatMessageDocument assistant = new ChatMessageDocument("new-assistant", "ASSISTANT", "Answer",
                List.of(new ContextReferenceDocument("PROFILE", "profile", "Profile")), Instant.parse("2026-09-01T00:00:01Z"));
        final FirestoreChatSessionRepository repository = new FirestoreChatSessionRepository(firestore);

        TransactionFixture() {
            when(firestore.collection("chatSessions")).thenReturn(collection);
            when(collection.document("resolved-doc")).thenReturn(reference);
            when(snapshot.exists()).thenReturn(true);
            when(snapshot.getId()).thenReturn("resolved-doc");
            when(snapshot.getData()).thenAnswer(call -> data);
            when(transaction.get(reference)).thenReturn(ApiFutures.immediateFuture(snapshot));
            when(firestore.runTransaction(any())).thenAnswer(call -> {
                Transaction.Function<ChatSessionDocument> callback = call.getArgument(0);
                try {
                    return ApiFutures.immediateFuture(callback.updateCallback(transaction));
                } catch (RuntimeException failure) {
                    return ApiFutures.immediateFailedFuture(new ExecutionException(failure));
                }
            });
        }
        ChatSessionDocument append() {
            return repository.appendExchange(UID, new ChatSessionDocument("resolved-doc", UID, "session-1",
                    "Stale title", Instant.EPOCH, Instant.EPOCH, List.of(), List.of()), user, assistant);
        }
    }
    @Test
    @SuppressWarnings("unchecked")
    void optionalFollowUpScopeIsWrittenOnUserMessagesAndOlderMessagesWithoutItStillMap() {
        var fixture = new TransactionFixture();
        Map<String, Object> malformed = messageDataWithId("malformed");
        malformed.put("scope", "not-a-map");
        Map<String, Object> scoped = messageDataWithId("scoped");
        scoped.put("scope", new LinkedHashMap<>(Map.of("contextType", "MEDICAL_REPORT", "contextId", "rep-1",
                "canonicalCodes", List.of("CREATININE", 7), "sourceType", "MEDICAL_REPORT", "purpose", "STORED_FACT")));
        fixture.data.put("messages", List.of(messageData(), malformed, scoped));
        var scope = new com.repocare.backend.firebase.document.ChatTurnScopeDocument("GENERAL", null,
                List.of("SODIUM"), "MEDICAL_REPORT", "STORED_FACT");
        var user = new ChatMessageDocument("new-user", "USER", "and my sodium?", List.of(),
                Instant.parse("2026-09-01T00:00:00Z"), scope);
        var result = fixture.repository.appendExchange(UID, new ChatSessionDocument("resolved-doc", UID, "session-1",
                "Title", Instant.EPOCH, Instant.EPOCH, List.of(), List.of()), user, fixture.assistant);
        // Older messages have no scope; malformed values are ignored; stored scope maps back with valid codes only.
        assertThat(result.messages().get(0).scope()).isNull();
        assertThat(result.messages().get(1).scope()).isNull();
        assertThat(result.messages().get(2).scope().contextId()).isEqualTo("rep-1");
        assertThat(result.messages().get(2).scope().canonicalCodes()).containsExactly("CREATININE");
        assertThat(result.messages().get(3).scope()).isEqualTo(scope);
        ArgumentCaptor<Map<String, Object>> captured = ArgumentCaptor.forClass(Map.class);
        verify(fixture.transaction).update(eq(fixture.reference), captured.capture());
        var written = (List<Map<String, Object>>) captured.getValue().get("messages");
        assertThat(written.get(0)).doesNotContainKey("scope");
        assertThat((Map<String, Object>) written.get(3).get("scope")).containsEntry("contextType", "GENERAL")
                .containsEntry("canonicalCodes", List.of("SODIUM")).containsEntry("purpose", "STORED_FACT");
        // The assistant message never carries a scope.
        assertThat(written.get(4)).doesNotContainKey("scope");
        // A scope without a report-name marker (older shape) writes no nameLookup field and reads back as absent.
        assertThat((Map<String, Object>) written.get(3).get("scope")).doesNotContainKey("nameLookup");
        assertThat(result.messages().get(2).scope().nameLookup()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void reportNameMarkerIsWrittenAndReadBack() {
        var fixture = new TransactionFixture();
        Map<String, Object> marked = messageDataWithId("marked");
        marked.put("scope", new LinkedHashMap<>(Map.of("contextType", "MEDICAL_REPORT", "contextId", "rep-1",
                "canonicalCodes", List.of(), "sourceType", "MEDICAL_REPORT", "purpose", "FULL_REPORT_SUMMARY",
                "nameLookup", true)));
        Map<String, Object> unmarked = messageDataWithId("unmarked");
        unmarked.put("scope", new LinkedHashMap<>(Map.of("contextType", "GENERAL", "canonicalCodes", List.of(),
                "sourceType", "NONE", "purpose", "GENERAL_EXPLANATION", "nameLookup", false)));
        fixture.data.put("messages", List.of(marked, unmarked));
        var scope = new com.repocare.backend.firebase.document.ChatTurnScopeDocument("MEDICAL_REPORT", "rep-1",
                List.of(), "MEDICAL_REPORT", "FULL_REPORT_SUMMARY", true);
        var user = new ChatMessageDocument("new-user", "USER", "cbc4", List.of(), Instant.parse("2026-11-01T00:00:00Z"), scope);
        var result = fixture.repository.appendExchange(UID, new ChatSessionDocument("resolved-doc", UID, "session-1",
                "Title", Instant.EPOCH, Instant.EPOCH, List.of(), List.of()), user, fixture.assistant);
        assertThat(result.messages().get(0).scope().reportNameTurn()).isTrue();
        assertThat(result.messages().get(1).scope().nameLookup()).isFalse();
        assertThat(result.messages().get(2).scope()).isEqualTo(scope);
        ArgumentCaptor<Map<String, Object>> captured = ArgumentCaptor.forClass(Map.class);
        verify(fixture.transaction).update(eq(fixture.reference), captured.capture());
        var written = (List<Map<String, Object>>) captured.getValue().get("messages");
        assertThat((Map<String, Object>) written.get(2).get("scope")).containsEntry("nameLookup", true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void e3ResponseStyleAndSafetyMarkersAreWrittenOnlyWhenSetAndReadBack() {
        var fixture = new TransactionFixture();
        Map<String, Object> stored = messageDataWithId("stored");
        stored.put("scope", new LinkedHashMap<>(Map.of("contextType", "GENERAL", "canonicalCodes", List.of(),
                "sourceType", "NONE", "purpose", "SAFETY", "nameLookup", false, "safetyResponse", "EMERGENCY")));
        fixture.data.put("messages", List.of(stored));
        var rephrased = new com.repocare.backend.firebase.document.ChatTurnScopeDocument("GENERAL", null,
                List.of("CREATININE"), "MEDICAL_REPORT", "PERSONAL_INTERPRETATION", false, "SIMPLER", null);
        var user = new ChatMessageDocument("new-user", "USER", "simpler please", List.of(),
                Instant.parse("2026-12-01T00:00:00Z"), rephrased);
        var result = fixture.repository.appendExchange(UID, new ChatSessionDocument("resolved-doc", UID, "session-1",
                "Title", Instant.EPOCH, Instant.EPOCH, List.of(), List.of()), user, fixture.assistant);
        assertThat(result.messages().get(0).scope().safetyResponse()).isEqualTo("EMERGENCY");
        assertThat(result.messages().get(0).scope().responseStyle()).isNull();
        assertThat(result.messages().get(1).scope()).isEqualTo(rephrased);
        ArgumentCaptor<Map<String, Object>> captured = ArgumentCaptor.forClass(Map.class);
        verify(fixture.transaction).update(eq(fixture.reference), captured.capture());
        var written = (List<Map<String, Object>>) captured.getValue().get("messages");
        assertThat((Map<String, Object>) written.get(0).get("scope")).containsEntry("safetyResponse", "EMERGENCY")
                .doesNotContainKey("responseStyle");
        assertThat((Map<String, Object>) written.get(1).get("scope")).containsEntry("responseStyle", "SIMPLER")
                .doesNotContainKey("safetyResponse");
    }

    @Test
    void transactionAllowsExactly100AndClearsStaleSessionReferences() {
        var fixture = new TransactionFixture();
        fixture.data.put("messages", Collections.nCopies(98, messageData()));
        fixture.data.put("contextReferences", List.of(contextReferenceData()));
        var assistantWithoutRefs = new ChatMessageDocument("new-assistant", "ASSISTANT", "Clarification",
                List.of(), fixture.assistant.createdAt());
        var result = fixture.repository.appendExchange(UID, new ChatSessionDocument("resolved-doc", UID, "session-1",
                "Stale", Instant.EPOCH, Instant.EPOCH, List.of(), List.of()), fixture.user, assistantWithoutRefs);
        assertThat(result.messages()).hasSize(100);
        assertThat(result.contextReferences()).isEmpty();
        assertThat(result.messages().get(0).contextReferences()).hasSize(1);
    }

    @Test
    void appendUsesSessionIdFallbackForLegacyDocumentIdentity() {
        var fixture = new TransactionFixture();
        when(fixture.collection.document("session-1")).thenReturn(fixture.reference);
        var result = fixture.repository.appendExchange(UID, new ChatSessionDocument(null, UID, "session-1",
                "Title", Instant.EPOCH, Instant.EPOCH, List.of(), List.of()), fixture.user, fixture.assistant);
        assertThat(result.messages()).hasSize(2);
        verify(fixture.collection).document("session-1");
    }
}
