# Health Alerts API Contract

## Implementation status

- `GET /api/v1/alerts`: `IMPLEMENTED`, including required `reasonCode`, approved source filters, legacy-record exclusion, default dismissed hiding, and newest-first ordering.
- `PATCH /api/v1/alerts/{alertId}/status`: `IMPLEMENTED`, including UID ownership, terminal dismissal, idempotency, and lifecycle timestamps.
- Generic persisted creation/deduplication and Medical Report generation/lifecycle reconciliation: `IMPLEMENTED`.
- Notification registration API/persistence and MEDIUM/HIGH best-effort backend FCM delivery: `IMPLEMENTED`. Conditional invalid-token cleanup is implemented only for definitive FCM `UNREGISTERED` responses. Flutter notification-client integration remains future work.
- Profile, Device, Sensor Reading, and Meal Analysis triggers: `FUTURE SOURCE INTEGRATIONS` owned by those features.

Backend MEDIUM/HIGH push delivery is implemented, but Flutter notification-client/device UX and future Profile, Device, Sensor Reading, and Meal Analysis alert source integrations are not yet live.

## Overview and ownership

Health Alerts are backend-owned, persisted, informational, and non-diagnostic. The persisted Health Alert is the source of truth.

- Flutter reads alerts and requests supported status changes through authenticated backend APIs.
- Flutter never creates alert content and never writes `healthAlerts` directly in Firestore.
- Backend services generate alerts from approved processed facts.
- Severity is application-level attention priority, not clinical emergency severity.
- Alert generation or delivery failure must not change source-feature truth, including Medical Report status.

Every endpoint requires `Authorization: Bearer <Firebase ID Token>`. The backend takes the UID from the verified Firebase principal and enforces ownership.

All endpoints use the standard RepoCare `ApiResponse` envelope.

## Alert model

Every generated alert contains:

| Field | Requirement |
| --- | --- |
| `alertId` | Required stable alert identifier. |
| `uid` | Required internally; never accepted from Flutter. |
| `reasonCode` | Required stable v1 reason code and required in `AlertResponse`. |
| `title` | Required in-app title. |
| `message` | Required in-app informational message. |
| `severity` | Required: `LOW`, `MEDIUM`, or `HIGH`. |
| `sourceType` | Required approved source type. |
| `sourceId` | Required when a concrete source entity exists; otherwise nullable. |
| `status` | Required: `UNREAD`, `READ`, or `DISMISSED`. |
| `createdAt` | Required. |
| `readAt` | Nullable. |
| `dismissedAt` | Nullable. |
| `updatedAt` | Required. |

Approved source types:

```text
SYSTEM
PROFILE
MEDICAL_REPORT
SENSOR_READING
DEVICE
MEAL_ANALYSIS
```

`REPORT_INSIGHT` and `HEALTH_SUMMARY` are not alert-producing source types in v1. Health Summary consumes Alerts, and Report Insights explains Medical Report truth without producing Alerts.

## Approved reason-code catalog

Active Medical Reports integration:

```text
ABNORMAL_BIOMARKER
REPORT_PROCESSING_FAILED
REPORT_UNSUPPORTED
```

Defined for later source integration:

```text
PROFILE_INCOMPLETE
DEVICE_LOW_BATTERY
DEVICE_DISCONNECTED
SENSOR_SYNC_STALE
MEAL_HIGH_RISK
```

`SYSTEM` remains a valid source type, but v1 does not invent a placeholder SYSTEM reason code. Exact future Profile completeness rules, Device lifecycle hooks, Sensor stale duration, and Meal Analysis triggers remain deferred to their source-feature implementation work.

## Delivery behavior

| Severity | Delivery |
| --- | --- |
| `LOW` | Persisted in-app alert only. |
| `MEDIUM` | Persisted in-app alert plus best-effort FCM push. |
| `HIGH` | Persisted in-app alert plus best-effort FCM push. |

Push delivery is secondary to persistence. A failed FCM send must not roll back, delete, or invalidate the persisted alert. No notification queue, delivery-tracking subsystem, quiet-hours system, or weekly scheduler is required in v1.

Push is attempted only after a newly persisted MEDIUM/HIGH alert. A deduplicated alert does not send again. Each current installation is attempted independently. Only FCM `UNREGISTERED` triggers conditional registration cleanup against the failed stored token; ambiguous or transient failures retain the registration.

### Push privacy

Lock-screen content must be generic:

```text
Title: RepoCare Health Alert
Body: New health information needs your attention.
```

Push notification display content must not contain biomarker names or values, HIGH/LOW lab flags, report details, diagnoses, or other sensitive health text. The optional data payload may contain routing identifiers only:

```text
alertId
sourceType
sourceId
```

The authenticated Alerts API returns the full in-app content. Device-token registration is defined in `shared/api-contracts/notifications.md`.

## Medical Report generation rules

`IMPLEMENTED` for current-attempt `COMPLETED`, `FAILED`, and `UNSUPPORTED` outcomes, retry cleanup, and report deletion cleanup. Alert persistence remains downstream and cannot change Medical Report truth.

### ABNORMAL_BIOMARKER

- Generate only after the source report is successfully `COMPLETED`.
- Count distinct canonical biomarker codes whose final backend flag is `LOW` or `HIGH`.
- Do not count `NORMAL`, null, or unclassified flags.
- Count a repeated canonical code once.
- Generate one alert per report, not one alert per abnormal biomarker.
- One to three distinct abnormal biomarkers produces `MEDIUM` severity.
- Four or more produces `HIGH` severity.
- Severity is application attention only. Do not infer clinical danger from distance outside a reference range and do not introduce critical-value thresholds.

