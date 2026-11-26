# Meal Notes (Approved Table)

**Status: pending review by Ameer.** Every row below needs line-by-line approval before release. Until then the
backend ships this table as written.

**Table version: v1**

## Purpose

Meal notes link the food categories detected in a meal to the user's own flagged report results, with general
dietary advice from an approved source. The AI only identifies foods and their categories
(`shared/api-contracts/meal-analysis.md`, Food Categories). The backend decides every note deterministically from this
table. No note text is written by an AI.

Meal notes are informational only. They are not a diagnosis, not treatment, and never say that a meal caused,
raised or lowered a result.

## Related Documents

```text
shared/api-contracts/meal-analysis.md
shared/dto-specs/Meal-Analysis/MealNoteResponse.md
shared/domain/medical-reports.md
shared/domain/report-insights.md
shared/domain/ai-chat.md
```

---

# Rules

1. **Inputs.** The meal's detected food categories, and for each biomarker below the value from the user's newest
   `COMPLETED` report that holds a value for it (among the 20 newest `COMPLETED` reports, Health Summary evidence
   order: report date, else upload date in Asia/Riyadh, newest first). Only that newest value's `flag` counts. Band and
   sensor readings are never used.
2. **Matching.** A row matches when the meal has at least one of the row's categories and at least one of the row's
   conditions holds. The note refers to the first condition that holds, in the order listed.
3. **One note per row**, in table order. A meal never has two notes with the same key.
4. **No match, no note.** No `COMPLETED` report, no value, a `NORMAL` or `null` flag, or a flag in the other direction
   gives no note.
5. **Stored once.** Notes are decided when the meal is analyzed and stored with the meal (key, biomarker, flag, report
   id, report date, range wording, table version). They are not recomputed when new reports arrive.
6. **Text.** Note text = finding sentence + " " + row text + " " + closing sentence, in the request language.
7. **Range wording.** A flag from the report's own range uses "the reference range". A flag from a standard range
   (`referenceSource` `TRUSTED_FALLBACK`, or `NONE` with a flag) uses "the standard reference range", as in
   `shared/domain/report-insights.md` (Flag-to-Text Mapping).
8. **Wording limits.** No causation, no diagnosis, no treatment, no doses or amounts to eat, and never "risk",
   "danger" or "خطر". The UI label for a meal with notes is "انتباه" / "Attention".
9. **Sources.** Only the two sources below.

---

# Biomarkers

| Code | English name | Arabic name |
|------|--------------|-------------|
| HBA1C | HbA1c | السكر التراكمي (HbA1c) |
| GLUCOSE_FASTING | fasting blood glucose | سكر الدم الصائم |
| LDL_C | LDL cholesterol | الكوليسترول LDL |
| TOTAL_CHOLESTEROL | total cholesterol | الكوليسترول الكلي |
| TRIGLYCERIDES | triglycerides | الدهون الثلاثية |
| HDL_C | HDL cholesterol | الكوليسترول HDL |
| HGB | hemoglobin | الهيموغلوبين |

Report codes are matched after the chat alias mapping (`HEMOGLOBIN` → `HGB`, `HDL` → `HDL_C`, `LDL` → `LDL_C`,
`CHOLESTEROL` / `CHOLESTEROL_TOTAL` → `TOTAL_CHOLESTEROL`). Ferritin is not extracted in Medical Reports v1, so no row
uses it.

# Sentences

`{date}` is the report date as `yyyy-MM-dd` (in Arabic wrapped in U+2066 … U+2069). `{biomarker}` is the name above.

