# MealNoteResponse DTO

## Purpose

Represents one meal note inside a meal analysis result: a food category in the meal linked to one of the user's own flagged report results, with the approved general advice for it.

Meal notes are decided by the backend from the approved table in `shared/domain/meal-notes.md`. They are never written by the AI.

Meal notes are informational only. They do not diagnose, prescribe treatment, or say that a meal caused a result.

---

# Used By

```text
MealAnalysisResponse
GetMealAnalysesResponse
```

---

# Fields

| Field | Type | Nullable | Description |
|-------|------|----------|-------------|
| key | String | No | Stable note key from the approved table (for example `SUGARY_DRINK_SUGARS`). |
| kind | String | No | `LIMIT` (a food the source advises limiting) or `POSITIVE` (a food the source lists as part of a healthy diet). Only `LIMIT` notes make the meal `ATTENTION`. |
| text | String | No | The approved note text in the request language (`Accept-Language`). Arabic text wraps the date in Unicode directional isolates (U+2066 … U+2069). |
| biomarker | String | No | Canonical biomarker code the note refers to: `HBA1C`, `GLUCOSE_FASTING`, `LDL_C`, `TOTAL_CHOLESTEROL`, `TRIGLYCERIDES` or `HDL_C`. |
| reportDate | LocalDate | No | Date of the report that holds the result, `yyyy-MM-dd` (the report date or, without one, the upload date in Asia/Riyadh). |
| source | String | No | Localized name of the approved source: "WHO Healthy diet fact sheet" / "صحيفة وقائع النظام الغذائي الصحي، منظمة الصحة العالمية", or "Saudi Food and Drug Authority" / "الهيئة العامة للغذاء والدواء". |

---

# Example (English)

```json
{
  "key": "SUGARY_DRINK_SUGARS",
  "kind": "LIMIT",
  "text": "Your report from 2026-06-20 shows HbA1c above the reference range. WHO advises limiting free sugars to less than 10% of daily energy; sugary drinks are a main source. You may want to discuss your diet with your doctor.",
  "biomarker": "HBA1C",
  "reportDate": "2026-06-20",
  "source": "WHO Healthy diet fact sheet"
}
```

# Example (Arabic)

```json
{
  "key": "SUGARY_DRINK_SUGARS",
  "kind": "LIMIT",
  "text": "يُظهر تقريرك بتاريخ ⁦2026-06-20⁩ أن السكر التراكمي (HbA1c) أعلى من النطاق المرجعي. توصي منظمة الصحة العالمية بأن تكون السكريات الحرة أقل من 10% من الطاقة اليومية، والمشروبات المحلّاة من أبرز مصادرها. قد ترغب في مناقشة نظامك الغذائي مع طبيبك.",
  "biomarker": "HBA1C",
  "reportDate": "2026-06-20",
  "source": "صحيفة وقائع النظام الغذائي الصحي، منظمة الصحة العالمية"
}
```

---

# Notes

- Flutter shows `text` as returned, with `source` as a small caption. It may style the two kinds differently (for example a neutral icon for `POSITIVE`), but must not label any note "risk" or "خطر". It must not build its own note text, change the wording, or add advice.
- Flutter must not translate `text`; it sends `Accept-Language` and the backend returns the right language.
- The result value itself is never in the note.
- A meal never has two notes with the same `key`.
