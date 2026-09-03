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
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.WriteResult;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.junit.jupiter.api.Test;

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

    @Test
    void findByUidAndSessionIdFiltersWithinAuthenticatedUserSessions() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        Query uidQuery = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        FirestoreChatSessionRepository repository = new FirestoreChatSessionRepository(firestore);

        when(firestore.collection("chatSessions")).thenReturn(collection);
        when(collection.whereEqualTo("uid", UID)).thenReturn(uidQuery);
        when(uidQuery.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        List<QueryDocumentSnapshot> documents = List.of(
                snapshot("session-1", sessionData("session-1", "One", "2026-07-04T12:00:00Z")),
                snapshot("session-2", sessionData("session-2", "Two", "2026-07-04T12:30:00Z")));
        when(querySnapshot.getDocuments()).thenReturn(documents);

        var session = repository.findByUidAndSessionId(UID, "session-1");

        assertThat(session).isPresent();
        assertThat(session.get().sessionId()).isEqualTo("session-1");
        verify(collection).whereEqualTo("uid", UID);
        verify(uidQuery, never()).whereEqualTo(eq("sessionId"), any());
    }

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
}
