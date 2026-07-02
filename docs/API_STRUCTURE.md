# RepoCare API Structure

This document defines the global standards that every backend API in RepoCare must follow. All teams (Backend, Mobile, AI, and Hardware) must adhere to these conventions to ensure consistency across the system.

---

# Base URL

All backend APIs use the following base path:

```
/api/v1
```

Example:

```
/api/v1/auth/login
/api/v1/reports
/api/v1/profile
/api/v1/ai/chat
```

---

# Endpoint Groups

| Endpoint | Purpose |
|----------|---------|
| `/auth` | Authentication and session management |
| `/profile` | User profile and health profile |
| `/reports` | Medical report upload and management |
| `/ai-chat` | AI assistant conversations |
| `/trends` | Health trends and summaries |
| `/reminders` | Reminder management |
| `/meals` | Meal analysis |
| `/hardware` | Sensor and wearable communication |

---

# HTTP Methods

| Method | Purpose |
|---------|---------|
| GET | Retrieve resources |
| POST | Create resources |
| PUT | Replace an existing resource |
| PATCH | Partially update a resource |
| DELETE | Remove a resource |

---

# Standard Response Format

Every successful API response should follow this structure:

```json
{
  "success": true,
  "message": "Operation completed successfully.",
  "data": {},
  "errors": null,
  "timestamp": "2026-07-02T20:00:00Z"
}
```

Error responses should follow this structure:

```json
{
  "success": false,
  "message": "Validation failed.",
  "data": null,
  "errors": [
    {
      "field": "email",
      "message": "Email is required."
    }
  ],
  "timestamp": "2026-07-02T20:00:00Z"
}
```

---

# HTTP Status Codes

| Code | Meaning |
|------|---------|
| 200 | Success |
| 201 | Resource created |
| 204 | Success with no content |
| 400 | Bad request |
| 401 | Unauthorized |
| 403 | Forbidden |
| 404 | Resource not found |
| 409 | Conflict |
| 422 | Validation failed |
| 500 | Internal server error |

---

# Naming Conventions

## API Endpoints

- Use lowercase.
- Use nouns instead of verbs.
- Use plural resource names whenever appropriate.
- Use RESTful naming conventions.

Examples:

```
/reports
/reminders
/meals
```

---

## JSON Properties

All JSON properties must use **camelCase**.

Example:

```json
{
  "displayName": "John",
  "createdAt": "...",
  "reportType": "CBC"
}
```

---

## Firestore

Firestore collection names must use:

- lowercase
- snake_case
- plural

Example:

```
users
medical_reports
sensor_readings
chat_sessions
```

---

# Authentication

Protected endpoints must require:

```
Authorization: Bearer <JWT Token>
```

Authentication is handled using Firebase Authentication with backend-issued authorization.

---

# API Versioning

All endpoints must include the API version.

Current version:

```
/api/v1
```

Future versions must remain backward compatible whenever possible.

---

# General Rules

- Never expose Firestore document structures directly.
- Always communicate using DTOs.
- Keep request and response models explicit.
- Business logic belongs only in the backend.
- Mobile applications communicate only through REST APIs.
- AI and Hardware integrations must use documented API contracts.