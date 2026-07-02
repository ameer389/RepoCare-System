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

- fullName must not be empty.
- age must be between 1 and 120.
- heightCm must be greater than 30.
- weightKg must be greater than 1.
- gender must be one of:
  - MALE
  - FEMALE
- chronicConditions may be empty.
- healthGoals may be empty.