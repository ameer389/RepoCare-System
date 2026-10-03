# Mayo selector / canonical inventory drift audit

> This audit preserves dated implementation snapshots and original findings. The appended FINAL
> STATUS and AI implementation document describe the latest closure state.

## Current implementation coverage (2026-10-03)

Canonical selector coverage is now **40/61**, up from 25/61. All fifteen audited gaps are implemented
in `MayoCanonicalSelectorRegistry`, with the existing selector orchestration and global gates retained.
Registry membership does not authorize a candidate: owning test ID/name, content, specimen/subtype,
source document, section, intent and collision predicates must all agree.

| Newly supported code | Owning test | Bounded intent/source coverage |
|---|---|---|
| HCT | CBC | INTERPRETIVE REFERENCE_VALUES only; named hematocrit subsection with percent units |
| LYMPH_ABS | CBC | INTERPRETIVE REFERENCE_VALUES only; lymphocyte heading with local absolute-count units |
| MONO_ABS | CBC | Same, monocyte subsection |
| EOS_ABS | CBC | Same, eosinophil subsection |
| BASO_ABS | CBC | Same, basophil subsection |
| SODIUM | NAS | Serum; definition, interpretation, reference, specimen |
| POTASSIUM | KS | Serum; definition, interpretation, reference, specimen |
| CHLORIDE | CL | Serum, not sweat/urine/salts; definition, interpretation, reference, specimen |
| BUN | BUN | Serum urea nitrogen; definition, reference, specimen only, not UREA or ratios |
| URIC_ACID | URIC | Serum, not urine/crystals; definition, interpretation, reference, specimen |
| TOTAL_PROTEIN | TP | Total serum protein, not fractions; definition, interpretation, reference, specimen |
| BICARBONATE | HCO3 | Serum, not blood-gas/calculated/pCO2; definition, interpretation, reference, specimen |
| CALCIUM | CA | Total serum calcium, not ionized/urine; definition, interpretation, reference, specimen |
| PHOSPHORUS | PHOS | Inorganic serum phosphorus, not phosphatase/urine; definition, interpretation, reference, specimen |
| NON_HDL_C | LPSC1 | Explicit non-HDL; INTERPRETIVE definition, interpretation, reference only |

Serum educational/reference evidence is INTERPRETIVE; specimen evidence is STANDARD. Exact section
allowlists are documented in the remaining-gaps audit. No new rule supports PREPARATION or GENERAL.
CBC definitions are deliberately not enabled. Null question specimen does not bypass serum constraints.
UREA no longer accepts BUN/urea-nitrogen evidence, and BUN cannot accept bare UREA evidence.
UREA's existing code-level support is not a claim of corpus source support.

Remaining canonical codes without selector support (21): MCH, MCHC, NEUT_PCT, LYMPH_PCT, MONO_PCT,
EOS_PCT, BASO_PCT, RDW_SD, MPV, PDW_CV, PCT, BILIRUBIN_INDIRECT, GLOBULIN, AG_RATIO, AST_ALT_RATIO,
UREA_CREATININE_RATIO, BUN_CREATININE_RATIO, VLDL_C, CHOL_HDL_RATIO, LDL_HDL_RATIO,
GLUCOSE_POSTPRANDIAL_2H. Remaining source-supported selector gaps in the audited inventory: **0**.
This does not establish source support for all 61 identities. The later live verification status is
recorded in FINAL STATUS below; the historical matrix is not the current diagnostic matcher inventory.

## Historical matrix: before the fifteen-code implementation

The table and findings below preserve the audit baseline; selector N rows for the fifteen above and
the UREA/BUN alias defect are superseded by the current implementation section.
`V` means the validated profile accepts the canonical code;
`D` means deterministic question parsing has an alias for it. All 61 codes are allowlisted by validated
intent, but deterministic parsing and `MayoEvidenceSelector` each cover only a subset. `Diagnostic` is
the controlled six-case relevance labeler; it is not selector authorization. Source columns are
STANDARD/INTERPRETIVE and use `S` (supported), `A` (ambiguous), and `N` (not found).

