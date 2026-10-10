# Health Summary Synthetic PDF Kit

Synthetic lab-report PDFs for manual Health Summary testing (Postman / app).

All reports are **synthetic**. They describe no real person, are printed as "RepoCare Synthetic Test Lab" / "Synthetic Test Patient", and carry the banner "SYNTHETIC TEST REPORT - NOT A REAL MEDICAL RECORD". Use them only with test accounts.

## Layout

| Path | Committed | Content |
|------|-----------|---------|
| `backend/src/test/resources/health-summary-kit/specs/*.json` | Yes | One spec per report: printed rows plus the expected parsed biomarkers |
| `backend/src/test/resources/health-summary-kit/README.md` | Yes | This file |
| `local-test-data/health-summary/pdfs/*.pdf` | No (git-ignored) | Generated PDFs |

Generator code is test-scope only: `backend/src/test/java/com/repocare/backend/report/testkit/`.

## Generate the PDFs (Windows)

From `backend/`:

```powershell
.\mvnw.cmd test -Dtest=HealthSummaryPdfKitTool
```

- Output: `local-test-data/health-summary/pdfs/` at the repo root.
- Custom output folder: add `-Dkit.out=C:\some\folder`.
- The tool re-reads each written PDF through the production native-PDF parsing path and prints the parsed biomarkers.

The normal suite (`.\mvnw.cmd test`) never writes files. `HealthSummaryPdfKitTests` renders every spec in memory and checks the detected panel and each biomarker's code, value, comparator and flag.

## Reports

Upload with `POST /api/v1/reports` (multipart: `file`, `reportType`, `reportDate`, optional `reportName`).

| PDF | `reportType` | Printed rows | Parsed result |
|-----|--------------|--------------|---------------|
| `LIPID_NORMAL.pdf` | `LIPID_PROFILE` | TC 180, HDL 55, LDL 100, TG 120 | All NORMAL. Derived non-HDL 125 |
| `LIPID_HIGH.pdf` | `LIPID_PROFILE` | TC 260, HDL 40, LDL 180, TG 200 | TC, LDL, TG HIGH; HDL NORMAL (reference 40-60). Derived non-HDL 220 |
| `LIPID_DIRECT_BOUNDED.pdf` | `LIPID_PROFILE` | TC 190, HDL 50, Non-HDL `<160` | TC, HDL NORMAL; `NON_HDL_C` comparator `LT`, flag null |
| `GLUCOSE_NORMAL.pdf` | `BLOOD_GLUCOSE` | HbA1c 5.4 % | NORMAL |
| `GLUCOSE_PREDIABETES.pdf` | `BLOOD_GLUCOSE` | HbA1c 6.0 % | HIGH |
| `GLUCOSE_DIAGNOSTIC.pdf` | `BLOOD_GLUCOSE` | HbA1c 7.2 % | HIGH |
| `GLUCOSE_DIABETIC_7_5.pdf` | `BLOOD_GLUCOSE` | HbA1c 7.5 % | HIGH |
| `FASTING_ONLY.pdf` | `BLOOD_GLUCOSE` | Fasting Blood Glucose 95 mg/dL | NORMAL |
| `CBC_NORMAL.pdf` | `CBC` | 15 CBC rows | All NORMAL |
| `CBC_3_FLAGS.pdf` | `CBC` | 15 CBC rows | HGB 11.0 LOW, WBC 13.5 HIGH, PLT 480 HIGH; others NORMAL |

All reference ranges are printed on the report (`referenceSource = REPORT`).

## Scenarios

- Use a separate test account per scenario.
- "Profile" = age 30, 175 cm, 70 kg (BMI 22.9) unless stated.
- `reportDate` is the Asia/Riyadh calendar date: "today" means today's date in Riyadh. Example: if today is 2026-10-10, "today - 12 months" is 2025-10-10 and "today - 30 months" is 2024-04-10 (outside the 24-month evidence window).
- Wait until each report is `COMPLETED` before reading the Health Summary.

| # | Setup | Uploads (`reportDate`) | Expected |
|---|-------|------------------------|----------|
| S1 | New account, no profile, no reports | none | Empty state: 3x `MISSING_PROFILE_DATA`, `INCOMPLETE`, no synthetic alert |
| S2 | Profile only | none | BMI `USED` 100; LIPIDS/GLUCOSE `NO_RECENT_RESULT`; `INCOMPLETE` |
| S3 | Profile | `LIPID_NORMAL.pdf` (today), `GLUCOSE_NORMAL.pdf` (today) | score 100, `GOOD` |
| S4 | S3 setup | S3 uploads + `CBC_3_FLAGS.pdf` (today) | score 100, `ATTENTION`, attentionItems [CBC, count 3] |
| S5 | Profile | `GLUCOSE_NORMAL.pdf` (today - 12 months), `GLUCOSE_DIAGNOSTIC.pdf` (today), `LIPID_NORMAL.pdf` (today) | GLUCOSE `RESULT_NOT_SCORABLE`, score null, `ATTENTION` [BLOOD_GLUCOSE] |
| S6 | Profile | `LIPID_HIGH.pdf` (today - 30 months) only | LIPIDS `NO_RECENT_RESULT`, `INCOMPLETE`, latest report still shown |
| S7 | Profile 175 cm / 95 kg (BMI 31.0) | none | BMI `USED` 30, `ATTENTION` [PROFILE_BMI] |
| S8 | Profile 175 cm / 85 kg (BMI 27.8) | none | BMI `USED` 70, `INCOMPLETE` (not `ATTENTION`) |
| S9 | Profile age 17 | none | 3x `AGE_NOT_ELIGIBLE` |
| S10 | Profile + chronicConditions `["Type 2 Diabetes"]` | `GLUCOSE_DIABETIC_7_5.pdf` (today), `LIPID_NORMAL.pdf` (today) | GLUCOSE `USED` 30, score round((100+100+30)/3) = 77 |
| S11 | Profile + chronicConditions `["Prediabetes"]` | same as S10 | GLUCOSE `RESULT_NOT_SCORABLE`, score null |
| S12 | Profile | `LIPID_DIRECT_BOUNDED.pdf` (today), `GLUCOSE_NORMAL.pdf` (today) | LIPIDS `RESULT_NOT_SCORABLE` (no derived fallback), score null |
| S13 | S4 account | none; dismiss its alert, then GET again | `activeAlerts` shrinks, status stays `ATTENTION` |
| S14 | S4 account | none; AI chat: "How is my health summary?" | Answer uses Heart Health Score + attention items |
| extra | Profile | `FASTING_ONLY.pdf` (today), `LIPID_NORMAL.pdf` (today) | GLUCOSE `USED` 100 from fasting, score 100 |

`CBC_NORMAL.pdf` and `GLUCOSE_PREDIABETES.pdf` are not used by a listed scenario. They are spares, for example a CBC report with no attention items, or HbA1c 6.0 % (glucose score 60 for a user without known diabetes).
