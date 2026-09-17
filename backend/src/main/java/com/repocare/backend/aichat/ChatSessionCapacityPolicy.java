package com.repocare.backend.aichat;

import com.repocare.backend.firebase.document.ChatMessageDocument;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ChatSessionCapacityPolicy {

    public static final int MAX_STORED_MESSAGES = 100;
    public static final int MAX_TOTAL_MESSAGE_CONTENT_UTF8_BYTES = 262144;

    public void precheck(List<ChatMessageDocument> stored, String userContent) {
        check(stored, bytes(userContent) + 1L);
    }

    public void checkExchange(List<ChatMessageDocument> stored, String userContent, String assistantContent) {
        check(stored, bytes(userContent) + (long) bytes(assistantContent));
    }

    private void check(List<ChatMessageDocument> stored, long addedBytes) {
        List<ChatMessageDocument> messages = stored == null ? List.of() : stored;
        long totalBytes = addedBytes;
        for (ChatMessageDocument message : messages) {
            if (message != null) {
                totalBytes += bytes(message.content());
            }
        }
        if (messages.size() > MAX_STORED_MESSAGES - 2 || totalBytes > MAX_TOTAL_MESSAGE_CONTENT_UTF8_BYTES) {
            throw new AiChatValidationException("sessionId", "This chat has reached its limit. Start a new chat.");
        }
    }

    private int bytes(String content) {
        return content == null ? 0 : content.getBytes(StandardCharsets.UTF_8).length;
    }
}