| Id | English | Arabic |
|----|---------|--------|
| FINDING_HIGH | Your report from {date} shows {biomarker} above the reference range. | يُظهر تقريرك بتاريخ {date} أن {biomarker} أعلى من النطاق المرجعي. |
| FINDING_LOW | Your report from {date} shows {biomarker} below the reference range. | يُظهر تقريرك بتاريخ {date} أن {biomarker} أقل من النطاق المرجعي. |
| FINDING_HIGH_STANDARD | Your report from {date} shows {biomarker} above the standard reference range. | يُظهر تقريرك بتاريخ {date} أن {biomarker} أعلى من النطاق المرجعي القياسي. |
| FINDING_LOW_STANDARD | Your report from {date} shows {biomarker} below the standard reference range. | يُظهر تقريرك بتاريخ {date} أن {biomarker} أقل من النطاق المرجعي القياسي. |
| CLOSING | You may want to discuss your diet with your doctor. | قد ترغب في مناقشة نظامك الغذائي مع طبيبك. |

# Sources

| Id | English | Arabic | Reference |
|----|---------|--------|-----------|
| WHO_HEALTHY_DIET | WHO Healthy diet fact sheet | صحيفة وقائع النظام الغذائي الصحي، منظمة الصحة العالمية | https://www.who.int/news-room/fact-sheets/detail/healthy-diet (free sugars < 10% of energy; saturated fat < 10%; trans fat < 1%; salt < 5 g/day; ≥ 400 g fruit and vegetables/day; whole grains, legumes, nuts in a healthy diet; replace saturated fats with unsaturated fats) |
| MOH_HEALTHY_FOOD_PALM | Saudi Ministry of Health, Healthy Food Palm | النخلة الغذائية الصحية، وزارة الصحة السعودية | Dietary Guidelines for Saudis "The Healthy Food Palm", Ministry of Health, issued January 2013 (moh.gov.sa) |

---

# Table

