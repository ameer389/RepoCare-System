# UpdateProfileResponse DTO

## Purpose

Returned after the authenticated user successfully updates their profile.

---

# Fields

| Field | Type | Description |
|--------|------|-------------|
| success | Boolean | Indicates whether the update completed successfully. |
| message | String | Human-readable confirmation message. |
| updatedAt | String (ISO 8601) | Timestamp of the latest profile update. |

---

# Example

```json
{
  "success": true,
  "message": "Profile updated successfully.",
  "updatedAt": "2026-07-03T17:30:00Z"
}
```

---

# Notes

Returned by:

```
PUT /api/v1/profile
```

The response does not return the complete profile. Clients should request the profile again if they need refreshed data.