# Phase 9: remaining source-supported selector gaps

> This audit preserves dated implementation snapshots and original findings. The appended FINAL
> STATUS and AI implementation document describe the latest closure state.

## Implementation reconciliation (2026-10-03)

All fifteen audited identities are now implemented, in the five ordered batches below. The original
audit is retained as historical source provenance, not a statement of current selector coverage.
The bounded `MayoCanonicalSelectorRegistry` separates owning test IDs, metadata identity, content
identity, specimen/subtype, collision predicates, and intent/document/section allowlists. All gates
must pass; a failed registered rule cannot fall back to legacy acceptance. Existing selector scoring,
global section/specimen/intent/generic/contamination/comparison gates, deduplication and limits were
retained in that implementation. The later glucose-only partial-comparison correction is documented
in the retrieval closure audit.
The diagnostic matcher is not used to authorize evidence.

Implemented boundaries:

- Batch 1: HCT, LYMPH_ABS, MONO_ABS, EOS_ABS, BASO_ABS. CBC blood metadata and INTERPRETIVE
  REFERENCE_VALUES for REFERENCE only. HCT requires a named hematocrit subsection and percent units.
  Each absolute count requires its own named subsection and x 10(9)/L or x 10^9/L units, not percent
  units borrowed from another row. Headingless continuations, subset/function/tissue/urine material
  and definitions fail closed.
- Batch 2: SODIUM/NAS, POTASSIUM/KS, CHLORIDE/CL. Exact verified serum test ID and name required,
  independent of question specimen. Urine, sweat, vitamin K and incidental/salt evidence cannot
  replace the requested serum analyte.
- Batch 3: BUN/BUN, URIC_ACID/URIC, TOTAL_PROTEIN/TP. Exact serum test ownership plus nitrogen,
  uric-acid or total-protein content. BUN excludes ratios and bare urea. UREA's legacy rule was
  corrected to exclude BUN/urea nitrogen in both metadata and content. Uric crystals, urine tests,
  albumin-only evidence and fractions cannot substitute. Legitimate uric-acid urinary-excretion
  discussion within the serum source remains eligible.
- Batch 4: BICARBONATE/HCO3, CALCIUM/CA, PHOSPHORUS/PHOS. Serum bicarbonate, total calcium and
  inorganic phosphorus only. Blood-gas/calculated/pCO2, ionized-test, urine and phosphatase
  substitutions are rejected. Total-calcium explanation of bound and ionized fractions is retained.
- Batch 5: NON_HDL_C/LPSC1. Explicit non-HDL qualifier in the candidate, not HDL/LDL/VLDL components
  or ratios. INTERPRETIVE CLINICAL_INFORMATION for DEFINITION; CLINICAL_INFORMATION or INTERPRETATION
  for INTERPRETATION; REFERENCE_VALUES for REFERENCE. No specimen or preparation enablement.

For batches 2-4, DEFINITION and INTERPRETATION allow INTERPRETIVE CLINICAL_INFORMATION, USEFUL_FOR,
or INTERPRETATION; REFERENCE allows INTERPRETIVE REFERENCE_VALUES; SPECIMEN allows STANDARD
SPECIMEN_REQUIREMENTS or COLLECTION_INSTRUCTIONS with explicit serum content. BUN is narrower:
DEFINITION only CLINICAL_INFORMATION/USEFUL_FOR, plus REFERENCE and SPECIMEN; no INTERPRETATION.
No new rule supports GENERAL or PREPARATION. Reference chunks lacking required explicit identity
content may still be rejected; code coverage does not promise every source chunk will survive.

Coverage: validated canonical profiles 61/61 (unchanged), selector identities 40/61, remaining audited
source-supported selector gaps 0. The 21 intentionally unsupported codes are listed in the updated
drift document. ANC definition, fasting preparation, generic-RDW-to-RDW-CV and RDW-SD support are not
added. MCV/GGT/RDW-CV behavior is unchanged. The deterministic profile alias risk for Urea Nitrogen
remains outside scope; the separate selector BUN/UREA defect is fixed.

Each batch passed focused selector regression tests before the next was added (76, 95, 115, 134,
158 tests respectively). Expanded final focused coverage passed 323 tests, including 130 registry
cases and retrieval/privacy regressions. No cloud calls were performed during that implementation pass. At that stage live r2 retrieval
quality remained unverified; subsequent user-run validation is recorded in FINAL STATUS below.
Full backend `mvnw.cmd test`: BUILD SUCCESS, 1,274 tests, zero failures/errors/skips.
`git diff --check` passed; whitespace checks also covered the untracked implementation/test/docs files.

