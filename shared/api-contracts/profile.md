# Profile API Contract

## Overview

The Profile module is responsible for managing user personal information and health profile data.

Profile operations require a valid Firebase Authentication token.

All profile data is owned and managed by the backend.

---

# Endpoints

## GET /api/v1/profile

### Purpose

Returns the authenticated user's complete profile.

### Authentication

Required

Authorization Header

```
Authorization: Bearer <Firebase ID Token>
```

### Response

See:

```
shared/dto-specs/profile/GetProfileResponse.md
```

---

## PUT /api/v1/profile

### Purpose

Updates the authenticated user's personal and health information.

### Authentication

Required

Authorization Header

```
Authorization: Bearer <Firebase ID Token>
```

### Request

See:

```
shared/dto-specs/profile/UpdateProfileRequest.md
```

### Response

See:

```
shared/dto-specs/profile/UpdateProfileResponse.md
```

---

## GET /api/v1/profile/summary

### Purpose

Returns a lightweight profile summary used by the dashboard and AI context builder.

### Authentication

Required

Authorization Header

```
Authorization: Bearer <Firebase ID Token>
```

### Response

See:

```
shared/dto-specs/profile/ProfileSummaryResponse.md
```

---

# Profile Rules

- Every profile belongs to exactly one authenticated user.
- Users may only access their own profile.
- Profile updates must be validated by the backend.
- Flutter never communicates directly with Firestore.
- Health-related calculations must always be performed by backend services.

---

# Future Endpoints

The following endpoints may be added in future releases.

- PATCH /api/v1/profile/preferences
- PATCH /api/v1/profile/health-goals
- PATCH /api/v1/profile/chronic-conditions