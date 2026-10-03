# RepoCare RAG benchmark v1

This folder is a test-only, deterministic Phase 9 baseline. It does not change production routing,
ranking, collection selection, medical-report parsing, or API contracts.

## Provenance

- The 61-code inventory is a snapshot of the locked `BiomarkerCatalog` present on `origin/main` at
  the time of the audit. The catalog classes are not present in this AI branch, so the TSV deliberately
  does not introduce them into production.
- STANDARD SHA-256: `d7f17080880c32b3ff3f9cd696f94c561a06c7bbda00325c4114a4b37c515fe7`
- INTERPRETIVE SHA-256: `91be8250efef14e73e7acb1c3c63553790f73cc9e36d54a250896a87ecbbb6aa`
- STANDARD version used by the r2 migration: `2026-09-04-0055-CDT` (3,689 pages, 3,829 detected tests).
- INTERPRETIVE version used by the r2 migration: `2026-09-04-0052-CDT` (5,842 pages, 3,764 detected tests).
- The local r2 extraction audit produced 42,664 chunks: 21,839 STANDARD and 20,825 INTERPRETIVE.

The matrix was checked against the original local PDFs through the existing PDFBox extraction artifacts.
Test identity, actual content, section, and page were considered together. A name match alone was not
accepted. `SOURCE_AMBIGUOUS` is intentional where a broad test mentions a measurement but does not
establish an exact RepoCare identity (for example RDW versus RDW-CV).

## Dataset

`canonical-inventory-v1.tsv` has all 61 locked codes: CBC 23, LFT 12, KFT 13, LIPID_PROFILE 8,
and BLOOD_GLUCOSE 5. STANDARD status totals are 27 supported, 21 ambiguous, and 13 not found.
INTERPRETIVE totals are 37 supported, 4 ambiguous, and 20 not found.

`benchmark-cases-v1.tsv` contains 120 cases, including a sealed 30-case holdout. It has English,
formal Arabic, Saudi colloquial Arabic, and mixed-language questions. Seven gold labels remain
ambiguous and two general-health cases remain unverified; these are excluded from evidence-quality
claims rather than counted as successes.

The offline fixtures intentionally expose raw candidates and post-selection results. They cover ALT,
FGHTP versus fasting glucose, serum/urine/clearance creatinine, ANC versus percentage, RDW generic
CBC text, direct versus total bilirubin, and multi-measurement LDL/HDL and glucose questions.
Fixtures test selection only; they do not claim live vector-retrieval quality.

## Running

Focused offline tests:

```powershell
.\mvnw.cmd -Dtest=RagBenchmarkRunnerTests,MayoRetrievalEvaluatorTests,Phase9FocusedRegressionTests test
```

Generate the ignored offline report (test classpath): run `RagBenchmarkRunner` with no arguments.
Its output is `target/rag-benchmark/v1/offline-report.json`.

Controlled live mode exists for later approval only. It is read-only, uses the existing Gemini embedding
provider and the evaluator's explicit `mayoKnowledgeChunks_r2` repository, blocks personal retrieval,
does not call Claude, and caps a process at 12 questions. It additionally requires
`REPOCARE_RAG_BENCHMARK_LIVE=READ_ONLY_R2_APPROVED`. Do not set that variable during offline work.

## Proposed live batches

| Batch | Scope | Queries | Gemini calls | Firestore vector searches | Claude calls | Stop condition |
|---|---|---:|---:|---:|---:|---|
| A | One representative per panel | 5 | 5 | 5 | 0 | Any target/collection mismatch or wrong-test acceptance |
| B | Confirmed regressions | 10-12 | 10-12 | 10-12 | 0 | Two safety regressions or budget alarm |
| C | STANDARD- and INTERPRETIVE-specific intents | 10 | 10 | 10 | 0 | Source identity missing from diagnostics |
| D | Arabic, Saudi colloquial, and holdout wording | 10-12 | 10-12 | 10-12 | 0 | Material routing divergence requiring redesign |
| E | Remaining ambiguous/unresolved priority cases | Up to 12 | Up to 12 | Up to 12 | 0 | Evidence cannot resolve gold identity |
| F | Synthetic personal/HYBRID end-to-end | 5-8 | At most 8 | At most 8 | 5-8 | Any ownership, comparator, or stored-truth regression |

