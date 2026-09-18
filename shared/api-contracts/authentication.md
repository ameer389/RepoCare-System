# Authentication API Contract

## Overview

Authentication in RepoCare is handled using Firebase Authentication.

The mobile application authenticates users directly with Firebase using Email/Password authentication.

After successful authentication, the mobile application sends the Firebase ID Token to the backend. The backend verifies the token using Firebase Admin SDK before allowing access to protected resources.

The backend is responsible for authorization, business rules, user profile management, and access to Firestore.

---

# Authentication Flow

```
User
    │
    ▼
Flutter App
    │
    ▼
Firebase Authentication
    │
    ▼
Firebase ID Token
    │
    ▼
Spring Boot Backend
    │
    ▼
Firebase Admin SDK
    │
    ▼
Verified User
    │
    ▼
Business Logic
```

---

# Public Authentication

Handled directly by Firebase Authentication.

- User Registration
- User Login
- Password Reset
- Email Verification (Future)
- Google Sign-In (Future)

These operations do not require custom backend authentication endpoints.

---

# Backend Authentication Endpoints

## GET /api/v1/auth/me

### Purpose

Returns the authenticated user's information and registration status.

### Authentication

Required

Authorization Header

```
Authorization: Bearer <Firebase ID Token>
```

### Success Response

Status Code

```
200 OK
```

Response

```json
{
  "success": true,
  "message": "Authenticated successfully.",
  "data": {
    "uid": "...",
    "email": "...",
    "displayName": "...",
    "profileCompleted": true
  },
  "errors": null,
  "timestamp": "2026-09-19T09:00:00Z"
}
```

---

## POST /api/v1/auth/complete-registration

### Purpose

Creates the RepoCare user profile after Firebase account creation.

This endpoint is called only once after the user completes the onboarding screens.

### Authentication

Required

Authorization Header

```
Authorization: Bearer <Firebase ID Token>
```

### Request

See:

```
shared/dto-specs/authentication/CompleteRegistrationRequest.md
```

### Success Response

Status Code

```
201 Created
```

Example

```json
{
  "success": true,
  "message": "Registration completed successfully.",
  "data": {
    "profileCompleted": true
  },
  "errors": null,
  "timestamp": "2026-09-19T09:00:00Z"
}
```

Response DTO:

```text
shared/dto-specs/authentication/CompleteRegistrationResponse.md
```

---

# Authentication Rules

- Every protected endpoint requires a valid Firebase ID Token.
- Token verification is performed only by the backend.
- Flutter never communicates directly with Firestore.
- Business logic must never exist in the mobile application.
- User permissions are enforced by the backend.

---

# Future Endpoints

The following endpoints may be added in future releases.

- POST /api/v1/auth/refresh-session
- POST /api/v1/auth/logout
- DELETE /api/v1/auth/account
