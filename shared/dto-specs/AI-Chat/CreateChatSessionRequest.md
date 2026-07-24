# CreateChatSessionRequest DTO

## Purpose

Represents a request from Flutter to create a new AI chat session.

Flutter may optionally provide a title.

The backend may keep the provided title or generate a better title later based on the first user message.

---

# Used By

```text
POST /api/v1/ai-chat/sessions
```

---

# Fields

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| title | String | No | Optional user-facing chat session title. |

---

# Example

```json
{
  "title": "Ask about my latest report"
}
```

---

# Empty Example

```json
{
  "title": null
}
```

---

# Validation Rules

The backend validates:

- Firebase ID Token.
- Authenticated user identity.
- Optional title length.
- Optional title content.

---

# Notes

- Flutter creates the chat session through the backend only.
- Flutter must not write chat sessions directly to Firestore.
- The backend owns session creation and ownership.
- The backend may generate or update the title later.