| Canonical identity | Profile V/D | Diagnostic | Selector | Source S/I | Selector aliases or test identity evidence |
|---|---|---|---|---|---|
| HGB | Y/Y | N | Y | A/S | hemoglobin, haemoglobin, HGB; CBC plus explicit content |
| RBC | Y/Y | N | Y | S/S | red blood cell, RBC; CBC plus explicit content |
| HCT | Y/N | N | N | A/S | — |
| MCV | Y/N | Y | Y | A/S | MCV, mean corpuscular/cell volume; CBC plus explicit MCV content |
| MCH | Y/N | N | N | A/N | — |
| MCHC | Y/N | N | N | A/N | — |
| WBC | Y/Y | N | Y | S/S | white blood cell, WBC; CBC plus explicit content |
| PLT | Y/Y | N | Y | S/S | platelet, PLT; CBC plus explicit content |
| NEUT_PCT | Y/N | N | N | A/N | — |
| LYMPH_PCT | Y/N | N | N | A/N | — |
| MONO_PCT | Y/N | N | N | A/N | — |
| EOS_PCT | Y/N | N | N | A/N | — |
| BASO_PCT | Y/N | N | N | A/N | — |
| RDW_CV | Y/Y | Y | Y | A/A | explicit RDW-CV/RDW CV/RDWcv, or full term plus “coefficient of variation”; CBC requires same |
| RDW_SD | Y/Y | N | N | A/N | — |
| MPV | Y/N | N | N | A/N | — |
| PDW_CV | Y/N | N | N | A/N | — |
| PCT | Y/N | N | N | A/N | — |
| NEUT_ABS | Y/Y | Y | Y | A/S | ANC/absolute neutrophil variants; CBC plus explicit absolute-count text |
| LYMPH_ABS | Y/N | N | N | A/S | — |
| MONO_ABS | Y/N | N | N | A/S | — |
| EOS_ABS | Y/N | N | N | A/S | — |
| BASO_ABS | Y/N | N | N | A/S | — |
| ALT | Y/Y | N | Y | S/S | ALT, alanine aminotransferase |
| AST | Y/Y | N | Y | S/S | AST, aspartate aminotransferase |
| ALP | Y/Y | N | Y | S/S | ALP, alkaline phosphatase |
| GGT | Y/N | Y | Y | S/S | GGT, GGTP, gamma-glutamyltransferase variants |
| BILIRUBIN_TOTAL | Y/Y | N | Y | S/S | total bilirubin, bilirubin total |
| BILIRUBIN_DIRECT | Y/Y | N | Y | S/S | direct/conjugated bilirubin |
| BILIRUBIN_INDIRECT | Y/N | N | N | N/N | — |
| TOTAL_PROTEIN | Y/N | N | N | S/S | — |
| ALBUMIN | Y/Y | N | Y | S/S | albumin |
| GLOBULIN | Y/N | N | N | N/N | — |
| AG_RATIO | Y/N | N | N | N/N | — |
| AST_ALT_RATIO | Y/N | N | N | N/N | — |
| CREATININE | Y/Y | N | Y | S/S | creatinine excluding clearance |
| EGFR | Y/Y | N | Y | S/S | eGFR, glomerular filtration rate |
| UREA | Y/Y | N | Y | N/N | urea, BUN, blood urea nitrogen when profile identity is UREA |
| BUN | Y/Y | N | N | S/S | profile keeps BUN, but selector has no BUN branch |
| URIC_ACID | Y/N | N | N | S/S | — |
| SODIUM | Y/N | N | N | S/S | — |
| POTASSIUM | Y/N | N | N | S/S | — |
| CHLORIDE | Y/N | N | N | S/S | — |
| BICARBONATE | Y/N | N | N | S/S | — |
| CALCIUM | Y/N | N | N | S/S | — |
| PHOSPHORUS | Y/N | N | N | S/S | — |
| UREA_CREATININE_RATIO | Y/N | N | N | N/N | — |
| BUN_CREATININE_RATIO | Y/N | N | N | N/N | — |
| TOTAL_CHOLESTEROL | Y/Y | N | Y | S/S | total cholesterol/cholesterol total; lipid panel plus explicit content |
| TRIGLYCERIDES | Y/Y | N | Y | S/S | triglyceride; lipid panel plus explicit content |
| HDL_C | Y/Y | N | Y | S/S | HDL/high-density lipoprotein; lipid panel plus explicit content |
| LDL_C | Y/Y | N | Y | S/S | LDL/low-density lipoprotein; lipid panel plus explicit content |
| VLDL_C | Y/N | N | N | N/A | — |
| NON_HDL_C | Y/N | N | N | N/S | — |
| CHOL_HDL_RATIO | Y/N | N | N | N/N | — |
| LDL_HDL_RATIO | Y/N | N | N | N/N | — |
| GLUCOSE_FASTING | Y/Y | Y | Y | N/A | glucose metadata plus fasting evidence, excluding random metadata |
| GLUCOSE_RANDOM | Y/Y | Y | Y | S/S | glucose metadata plus random evidence, excluding fasting metadata |
| GLUCOSE_UNSPECIFIED | Y/Y | N | Y | A/S | glucose or blood sugar metadata |
| HBA1C | Y/Y | N | Y | S/S | HbA1c/A1c/glycated hemoglobin |
| GLUCOSE_POSTPRANDIAL_2H | Y/N | N | N | N/A | — |

