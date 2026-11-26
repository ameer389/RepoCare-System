# AnalyzeMealRequest DTO

## Purpose

Represents the multipart request used by Flutter to upload a meal image for analysis.

Flutter sends this request to the backend only.

Flutter must never upload the image directly to Firebase Storage.

The backend validates and analyzes the image, stores it with the result, and returns a structured informational response.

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
- Exactly one non-empty image.
- Image file signature (JPEG, PNG, or WebP).
- Image file size of at most 5 MiB.
- Image readability: the image is decoded on the server; an image that cannot be decoded, or is larger than 50 megapixels, returns `400` with `errors[0] = {field: "image", message: "Meal image could not be read."}`.
- Per-user rate limit (20 per rolling hour, 50 per rolling day by default), checked after the rules above and before analysis; over the limit returns `429`.
- Optional meal name length of at most 200 characters.
- Optional notes length of at most 2000 characters.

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