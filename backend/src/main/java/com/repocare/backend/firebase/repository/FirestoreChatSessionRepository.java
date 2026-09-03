package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toMapList;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreChatSessionRepository implements ChatSessionRepository {

    private static final String COLLECTION_NAME = "chatSessions";

    private final Firestore firestore;

    public FirestoreChatSessionRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    @Override
    public ChatSessionDocument create(ChatSessionDocument chatSessionDocument) {
        try {
            DocumentReference documentReference = firestore.collection(COLLECTION_NAME).document();
            ChatSessionDocument document = new ChatSessionDocument(
                    documentReference.getId(),
                    chatSessionDocument.uid(),
                    documentReference.getId(),
                    chatSessionDocument.title(),
                    chatSessionDocument.createdAt(),
                    chatSessionDocument.updatedAt(),
                    emptyIfNull(chatSessionDocument.messages()),
                    emptyIfNull(chatSessionDocument.contextReferences()));
            documentReference.set(toFirestoreData(document)).get();
            return document;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while creating chat session.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to create chat session.", exception);
        }
    }

    @Override
    public List<ChatSessionDocument> findByUidOrderByUpdatedAtDesc(String uid) {
        try {
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(this::toDocument)
                    .sorted(Comparator.comparing(
                            ChatSessionDocument::updatedAt,
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading chat sessions.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read chat sessions.", exception);
        }
    }

    @Override
    public Optional<ChatSessionDocument> findByUidAndSessionId(String uid, String sessionId) {
        return findByUidOrderByUpdatedAtDesc(uid).stream()
                .filter(session -> sessionId.equals(session.sessionId()))
                .findFirst();
    }

    @Override
    public void delete(ChatSessionDocument chatSessionDocument) {
        try {
            document(chatSessionDocument).delete().get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while deleting chat session.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to delete chat session.", exception);
        }
    }

    private DocumentReference document(ChatSessionDocument chatSessionDocument) {
        String documentId = firstPresent(chatSessionDocument.firestoreDocumentId(), chatSessionDocument.sessionId());
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalArgumentException("Chat session document ID is required.");
        }
        return firestore.collection(COLLECTION_NAME).document(documentId);
    }

    private Map<String, Object> toFirestoreData(ChatSessionDocument chatSessionDocument) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("uid", chatSessionDocument.uid());
        data.put("sessionId", chatSessionDocument.sessionId());
        data.put("title", chatSessionDocument.title());
        data.put("createdAt", toTimestamp(chatSessionDocument.createdAt()));
        data.put("updatedAt", toTimestamp(chatSessionDocument.updatedAt()));
        data.put("messages", toMessageDataList(chatSessionDocument.messages()));
        data.put("contextReferences", toContextReferenceDataList(chatSessionDocument.contextReferences()));
        return data;
    }

    private ChatSessionDocument toDocument(DocumentSnapshot snapshot) {
        Map<String, Object> data = snapshot.getData();
        if (data == null) {
            throw new FirestorePersistenceException("Chat session document data is empty.");
        }
        String sessionId = firstPresent(toStringValue(data.get("sessionId")), snapshot.getId());
        return new ChatSessionDocument(
                snapshot.getId(),
                toStringValue(data.get("uid")),
                sessionId,
                toStringValue(data.get("title")),
                toInstant(data.get("createdAt")),
                toInstant(data.get("updatedAt")),
                toMessages(data.get("messages")),
                toContextReferences(data.get("contextReferences")));
    }

    private List<ChatMessageDocument> toMessages(Object value) {
        return toMapList(value).stream()
                .map(this::toMessage)
                .toList();
    }

    private ChatMessageDocument toMessage(Map<String, Object> data) {
        return new ChatMessageDocument(
                toStringValue(data.get("messageId")),
                toStringValue(data.get("role")),
                toStringValue(data.get("content")),
                toContextReferences(data.get("contextReferences")),
                toInstant(data.get("createdAt")));
    }

    private List<ContextReferenceDocument> toContextReferences(Object value) {
        return toMapList(value).stream()
                .map(this::toContextReference)
                .toList();
    }

    private ContextReferenceDocument toContextReference(Map<String, Object> data) {
        return new ContextReferenceDocument(
                toStringValue(data.get("contextType")),
                toStringValue(data.get("contextId")),
                toStringValue(data.get("label")));
    }

    private List<Map<String, Object>> toMessageDataList(List<ChatMessageDocument> messages) {
        return emptyIfNull(messages).stream()
                .map(this::toMessageData)
                .toList();
    }

    private Map<String, Object> toMessageData(ChatMessageDocument message) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("messageId", message.messageId());
        data.put("role", message.role());
        data.put("content", message.content());
        data.put("contextReferences", toContextReferenceDataList(message.contextReferences()));
        data.put("createdAt", toTimestamp(message.createdAt()));
        return data;
    }

    private List<Map<String, Object>> toContextReferenceDataList(List<ContextReferenceDocument> references) {
        return emptyIfNull(references).stream()
                .map(this::toContextReferenceData)
                .toList();
    }

    private Map<String, Object> toContextReferenceData(ContextReferenceDocument reference) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("contextType", reference.contextType());
        data.put("contextId", reference.contextId());
        data.put("label", reference.label());
        return data;
    }

    private Timestamp toTimestamp(Instant instant) {
        if (instant == null) {
            return null;
        }
        return Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    private <T> List<T> emptyIfNull(List<T> values) {
        return values == null ? List.of() : values;
    }

    private String firstPresent(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
