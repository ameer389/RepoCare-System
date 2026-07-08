# UpdateAlertStatusRequest DTO

## Purpose

Represents a request from Flutter to update the status of a health alert.

Flutter uses this DTO only to mark an alert as read or dismissed.

Flutter cannot use this DTO to create alerts or edit alert content.

---

# Used By

```text
PATCH /api/v1/alerts/{alertId}/status
```

---

# Fields

| Field | Type | Required | Description |
|---------|------|----------|-------------|
| status | String | Yes | New alert status requested by Flutter. |

---

# Allowed Values

Flutter may send only:

- READ
- DISMISSED

Flutter must not send:

- UNREAD

`UNREAD` is assigned by the backend when an alert is created.

---

# Example - Mark As Read

```json
{
  "status": "READ"
}
```

---

# Example - Dismiss Alert

```json
{
  "status": "DISMISSED"
}
```

---

# Validation Rules

The backend validates:

- Firebase ID Token.
- Alert ownership.
- Alert existence.
- Requested status value.
- Whether the alert can be updated.

---

# Validation Errors

Example:

```json
{
  "success": false,
  "message": "Validation failed.",
  "data": null,
  "errors": [
    {
      "field": "status",
      "message": "Status must be READ or DISMISSED."
    }
  ],
  "timestamp": "2026-07-04T10:15:00Z"
}
```

---

# Notes

- Flutter may only update alert status.
- Flutter must not edit alert title.
- Flutter must not edit alert message.
- Flutter must not edit severity.
- Flutter must not edit source type or source ID.
- Backend may update `readAt`, `dismissedAt`, and `updatedAt` based on the requested status.
- Backend may update `healthSummary.activeAlerts` after an alert status changes.