## Original audit snapshot

Audit only, 2026-10-03. At that point no selector, profile, retrieval, or diagnostic implementation changed.
The closed MCV/GGT/RDW-CV correction is preserved. Recommendations concern future enablement,
not current acceptance or proof of live retrieval quality.

## Evidence and scope

The exact fifteen are HCT, LYMPH_ABS, MONO_ABS, EOS_ABS, BASO_ABS, TOTAL_PROTEIN, BUN,
URIC_ACID, SODIUM, POTASSIUM, CHLORIDE, BICARBONATE, CALCIUM, PHOSPHORUS, NON_HDL_C.

All fifteen are in SelectiveIntentUnderstandingService.CANONICAL and survive the validated-profile
identity mapping. None has a selector metadata/content branch or broad-panel permission. Only BUN
has its own deterministic profile topic; the other fourteen lack exact deterministic recognition.
Incidental recognition of a component (e.g. HDL in non-HDL) is not recognition of the requested code.
The six-case diagnostic matcher does not cover any of these fifteen.

Sources inspected locally:

- `docs/MAYO_SELECTOR_CANONICAL_DRIFT.md` (starting matrix).
- `backend/src/test/resources/ai/rag-benchmark/v1/canonical-inventory-v1.tsv`
  (canonical aliases, panels, source statuses, page and intent provenance).
- `backend/src/test/resources/ai/rag-benchmark/v1/README.md` (provenance).
- `backend/target/mayo-audit-corrected/INTERPRETIVE-blocks.json` (actual extracted test text).
- `backend/target/mayo-audit-corrected/STANDARD-blocks.json` (actual specimen text).
- `backend/target/mayo-audit-corrected/summary.json` (extraction totals and source hashes).
- Production `MedicalQuestionProfile.java`, `SelectiveIntentUnderstandingService.java`, and
  `MayoEvidenceSelector.java` (identity mapping and gate architecture).

The extraction summary records 21,839 STANDARD plus 20,825 INTERPRETIVE chunks = 42,664.
STANDARD PDF SHA-256: d7f17080880c32b3ff3f9cd696f94c561a06c7bbda00325c4114a4b37c515fe7.
INTERPRETIVE PDF SHA-256: 91be8250efef14e73e7acb1c3c63553790f73cc9e36d54a250896a87ecbbb6aa.
These are existing provenance values, not freshly recomputed PDF hashes. The PDFs themselves were
not reread; the extracted blocks were. Target artifacts are local/ignored and should not be assumed
available in a fresh checkout. No vector results or selector acceptance were used as source proof.

## Per-identity findings

S/I below means STANDARD/INTERPRETIVE status. All rows: validated=YES, selector=NO;
deterministic=NO except BUN=YES. The recommendation is scoped to documented question types.
Risk statements are proposed matching constraints, not claims of additional source coverage.

