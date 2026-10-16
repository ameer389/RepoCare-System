# Report Insights knowledge base tools

`docs/REPORT_INSIGHTS_CONTENT.md` is the only source of Report Insights texts. The backend reads
`backend/src/main/resources/insights/biomarker-insights.json`, which is generated from it. Never edit the JSON
by hand.

| Script | Purpose |
|--------|---------|
| `generate_biomarker_insights.py` | Builds the JSON from the content document (deterministic: same input, byte-identical output). |
| `verify_biomarker_insights.py` | Independently rebuilds every expected text from the document and compares it with the JSON. Prints every derived text for review. |

Both need Python 3.9+ and no extra packages. Run them from the repository root.

## After a content change

1. Edit `docs/REPORT_INSIGHTS_CONTENT.md` (texts, or the conversion markers such as `null → shared text`).
   For a content release, also change `VERSION` in `generate_biomarker_insights.py` and the expected version in
   the verifier and `BiomarkerInsightKnowledgeBaseTests`.
2. Generate:

   ```text
   python backend/tools/report-insights/generate_biomarker_insights.py
   ```

3. Verify (must end with `VERIFIED`; read the derived texts it prints):

   ```text
   python backend/tools/report-insights/verify_biomarker_insights.py
   ```

4. Run the backend tests from `backend/` (`mvnw.cmd test` on Windows, `./mvnw test` otherwise).
5. Review the JSON diff with the document diff in the same change.

## Conversion rules

The rules follow `docs/REPORT_INSIGHTS_V1_DESIGN.md` section 9 and `shared/domain/report-insights.md`
(Content source):

- `null → shared text` becomes JSON `null`.
- `Same text(s) as X` copies X's texts; `(replace "urea" with "BUN")` replaces "urea" with "BUN" in English and
  «اليوريا» with «BUN» in Arabic.
- Differential `_PCT` / `_ABS`: the `about` text gets the PCT or ABS ending from the Neutrophils entry; in `_PCT`
  low/high texts the percentage sentence goes right before the closing doctor sentence ("Your doctor can tell you
  what it means for you." / «طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.»), joined with single spaces. The
  generator fails if a `_PCT` text lacks that closing sentence. A `null` direction stays `null`.
- `sourcePages` are MedlinePlus paths without `medlineplus.gov/`; `none…` / `general…` sources become `[]`.
- Notes (lines starting with `>`), the review checklist, and the sources list are never copied.
- Every entry is written with `review: "REVIEWED"`.
