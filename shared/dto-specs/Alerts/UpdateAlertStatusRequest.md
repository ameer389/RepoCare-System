# UpdateAlertStatusRequest DTO

## Implementation status

`IMPLEMENTED`.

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

Allowed transitions:

| Current status | Requested status | Behavior |
| --- | --- | --- |
| UNREAD | READ | Set `readAt` and `updatedAt`. |
| READ | READ | Idempotent; do not rewrite timestamps. |
| UNREAD | DISMISSED | Set `dismissedAt` and `updatedAt`. |
| READ | DISMISSED | Set `dismissedAt` and `updatedAt`; preserve `readAt`. |
| DISMISSED | DISMISSED | Idempotent; do not rewrite timestamps. |
| DISMISSED | READ | Invalid in v1. |

`DISMISSED` is terminal in v1. Flutter cannot restore an alert to `UNREAD`.

---

# Validation Errors

| Case | Status |
| --- | --- |
| `status` missing, blank, `UNREAD`, or unknown | `422` |
| `DISMISSED` → `READ` (invalid transition) | `400`, `errors[0].field = "status"`, message `Dismissed alerts cannot be marked as read.` |

Example (`422`):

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
- Backend sets `readAt` or `dismissedAt` only on the first real transition into that state.
- Backend updates `updatedAt` only on a real state change.
- Health Summary reads `activeAlerts` from `healthAlerts` each time it is computed on read, so a status change appears on the next read; Health Alerts does not call Health Summary.