| Canonical / panel | Known RepoCare aliases | Source evidence and relevant sections | Distinctions, units, and collision risk | Recommendation and rationale |
|---|---|---|---|---|
| HCT / CBC | HCT; Hematocrit; Haematocrit; PCV; Packed Cell Volume | A/S. CBC INTERPRETIVE pp1472-1473 explicitly labels HEMATOCRIT in REFERENCE_VALUES. STANDARD pp905-906 establishes whole blood EDTA for CBC, not an HCT explanation. | HGB and RBC are different measurements. Require full HEMATOCRIT heading or bounded HCT in the same reference subsection; percent/fraction is not a leukocyte percentage. PCV alone outside CBC is insufficient. No urine/serum substitution. | SAFE_TO_ENABLE, reference evidence only: exact named CBC subsection is narrow and unambiguous; do not infer definition support. |
| LYMPH_ABS / CBC | Absolute Lymphocyte Count; ALC; LYMPH#; LYM# | A/S. CBC INTERPRETIVE pp1477-1478, REFERENCE_VALUES: LYMPHOCYTES followed by x 10(9)/L ranges. STANDARD CBC whole blood EDTA pp905-906. | LYMPH_PCT, total WBC, other differential counts, and lymphocyte subset tests. Units must belong to the lymphocyte subsection, not an adjacent row. Bare ALC is not sufficient test identity. | NEEDS_SPECIAL_DISTINCTION: absolute count support is explicit through the named unit-bearing table; no definition claim. |
| MONO_ABS / CBC | Absolute Monocyte Count; MONO#; MON# | A/S. CBC INTERPRETIVE p1478, REFERENCE_VALUES names MONOCYTES and absolute-count units; STANDARD CBC pp905-906. | MONO_PCT, mononuclear-cell wording, other counts. Reject percent-only, unitless generic monocyte text, and unrelated MONO test names. Whole blood only. | NEEDS_SPECIAL_DISTINCTION: same-subsection absolute-unit binding required. |
| EOS_ABS / CBC | Absolute Eosinophil Count; AEC; EOS# | A/S. CBC INTERPRETIVE pp1478-1479, REFERENCE_VALUES names EOSINOPHILS and absolute-count units; STANDARD CBC pp905-906. | EOS_PCT, urine/tissue eosinophils, other counts. AEC acronym and x 10(9)/L elsewhere in the chunk do not establish identity. | NEEDS_SPECIAL_DISTINCTION: blood count, cell heading, and associated units must agree. |
| BASO_ABS / CBC | Absolute Basophil Count; BASO# | A/S. CBC INTERPRETIVE pp1479-1480, REFERENCE_VALUES names BASOPHILS and absolute-count units; STANDARD CBC pp905-906. | BASO_PCT, basophil activation/function tests. Require whole-blood differential context and associated count units; a basophil mention alone is insufficient. | NEEDS_SPECIAL_DISTINCTION: reference support only, with explicit absolute semantics. |
| TOTAL_PROTEIN / LFT | Total Protein; Protein Total; Serum Total Protein; TP | S/S. TP Protein, Total, Serum: STANDARD p2994 SPECIMEN_REQUIREMENTS, COLLECTION_INSTRUCTIONS, TRANSPORT_TEMPERATURE; INTERPRETIVE pp4635-4637 CLINICAL_INFORMATION, USEFUL_FOR, INTERPRETATION, REFERENCE_VALUES. Clinical text discusses serum total protein and individual protein contributions. | Urine/body-fluid protein, albumin, globulin, fractions and ratios. Concentration units alone cannot distinguish specimen or total from fraction. TP must be a test ID or qualified name, not a substring. | NEEDS_SPECIAL_DISTINCTION: total plus serum identity required. |
| BUN / KFT | BUN; Blood Urea Nitrogen; Urea Nitrogen | S/S. BUN Blood Urea Nitrogen (BUN), Serum: STANDARD p498 specimen/collection/transport; INTERPRETIVE pp828-829 CLINICAL_INFORMATION, USEFUL_FOR, REFERENCE_VALUES; no separate INTERPRETATION heading. | UREA, urine urea nitrogen, BUN/creatinine ratio. Source explains urea metabolism but the assay is nitrogen. Do not infer interchangeability or convert values from matching units. | NEEDS_SPECIAL_DISTINCTION: require BUN/nitrogen identity and serum; never use bare urea as the alias. |
| URIC_ACID / KFT | Uric Acid; Serum Uric Acid; Urate | S/S. URIC Uric Acid, Serum: STANDARD pp3529-3530 specimen/collection/transport; INTERPRETIVE pp5600-5602 clinical/useful/interpretation/reference. Text identifies the purine-metabolism product. | Urine uric acid, urate crystals, UREA/BUN. Serum source text legitimately discusses urinary excretion, so reject incompatible test metadata, not every urine mention. Units do not establish specimen. | NEEDS_SPECIAL_DISTINCTION: serum analyte identity and specimen gate. |
| SODIUM / KFT | Sodium; Serum Sodium; Na; Na+ | S/S. NAS Sodium, Serum: STANDARD p3222 specimen/collection/transport; INTERPRETIVE pp5054-5055 clinical/useful/interpretation/reference; identifies extracellular cation. | Urine sodium and sodium-containing compounds/reagents. Na substring/units are insufficient; serum and urine can share units. | NEEDS_SPECIAL_DISTINCTION: qualified analyte/test metadata and serum requirement. |
| POTASSIUM / KFT | Potassium; Serum Potassium; K; K+ | S/S. KS Potassium, Serum: STANDARD pp2923-2924 specimen/collection/transport; INTERPRETIVE pp4507-4508 clinical/useful/interpretation/reference; identifies intracellular cation. | Urine potassium and vitamin K. Single-letter K cannot authorize evidence; electrolyte units do not identify specimen. | NEEDS_SPECIAL_DISTINCTION: exact KS/qualified potassium metadata, serum predicate. |
| CHLORIDE / KFT | Chloride; Serum Chloride; Cl; Cl- | S/S. CL Chloride, Serum: STANDARD p768 specimen/collection/transport; INTERPRETIVE pp1251-1252 clinical/useful/interpretation/reference; describes extracellular anion. | Urine/sweat chloride and chloride salts. CL is meaningful as an exact test ID, not arbitrary text. Units cannot distinguish serum from sweat/urine. | NEEDS_SPECIAL_DISTINCTION: serum chloride identity, incompatible specimen exclusion. |
| BICARBONATE / KFT | Bicarbonate; Serum Bicarbonate; HCO3; CO2 Total | S/S. HCO3 Bicarbonate, Serum: STANDARD pp458-459 specimen/collection/transport; INTERPRETIVE pp780-782 clinical/useful/interpretation/reference. Text explicitly discusses bicarbonate, carbonate, dissolved CO2 and serum/plasma fraction. | Urine bicarbonate (inventory flags FBIUR), blood-gas pCO2 and calculated bicarbonate. CO2 alone is not equivalent to this test; pressure and concentration semantics differ. | NEEDS_SPECIAL_DISTINCTION: HCO3 serum test context; bound total-CO2 alias, exclude gas pressure/calculated subtype substitution. |
| CALCIUM / KFT | Calcium; Total Calcium; Serum Calcium; Ca | S/S. CA Calcium, Total, Serum: STANDARD p587 specimen/collection/transport; INTERPRETIVE pp965-966 clinical/useful/interpretation/reference. Clinical text discusses bound and ionized fractions within the total-calcium test. | Ionized calcium and urine calcium. Presence of ionized in clinical explanation is legitimate, but an ionized test cannot substitute. Units and Ca token do not establish total subtype. | NEEDS_SPECIAL_DISTINCTION: total serum identity must be established by owning test metadata. |
| PHOSPHORUS / KFT | Phosphorus; Phosphorous; Inorganic Phosphorus; Phosphate | S/S. PHOS Phosphorus (Inorganic), Serum: STANDARD pp2842-2843 specimen/collection/transport; INTERPRETIVE pp4373-4374 clinical/useful/interpretation/reference. Text explicitly identifies inorganic phosphate as the routinely measured fraction. | Urine phosphorus, organic phosphorus, phosphatase enzyme names and phosphate compounds. Require inorganic serum context; units alone insufficient. | NEEDS_SPECIAL_DISTINCTION: specimen and inorganic fraction gate. |
| NON_HDL_C / LIPID_PROFILE | Non-HDL; Non HDL; Non-HDL Cholesterol; NHDL; NHDL-C | N/S. LPSC1 Lipid Panel, Serum: INTERPRETIVE p3396 clinical definition, p3397 interpretation, pp3398-3399 named reference headings. Inventory lists CLINICAL_INFORMATION and REFERENCE_VALUES but extracted text also has explicit non-HDL interpretation. | HDL_C, LDL_C, VLDL_C, total cholesterol and cholesterol/HDL ratios. Preserve non- prefix across normalization; HDL substring or mg/dL is insufficient. Do not synthesize evidence by adding LDL and VLDL chunks. | NEEDS_SPECIAL_DISTINCTION: explicit non-HDL content under the serum lipid panel, including intent-specific sections. |

