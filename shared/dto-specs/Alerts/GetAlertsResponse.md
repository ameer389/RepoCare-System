# GetAlertsResponse DTO

## Purpose

Represents the list of health alerts returned for the authenticated user.

This DTO is used by Flutter to display the Alerts or Notifications screen.

By default, dismissed alerts are not returned unless explicitly filtered by the API.

The read endpoint is implemented with required public `reasonCode`, approved source-type validation, default dismissed hiding, and newest-first ordering.

---

# Returned By

```text
GET /api/v1/alerts
```

---

# Fields

| Field | Type | Nullable | Description |
|---------|------|----------|-------------|
| alerts | List<AlertResponse> | No | List of health alerts owned by the authenticated user. |

---

# Sorting

Default sorting:

```text
createdAt descending
```

This means newest alerts appear first.

---

# Default Filtering

If no query parameters are provided:

- Return `UNREAD` and `READ` alerts.
- Hide `DISMISSED` alerts.
- Sort by `createdAt` descending.

---

# Example

Examples describe the contracted response shape. Catalog-ready future source examples do not imply that their generation triggers are implemented on `main`.

```json
{
  "alerts": [
    {
      "alertId": "alert_001",
      "reasonCode": "ABNORMAL_BIOMARKER",
      "title": "Glucose needs attention",
      "message": "Your glucose value is above the reference range in your latest report.",
      "severity": "MEDIUM",
      "sourceType": "MEDICAL_REPORT",
      "sourceId": "rep_123456",
      "status": "UNREAD",
      "createdAt": "2026-07-03T17:30:00Z",
      "readAt": null,
      "dismissedAt": null,
      "updatedAt": "2026-07-03T17:30:00Z"
    },
    {
      "alertId": "alert_002",
      "reasonCode": "PROFILE_INCOMPLETE",
      "title": "Profile incomplete",
      "message": "Complete your health profile to improve your health summary.",
      "severity": "LOW",
      "sourceType": "PROFILE",
      "sourceId": null,
      "status": "READ",
      "createdAt": "2026-07-02T12:00:00Z",
      "readAt": "2026-07-02T12:30:00Z",
      "dismissedAt": null,
      "updatedAt": "2026-07-02T12:30:00Z"
    }
  ]
}
```

---

# Empty Example

```json
{
  "alerts": []
}
```

---

# Wrapped API Response Example

```json
{
  "success": true,
  "message": "Health alerts retrieved successfully.",
  "data": {
    "alerts": [
      {
        "alertId": "alert_001",
        "reasonCode": "ABNORMAL_BIOMARKER",
        "title": "Glucose needs attention",
        "message": "Your glucose value is above the reference range in your latest report.",
        "severity": "MEDIUM",
        "sourceType": "MEDICAL_REPORT",
        "sourceId": "rep_123456",
        "status": "UNREAD",
        "createdAt": "2026-07-03T17:30:00Z",
        "readAt": null,
        "dismissedAt": null,
        "updatedAt": "2026-07-03T17:30:00Z"
      }
    ]
  },
  "errors": null,
  "timestamp": "2026-07-03T17:30:00Z"
}
```

---

# Notes

- This DTO returns alerts that belong to the authenticated user only.
- Flutter must not read the `healthAlerts` Firestore collection directly.
- Flutter must not generate alerts locally.
- Backend owns alert generation and ownership validation.
- Dismissed alerts are hidden from the default list.
- `healthAlerts` remains the source of truth; `healthSummary.activeAlerts` is only a lightweight dashboard copy/cache.
