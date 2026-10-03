# Phase 9 retrieval closure: offline findings and final retest

Branch: feature/ai-provider-foundation. This document preserves earlier offline findings and later
user-run live results. No cloud execution, collection switch, indexing or migration was performed
by the current closure task. See FINAL STATUS below; old commands are historical, not instructions
to rerun closed Sodium/Non-HDL cases.

## Evidence inspected

- `backend/target/mayo-r2-diagnostic/selector-final-fifteen.json`
- `backend/target/mayo-r2-diagnostic/phase9-six-case-report.json`
- `backend/target/mayo-audit-corrected/INTERPRETIVE-blocks.json`
- `backend/target/mayo-audit-corrected/expected-chunks.json`
- `docs/MAYO_REMAINING_SELECTOR_GAPS_AUDIT.md`

Reports were parsed locally, not inferred from terminal summaries. The ignored source manifest was
projected into `backend/src/test/resources/ai/mayo-retrieval-closure-source.json`: six exact public
source chunks (NAS, LPSC1, GLURA clinical and interpretation), with test/section/page/part provenance
but no document keys, hashes, embeddings or credentials. No new source-support claim is made.

The saved reports intentionally omit text, part numbers and internal keys. Their metadata uniquely
matches the one-part sections in the local corrected manifest. This supports the reproduction below,
but cannot prove byte-for-byte equality with cloud documents without a new live read (not performed).

## Sodium: diagnostic set-adequacy defect, not a selector defect

Exact query: `task: question answering | query: sodium definition`.
Raw and selected identity coverage both `[SODIUM]`; final evidence count 2.
Old result: `RAW_COMPLETE`, `SELECTED_OUTSIDE_AUDITED_BOUNDARY`,
`INADEQUATE_SELECTED_BOUNDARY`, `SELECTED_BUT_INCOMPLETE`.

| Raw rank | Test / document / section | Score | Selector reason | Audit reason |
|---|---|---|---|---|
| 1 | NAS / INTERPRETIVE / CLINICAL_INFORMATION | 0.702680102907702 | ACCEPTED | AUDIT_BOUNDARY_MATCH |
| 2 | RNAUR / INTERPRETIVE / CLINICAL_INFORMATION | 0.6892135040320596 | BIOMARKER_MISMATCH | AUDIT_WRONG_TEST |
| 3 | NAU / INTERPRETIVE / CLINICAL_INFORMATION | 0.6872357345548629 | BIOMARKER_MISMATCH | AUDIT_WRONG_TEST |
| 4 | NAS / INTERPRETIVE / GENERAL | 0.6810216556878516 | GENERIC_EVIDENCE | AUDIT_UNSUPPORTED_QUESTION_SECTION |
| 5 | NAS / STANDARD / GENERAL | 0.6810216556878516 | GENERIC_EVIDENCE | AUDIT_WRONG_SOURCE_DOCUMENT |
| 6 | NAS / INTERPRETIVE / REFERENCE_VALUES | 0.6793209896043514 | SECTION_NOT_RELEVANT | AUDIT_UNSUPPORTED_QUESTION_SECTION |
| 7 | NAS / INTERPRETIVE / INTERPRETATION | 0.6702270520261933 | ACCEPTED | AUDIT_DEFINITION_NOT_ESTABLISHED |
| 8 | NAS / INTERPRETIVE / USEFUL_FOR | 0.669838657104899 | BIOMARKER_MISMATCH | AUDIT_NEIGHBOR_OR_INCIDENTAL_CONTENT |
| 9 | NAS / STANDARD / CPT_CODE_INFORMATION | 0.6669986062025944 | SECTION_NOT_RELEVANT | AUDIT_WRONG_SOURCE_DOCUMENT |
| 10 | NAS / STANDARD / SPECIMEN_REQUIREMENTS | 0.666705352122147 | SECTION_NOT_RELEVANT | AUDIT_WRONG_SOURCE_DOCUMENT |
| 11 | NAU / STANDARD / GENERAL | 0.6588966023278665 | GENERIC_EVIDENCE | AUDIT_WRONG_TEST |
| 12 | NAU / INTERPRETIVE / GENERAL | 0.6588966023278665 | GENERIC_EVIDENCE | AUDIT_WRONG_TEST |

Selected ranks 1 and 2 correspond to raw ranks 1 and 7. NAS clinical information, pp5054-5055,
explicitly establishes sodium as the primary extracellular cation. The interpretation on p5055
discusses symptoms and changes in sodium concentration. The audit's definition-verb heuristic did
not match that interpretation. Its aggregate rule then vetoed the entire set, including the sufficient
clinical definition. Potassium also selected two sections, but its interpretation matched the heuristic;
chloride selected only its clinical section. This was not missing sodium retrieval or a need for more
chunks. Urine tests remained rejected.