| # | Key | Food categories | Conditions | English | Arabic | Source |
|---|-----|-----------------|------------|---------|--------|--------|
| 1 | SUGARY_DRINK_SUGARS | SUGARY_DRINK | HBA1C HIGH; GLUCOSE_FASTING HIGH; TRIGLYCERIDES HIGH | WHO advises limiting free sugars to less than 10% of daily energy; sugary drinks are a main source. | توصي منظمة الصحة العالمية بأن تكون السكريات الحرة أقل من 10% من الطاقة اليومية، والمشروبات المحلّاة من أبرز مصادرها. | WHO_HEALTHY_DIET |
| 2 | SWEETS_SUGARS | SWEETS_DESSERT | HBA1C HIGH; GLUCOSE_FASTING HIGH; TRIGLYCERIDES HIGH | WHO advises limiting free sugars to less than 10% of daily energy; sweets and desserts are a common source. | توصي منظمة الصحة العالمية بأن تكون السكريات الحرة أقل من 10% من الطاقة اليومية، والحلويات من مصادرها الشائعة. | WHO_HEALTHY_DIET |
| 3 | DATES_GLUCOSE | DATES | HBA1C HIGH; GLUCOSE_FASTING HIGH | Dates are naturally rich in sugar, so the number eaten matters. The Healthy Food Palm advises moderate portions and a varied diet. | التمر غني بالسكر الطبيعي، لذا فإن عدد التمرات المتناولة مهم. وتوصي النخلة الغذائية الصحية بالاعتدال في الكميات وتنويع الطعام. | MOH_HEALTHY_FOOD_PALM |
| 4 | REFINED_GRAINS_GLUCOSE | WHITE_RICE_REFINED_GRAINS, BREAD | HBA1C HIGH; GLUCOSE_FASTING HIGH | WHO lists whole grains, such as oats, whole wheat and brown rice, as part of a healthy diet; white rice and white bread are refined grains. | تُدرج منظمة الصحة العالمية الحبوب الكاملة، مثل الشوفان والقمح الكامل والأرز البني، ضمن النظام الغذائي الصحي، أما الأرز الأبيض والخبز الأبيض فهما من الحبوب المكررة. | WHO_HEALTHY_DIET |
| 5 | WHOLE_GRAINS_GLUCOSE | WHOLE_GRAINS | HBA1C HIGH; GLUCOSE_FASTING HIGH | This meal includes whole grains, which WHO lists as part of a healthy diet. | تحتوي هذه الوجبة على حبوب كاملة، وتُدرجها منظمة الصحة العالمية ضمن النظام الغذائي الصحي. | WHO_HEALTHY_DIET |
| 6 | VEGETABLES_LEGUMES | VEGETABLES, LEGUMES | HBA1C HIGH; GLUCOSE_FASTING HIGH; LDL_C HIGH; TOTAL_CHOLESTEROL HIGH | This meal includes vegetables or legumes. WHO advises eating at least 400 g of fruit and vegetables a day and lists legumes, such as lentils and beans, as part of a healthy diet. | تحتوي هذه الوجبة على خضروات أو بقوليات. توصي منظمة الصحة العالمية بتناول 400 غرام على الأقل من الفواكه والخضروات يوميًا، وتُدرج البقوليات، مثل العدس والفاصوليا، ضمن النظام الغذائي الصحي. | WHO_HEALTHY_DIET |
| 7 | FRIED_FAST_FOOD_FATS | FRIED_FOOD, FAST_FOOD | LDL_C HIGH; TOTAL_CHOLESTEROL HIGH; TRIGLYCERIDES HIGH; HDL_C LOW | WHO advises keeping saturated fat below 10% and trans fat below 1% of daily energy; fried foods and fast food can contain both. | توصي منظمة الصحة العالمية بأن تكون الدهون المشبعة أقل من 10% والدهون المتحولة أقل من 1% من الطاقة اليومية، وقد تحتوي الأطعمة المقلية والوجبات السريعة على كليهما. | WHO_HEALTHY_DIET |
| 8 | MEAT_SATURATED_FAT | RED_MEAT, PROCESSED_MEAT | LDL_C HIGH; TOTAL_CHOLESTEROL HIGH | WHO advises keeping saturated fat below 10% of daily energy; fatty meat and many processed meats are common sources. | توصي منظمة الصحة العالمية بأن تكون الدهون المشبعة أقل من 10% من الطاقة اليومية، واللحوم الدهنية وكثير من اللحوم المصنّعة من مصادرها الشائعة. | WHO_HEALTHY_DIET |
| 9 | FISH_NUTS_UNSATURATED_FAT | FISH_SEAFOOD, NUTS_SEEDS | LDL_C HIGH; TOTAL_CHOLESTEROL HIGH; HDL_C LOW | This meal includes fish, nuts or seeds. WHO advises replacing saturated fats with unsaturated fats, such as those found in fish and nuts. | تحتوي هذه الوجبة على أسماك أو مكسرات أو بذور. توصي منظمة الصحة العالمية باستبدال الدهون المشبعة بالدهون غير المشبعة، مثل الموجودة في الأسماك والمكسرات. | WHO_HEALTHY_DIET |
| 10 | IRON_FOODS_HEMOGLOBIN | RED_MEAT, POULTRY, FISH_SEAFOOD, LEGUMES | HGB LOW | This meal includes foods that the Healthy Food Palm lists as sources of iron, such as meat, poultry, fish and legumes. | تحتوي هذه الوجبة على أطعمة تذكرها النخلة الغذائية الصحية مصادرَ للحديد، مثل اللحوم والدواجن والأسماك والبقوليات. | MOH_HEALTHY_FOOD_PALM |

The backend copy of this table is `meal/notes/MealNotesTable.java`. A test (`MealNotesTableParityTest`) fails when the
two differ in any key, category, condition, sentence, name or source.

# Review notes for Ameer

- Rows 3 and 10 cite the Healthy Food Palm. Its exact wording on dates and on iron sources was not checked against the
  MOH document in this session; confirm both against the PDF, or move them to WHO-only wording.
- Positive rows (5, 6, 9, 10) also make `riskLevel` `ATTENTION`, because the approved rule is "at least one note".
- No row covers `SALTY_SNACKS`, `PROCESSED_MEAT` salt, `DAIRY`, `EGGS`, `FRUIT` or `UNSWEETENED_DRINK`: none has an
  approved report biomarker to link to (blood pressure is not a report biomarker).

# Change Log

| Date | Version | Change |
|------|---------|--------|
| 2026-11-26 | v1 | First table (10 rows), pending review. |
