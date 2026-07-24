# ChatSessionSummaryResponse DTO

## Purpose

Represents a lightweight summary of one AI chat session.

This DTO is used when Flutter displays the chat session list.

It does not include the full message history.

---

# Used By

```text
GetChatSessionsResponse
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| sessionId | String | No | Unique chat session identifier. |
| title | String | No | User-facing chat session title. |
| lastMessagePreview | String | Yes | Short preview of the latest message. |
| createdAt | Instant | No | Timestamp when the chat session was created. |
| updatedAt | Instant | No | Timestamp when the chat session was last updated. |

---

# Example

```json
{
  "sessionId": "chat_001",
  "title": "Latest report explanation",
  "lastMessagePreview": "Your latest CBC report shows...",
  "createdAt": "2026-07-04T12:00:00Z",
  "updatedAt": "2026-07-04T12:10:00Z"
}
```

---

# Notes

- This DTO is lightweight.
- It is used for lists only.
- Full messages are returned by `ChatSessionResponse`.
- Flutter must not read chat sessions directly from Firestore.