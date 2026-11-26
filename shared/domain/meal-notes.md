# Meal Notes (Approved Table)

**Status: Approved by Ameer, 2026-11-26.** Every row below was reviewed line by line. Any change to a row, a sentence
or a source needs the same review and a new table version.

**Table version: v2**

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
shared/domain/health-summary.md
shared/domain/report-insights.md
shared/domain/ai-chat.md
```

---

# Rules

1. **Inputs.** The meal's detected food categories, and for each biomarker below the value from the user's newest
   `COMPLETED` report that holds a value for it, among the 20 newest `COMPLETED` reports whose effective date is
   inside the evidence window. Effective date and order are the Health Summary evidence rules
   (`shared/domain/health-summary.md`): report date, else upload date in Asia/Riyadh, newest first. Only that newest
   value's `flag` counts. Band and sensor readings are never used.
2. **Evidence window.** The same 24-month window as Health Summary (`EvidenceReports.EVIDENCE_WINDOW_MONTHS`): a
   report whose effective date is before today (Asia/Riyadh) minus 24 months, or that has no effective date, is never
   used for a note.
3. **Matching.** A row matches when the meal has at least one of the row's categories and at least one of the row's
   conditions holds. The note refers to the first condition that holds, in the order listed.
4. **One note per row**, in table order. A meal never has two notes with the same key.
5. **No match, no note.** No `COMPLETED` report in the window, no value, a `NORMAL` or `null` flag, or a flag in the
   other direction gives no note.
6. **Kinds.** Each row has a kind. `LIMIT`: the meal has a food that the source advises limiting. `POSITIVE`: the meal
   has a food that the source lists as part of a healthy diet. Only a `LIMIT` note makes the meal's `riskLevel`
   `ATTENTION`; a meal with `POSITIVE` notes only is `NO_ATTENTION` and still shows them.
7. **Stored once.** Notes are decided when the meal is analyzed and stored with the meal (key, biomarker, flag, report
   id, report date, range wording, table version). They are not recomputed when new reports arrive. The kind, the text
   and the source come from the current table at read time.
8. **Text.** Note text = finding sentence + " " + row text + " " + closing sentence, in the request language.
9. **Range wording.** A flag from the report's own range uses "the reference range". A flag from a standard range
   (`referenceSource` `TRUSTED_FALLBACK`, or `NONE` with a flag) uses "the standard reference range", as in
   `shared/domain/report-insights.md` (Flag-to-Text Mapping).
10. **Wording limits.** No causation, no diagnosis, no treatment, no doses or amounts to eat, no statement that the user
    has a condition, and never "risk", "danger" or "خطر". The UI label for `ATTENTION` is "انتباه" / "Attention".
11. **Sources.** Only the sources below.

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

Report codes are matched after the chat alias mapping (`HDL` → `HDL_C`, `LDL` → `LDL_C`, `CHOLESTEROL` /
`CHOLESTEROL_TOTAL` → `TOTAL_CHOLESTEROL`).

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
| SFDA | Saudi Food and Drug Authority | الهيئة العامة للغذاء والدواء | https://www.sfda.gov.sa/en/news/sfda-advises-wash-dates-well-eating ("SFDA Advises to Wash Dates Well Before Eating", 2022-04-20: dates "should be consumed in a reasonable way to avoid high blood sugar") |

---

# Table

| # | Key | Kind | Food categories | Conditions | English | Arabic | Source |
|---|-----|------|-----------------|------------|---------|--------|--------|
| 1 | SUGARY_DRINK_SUGARS | LIMIT | SUGARY_DRINK | HBA1C HIGH; GLUCOSE_FASTING HIGH; TRIGLYCERIDES HIGH | WHO advises limiting free sugars to less than 10% of daily energy; sugary drinks are a main source. | توصي منظمة الصحة العالمية بأن تكون السكريات الحرة أقل من 10% من الطاقة اليومية، والمشروبات المحلّاة من أبرز مصادرها. | WHO_HEALTHY_DIET |
| 2 | SWEETS_SUGARS | LIMIT | SWEETS_DESSERT | HBA1C HIGH; GLUCOSE_FASTING HIGH; TRIGLYCERIDES HIGH | WHO advises limiting free sugars to less than 10% of daily energy; sweets and desserts are a common source. | توصي منظمة الصحة العالمية بأن تكون السكريات الحرة أقل من 10% من الطاقة اليومية، والحلويات من مصادرها الشائعة. | WHO_HEALTHY_DIET |
| 3 | DATES_GLUCOSE | LIMIT | DATES | HBA1C HIGH; GLUCOSE_FASTING HIGH | Dates are naturally rich in sugar. The Saudi Food and Drug Authority advises eating them in moderate amounts. | التمر غني بالسكر الطبيعي، وتنصح الهيئة العامة للغذاء والدواء بتناوله بكميات معتدلة. | SFDA |
| 4 | REFINED_GRAINS_GLUCOSE | LIMIT | WHITE_RICE_REFINED_GRAINS, BREAD | HBA1C HIGH; GLUCOSE_FASTING HIGH | WHO lists whole grains, such as oats, whole wheat and brown rice, as part of a healthy diet; white rice and white bread are refined grains. | تُدرج منظمة الصحة العالمية الحبوب الكاملة، مثل الشوفان والقمح الكامل والأرز البني، ضمن النظام الغذائي الصحي، أما الأرز الأبيض والخبز الأبيض فهما من الحبوب المكررة. | WHO_HEALTHY_DIET |
| 5 | WHOLE_GRAINS_GLUCOSE | POSITIVE | WHOLE_GRAINS | HBA1C HIGH; GLUCOSE_FASTING HIGH | This meal includes whole grains, which WHO lists as part of a healthy diet. | تحتوي هذه الوجبة على حبوب كاملة، وتُدرجها منظمة الصحة العالمية ضمن النظام الغذائي الصحي. | WHO_HEALTHY_DIET |
| 6 | VEGETABLES_LEGUMES | POSITIVE | VEGETABLES, LEGUMES | HBA1C HIGH; GLUCOSE_FASTING HIGH; LDL_C HIGH; TOTAL_CHOLESTEROL HIGH | This meal includes vegetables or legumes. WHO advises eating at least 400 g of fruit and vegetables a day and lists legumes, such as lentils and beans, as part of a healthy diet. | تحتوي هذه الوجبة على خضروات أو بقوليات. توصي منظمة الصحة العالمية بتناول 400 غرام على الأقل من الفواكه والخضروات يوميًا، وتُدرج البقوليات، مثل العدس والفاصوليا، ضمن النظام الغذائي الصحي. | WHO_HEALTHY_DIET |
| 7 | FRIED_FAST_FOOD_FATS | LIMIT | FRIED_FOOD, FAST_FOOD | LDL_C HIGH; TOTAL_CHOLESTEROL HIGH; TRIGLYCERIDES HIGH; HDL_C LOW | WHO advises keeping saturated fat below 10% and trans fat below 1% of daily energy; fried foods and fast food can contain both. | توصي منظمة الصحة العالمية بأن تكون الدهون المشبعة أقل من 10% والدهون المتحولة أقل من 1% من الطاقة اليومية، وقد تحتوي الأطعمة المقلية والوجبات السريعة على كليهما. | WHO_HEALTHY_DIET |
| 8 | MEAT_SATURATED_FAT | LIMIT | RED_MEAT, PROCESSED_MEAT | LDL_C HIGH; TOTAL_CHOLESTEROL HIGH | WHO advises keeping saturated fat below 10% of daily energy; fatty meat and many processed meats are common sources. | توصي منظمة الصحة العالمية بأن تكون الدهون المشبعة أقل من 10% من الطاقة اليومية، واللحوم الدهنية وكثير من اللحوم المصنّعة من مصادرها الشائعة. | WHO_HEALTHY_DIET |
| 9 | FISH_NUTS_UNSATURATED_FAT | POSITIVE | FISH_SEAFOOD, NUTS_SEEDS | LDL_C HIGH; TOTAL_CHOLESTEROL HIGH; HDL_C LOW | This meal includes fish, nuts or seeds. WHO advises replacing saturated fats with unsaturated fats, such as those found in fish and nuts. | تحتوي هذه الوجبة على أسماك أو مكسرات أو بذور. توصي منظمة الصحة العالمية باستبدال الدهون المشبعة بالدهون غير المشبعة، مثل الموجودة في الأسماك والمكسرات. | WHO_HEALTHY_DIET |

The backend copy of this table is `meal/notes/MealNotesTable.java`. A test (`MealNotesTableParityTest`) fails when the
two differ in any key, kind, category, condition, sentence, name or source.

# Coverage notes

- No row covers `SALTY_SNACKS`, `DAIRY`, `EGGS`, `FRUIT`, `POULTRY` or `UNSWEETENED_DRINK`: none has an approved report
  biomarker and source wording to link to (blood pressure and ferritin are not report biomarkers in v1).
- Hemoglobin is not used: the v1 row for iron-containing foods was removed because the Saudi MOH Dietary Guidelines
  ("Healthy Food Palm") do not list meat, poultry, fish or legumes as iron sources (checked 2026-11-26; they name meat
  and beans as protein sources only).

# Change Log

| Date | Version | Change |
|------|---------|--------|
| 2026-11-26 | v1 | First table (10 rows), pending review. |
| 2026-11-26 | v2 | Approved by Ameer. Row 3 (`DATES_GLUCOSE`) now cites the Saudi Food and Drug Authority with new wording; row 10 (`IRON_FOODS_HEMOGLOBIN`) removed (source not confirmed); `kind` added (`LIMIT` / `POSITIVE`), and only `LIMIT` notes make a meal `ATTENTION`; reports older than the 24-month evidence window are not used. |