No dollar estimate is asserted here because current Gemini/Anthropic pricing was not verified during
this offline task. Before live execution, record the configured model prices, whether embedding input
has a minimum billable unit, Firestore vector-search read rules, and expected Claude input/output tokens.

## Phase 9 six-case r2 retrieval diagnostic

The fixed diagnostic batch contains ANC definition, RDW-CV definition, MCV definition, GGT definition,
fasting-glucose preparation/meaning, and fasting-versus-random glucose. It makes at most six Gemini
embedding calls (one per case), performs one top-12 read-only r2 vector search per call, applies the
existing selector, and writes `target/mayo-r2-diagnostic/phase9-six-case-report.json`. It never fans the
comparison case out into separate identity queries, constructs Anthropic, generates answers, or exposes
Firestore document IDs/paths. It is not a JUnit test and does not run under `mvnw test`.

Run only after reviewing the offline checks and explicitly approving the six cloud reads:

```powershell
$env:MAYO_R2_DIAGNOSTIC_6_APPROVED='MAYO_R2_DIAGNOSTIC_6_APPROVED'; .\mvnw.cmd -q -DskipTests test-compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=com.repocare.backend.ai.embedding.MayoR2DiagnosticRunner" "-Dexec.classpathScope=test"
```

## Phase 9 intent and closure status

Selective Claude-assisted intent understanding is implemented and live-validated, OFF by default.
Backend reconciliation, canonical identities, ambiguity and authorization remain authoritative; no
model-supplied UID/resource ownership is accepted. This supersedes the earlier proposed-only routing
fallback decision. The fixed historical six-case diagnostic above still uses one combined query;
production and final closure modes use the bounded per-identity planner.

Final state and ownership boundaries are maintained in
[AI Chat implementation](../../../../../../../docs/AI_CHAT_RAG_IMPLEMENTATION.md).
Selector coverage is 40/61 with zero verified source-supported gaps; the other 21 are intentionally
unsupported by the selector/source, unrelated to Medical Reports fallback coverage. MCV/GGT and
RDW_CV limitation were live-verified; the 15-case batch and Sodium/Non-HDL corrections are recorded
in the [closure audit](../../../../../../../docs/MAYO_RETRIEVAL_FINAL_CLOSURE.md).

The user-run `glucose-final-closure` is complete: one case, two Gemini embeddings and two read-only
VERIFIED_R2 searches, no Anthropic or answer generation. Its local source replay rejects body-fluid,
urine, CSF and FGHTP contamination while preserving random support and source partiality. The live
report confirms three GLURA serum chunks and SOURCE_PARTIAL/MULTI_PARTIAL. All live closure is
complete; historical commands are retained for provenance, not authorization to rerun any case. Generated
`target/` reports, logs and classpath files are not commit artifacts. Production remains on
`mayoKnowledgeChunks`. The capped glucose mode does not run under JUnit.

## Interpretation limits

- Offline routing and synthetic selection results are not live Firestore retrieval results.
- A zero result is classified using source support and diagnostics; it is never automatically a pass.
- DOT_PRODUCT is a ranking value, not a medical-confidence probability.
- Generation/Claude answer quality is a separate, later end-to-end track.

Final full offline suite (2026-10-04): **1,319 tests, 0 failures, 0 errors, 0 skips**.
The two public Mayo JSON source fixtures are explicitly exempted from the root JSON ignore rule;
generated diagnostic JSON, logs and classpath files remain excluded.
