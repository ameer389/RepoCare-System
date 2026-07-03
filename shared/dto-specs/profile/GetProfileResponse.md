# GetProfileResponse DTO

## Purpose

Returned when the authenticated user requests their profile information.

This DTO contains the complete personal and health profile stored in RepoCare.

---

# Fields

| Field | Type | Description |
|--------|------|-------------|
| uid | String | Firebase user identifier |
| email | String | User email address |
| fullName | String | User's full name |
| age | Integer | User age |
| gender | String | MALE or FEMALE |
| heightCm | Double | Height in centimeters |
| weightKg | Double | Weight in kilograms |
| chronicConditions | List<String> | User chronic conditions |
| healthGoals | List<String> | User health goals |
| allergies | List<String> | Known allergies |
| medications | List<String> | Current medications |

---

# Example

```json
{
  "uid": "d4a91b28-3d2f-4a5d-bcf4-1f5e8a2d9c11",
  "email": "ahmed@example.com",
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
    "Monitor Blood Pressure"
  ],
  "allergies": [
    "Peanuts"
  ],
  "medications": [
    "Amlodipine"
  ]
}
```

---

# Notes

- Returned by:

```
GET /api/v1/profile
```

- Returned only for the authenticated user.

- All values are provided by backend services.

- Flutter must treat this DTO as read-only.
