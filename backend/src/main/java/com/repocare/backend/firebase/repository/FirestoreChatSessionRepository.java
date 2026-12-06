package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toInstant;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toMapList;
import static com.repocare.backend.firebase.repository.FirestoreDocumentMapper.toStringValue;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.Timestamp;
import com.repocare.backend.aichat.AiChatValidationException;
import com.repocare.backend.aichat.ChatSessionCapacityPolicy;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ChatTurnScopeDocument;
import com.repocare.backend.firebase.document.ContextReferenceDocument;
import com.repocare.backend.firebase.FirestorePersistenceException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.ExecutionException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class FirestoreChatSessionRepository implements ChatSessionRepository {

    private static final String COLLECTION_NAME = "chatSessions";

    private final Firestore firestore;
    private final ChatSessionCapacityPolicy capacityPolicy = new ChatSessionCapacityPolicy();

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

    /**
     * Reads the session by its document ID (sessions are created with document ID = sessionId). Only when that does
     * not yield an owned session, one UID-scoped equality query on the sessionId field covers documents whose ID
     * differs from their sessionId. Equality-only filters: no composite index. The owner is checked before a document
     * is mapped, so another user's session is never parsed or returned.
     */
    @Override
    public Optional<ChatSessionDocument> findByUidAndSessionId(String uid, String sessionId) {
        if (uid == null || uid.isBlank() || sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        try {
            if (FirestoreDocumentIds.isDirectDocumentId(sessionId)) {
                DocumentSnapshot snapshot = firestore.collection(COLLECTION_NAME).document(sessionId).get().get();
                Optional<ChatSessionDocument> direct = owned(uid, sessionId, snapshot);
                if (direct.isPresent()) {
                    return direct;
                }
            }
            return firestore.collection(COLLECTION_NAME)
                    .whereEqualTo("uid", uid)
                    .whereEqualTo("sessionId", sessionId)
                    .limit(1)
                    .get()
                    .get()
                    .getDocuments()
                    .stream()
                    .map(snapshot -> owned(uid, sessionId, snapshot))
                    .flatMap(Optional::stream)
                    .findFirst();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while reading chat session.", exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException("Failed to read chat session.", exception);
        }
    }

    /** The mapped session when the snapshot exists, belongs to uid and is that sessionId. */
    private Optional<ChatSessionDocument> owned(String uid, String sessionId, DocumentSnapshot snapshot) {
        if (snapshot == null || !snapshot.exists() || !uid.equals(toStringValue(snapshot.get("uid")))) {
            return Optional.empty();
        }
        ChatSessionDocument session = toDocument(snapshot);
        return uid.equals(session.uid()) && sessionId.equals(session.sessionId()) ? Optional.of(session) : Optional.empty();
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

    @Override
    public ChatSessionDocument appendExchange(String uid, ChatSessionDocument ownedSession,
            ChatMessageDocument userMessage, ChatMessageDocument assistantMessage) {
        if (uid == null || uid.isBlank() || !uid.equals(ownedSession.uid())) {
            throw new ResourceNotFoundException("Chat session not found.");
        }
        validateExchange(userMessage, assistantMessage);
        DocumentReference reference = document(ownedSession);
        try {
            return firestore.runTransaction(transaction -> {
                DocumentSnapshot snapshot = transaction.get(reference).get();
                if (!snapshot.exists()) {
                    throw new ResourceNotFoundException("Chat session not found.");
                }
                ChatSessionDocument latest = toDocument(snapshot);
                if (!uid.equals(latest.uid()) || !ownedSession.sessionId().equals(latest.sessionId())) {
                    throw new ResourceNotFoundException("Chat session not found.");
                }
                List<ChatMessageDocument> messages = new ArrayList<>(emptyIfNull(latest.messages()));
                capacityPolicy.checkExchange(messages, userMessage.content(), assistantMessage.content());
                for (ChatMessageDocument message : messages) {
                    if (userMessage.messageId().equals(message.messageId())
                            || assistantMessage.messageId().equals(message.messageId())) {
                        throw new FirestorePersistenceException("Conflicting chat message identity.");
                    }
                }
                messages.add(userMessage);
                messages.add(assistantMessage);
                String title = latest.title() == null || latest.title().isBlank() ? "New chat" : latest.title();
                Instant updatedAt = latest.updatedAt() != null && latest.updatedAt().isAfter(assistantMessage.createdAt())
                        ? latest.updatedAt() : assistantMessage.createdAt();
                ChatSessionDocument result = new ChatSessionDocument(latest.firestoreDocumentId(), latest.uid(),
                        latest.sessionId(), title, latest.createdAt(), updatedAt, List.copyOf(messages),
                        List.copyOf(emptyIfNull(assistantMessage.contextReferences())));
                // Update only exchange-owned fields, preserving unrelated latest document fields.
                Map<String, Object> updates = new LinkedHashMap<>();
                updates.put("messages", toMessageDataList(result.messages()));
                updates.put("contextReferences", toContextReferenceDataList(result.contextReferences()));
                updates.put("title", result.title());
                updates.put("updatedAt", toTimestamp(result.updatedAt()));
                transaction.update(reference, updates);
                return result;
            }).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted while appending chat exchange.", exception);
        } catch (ExecutionException exception) {
            throw transactionFailure(exception);
        }
    }

    private void validateExchange(ChatMessageDocument user, ChatMessageDocument assistant) {
        if (user == null || assistant == null || !"USER".equals(user.role()) || !"ASSISTANT".equals(assistant.role())
                || user.messageId() == null || user.messageId().isBlank()
                || assistant.messageId() == null || assistant.messageId().isBlank()
                || user.messageId().equals(assistant.messageId())
                || user.content() == null || user.content().isBlank()
                || assistant.content() == null || assistant.content().isBlank()
                || user.createdAt() == null || assistant.createdAt() == null) {
            throw new FirestorePersistenceException("Invalid chat exchange.");
        }
    }

    private RuntimeException transactionFailure(ExecutionException exception) {
        // Firestore futures may wrap callback failures in more than one transport/future exception.
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ResourceNotFoundException notFound) {
                return notFound;
            }
            if (cause instanceof AiChatValidationException validation) {
                return validation;
            }
            if (cause instanceof FirestorePersistenceException persistence) {
                return persistence;
            }
        }
        return new FirestorePersistenceException("Failed to append chat exchange.", exception);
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
                toInstant(data.get("createdAt")),
                toScope(data.get("scope")));
    }

    /** Optional internal follow-up scope; older messages have none. Malformed values are ignored, never fatal. */
    private ChatTurnScopeDocument toScope(Object value) {
        if (!(value instanceof Map<?, ?> data)) {
            return null;
        }
        List<String> codes = data.get("canonicalCodes") instanceof List<?> values
                ? values.stream().filter(String.class::isInstance).map(String.class::cast).toList() : List.of();
        return new ChatTurnScopeDocument(toStringValue(data.get("contextType")), toStringValue(data.get("contextId")),
                codes, toStringValue(data.get("sourceType")), toStringValue(data.get("purpose")),
                data.get("nameLookup") instanceof Boolean marker ? marker : null,
                toStringValue(data.get("responseStyle")), toStringValue(data.get("safetyResponse")));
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
        if (message.scope() != null) {
            Map<String, Object> scope = new LinkedHashMap<>();
            scope.put("contextType", message.scope().contextType());
            scope.put("contextId", message.scope().contextId());
            scope.put("canonicalCodes", message.scope().canonicalCodes());
            scope.put("sourceType", message.scope().sourceType());
            scope.put("purpose", message.scope().purpose());
            // true: a typed report name that must never reach an AI provider. Absent only on older messages.
            if (message.scope().nameLookup() != null) scope.put("nameLookup", message.scope().nameLookup());
            // E3: written only when set, so ordinary turns keep the earlier shape.
            if (message.scope().responseStyle() != null) scope.put("responseStyle", message.scope().responseStyle());
            if (message.scope().safetyResponse() != null) scope.put("safetyResponse", message.scope().safetyResponse());
            data.put("scope", scope);
        }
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
