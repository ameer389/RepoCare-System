# CurrentUserResponse DTO

## Purpose

Returned after the backend successfully verifies the Firebase ID Token.

This DTO provides the authenticated user's basic information and onboarding status.

---

# Fields

| Field | Type | Description |
|--------|------|-------------|
| uid | String | Firebase user identifier |
| email | String | User email address |
| displayName | String | User full name |
| profileCompleted | Boolean | Indicates whether the onboarding process has been completed |

---

# Example

```json
{
  "uid": "d4a91b28-3d2f-4a5d-bcf4-1f5e8a2d9c11",
  "email": "ahmed@example.com",
  "displayName": "Ahmed Ali",
  "profileCompleted": true
}
```

---

# Notes

- Returned by:

```
GET /api/v1/auth/me
```

- The backend verifies the Firebase ID Token before returning this DTO.

- If `profileCompleted` is `false`, the mobile application should redirect the user to the onboarding flow.

- If `profileCompleted` is `true`, the user is allowed to access the main application.