Correction: a source-owned, identity-matched INTERPRETATION chunk with clinical context can be labeled
`AUDIT_SUPPORTING_CONTEXT`. It contributes no standalone definition coverage and cannot make a case
adequate by itself. It does not invalidate another selected chunk that establishes the definition.
Wrong specimen, subtype, owning test and incidental content still invalidate selected evidence.
No sodium production rule was changed.

## Non-HDL: substring collision in selector AND diagnostic

Old query: `task: question answering | query: non hdl c clinical interpretation`.
Raw/selected coverage empty, evidence count 0, `EXPECTED_IDENTITY_NOT_RETRIEVED`,
`NO_EVIDENCE_SELECTED`, `INCOMPLETE`, `INDEXED_BUT_NOT_RETRIEVED`.

All retained candidates were inspected:

| Rank | Test | INTERPRETIVE section | Audit reason |
|---|---|---|---|
| 1 | CRMP1 | INTERPRETATION | AUDIT_WRONG_TEST |
| 2 | LPSC1 | INTERPRETATION | AUDIT_NEIGHBOR_OR_INCIDENTAL_CONTENT |
| 3 | HDCH | CLINICAL_INFORMATION | AUDIT_WRONG_TEST |
| 4 | CLDL1 | CLINICAL_INFORMATION | AUDIT_WRONG_TEST |
| 5 | HDCH | CLINICAL_REFERENCES | AUDIT_WRONG_TEST |
| 6 | LPSC1 | CLINICAL_INFORMATION | AUDIT_NEIGHBOR_OR_INCIDENTAL_CONTENT |
| 7 | NMRLP | INTERPRETATION | AUDIT_WRONG_TEST |
| 8 | LIPA1 | INTERPRETATION | AUDIT_WRONG_TEST |
| 9 | SDLDL | INTERPRETATION | AUDIT_WRONG_TEST |
| 10 | LDLD | INTERPRETATION | AUDIT_WRONG_TEST |
| 11 | LMPP | INTERPRETATION | AUDIT_WRONG_TEST |
| 12 | LMPP | CLINICAL_REFERENCES | AUDIT_WRONG_TEST |

All selector reasons were BIOMARKER_MISMATCH. LPSC1 scores were 0.7680572932916795 (interpretation)
and 0.7371833257001849 (clinical). The corrected local manifest has exactly one chunk for each:
clinical part 1, pp3396-3397; interpretation part 1, p3397. Both contain explicit non-HDL cholesterol.
The interpretation discusses the significance of non-HDL results at or above 220 mg/dL. Both also
contain the word `concentrations`, which contains the character sequence `ratio`.

Both `MayoCanonicalSelectorRegistry.nonHdl` and the independent audit used substring exclusion
`contains("ratio")`. Thus a ratio safeguard rejected real non-HDL material and the diagnostic
misclassified it as not retrieved. Pre-fix source replay: expected two selected chunks, actual zero.
After word-boundary exclusion of `ratio` and `ratios`, both exact source chunks survive and match the
audit boundary. HDL/LDL/VLDL-only chunks, actual ratios and unrelated LPSC1 text remain rejected.

This evidence does NOT establish a top-K, wrong-part, or embedding ranking defect. The exact cloud
bytes remain unverified as noted above. No top-K increase or test-wide acceptance was introduced.
The existing backend-only `MedicalQuestionProfile.display` retrieval map now spells NON_HDL_C as
`non-HDL cholesterol`. This is terminology hygiene, not a proven explanation of the failed live run.
It changes neither canonical identity nor intent understanding. No additional alias system was added.

## Multi-identity retrieval and source truth

Earlier exact combined query:
`task: question answering | query: fasting glucose random glucose definition comparison`.
Source status SOURCE_PARTIAL; raw `[GLUCOSE_RANDOM]`; selected `[]`; evidence 0; MULTI_PARTIAL.
Raw ranks 1-3 were GLURA interpretation/useful/clinical (COMPARISON_INCOMPLETE); rank 7 was urine
GLUR1 clinical (also COMPARISON_INCOMPLETE). The other rows were reference, specimen, collection,
general or transport material. GLURA INTERPRETIVE pp2489-2490 directly supports random glucose;
fasting appears in diagnostic criteria, not a dedicated fasting-definition/preparation source.

General fan-out is justified for independent retrieval coverage, not as proof that fasting source
support will improve. MayoRetrievalPlanner performs one safe query per profile identity for 2-4
identities, in deterministic sorted order. Single-identity and broad-topic requests retain one query.
More than four identities fails before embedding/search; no silent truncation or fallback query.
Each query retrieves at most 12 candidates: maximum 4 embeddings, 4 searches, 48 raw candidates.
Candidates are merged round-robin by original rank, deduplicated within source/document/version/
test/section/content/biomarker/panel, retaining the highest DOT_PRODUCT similarity and original
metadata. Different source documents are not conflated. The original complete profile goes to the
unchanged MayoEvidenceSelector; its completeness check and selected limit of 5 stay authoritative.