### Processing outcomes

- `REPORT_PROCESSING_FAILED` uses `MEDIUM` severity.
- `REPORT_UNSUPPORTED` uses `LOW` severity.

## Deduplication and Medical Report lifecycle

The simple v1 dedup identity is:

```text
uid + reasonCode + sourceType + sourceId
```

No complex anti-spam framework is required.

- Before retrying a `FAILED` report, reconcile/remove the stale `REPORT_PROCESSING_FAILED` alert for that report.
- The Medical Reports rule remains unchanged: only `FAILED` reports are retryable.
- After retry, only alerts valid for the new final state remain or are generated.
- A retry that fails again may have a fresh valid failure alert under the same dedup/reconciliation rules.
- Deleting a Medical Report removes Health Alerts whose `sourceType` is `MEDICAL_REPORT` and whose `sourceId` is that report ID.
- Alert persistence or FCM failure must not change Medical Report processing truth or status.

## GET /api/v1/alerts

### Status

`IMPLEMENTED` with required `reasonCode` and approved v1 source-type validation.

Returns alerts owned by the authenticated user. By default it hides `DISMISSED` alerts and sorts by `createdAt` descending.

Legacy Firestore documents with a missing or blank `reasonCode` are excluded rather than exposed as valid v1 alerts or assigned an inferred reason.

Optional query parameters:

| Parameter | Values |
| --- | --- |
| `status` | `UNREAD`, `READ`, `DISMISSED` |
| `severity` | `LOW`, `MEDIUM`, `HIGH` |
| `sourceType` | Any approved v1 source type listed above |

Success: `200 OK` with `GetAlertsResponse`.

```json
{
  "success": true,
  "message": "Health alerts retrieved successfully.",
  "data": {
    "alerts": [
      {
        "alertId": "alert_001",
        "reasonCode": "ABNORMAL_BIOMARKER",
        "title": "Report results need attention",
        "message": "Some results in your completed report are outside their provided reference ranges.",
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

Errors: `401`, `403`, `422` for an invalid filter, and `500`.

## PATCH /api/v1/alerts/{alertId}/status

### Status

`IMPLEMENTED`.

Flutter may request only `READ` or `DISMISSED`. It cannot restore an alert to `UNREAD`.

Allowed transitions:

| Current | Requested | Result |
| --- | --- | --- |
| `UNREAD` | `READ` | Real transition. |
| `READ` | `READ` | Idempotent; do not rewrite timestamps. |
| `UNREAD` | `DISMISSED` | Real transition. |
| `READ` | `DISMISSED` | Real transition. |
| `DISMISSED` | `DISMISSED` | Idempotent; do not rewrite timestamps. |
| `DISMISSED` | `READ` | Invalid in v1. |

Timestamp rules:

- Set `readAt` on the first real transition to `READ`; do not rewrite it for idempotent `READ`.
- Set `dismissedAt` on the first real transition to `DISMISSED`; do not rewrite it for idempotent `DISMISSED`.
- Update `updatedAt` only on a real state change.
- `DISMISSED` is terminal in v1 and remains hidden from the default GET response.

Request:

```json
{
  "status": "READ"
}
```

Success: `200 OK` with the updated `AlertResponse`. Errors: `400` invalid transition/request, `401`, `403`, `404`, `422` validation failure, and `500`.

- `DISMISSED` → `READ` returns `400` with `message = "Validation failed."` and `errors[0] = {field: "status", message: "Dismissed alerts cannot be marked as read."}`.
- A missing, blank, `UNREAD`, or unknown requested status returns `422` (`Status must be READ or DISMISSED.`).
- The transition is decided and written in one Firestore transaction on the stored alert, so concurrent requests cannot move a `DISMISSED` alert back to `READ`. An alert deleted meanwhile (for example by deleting or retrying its report) returns `404`.

## Future source integrations

- `PROFILE_INCOMPLETE`: catalog-ready; completeness rule deferred until Profile implementation review.
- `DEVICE_LOW_BATTERY` and `DEVICE_DISCONNECTED`: catalog-ready; integrate with the Device lifecycle later.
- `SENSOR_SYNC_STALE`: catalog-ready; stale duration and trigger deferred. `INVALID` readings never count as valid alert evidence.
- `MEAL_HIGH_RISK`: catalog-ready; integrate with the provisional AI-team-owned Meal Analysis workflow later.

Core alert creation should remain callable by later source owners, without inventing their thresholds in Alerts Phase 0.

## Health Summary relationship

`healthAlerts` is the alert source of truth. `healthSummary.activeAlerts` is only a lightweight dashboard copy, read from `healthAlerts` each time Health Summary is computed on read. Active means `UNREAD` or `READ`, the same alerts as the default `GET /api/v1/alerts` view. Alerts does not call Health Summary, and no cache synchronization is needed. Alerts v1 does not depend on Health Summary completion.

## Related contracts

```text
shared/dto-specs/Alerts/AlertResponse.md
shared/dto-specs/Alerts/GetAlertsResponse.md
shared/dto-specs/Alerts/UpdateAlertStatusRequest.md
shared/api-contracts/notifications.md
shared/api-contracts/medical-reports.md
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
```

Potential `read-all` and unread-count endpoints remain future scope and are not part of v1.
