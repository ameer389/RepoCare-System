# Notification Registration API Contract

## Implementation status

Registration PUT/DELETE endpoints, embedded persistence, MEDIUM/HIGH best-effort backend FCM sending, and conditional `UNREGISTERED` cleanup: `IMPLEMENTED` on `main`. Flutter notification-client integration remains future work.

This contract defines the authenticated backend boundary used by Flutter to register an installation for Health Alert FCM delivery. Registration itself does not send push notifications.

## Ownership and storage

- The UID always comes from the verified Firebase principal.
- Flutter never sends or chooses another user's UID.
- Flutter never writes notification registrations directly to Firestore.
- Registrations are stored as a bounded embedded `notificationRegistrations[]` list in `users/{uid}`.
- There is no notification-registration Firestore collection.
- Backend writes to `users/{uid}` must preserve unrelated account and internal fields.
- The prototype supports at most five registrations per user.

Representative internal registration item:

```text
installationId
fcmToken
platform
createdAt
updatedAt
```

This internal Firestore shape is not a public Flutter persistence contract.

## PUT /api/v1/notifications/registration

Upserts the authenticated user's registration by `installationId`. Token refresh uses the same endpoint and updates the existing installation instead of creating a duplicate.

Request:

```json
{
  "installationId": "installation_abc123",
  "fcmToken": "<token>",
  "platform": "ANDROID"
}
```

Fields:

| Field | Required | Rules |
| --- | --- | --- |
| `installationId` | Yes | Opaque identifier generated for this app installation. It is not a Firebase UID, RepoCare health-device ID, or wearable ID. |
| `fcmToken` | Yes | Current FCM registration token for the installation. |
| `platform` | Yes | Nonblank platform label; the current prototype client uses `ANDROID`. `IOS` remains compatible future client scope. |

Success: `200 OK` using the standard RepoCare `ApiResponse` with `data: null`. No response DTO is required.

Rules:

- Upsert only within the authenticated user's `users/{uid}` document.
- If `installationId` already exists, update that registration, replace `fcmToken` with the current token, update `platform` when applicable, refresh `updatedAt`, and preserve the original `createdAt`.
- Updating an existing installation must not create a duplicate entry.
- If `installationId` is new and fewer than five registrations exist, add it.
- If `installationId` is new and five registrations already exist, do not reject solely because the list is full. Evict one registration, then add the new registration.
- Eviction order is oldest `updatedAt`, then oldest `createdAt`, then `installationId` in lexical order as the deterministic final tie-break.
- Storage must never exceed five registrations. This is an internal prototype constraint, not a health-device management model.

## DELETE /api/v1/notifications/registration/{installationId}

Idempotently removes only the matching installation belonging to the authenticated user. Flutter may call this endpoint for the current installation during logout.

Success: `200 OK` using the standard RepoCare `ApiResponse` with `data: null`.

- If the registration exists, remove it.
- If it is already absent, return the same successful response.
- The endpoint must never expose whether another user's registration exists.

## Invalid or stale registrations

The backend invokes conditional cleanup only after FCM definitively returns `UNREGISTERED`, matching the installation and failed stored token so a stale send result cannot delete a newer refreshed token. Ambiguous failures, including `INVALID_ARGUMENT`, do not remove registrations. V1 does not define speculative retry queues, delivery receipts, or complex delivery tracking.

## Security and privacy

- Every endpoint requires `Authorization: Bearer <Firebase ID Token>`.
- Backend ownership is derived from the verified principal.
- FCM tokens are backend-managed delivery metadata. Stored tokens must never be returned in API responses or written in full to application logs.
- Flutter sends an FCM token only to this authenticated registration endpoint and never reads `notificationRegistrations` directly from Firestore.
- Push display content and routing payload restrictions are defined in `shared/api-contracts/alerts.md`.

## Errors

| Status | Description |
| --- | --- |
| `400` | Malformed HTTP request. |
| `422` | Required registration field or installation identifier failed validation. |
| `401` | Authentication required. |
| `403` | Unauthorized operation. |
| `500` | Unexpected backend error. |

## Related contracts

```text
shared/api-contracts/alerts.md
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
```
