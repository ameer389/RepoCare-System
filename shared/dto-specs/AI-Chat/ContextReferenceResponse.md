# ContextReferenceResponse DTO

## Purpose

Represents a lightweight reference to processed context used by AI Chat.

Context references help explain what data the assistant response was based on without exposing raw Firestore documents, Firebase Storage paths, raw extracted text, raw hardware packets, credentials, or secrets.

---

# Used By

```text
ChatMessageResponse
ChatSessionResponse
SendChatMessageResponse
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| contextType | String | No | Type of context referenced. |
| contextId | String | Yes | Identifier of the referenced item when available. |
| label | String | Yes | User-facing label for the context reference. |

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

# Example - Medical Report Reference

```json
{
  "contextType": "MEDICAL_REPORT",
  "contextId": "rep_123456",
  "label": "Latest CBC report"
}
```

---

# Example - Health Summary Reference

```json
{
  "contextType": "HEALTH_SUMMARY",
  "contextId": "healthSummary",
  "label": "Current health summary"
}
```

---

# Example - Meal Analysis Reference

```json
{
  "contextType": "MEAL_ANALYSIS",
  "contextId": "meal_001",
  "label": "Lunch analysis"
}
```

---

# Notes

- Context references are not raw data.
- Context references must not expose Firestore document structures.
- Context references must not expose Firebase Storage paths.
- Context references must not expose gateway tokens, device secrets, credentials, or API keys.
- The backend decides which context references are safe to return.
