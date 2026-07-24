# GetChatSessionsResponse DTO

## Purpose

Represents the list of AI chat sessions returned for the authenticated user.

This DTO is used by Flutter to display the AI Chat session list screen.

---

# Returned By

```text
GET /api/v1/ai-chat/sessions
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| sessions | List<ChatSessionSummaryResponse> | No | Chat sessions owned by the authenticated user. |

---

# Sorting

Default sorting:

```text
updatedAt descending
```

This means recently updated chat sessions appear first.

---

# Example

```json
{
  "sessions": [
    {
      "sessionId": "chat_001",
      "title": "Latest report explanation",
      "lastMessagePreview": "Your latest CBC report shows...",
      "createdAt": "2026-07-04T12:00:00Z",
      "updatedAt": "2026-07-04T12:10:00Z"
    },
    {
      "sessionId": "chat_002",
      "title": "Meal analysis question",
      "lastMessagePreview": "This meal appears to contain...",
      "createdAt": "2026-07-03T18:00:00Z",
      "updatedAt": "2026-07-03T18:05:00Z"
    }
  ]
}
```

---

# Empty Example

```json
{
  "sessions": []
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Chat sessions retrieved successfully.",
  "data": {
    "sessions": [
      {
        "sessionId": "chat_001",
        "title": "Latest report explanation",
        "lastMessagePreview": "Your latest CBC report shows...",
        "createdAt": "2026-07-04T12:00:00Z",
        "updatedAt": "2026-07-04T12:10:00Z"
      }
    ]
  },
  "errors": null,
  "timestamp": "2026-07-04T12:10:00Z"
}
```

---

# Notes

- This DTO returns chat sessions that belong to the authenticated user only.
- Flutter must not read the `chatSessions` Firestore collection directly.
- Full messages are not returned in this DTO.
- Backend owns chat session ownership validation.