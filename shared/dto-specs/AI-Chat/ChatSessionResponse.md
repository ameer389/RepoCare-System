# ChatSessionResponse DTO

## Purpose

Represents one full AI chat session returned to Flutter.

This DTO includes chat session metadata, messages, and context references.

It is used when Flutter opens a full chat conversation.

---

# Returned By

```text
POST /api/v1/ai-chat/sessions
GET /api/v1/ai-chat/sessions/{sessionId}
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| sessionId | String | No | Unique chat session identifier. |
| title | String | No | User-facing chat title. |
| messages | List<ChatMessageResponse> | No | Messages inside the chat session. |
| contextReferences | List<ContextReferenceResponse> | No | Context references used in the session. |
| createdAt | Instant | No | Timestamp when the session was created. |
| updatedAt | Instant | No | Timestamp when the session was last updated. |

---

# Example - Empty New Session

```json
{
  "sessionId": "chat_001",
  "title": "Ask about my latest report",
  "messages": [],
  "contextReferences": [],
  "createdAt": "2026-07-04T12:00:00Z",
  "updatedAt": "2026-07-04T12:00:00Z"
}
```

---

# Example - Session With Messages

```json
{
  "sessionId": "chat_001",
  "title": "Latest report explanation",
  "messages": [
    {
      "messageId": "msg_001",
      "role": "USER",
      "content": "Explain my latest CBC report.",
      "contextReferences": [
        {
          "contextType": "MEDICAL_REPORT",
          "contextId": "rep_123456",
          "label": "Latest CBC report"
        }
      ],
      "createdAt": "2026-07-04T12:01:00Z"
    },
    {
      "messageId": "msg_002",
      "role": "ASSISTANT",
      "content": "Your latest CBC report contains several blood-related biomarkers. Some values may need attention, but this explanation is informational and not a diagnosis.",
      "contextReferences": [
        {
          "contextType": "MEDICAL_REPORT",
          "contextId": "rep_123456",
          "label": "Latest CBC report"
        }
      ],
      "createdAt": "2026-07-04T12:01:10Z"
    }
  ],
  "contextReferences": [
    {
      "contextType": "MEDICAL_REPORT",
      "contextId": "rep_123456",
      "label": "Latest CBC report"
    }
  ],
  "createdAt": "2026-07-04T12:00:00Z",
  "updatedAt": "2026-07-04T12:01:10Z"
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Chat session retrieved successfully.",
  "data": {
    "sessionId": "chat_001",
    "title": "Latest report explanation",
    "messages": [],
    "contextReferences": [],
    "createdAt": "2026-07-04T12:00:00Z",
    "updatedAt": "2026-07-04T12:01:10Z"
  },
  "errors": null,
  "timestamp": "2026-07-04T12:01:10Z"
}
```

---

# Notes

- Flutter must not read chat sessions directly from Firestore.
- Backend owns chat session ownership validation.
- Backend owns message storage.
- Backend owns context reference selection.
- Messages must remain linked to the authenticated user through the session.
- AI responses must remain informational and non-diagnostic.