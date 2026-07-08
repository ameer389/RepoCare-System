# AnalyzeMealRequest DTO

## Purpose

Represents the multipart request used by Flutter to upload a meal image for analysis.

Flutter sends this request to the backend only.

Flutter must never upload the image directly to Firebase Storage.

The backend validates the image, stores it, analyzes it, and returns a structured informational result.

---

# Used By

```text
POST /api/v1/meals/analyze
```

---

# Content Type

```text
multipart/form-data
```

---

# Request Parts

| Part | Type | Required | Description |
|------|------|----------|-------------|
| image | File | Yes | Meal image uploaded by the user. |
| mealName | String | No | Optional user-provided meal name. |
| notes | String | No | Optional user notes about the meal. |

---

# Example

```text
image: meal.jpg
mealName: Lunch
notes: Homemade meal
```

---

# Validation Rules

The backend validates:

- Firebase ID Token.
- Image existence.
- Image file type.
- Image file size.
- Image readability.
- Optional meal name length.
- Optional notes length.

---

# Supported Image Types

Allowed image types:

```text
image/jpeg
image/png
image/webp
```

---

# Notes

- Flutter must send the image through the backend API.
- Flutter must not access Firebase Storage directly.
- Flutter must not call any AI provider directly.
- Backend owns image storage and meal analysis.
- Storage paths must not be returned to Flutter.