The diagnostic glucose matcher excludes urine and requires the appropriate owning glucose test.
Incidental fasting in FGHTP or in a random-glucose source cannot establish dedicated fasting coverage.
Source status remains independent of retrieval and selector fields. SOURCE_PARTIAL cannot become
SUCCESS/ADEQUATE even if both lexical concepts appear. The new top-level classification preserves
SOURCE_PARTIAL; evidenceAdequacy is PARTIAL_SOURCE_SUPPORT. Raw and selected coverage still expose
whether retrieval improved. No answer generation or source-support fabrication is involved.

## Historical final-three mode (subsequently executed by user)

`retrieval-final-3` reuses the exact SODIUM_DEFINITION and NON_HDL_C_INTERPRETATION cases from the
fifteen-case set and FASTING_VS_RANDOM_GLUCOSE from the six-case set. No other cases run.
Approval key AND value: `MAYO_R2_RETRIEVAL_FINAL_3_APPROVED`.
Collection VERIFIED_R2 only; read-only wrapper; no AiProvider, personal retrieval, or chat orchestration.

Exact maximum budget: **4 Gemini calls + 4 vector searches**, counted before each delegate call:
1 sodium, 1 non-HDL, 2 glucose. No retry or combined-query addition. Preflight verifies the plan budget.
Report: `backend/target/mayo-r2-diagnostic/retrieval-final-three.json`; existing file blocks execution.
`sanitizedEmbeddingQueries` contains actual transmitted queries; singular query is null for fan-out.
`rawTop12Candidates` is a compatibility preview; `rawMergedCandidates` retains all merged candidates
(maximum 24 for glucose). Neither contains embeddings, source keys, paths or hashes.

Expected sodium/non-HDL outcome: SUCCESS if the source-backed chunks are retrieved again.
Expected glucose outcome is conditional: safe SOURCE_PARTIAL/MULTI_PARTIAL is acceptable.
At that earlier stage, offline replay could not establish live rankings. The later saved live result
and current glucose-only follow-up are recorded below.

## Historical verification and invocation

Pre-fix reproduction: 2 source tests, 1 expected failure (LPSC1 selected 0 instead of 2).
Post-fix focused run: 345 passed. An additional supplementary-only sodium test is included in the
final full run. The first full run exposed 9 old combined-query assertions in intent integration tests;
only their retrieval expectations were updated to exact per-identity queries and call counts.
Classifier invocation, validation, routing and privacy assertions are unchanged.
Final `mvnw.cmd test`: **1,307 tests, zero failures/errors/skips, BUILD SUCCESS**.
Includes planner, query phrases, fan-out/merge/dedup/budgets, source replay, registry, FGHTP,
MCV/GGT/RDW-CV, glucose, intent, privacy and safety regressions.
`git diff --check` and whitespace checks on changed untracked files passed.

From repository root, with existing GEMINI_API_KEY and Google application-default credentials:

