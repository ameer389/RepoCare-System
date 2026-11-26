# UpdateProfileRequest DTO

## Purpose

Sent by Flutter when the authenticated user updates their personal or health profile.

This request contains all editable profile fields.

---

# Fields

| Field | Type | Required | Description |
|--------|------|----------|-------------|
| fullName | String | Yes | User full name |
| age | Integer | Yes | User age |
| gender | String | Yes | MALE or FEMALE |
| heightCm | Double | Yes | Height in centimeters |
| weightKg | Double | Yes | Weight in kilograms |
| chronicConditions | List<String> | No | User chronic medical conditions |
| healthGoals | List<String> | No | User health goals |
| allergies | List<String> | No | Known allergies |
| medications | List<String> | No | Current medications |

---

# Example

```json
{
  "fullName": "Ahmed Ali",
  "age": 22,
  "gender": "MALE",
  "heightCm": 175,
  "weightKg": 70,
  "chronicConditions": [
    "Hypertension"
  ],
  "healthGoals": [
    "Weight Loss",
    "Improve Sleep"
  ],
  "allergies": [
    "Peanuts"
  ],
  "medications": [
    "Vitamin D"
  ]
}
```

---

# Validation Rules

The same bounds apply to `PUT /api/v1/profile` and to registration (`CompleteRegistrationRequest`).

- fullName must not be blank and must be at most 100 characters.
- age must be between 1 and 120 (inclusive).
- gender must be one of the supported values (MALE or FEMALE).
- heightCm must be between 50 and 250 (inclusive).
- weightKg must be between 2 and 400 (inclusive).
- chronicConditions, healthGoals, allergies and medications may be omitted or empty. When sent, each list:
  - has at most 20 items;
  - has no null or blank items, and each item is at most 100 characters;
  - has no duplicate values.

Any violation returns `422 Unprocessable Entity` with `message: "Validation failed."` and one entry per invalid field
in `errors` (for example `heightCm`, or `allergies[0]` for a list item).

---

# Notes

- Used by:

```
PUT /api/v1/profile
```

- Only authenticated users may update their own profile.
- All validation is performed by the backend.
- Stored profiles written before these rules may hold null or blank list items. They are dropped when the profile is
  read, so the user can still open and save the profile.