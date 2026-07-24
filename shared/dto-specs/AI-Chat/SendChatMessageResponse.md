# SendChatMessageResponse DTO

## Purpose

Represents the response returned after Flutter sends a user message to an AI chat session.

This DTO includes the stored user message, the generated assistant message, and lightweight session update information.

---

# Returned By

```text
POST /api/v1/ai-chat/sessions/{sessionId}/messages
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| userMessage | ChatMessageResponse | No | Stored user message. |
| assistantMessage | ChatMessageResponse | No | Generated assistant response. |
| session | Object | No | Lightweight updated session information. |

---

# Session Object Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| sessionId | String | No | Chat session identifier. |
| title | String | No | Updated chat session title. |
| updatedAt | Instant | No | Timestamp when the session was updated. |

---

# Example

```json
{
  "userMessage": {
    "messageId": "msg_010",
    "role": "USER",
    "content": "Why did my health score go down?",
    "contextReferences": [],
    "createdAt": "2026-07-04T12:10:00Z"
  },
  "assistantMessage": {
    "messageId": "msg_011",
    "role": "ASSISTANT",
    "content": "Your health score may have changed because the latest available data includes new alerts or updated readings. The score is informational and should not be treated as a diagnosis.",
    "contextReferences": [
      {
        "contextType": "HEALTH_SUMMARY",
        "contextId": "healthSummary",
        "label": "Current health summary"
      },
      {
        "contextType": "HEALTH_ALERT",
        "contextId": "alert_001",
        "label": "Recent health alert"
      }
    ],
    "createdAt": "2026-07-04T12:10:08Z"
  },
  "session": {
    "sessionId": "chat_001",
    "title": "Health score explanation",
    "updatedAt": "2026-07-04T12:10:08Z"
  }
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Assistant response generated successfully.",
  "data": {
    "userMessage": {
      "messageId": "msg_010",
      "role": "USER",
      "content": "Why did my health score go down?",
      "contextReferences": [],
      "createdAt": "2026-07-04T12:10:00Z"
    },
    "assistantMessage": {
      "messageId": "msg_011",
      "role": "ASSISTANT",
      "content": "Your health score may have changed because the latest available data includes new alerts or updated readings. The score is informational and should not be treated as a diagnosis.",
      "contextReferences": [
        {
          "contextType": "HEALTH_SUMMARY",
          "contextId": "healthSummary",
          "label": "Current health summary"
        }
      ],
      "createdAt": "2026-07-04T12:10:08Z"
    },
    "session": {
      "sessionId": "chat_001",
      "title": "Health score explanation",
      "updatedAt": "2026-07-04T12:10:08Z"
    }
  },
  "errors": null,
  "timestamp": "2026-07-04T12:10:08Z"
}
```

---

# Notes

- Backend stores the user message.
- Backend generates and stores the assistant message.
- Backend decides safe RAG context.
- Backend returns context references only, not raw context data.
- Flutter must not call AI providers directly.
- Flutter must not build prompts.
- Flutter must not access raw Firestore documents.
- AI responses must remain informational and non-diagnostic.