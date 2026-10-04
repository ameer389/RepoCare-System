package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import java.util.List;
import java.util.Optional;

public interface ChatSessionRepository {

    ChatSessionDocument create(ChatSessionDocument chatSessionDocument);

    List<ChatSessionDocument> findByUidOrderByUpdatedAtDesc(String uid);

    Optional<ChatSessionDocument> findByUidAndSessionId(String uid, String sessionId);

    void delete(ChatSessionDocument chatSessionDocument);

    /** Append a complete exchange to the latest owned state, with definitive capacity checks. */
    ChatSessionDocument appendExchange(String uid, ChatSessionDocument ownedSession,
            ChatMessageDocument userMessage, ChatMessageDocument assistantMessage);
}
