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

- fullName must not be empty.
- age must be greater than zero.
- gender must be one of the supported values.
- heightCm must be greater than zero.
- weightKg must be greater than zero.
- Lists may be empty but must not contain duplicate values.

---

# Notes

- Used by:

```
PUT /api/v1/profile
```

- Only authenticated users may update their own profile.
- All validation is performed by the backend.