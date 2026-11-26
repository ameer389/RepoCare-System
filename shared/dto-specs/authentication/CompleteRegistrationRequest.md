# CompleteRegistrationRequest DTO

## Purpose

This DTO is sent after a user successfully authenticates with Firebase and completes the onboarding process.

It contains the user's personal information, health profile, and personalization preferences.

---

# Fields

| Field | Type | Required | Description |
|--------|------|----------|-------------|
| fullName | String | Yes | User's full name |
| age | Integer | Yes | User's age |
| gender | String | Yes | MALE or FEMALE |
| heightCm | Double | Yes | Height in centimeters |
| weightKg | Double | Yes | Weight in kilograms |
| chronicConditions | List<String> | No | Selected chronic conditions |
| healthGoals | List<String> | No | Selected health goals |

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
    "HYPERTENSION"
  ],
  "healthGoals": [
    "MONITOR_VITAL_SIGNS",
    "UNDERSTAND_MEDICAL_REPORTS"
  ]
}
```

---

# Validation Rules

The same bounds apply to registration and to `PUT /api/v1/profile` (`UpdateProfileRequest`).

- fullName must not be blank and must be at most 100 characters.
- age must be between 1 and 120 (inclusive).
- heightCm must be between 50 and 250 (inclusive).
- weightKg must be between 2 and 400 (inclusive).
- gender must be one of:
  - MALE
  - FEMALE
- chronicConditions and healthGoals may be omitted or empty. When sent, each list:
  - has at most 20 items;
  - has no null or blank items, and each item is at most 100 characters;
  - has no duplicate values.

Any violation returns `422 Unprocessable Entity` with `message: "Validation failed."` and one entry per invalid field
in `errors` (for example `heightCm`, or `chronicConditions[0]` for a list item).

# Notes

- Stored profiles written before these rules may hold null or blank list items. They are dropped when the profile is
  read, so such a profile can still be read and repaired with `PUT /api/v1/profile`.