## Findings

- Before correction, MCV and GGT were validated canonical identities and diagnostic matches but had no
  selector switch branch, so `supportsTopic` returned false unconditionally.
- Before correction, RDW-CV accepted generic “red cell distribution width” through both direct metadata
  matching and the CBC broad-panel content path. Percent units were not inspected by the selector; they
  came only from the separate corpus-support audit and do not establish definition adequacy.
- Source support and selector coverage are independent. Fifteen identities have source support in at least
  one document but no selector branch: HCT, LYMPH_ABS, MONO_ABS, EOS_ABS, BASO_ABS, TOTAL_PROTEIN, BUN,
  URIC_ACID, SODIUM, POTASSIUM, CHLORIDE, BICARBONATE, CALCIUM, PHOSPHORUS, and NON_HDL_C. This is 15,
  not a request to enable them without identity-specific safety analysis.
- Conversely, UREA has a selector branch even though the inventory reports no supported serum-urea source.
- The diagnostic matcher recognizes only NEUT_ABS, RDW_CV, MCV, GGT, GLUCOSE_FASTING, and GLUCOSE_RANDOM.
  Its output describes observed candidate relevance; it never authorizes selection.


## FINAL STATUS - Phase 9 closure update

The original findings above are preserved as history. The fifteen verified source-supported identities
were subsequently implemented and locally verified: HCT, LYMPH_ABS, MONO_ABS, EOS_ABS, BASO_ABS,
TOTAL_PROTEIN, BUN, URIC_ACID, SODIUM, POTASSIUM, CHLORIDE, BICARBONATE, CALCIUM, PHOSPHORUS,
NON_HDL_C. Current selector support is **40/61**; **zero verified source-supported selector gaps**
remain. The other **21** intentionally lack verified selector/source support, not Medical Reports
functionality. Do not force 61/61. HCT/absolute-count reference support does not imply definition support.

MCV/GGT live verification passed; generic RDW cannot establish RDW_CV definition. ANC definition,
RDW_SD Mayo support and fasting preparation remain source limitations. BUN and UREA are kept distinct.
The final 15-case live batch initially passed 13; Sodium and Non-HDL were corrected and confirmed in
the final-three report. Its glucose comparison remained source-partial but selected incompatible
specimens. The local correction and regression coverage were followed by the accepted glucose-only
live retest: three GLURA serum chunks, random-only coverage, no GLBF/GLUR1/GLSF/FGHTP, and
SOURCE_PARTIAL/MULTI_PARTIAL preserved. Final offline suite: 1,319 tests, zero failures/errors/skips
(2026-10-04). These are distinct source, selector and evaluation findings.

See [retrieval closure history](MAYO_RETRIEVAL_FINAL_CLOSURE.md) for finding -> correction -> verification,
and [current AI implementation](AI_CHAT_RAG_IMPLEMENTATION.md#phase-9-implemented-state-and-closure)
for the canonical current state. Historical counts and TODOs above are not outstanding implementation work.
