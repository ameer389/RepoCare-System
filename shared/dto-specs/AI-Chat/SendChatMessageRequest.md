# SendChatMessageRequest DTO

## Purpose

Represents a user message sent from Flutter to an existing AI chat session.

Flutter sends the user's message content and may optionally provide a context hint.

The backend decides the final safe RAG context.

Flutter must not select raw context, build prompts, or call AI providers directly.

---

# Used By

```text
POST /api/v1/ai-chat/sessions/{sessionId}/messages
```

---

# Fields

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| content | String | Yes | User message content. |
| contextType | String | No | Optional context hint type. |
| contextId | String | No | Optional context identifier. |

---

# Context Type Values

Possible values:

- HEALTH_SUMMARY
- MEDICAL_REPORT
- REPORT_INSIGHT
- HEALTH_ALERT
- MEAL_ANALYSIS
- SENSOR_READING
- DEVICE
- PROFILE
- GENERAL

---

# Example - General Question

```json
{
  "content": "Why did my health score go down?",
  "contextType": "GENERAL",
  "contextId": null
}
```

---

# Example - Ask About Specific Report

```json
{
  "content": "Explain this report in simple words.",
  "contextType": "MEDICAL_REPORT",
  "contextId": "rep_123456"
}
```

---

# Example - Ask About Specific Meal

```json
{
  "content": "Is this meal high in calories?",
  "contextType": "MEAL_ANALYSIS",
  "contextId": "meal_001"
}
```

---

# Example - Ask About Specific Alert

```json
{
  "content": "Why did I get this alert?",
  "contextType": "HEALTH_ALERT",
  "contextId": "alert_001"
}
```

---

# Validation Rules

The backend validates:

- Firebase ID Token.
- Authenticated user identity.
- Chat session ownership.
- Message content exists.
- Message content length.
- Optional context type value.
- Optional context ID ownership.
- Whether the selected context can be used safely.
- Whether the message violates safety boundaries.

---

# Notes

- `contextType` and `contextId` are hints only.
- Backend decides final context selection.
- Flutter must not send raw Firestore documents.
- Flutter must not send Firebase Storage paths.
- Flutter must not send raw extracted text.
- Flutter must not send raw hardware packets.
- Flutter must not send gateway tokens, device secrets, credentials, or API keys.
- AI Chat responses are informational and non-diagnostic.