Counts: SAFE_TO_ENABLE=1; NEEDS_SPECIAL_DISTINCTION=14; SOURCE_AMBIGUOUS=0; DO_NOT_ENABLE=0.
No ambiguous row was forced into an enablement category: the source blocks and inventory establish
all fifteen exact measurements for the limited purposes above. Reference-only coverage does not
authorize definition answers, and these recommendations do not establish chunk-level completeness.

## Architecture recommendation (no implementation)

| Option | Maintainability / explicitness / testability | Safety and drift risks |
|---|---|---|
| A: more independent switch cases | Small immediate diffs; readable per identity; testable with fixtures. | Metadata/content aliases duplicate; broad-panel sets and rejection diagnostics can diverge again. Flattened metadata hides whether an alias came from test ID or panel. |
| B: bounded canonical selector registry | One immutable entry per enabled canonical identity; separate metadata and content predicates, owning tests/panels, specimen/subtype and intent constraints. Table-driven positive/negative fixtures. | Recommended for new identities, incrementally. A universal alias-union or code-equality accept rule would increase false positives. Registry membership is necessary, never sufficient. |
| C: keep selector orchestration, extract only common alias helpers | Least structural change; existing score/section/comparison/dedup behavior retained. | Reduces spelling duplication but leaves coverage and broad-panel drift; useful incremental step, insufficient as the full fifteen-code design. |