```powershell
Push-Location .\backend
try {
    .\mvnw.cmd -q "-DskipTests" test-compile dependency:build-classpath `
        "-Dmdep.includeScope=test" "-Dmdep.outputFile=target/retrieval-final3-classpath.txt"
    if ($LASTEXITCODE -ne 0) { throw "Diagnostic compilation failed." }
    $mayoClasspath = "target\test-classes;target\classes;" +
        (Get-Content -Raw target\retrieval-final3-classpath.txt).Trim()
    $env:MAYO_R2_RETRIEVAL_FINAL_3_APPROVED = "MAYO_R2_RETRIEVAL_FINAL_3_APPROVED"
    java -cp $mayoClasspath com.repocare.backend.ai.embedding.MayoR2DiagnosticRunner retrieval-final-3
    if ($LASTEXITCODE -ne 0) { throw "Diagnostic failed." }
}
finally {
    Remove-Item Env:\MAYO_R2_RETRIEVAL_FINAL_3_APPROVED -ErrorAction SilentlyContinue
    Pop-Location
}
```

At the earlier offline stage this command was prepared but not executed. The user subsequently
provided its report; see FINAL STATUS. The current task preserves old reports and performs no
commit/push/merge.


## Glucose correction snapshot - before the final live retest

### Finding and production root cause

The user-run `backend/target/mayo-r2-diagnostic/retrieval-final-three.json` is an ignored diagnostic
output, not a persistent architecture artifact. It records four embeddings/four searches across the
three cases. Sodium and Non-HDL are CLOSED: each SUCCESS / RAW_COMPLETE / SELECTED_COMPLETE /
ADEQUATE, two selected chunks; Sodium only NAS serum and Non-HDL only explicit LPSC1 evidence.
Do not rerun those cases.

Glucose was SOURCE_PARTIAL / RAW_PARTIAL / SELECTED_PARTIAL / PARTIAL_SOURCE_SUPPORT,
coverage `[GLUCOSE_RANDOM]`, five selected chunks, MULTI_PARTIAL. Selected ranks 4 and 5 were
GLBF (body fluid) and GLUR1 (urine), both ACCEPTED with empty diagnostic identity coverage.
The partial source label was expected; those selected specimens were not.

Actual path: `HybridRetrievalManager.retrieveMayo` -> `MayoRetrievalPlanner.retrieve` ->
`MayoEvidenceSelector.select` -> `score` -> `supportsTopic` -> legacy `metadataMatches`.
Neither glucose identity has a registered rule in `MayoCanonicalSelectorRegistry`. The legacy
matcher accepted glucose metadata plus incidental fasting/random words in content. GLBF could
therefore satisfy fasting while GLUR1 satisfied random. The multi-topic gate used the same permissive
matcher and could appear complete. `conflictingSpecimen` returned false for a null/BLOOD specimen;
the validated profile used by the diagnostic has null specimen. Question wording was not a safe
substitute for identity-owned specimen constraints.

`selectorAccepted` is actual production membership. `matchedCanonicalIdentities` is recomputed by
`MayoR2DiagnosticSupport` using an independent, stricter source-coverage matcher. Empty coverage is
not itself a universal defect: NAS interpretation and GLURA Useful For may be legitimate supporting
context without independently establishing the requested definition. No production path intentionally
checks that diagnostic field, and adding a blanket nonempty-coverage gate would break valid context.
This is a glucose-specific compatibility defect in legacy acceptance, not evidence that all supporting
context or all selector registrations are unsafe.

### Minimal correction and preserved boundaries

`supportsTopic` now applies glucose-specific compatibility before legacy matching for the two exact
identities. Owning names must identify glucose/blood sugar and blood/serum/plasma, with the requested
fasting/random qualifier and no opposite qualifier. Urine, fluid, CSF/spinal, saliva, sweat, tissue and
Ghrelin names are rejected; known GLBF/GLUR1/GLSF/FGHTP test IDs cannot masquerade as compatible.
Conflicting biomarker codes fail closed. A dedicated compatible serum/plasma preparation chunk can
still explicitly describe fasting glucose; that synthetic regression is not a claim of verified Mayo
fasting preparation support. Incidental fasting in GLURA never makes it fasting evidence.

The exact fasting/random comparison retains compatible one-sided evidence instead of discarding it
when fasting is absent. Other comparisons retain the existing completeness gate. Opposite-measurement
checks no longer veto an identity that is itself requested in this comparison. Diagnostic coverage
continues to distinguish source evidence from supporting context and preserves SOURCE_PARTIAL /
MULTI_PARTIAL; no SUCCESS or fasting coverage is manufactured. Sodium, Non-HDL and the registry's
supporting-context rules are unchanged.

Public-source fixture `backend/src/test/resources/ai/mayo-glucose-closure-source.json` contains 13
bounded GLURA/GLBF/GLUR1/GLSF sections from the existing local corrected manifest, with source-page
provenance and no document keys, hashes, vectors or credentials. It reproduces source content behind
the observed metadata; the saved live report omits text, so byte-for-byte cloud equality is not claimed.

### Local verification

The final focused offline pass: **364 tests, 0 failures, 0 errors, 0 skips, BUILD SUCCESS**.
Command from `backend/`:

```powershell
.\mvnw.cmd -o "-Dtest=MayoGlucose*Tests,MayoCanonicalSelectorRegistryTests,MayoClosureSourceTests,MayoEvidenceSelectorRootCauseTests,MayoR2Diagnostic*Tests,MayoR2Final15DiagnosticTests,MayoRetrieval*Tests,Phase9FocusedRegressionTests,HybridRetrievalManagerTests,RagBenchmarkRunnerTests" test
```

It covers new source replay/production-manager regressions, glucose-only mode/preflight/budgets,
all 130 registry cases, existing supporting context, BUN/UREA, MCV/MCH, GGT/ALP, RDW_CV/RDW_SD,
ABS/PCT, electrolytes, Non-HDL and maximum-four-identity fan-out. The first development run exposed
three assertion/fixture mismatches and one missing synthetic principal; these were corrected before
this passing run. No live diagnostic was executed.

Validated DEFINITION replay selects the three compatible GLURA sections, with only random identity
coverage; incompatible specimens are rejected. The unchanged deterministic parser prioritizes the
word "fasting" as PREPARATION for this English wording; its manager regression retains only eligible
GLURA preparation-context evidence. The live mode intentionally reuses the fixed validated DEFINITION
profile, isolating selector/retrieval validation from intent validation. This task does not redesign routing.

### Historical user-run glucose-only mode (now completed)

Mode: `glucose-final-closure`. Approval key and exact value:
`MAYO_R2_GLUCOSE_FINAL_CLOSURE_APPROVED`. One case only: FASTING_VS_RANDOM_GLUCOSE.
The production planner performs two identity queries. Hard guards stop before a third embedding or
search delegate call. Explicit VERIFIED_R2 only, read-only vector repository, no Anthropic construction,
answer generation, personal retrieval, migration, indexing or cloud writes. Existing output blocks a
rerun; preserve the report instead of overwriting it. Only local diagnostic JSON is written.

From repository root, with existing `GEMINI_API_KEY` and Google application-default credentials:

```powershell
Push-Location .\backend
$previousGlucoseApproval = $env:MAYO_R2_GLUCOSE_FINAL_CLOSURE_APPROVED
try {
    .\mvnw.cmd -o -q "-DskipTests" test-compile dependency:build-classpath `
        "-Dmdep.includeScope=test" "-Dmdep.outputFile=target/glucose-final-closure-classpath.txt"
    if ($LASTEXITCODE -ne 0) { throw "Diagnostic compilation failed." }
    $glucoseClasspath = "target\test-classes;target\classes;" +
        (Get-Content -Raw target\glucose-final-closure-classpath.txt).Trim()
    $env:MAYO_R2_GLUCOSE_FINAL_CLOSURE_APPROVED = "MAYO_R2_GLUCOSE_FINAL_CLOSURE_APPROVED"
    java -cp $glucoseClasspath com.repocare.backend.ai.embedding.MayoR2DiagnosticRunner glucose-final-closure
    if ($LASTEXITCODE -ne 0) { throw "Glucose diagnostic failed." }
}
finally {
    $env:MAYO_R2_GLUCOSE_FINAL_CLOSURE_APPROVED = $previousGlucoseApproval
    Pop-Location
}
```

Output: `backend/target/mayo-r2-diagnostic/glucose-final-closure.json` (generated; do not commit).
Expected safe result, provided GLURA is retrieved: SOURCE_PARTIAL / RAW_PARTIAL / SELECTED_PARTIAL /
PARTIAL_SOURCE_SUPPORT; coverage `[GLUCOSE_RANDOM]`; MULTI_PARTIAL; two embeddings/two searches;
selected evidence compatible with random serum glucose only. Exact live evidence count is not promised.
No GLBF, GLUR1, GLSF or FGHTP may be selected. A missing/random retrieval failure must be reported,
not converted into success. At that stage the report and final full suite were pending; both have
subsequently completed as recorded below. Do not rerun the live command.

For production collection, comparator propagation and Amir/Osama merge coordination, see
[AI implementation](AI_CHAT_RAG_IMPLEMENTATION.md#shared-contracts-and-merge-coordination).


## Final Git closure (2026-10-04)

READY_FOR_COMMIT, subject to user review before any staging/commit/push. No unresolved local closure
blocker remains. This is not automatic merge/deployment approval. Shared integration dependencies
below require Amir/Osama review during merge. No merge, staging, commit, push, cloud call, migration,
indexing or deployment was performed in final local closure.

### Final glucose live verification

The saved user-run `backend/target/mayo-r2-diagnostic/glucose-final-closure.json` was read locally.
It records r2 baseline 42,664 and exactly two Gemini embeddings/two vector searches, no Anthropic
construction or answer generation. FASTING_VS_RANDOM_GLUCOSE:

| Field | Final value |
|---|---|
| classification | SOURCE_PARTIAL |
| retrievalOutcome | RAW_PARTIAL |
| selectorOutcome | SELECTED_PARTIAL |
| evidenceAdequacy | PARTIAL_SOURCE_SUPPORT |
| selectedIdentityCoverage | [GLUCOSE_RANDOM] |
| multiMeasurementStatus | MULTI_PARTIAL |
| finalEvidenceCount | 3 |

All three selected records are GLURA, Glucose, Random, Serum: INTERPRETATION and CLINICAL_INFORMATION
establish random identity coverage; USEFUL_FOR is compatible same-test supporting context with empty
coverage. No GLBF, GLUR1, GLSF or FGHTP is selected. Body-fluid, urine, CSF and unrelated fasting
contamination are closed. Fasting source insufficiency remains partial, as accepted by the user.
Fan-out did not manufacture source support. Sodium/Non-HDL remain closed and were not rerun.

### Final local verification and privacy

One complete offline invocation: `backend/mvnw.cmd -o test`, run from `backend/`.
**1,319 tests, 0 failures, 0 errors, 0 skips; BUILD SUCCESS.** This includes intent, provider,
privacy/security, registry, planner, glucose/source replay and existing backend tests. Test doubles
and local HTTP test boundaries are not live provider calls. No standalone live tool was invoked.
`git diff --check` passed; additional whitespace checks include untracked source/docs/fixtures.

Tracked source and candidate commit files were checked for key material, service-account JSON,
local user paths and accidental artifacts. No real credentials or raw personal health records were
found. Environment-variable names and explicit fake leak-test strings are not secrets. The only
private-key marker match is an existing rejection-test input, not a private key. Public source JSON
fixtures contain Mayo text and provenance only. Generated reports, logs, classpaths, compiled output
and local Gradle caches are excluded; there are no tracked target/class/log/credential artifacts.

Flutter contains no Mayo Firestore/provider access. Backend services retain authentication/ownership
and deterministic personal retrieval. Intent schema validation disallows model-selected UIDs/resource
ownership; personal retrieval uses the authenticated principal. API DTOs contain no embedding vectors,
Mayo raw document structure or Firestore paths. User messages, validated assistant text and bounded references
are persisted, not provider response envelopes or diagnostic output. Diagnostic tools stay on the
test classpath and write local output under ignored target directories.

Production remains `mayoKnowledgeChunks`; explicit evaluation uses `mayoKnowledgeChunks_r2`.
The r2 corpus baseline is 42,664. Intent remains OFF by default. No switch or index/migration rerun is
required for this commit. A production-r2 switch requires separate approval.

### Documentation and teammate preservation

The detailed canonical AI state is in AI_CHAT_RAG_IMPLEMENTATION.md. ARCHITECTURE.md contains an
AI-only additive flow; FIREBASE_STRUCTURE.md contains an addition only under mayoKnowledgeChunks.
All original content in both shared files was verified intact. API_STRUCTURE.md is unchanged because
Phase 9 did not change external endpoint/DTO contracts. Historical audit findings and test counts are
preserved as dated snapshots, with final verified status appended. Shared Medical Reports, Trends,
Alerts, frontend and hardware documentation was not rewritten.

### Shared integration review

Available-ref comparison only: origin/main 8f2d1e6; merge base
2627988f2f0cc941ff9fe7343352c8a499636c7d. No fetch/merge/conflict resolution.
Paths below are repository-relative; backend Java paths use their full suffix for clarity.

| File(s) | AI change / reason | Owner and merge action |
|---|---|---|
| `.gitignore` | Two exact public-source fixture exceptions; otherwise tests lose resources in a fresh checkout | Amir: preserve main ignore rules, add only these exceptions; do not allow all JSON |
| `backend/src/main/resources/application.yml` | Default-OFF intent property | Amir: combine AI with main medical-reports/firebase configuration under one repocare mapping; do not overwrite multipart/extraction settings |
| `backend/src/main/java/com/repocare/backend/ai/context/MedicalReportBiomarkerContext.java` | Comparator-aware context; legacy constructor yields null | Amir/Faisal: propagate main report DTO comparator without changing report truth |
| `backend/src/main/java/com/repocare/backend/ai/context/BiomarkerHighlightContext.java` | Comparator-aware Health Summary context | Amir/Faisal: coordinate upstream summary DTO/document propagation; do not infer EQ |
| `backend/src/main/java/com/repocare/backend/ai/chat/PersonalizedGroundingComposer.java` | Render EQ/LT/LTE/GT/GTE, withhold ambiguous numeric meaning when comparator missing | Amir/Faisal: preserve stored value/unit/range/flag and main canonical contracts |
| `backend/src/test/java/com/repocare/backend/ai/context/PersonalContextRetrievalServiceTests.java` and `backend/src/test/java/com/repocare/backend/ai/chat/PersonalizedGroundingComposerTests.java` | Null/comparator semantics and ownership regressions | Amir/Faisal: update expected upstream propagation only when implemented; retain no-assumed-EQ safeguards |
| `backend/src/main/java/com/repocare/backend/ai/AnthropicAiProvider.java`, `backend/src/main/java/com/repocare/backend/ai/AnthropicProviderException.java`, `backend/src/test/java/com/repocare/backend/ai/AnthropicAiProviderTests.java` | Bounded failure metadata and stop_reason=max_tokens rejection | Osama: manually review shared-provider compatibility and retain sanitization/token accounting |
| `backend/src/main/java/com/repocare/backend/ai/retrieval/SelectiveIntentUnderstandingService.java`, `backend/src/main/java/com/repocare/backend/ai/retrieval/HybridRetrievalManager.java` | Shared provider invocation and backend-owned intent/retrieval | Faisal/Osama/Amir: preserve AiProvider abstraction, classifier bound, auth checks and OFF default |
| `backend/src/main/java/com/repocare/backend/ai/chat/ConversationQuestionResolver.java`, `backend/src/main/java/com/repocare/backend/aichat/AiChatMessageService.java` and their changed tests | Safe follow-up/clarification/personal grounding | Faisal/Amir: preserve session ownership, response safety and deterministic facts |
| `backend/src/main/java/com/repocare/backend/ai/knowledge/mayo/persistence/FirestoreMayoVectorKnowledgeRepository.java` and its test | Explicit evaluation collection constructor | Faisal/Amir: preserve production default; do not globally substitute r2 |
| `docs/ARCHITECTURE.md`, `docs/FIREBASE_STRUCTURE.md`, `docs/AI_CHAT_RAG_IMPLEMENTATION.md` | AI subsystem and ownership reconciliation | Amir/Faisal: merge by section; preserve teammate schemas and architecture |

The unchanged `AiProvider.java` interface is shared Osama ownership; never replace it wholesale.
The unchanged `PersonalContextRetrievalService.java` still uses null-comparator compatibility
constructors on this branch. Main's `report/dto/BiomarkerResponse.java` supplies valueComparator;
main's `healthsummary/dto/BiomarkerHighlightResponse.java` currently does not. Reconcile those
upstream contracts explicitly. Medical Reports owns canonical identity/value/unit/comparator/range/
LOW-NORMAL-HIGH truth; Mayo is explanatory only. These are merge dependencies, not new feature work
or unresolved commit blockers. AI-only extraction/selector/planner/tests have no same-path changes
on available main and can be reviewed as one coherent unit; semantic compatibility still needs testing.

Current working-tree paths also changed on main: `.gitignore`, `backend/src/main/resources/application.yml`,
`docs/ARCHITECTURE.md`, `docs/FIREBASE_STRUCTURE.md`.
Broader already-committed AI-branch/main overlaps, outside this closure working tree:
`README.md`, `backend/pom.xml`, `backend/src/main/java/com/repocare/backend/common/exception/GlobalExceptionHandler.java`,
`backend/src/test/java/com/repocare/backend/RepoCareBackendApplicationTests.java`,
`backend/src/test/java/com/repocare/backend/auth/AuthControllerIntegrationTests.java`,
`backend/src/test/java/com/repocare/backend/profile/ProfileControllerIntegrationTests.java`,
`backend/src/test/java/com/repocare/backend/security/SecurityIntegrationTests.java`,
`docs/API_STRUCTURE.md`, `docs/CODE_CONVENTIONS.md`, `docs/DEPLOYMENT.md`, `docs/PROGRESS.md`,
`docs/TEAM_OWNERSHIP.md`, `shared/README.md`, `shared/domain/ai-chat.md`.
Amir should reconcile these against newer main, preserve shared contracts/security handling and rerun
integration tests after the eventual merge. A same-path overlap is not a proven textual conflict.

### Evaluation tooling disposition

Keep deterministic tests, source fixtures, benchmark TSVs, package-private diagnostic bridges and
bounded manual evaluators. The one-call shape canary is reusable provider/schema troubleshooting,
not accidental scratch; it records structural categories, never raw provider output. Corpus boundary
audit, offline migration reconciliation and read-only inventory tools are reusable test infrastructure,
not instructions to rerun migration/indexing. Manual cloud entry points remain opt-in and do not run
as JUnit tests. No temporary-debug source file or unrelated changed file was identified.

Recommend one coherent commit:
`feat(ai): close Phase 9 intent and Mayo retrieval validation`


### Exact final changed-file inventory and recommended commit set

Every file below is recommended for the single closure commit. Categories are mutually exclusive.
The two source JSON fixtures were previously hidden by the blanket JSON ignore rule; only their exact
paths are now allowed. `.gitignore` is REQUIRED_TEST because it makes those regression resources
available in fresh checkouts. No broad JSON exception was introduced.

A. REQUIRED_PRODUCTION: 20, B. REQUIRED_TEST: 33, C. REQUIRED_DOCUMENTATION: 7, D. REQUIRED_EVALUATION_TOOLING: 14. Total: 74.

| Classification | Repository-relative file |
|---|---|
| B. REQUIRED_TEST | `.gitignore` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/AnthropicAiProvider.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/AnthropicProviderException.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/chat/ConversationQuestionResolver.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/chat/PersonalizedGroundingComposer.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/context/BiomarkerHighlightContext.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/context/MedicalReportBiomarkerContext.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/knowledge/mayo/MayoPageCleaner.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/knowledge/mayo/MayoSectionDetector.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/knowledge/mayo/MayoTestBoundaryDetector.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/knowledge/mayo/PdfBoxMayoDocumentExtractor.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/knowledge/mayo/persistence/FirestoreMayoVectorKnowledgeRepository.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/retrieval/HybridRetrievalManager.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/retrieval/IntentClarificationRequiredException.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/retrieval/MayoCanonicalSelectorRegistry.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/retrieval/MayoEvidenceSelector.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/retrieval/MayoRetrievalPlanner.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/retrieval/MedicalQuestionProfile.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/ai/retrieval/SelectiveIntentUnderstandingService.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/java/com/repocare/backend/aichat/AiChatMessageService.java` |
| A. REQUIRED_PRODUCTION | `backend/src/main/resources/application.yml` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/AnthropicAiProviderTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/LiveAnthropicProviderAccess.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/LiveAnthropicProviderAccessTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/chat/ConversationQuestionResolverTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/chat/PersonalizedGroundingComposerTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/context/PersonalContextRetrievalServiceTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/embedding/MayoGlucoseFinalClosureTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/embedding/MayoR2DiagnosticRunner.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/embedding/MayoR2DiagnosticRunnerTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/embedding/MayoR2Final15DiagnosticTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/embedding/MayoRetrievalEvaluator.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/embedding/MayoRetrievalEvaluatorTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/embedding/MayoRetrievalFinalThreeTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/embedding/RagBenchmarkRunner.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/embedding/RagBenchmarkRunnerTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/knowledge/mayo/MayoBoundaryAudit.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/knowledge/mayo/MayoBoundaryRegressionTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/knowledge/mayo/MayoCorpusMigrationDryRun.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/knowledge/mayo/MayoCorpusMigrationDryRunTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/knowledge/mayo/MayoFirestoreInventory.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/knowledge/mayo/MayoFirestoreInventoryTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/knowledge/mayo/PdfBoxMayoDocumentExtractorTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/knowledge/mayo/persistence/FirestoreMayoVectorKnowledgeRepositoryTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/AnthropicIntentHttpBoundaryIntegrationTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/HybridRetrievalManagerTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/retrieval/LiveIntentOnlyEvaluator.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/LiveIntentOnlyEvaluatorTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/retrieval/LiveIntentShapeCanary.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/MayoCanonicalSelectorRegistryTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/MayoClosureSourceTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/MayoEvidenceSelectorRootCauseTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/retrieval/MayoFinal15EvidenceAudit.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/MayoGlucoseClosureTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/retrieval/MayoR2DiagnosticSupport.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/MayoR2DiagnosticSupportTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/MayoRetrievalPlannerTests.java` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/java/com/repocare/backend/ai/retrieval/MedicalQuestionProfileDiagnostics.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/Phase9FocusedRegressionTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/SelectiveIntentUnderstandingIntegrationTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/ai/retrieval/SelectiveIntentValidationDiagnosticsTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/aichat/AiChatMessagePrivacyIntegrationTests.java` |
| B. REQUIRED_TEST | `backend/src/test/java/com/repocare/backend/aichat/AiChatMessageServiceTests.java` |
| B. REQUIRED_TEST | `backend/src/test/resources/ai/mayo-glucose-closure-source.json` |
| B. REQUIRED_TEST | `backend/src/test/resources/ai/mayo-retrieval-closure-source.json` |
| C. REQUIRED_DOCUMENTATION | `backend/src/test/resources/ai/rag-benchmark/v1/README.md` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/resources/ai/rag-benchmark/v1/benchmark-cases-v1.tsv` |
| D. REQUIRED_EVALUATION_TOOLING | `backend/src/test/resources/ai/rag-benchmark/v1/canonical-inventory-v1.tsv` |
| C. REQUIRED_DOCUMENTATION | `docs/AI_CHAT_RAG_IMPLEMENTATION.md` |
| C. REQUIRED_DOCUMENTATION | `docs/ARCHITECTURE.md` |
| C. REQUIRED_DOCUMENTATION | `docs/FIREBASE_STRUCTURE.md` |
| C. REQUIRED_DOCUMENTATION | `docs/MAYO_REMAINING_SELECTOR_GAPS_AUDIT.md` |
| C. REQUIRED_DOCUMENTATION | `docs/MAYO_RETRIEVAL_FINAL_CLOSURE.md` |
| C. REQUIRED_DOCUMENTATION | `docs/MAYO_SELECTOR_CANONICAL_DRIFT.md` |

Excluded category E (GENERATED_ARTIFACT_EXCLUDE): every path under `backend/target/` and
`mobile-app/android/.gradle/`. This includes original/final live diagnostic JSON, Maven classpaths,
Surefire XML/text, compiled classes, test logs, this audit's generated diff and commit-list manifest.
These paths are ignored, not tracked. Do not stage them. Category F (TEMPORARY_DEBUG_EXCLUDE): no
source files identified. Category G (UNRELATED_EXISTING_WORK_PRESERVE): no changed source files
identified; existing ignored local cache contents are left untouched. No local env, credential,
service-account or IDE files were found among commit candidates; their ignore protections remain.