Recommend B within the current selector orchestration, initially for the next small batch only.
Keep existing proven rules unchanged during initial adoption; parity tests must precede any later
migration. Keep canonical validation authoritative, convert canonical/retrieval IDs explicitly, and
default unknown rules to rejection. Do not reuse the diagnostic matcher as authorization.
Keep fields separate: an exact test ID must not match a panel string; matching a broad panel requires
the requested analyte in that chunk. Unit predicates for differential tables must bind to a named
subsection and fail closed if chunking has separated the heading from its units.

The existing specimen gate does nothing for null or BLOOD profiles; fromValidated uses null specimen.
Future serum-only rules therefore need their own owning-test specimen constraints, not reliance on
the current question-specimen gate. Text about excretion or ionized fractions must not override the
owning test. Preserve section eligibility, multi-identity completeness, top-five limit and dedup.

## Proposed batches (not implemented)

Every batch requires offline positive and negative tests, then separately approved small r2 retrieval
verification before claiming live success. No live verification is authorized or performed here.

1. HCT, LYMPH_ABS, MONO_ABS, EOS_ABS, BASO_ABS (5): CBC reference tables. Require CBC/whole-blood
   ownership, exact subsection, REFERENCE_VALUES and local unit binding for absolute counts. Controls:
   HGB/RBC, each paired PCT code, other cell types, unitless/headingless chunks, activation/subset tests;
   ranges alone must fail definition requests. Inspect whether current chunks preserve headings.
2. SODIUM, POTASSIUM, CHLORIDE (3): serum electrolytes. Exact NAS/KS/CL or qualified serum analyte
   identity; appropriate clinical/reference/specimen section. Controls: urine, sweat chloride,
   compounds, vitamin K, single-letter incidental text and unrelated high-similarity chunks.
3. BUN, URIC_ACID, TOTAL_PROTEIN (3): serum analytes with misleading related names. Separate BUN/nitrogen,
   uric acid and total protein entries; no shared broad metabolic keyword gate. Controls: UREA,
   BUN/creatinine ratio, urine uric acid, urine/body-fluid protein, albumin/globulin fractions.
4. BICARBONATE, CALCIUM, PHOSPHORUS (3): serum assays needing explicit subtype constraints. Match
   HCO3 serum, total CA serum, inorganic PHOS serum and appropriate section; forbid pCO2/calculated
   substitution, ionized-test substitution, urine specimens and phosphatase/organic compound names.
5. NON_HDL_C (1): isolated lipid subtype change. LPSC1 plus explicit non-HDL text tied to clinical,
   interpretation or reference content. Controls: HDL-only, LDL-only, VLDL-only, ratios, generic lipid
   descriptions and combined component chunks without actual non-HDL evidence. Keep generic/direct
   LDL distinction and existing comparison completeness unchanged.

## Intentionally unsupported and audit qualifications

All fifteen remain unsupported in code until a later implementation task. Even then, leave HCT and
absolute-cell definitions unsupported unless explanatory source text is verified. Do not enable ANC
definition from ranges, fasting preparation from FGHTP, generic RDW as RDW-CV, or RDW-SD without
explicit evidence. Keep fasting/random, serum/urine creatinine, bilirubin fractions, LDL method,
absolute/percentage, RDW-CV/SD, MCV/MCH and GGT/ALP distinctions. Do not silently equate UREA with BUN.

The starting drift document's fifteen membership and 25 selector-supported count are consistent.
Its binary source column is not an intent support matrix: HCT/absolute counts are range support;
RDW ambiguity must not become exact-CV definition support. Deterministic YES means some alias support,
not coverage of every canonical alias. In particular BUN's canonical inventory alias "Urea Nitrogen"
lacks a BUN deterministic alias, while the UREA topic matches "urea"; this exposes a separate profile
coverage risk. The existing UREA selector also accepts BUN wording, despite separate canonical codes.
Both are follow-up risks, not changed in this audit. NON_HDL_C's inventory section list omits the
explicit interpretation found in the extracted LPSC1 block; source support remains supported.

## Verification

Focused selector/diagnostic safeguards only: MayoEvidenceSelectorRootCauseTests,
MayoR2DiagnosticSupportTests, Phase9FocusedRegressionTests. No production code changes, cloud calls,
indexing, migration, deployment or git publishing.

Result: 45 tests passed (5 root-cause, 2 diagnostic safeguards, 38 focused regression cases),
zero failures/errors/skips. `git diff --check` passed. Only this audit document was added.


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
