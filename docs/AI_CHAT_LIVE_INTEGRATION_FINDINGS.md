# AI Chat + RAG — Merge and Live Integration Findings

**Date:** 2026-10-08
**Scope:** integration of `feature/ai-provider-foundation` (AI Phase 9) into `main`, and the first live end-to-end test.
**Audience:** Faisal (AI), Ameer (Backend), Abdulmalik (Flutter).

This is a record of what was done and what the live test showed. The findings in section 4 are AI quality
items that already existed on the AI branch. None of them was introduced by the merge.

---

## 1. What was merged

| Item | Value |
|------|-------|
| AI branch head | `015165e` (13 commits) |
| Merge commit on `main` | `5f61071` — `merge: integrate AI Chat + RAG (Phase 9) into main` |
| Pull request | #1, closed as Merged |
| Branches removed after merge | `integration/ai-merge`, `feature/ai-provider-foundation` |
| Tests | 1,991 run, 0 failures, 0 errors (local and GitHub Actions) |

### Changes made during integration

- 7 textual conflicts resolved with `main` as the base for docs and config:
  `.gitignore`, `backend/pom.xml`, `GlobalExceptionHandler.java`, `RepoCareBackendApplicationTests.java`,
  `SecurityIntegrationTests.java`, `docs/DEPLOYMENT.md`, `docs/PROGRESS.md`.
- `application.yml`: git produced two top-level `repocare:` keys with no conflict marker. Spring rejects
  duplicate keys, so the `ai:` block was moved under the single `repocare:` block. Values unchanged.
- `PersonalContextRetrievalService`: Medical Report biomarker context now carries the real `valueComparator`
  instead of `null`. A missing comparator still stays `null` (never `EQ`); a test was added for this.
- `PersonalContextRetrievalServiceTests`: fixtures updated to the current DTO shapes
  (`BiomarkerResponse`, `GetMedicalReportResponse`, `AlertResponse`).
- Missing Spring test mocks added: `AiProvider` + `RetrievalManager` in four `main` HTTP-boundary tests,
  and `ReportFileStorage` in `AiChatSessionControllerIntegrationTests`.
- `MedicalReportStaleProcessingRecovery` got `@ConditionalOnWebApplication`. Without it, the headless Mayo
  operator tools would start the recovery runner and write to user medical reports. Server behaviour is unchanged.

### New CI

`.github/workflows/backend-ci.yml` runs the backend test suite on every push that touches `backend/**`.

---

## 2. Deployment state

- Render Shared Dev Backend is live on `5f61071`.
- `ANTHROPIC_API_KEY` and `GEMINI_API_KEY` are set on Render. The backend refuses to start without them.
- `REPOCARE_AI_INTENT_ENABLED` is not set, so intent understanding is OFF (default).
- Production Mayo collection is `mayoKnowledgeChunks`. Nothing was re-indexed or migrated.

---

## 3. Live test results

Run locally from the merged code with real credentials, then repeated on Render. Account: the demo user.

| Check | Local | Render |
|-------|-------|--------|
| `GET /actuator/health` | 200 | 200 |
| `GET /api/v1/auth/me`, `/profile` | 200 | 200 |
| `GET /api/v1/reports`, `/alerts`, `/trends`, `/health-summary` | 200 | not repeated |
| `POST /api/v1/reports` (PDF upload) → `COMPLETED` in ~9 s | pass | not repeated |
| `POST /api/v1/ai-chat/sessions` | 201 | 201 |
| General question ("What is hemoglobin…", "What is creatinine?") | 200, ~10 s | 200, ~15 s |
| Question about a specific report (`contextType=MEDICAL_REPORT` + `contextId`) | 200, facts correct | not repeated |
| `GET /api/v1/ai-chat/sessions/{id}` — history persisted, failed exchange not stored | pass | not repeated |
| Request without token | 401 | not repeated |
| Second account reading the first account's session | 404 | not repeated |

Not covered by this live test: alert generation (the uploaded report had only `NORMAL` values),
intent understanding ON, and any Flutter client.

---

## 4. AI findings (for Faisal)

### F1 — Intermittent `500` on personal questions (highest priority)

- **Observed:** a question about a specific report returned
  `500 "Unable to generate a response. Please try again later."` The same context succeeded on the next attempt.
- **Probable cause (not proven — nothing is logged):** `AnthropicAiProvider.DEFAULT_MAX_TOKENS = 512`, and
  `extractText` throws `invalidResponse()` when `stop_reason = max_tokens`. The successful reply's generated
  section was long and close to that limit, so some generations will exceed it.
- **Effect:** the whole reply is lost, including the deterministic facts that were already composed.
- **Suggested direction:** raise the limit and/or instruct a shorter output; and when generation fails on the
  personal path, return the deterministic facts alone rather than a 500.
- **Status:** open. Since `04cfe4b` (see F2) the provider failure reason, including `stop_reason`, is logged, so
  the cause can now be confirmed from Render logs the next time it happens.

### F2 — No error logging on the AI path — RESOLVED in `04cfe4b`

- **Resolution:** every request gets a `requestId` (returned in the `X-Request-Id` header, and in the MDC together
  with `uid`). 5xx responses are logged at `ERROR` with the stack trace. AI provider failures are logged at `WARN`
  with the reason / stop reason only — no prompts, keys, or health data. Verified on Render.
  See the Logging section in `docs/CODE_CONVENTIONS.md`.

Original finding:

- **Observed:** the failed request produced no log line at all.
- **Where:** `GlobalExceptionHandler.handleAiGenerationFailure` returns the 500 without logging; the provider and
  chat service do not log the failure reason either.
- **Effect:** failures on Render cannot be diagnosed. F1 could not be confirmed for this reason.
- **Suggested direction:** log the exception reason, provider error type, and stop reason (never keys, prompts,
  or personal health data).

### F3 — Personal answers are always in English and ignore the wording of the question

- **Observed:** an Arabic question about a report was answered in English, and an explicit
  "answer in two sentences" was ignored.
- **Where:** in `AiChatMessageService`, the personal path calls
  `promptBuilder.buildGeneralExplanation(grounding.safeTopic(), retrieval.mayoKnowledge())`. The user's question
  is not sent to the provider (by design, for privacy), so the model cannot see the language or the request.
  The deterministic facts are also composed in English.
- **Effect:** Arabic users get English answers; "is it normal?" is answered only by the fact line.
- **Suggested direction:** pass a non-sensitive response-language hint and a length/style instruction, and
  localise the deterministic fact sentences.

### F4 — Arabic questions are not recognised as personal while intent is OFF

- **Observed:** "وش نتيجة الهيموجلوبين في آخر تقرير لي؟" was treated as a general question and the assistant
  said it had no data.
- **Where:** `HybridRetrievalManager` deterministic routing uses English-only patterns
  (`PERSONAL_WORDING = my|mine`, `HEALTH_TOPIC`, `PERSONAL_SOURCE`).
- **Effect:** with the default configuration, Arabic personal questions never trigger personal retrieval
  unless the client sends `contextType`.
- **Suggested direction:** decide whether intent understanding should be ON in the dev deployment, or add
  Arabic patterns to the deterministic fallback.

### F5 — "My latest report" cannot resolve to a report without a client hint

- **Observed / where:** `HybridRetrievalManager.selectSource` falls back to `HEALTH_SUMMARY` when no
  `contextType` is given; a medical report is only retrieved when the request carries
  `contextType=MEDICAL_REPORT` and a `contextId`.
- **Effect:** general personal questions depend on Health Summary, which is still the empty state on `main`.
  This will improve when Health Summary generation is implemented (backend task), not through AI changes alone.
- **Status (2026-11-24):** reports are now also retrieved from GENERAL context for latest-report and
  "my <biomarker>" questions. See `shared/domain/ai-chat.md`, "Report and Result Routing".

### F6 — Mayo content not relevant to the question

- **Observed:** a hemoglobin question about a CBC result included methemoglobin, sulfhemoglobin, and bone-marrow
  immunostain text. A creatinine question included urine-specimen normalisation text.
- **Effect:** long answers with material from other tests/specimens.
- **Status (2026-10-10):** largely resolved by the r2 cutover. See section 7.

### F7 — Wording shown to the user

- The reply starts with `RepoCare stored facts (selected):`, which reads like an internal label.
- General answers end with "I don't have your personal test results… please share them". The system can
  access the user's reports, so this is misleading; it should invite the user to ask about their results.

---

## 5. Backend follow-ups (for Ameer)

1. ~~Add error logging across the backend, starting with the AI path (see F2).~~ Done in `04cfe4b`.
2. Implement Health Summary generation. It unblocks general personal questions in chat (F5) and carries
   `valueComparator` into Health Summary highlights for AI.
3. `GET /api/v1/trends` returned 322 KB for the demo account (57 trends, 733 points). Add a default point limit.
4. Create a clean demo account. The current one holds about 90 test reports, most dated 2024-12-10, so every
   trend direction is `UNKNOWN`.
5. Render free tier: startup took 106 s (15 s locally) and the service sleeps when idle. First request after
   sleep can take close to two minutes.

### Error responses (commit `c848ccb`)

- Unhandled exceptions now return `500`. Previously they returned `401`, because security blocked the error dispatch.
- An unknown path with a valid token returns `404 "Resource not found."`; a wrong HTTP method returns `405`.
- Every `500` message is `"Unexpected server error."`, except an AI generation failure on send-message, which returns
  `"Unable to generate a response. Please try again later."` (documented in `shared/api-contracts/ai-chat.md`).

---

## 6. Notes for Flutter (for Abdulmalik)

- AI Chat endpoints are live on the Shared Dev Backend: create session, send message, get session, list
  sessions, delete session.
- Assistant replies contain Markdown (headings, bold, lists). The chat UI must render Markdown.
- To ask about a specific report, send `contextType: "MEDICAL_REPORT"` and `contextId: <reportId>` with the
  message. Without them the assistant does not see the report.
- A reply takes roughly 10–15 seconds. Show a loading state.
- The send-message endpoint can return `500` intermittently (F1). Handle it with a retry option.
- Only the `500` with `"Unable to generate a response. Please try again later."` is the retryable AI failure;
  `"Unexpected server error."` is a general server error (see "Error responses" in section 5).

---

## 7. Mayo r2 cutover (2026-10-10)

### Root cause

The Phase 9 blue-green migration built `mayoKnowledgeChunks_r2` (parser v2) and intentionally left out the
cutover, and the cutover was never done afterwards. Production therefore kept reading the old
`mayoKnowledgeChunks` collection, while Phase 9 selector validation ran on r2. This explains F6.

### What changed

- Production on Render runs with `REPOCARE_MAYO_COLLECTION=VERIFIED_R2`, confirmed by the startup log line
  `Mayo knowledge collection: mayoKnowledgeChunks_r2`. `VERIFIED_R2` is now also the default in `application.yml`.
- `mayoKnowledgeChunks` remains as rollback (`REPOCARE_MAYO_COLLECTION=PRODUCTION`). See `docs/DEPLOYMENT.md`.
- Live tests, locally and on Render: general hemoglobin and creatinine questions, and a report question with
  `contextType=MEDICAL_REPORT`, all returned 200 in 6–13 s, with no `WARN`/`ERROR` lines.

### F6 — largely resolved by the cutover

- The hemoglobin answer no longer includes methemoglobin, sulfhemoglobin, or bone-marrow immunostain text.
- The creatinine answer is no longer dominated by urine-specimen normalisation text.

### F8 — Specimen requirements in explanation answers

- **Observed:** the selector can still include the same test's `SPECIMEN_REQUIREMENTS` content in explanation
  answers (CPT code, EDTA tube, refrigeration).
- **Effect:** this content is useful for laboratories, not for users asking what a result means.

### F9 — Personal answers end with a disclaimer that contradicts them

- **Observed:** personal answers end with "does not apply to any individual's specific health status or test
  results", while the same reply contains the user's own stored facts.
- **Effect:** the reply contradicts itself. Related to F7 (wording shown to the user).

## D4 bounded-result uncertainty — 2026-10-27

**Verified defect:** live generated prose dropped a measurement comparator and used unsupported
reference comparisons, including another marker's threshold. Correct backend results later in
the answer did not make those earlier statements correct.

**Bounded correction:** AI presentation checks available LT/LTE/GT/GTE results with null stored
flags and well-formed resolved references. It calls the existing pure report-domain comparator
calculator read-only, solely to detect an inconclusive relationship. It never assigns or persists
a flag. Strict/inclusive endpoints and RANGE references are covered by focused tests.
Each qualifying measurement gets one compact Arabic/English uncertainty explanation using its
own prepared display name, value, comparator, unit and reference, with specific professional
follow-up guidance. Recognized result sentences and directly associated conclusions are replaced;
unrelated generated education remains. Complete structured results remain backend-authoritative.

**Recognition limits:** presentation recognizes a bounded sentence/label grammar and existing
unambiguous biomarker aliases, including limited mixed Arabic/Latin label normalization.
Unsupported paraphrases, unfamiliar measurement/unit formatting, conclusions separated from their
antecedent, and statements not confidently attributable to one record can escape correction.
A multi-biomarker sentence is not rewritten by guessing which record it describes. When a named
result sentence includes inseparable dependent clauses, the supported path replaces that sentence
as a unit; other sentences are preserved. Educational examples outside this result grammar remain
untouched; this is not a semantic detector of every hypothetical example.

**Residual risk and delivery boundary:** an unrecognized patient-specific assertion may still
contradict authoritative facts even when the correct uncertainty notice is present. The notice is
not evidence that all generated prose was verified. Known covered contradictions have final-answer
mock-provider regressions; real-provider confirmation remains required. User-visible factual
contradictions are safety-critical and prevent a claim of production medical reliability until
reviewed and resolved or explicitly handled by the team's release criteria. Structured claim
validation, ownership/privacy, medical safety filtering and provider truncation rejection remain
mandatory; none guarantees arbitrary prose correctness.

The agreed next step is broader acceptance testing and recording residual cases, not an automatic
cycle of speculative regex additions or a new semantic validation pipeline.

## D4 - Prepared personal response budget correction - 2026-11-21

### Implemented corrections

- Strengthened the prepared personal prompt to distinguish measurement
  comparators from stored flags, preserve record identity and units,
  and restrict unsupported patient-specific clinical conclusions.
- Separated the internal structured JSON envelope budget from the
  final user-visible response budget.
- Internal envelope limit: 131,072 UTF-16 code units.
- Final displayed response limit: unchanged at 8,000 UTF-16 code units.
- Provider token budgets, models and request counts remain unchanged.
- Preserved structured numeric validation, index recovery, complete
  authoritative results, privacy safeguards and fallback behavior.
- Corrected excessive regex backtracking in the shared safety policy.

### Automated verification

- Baseline: 2,094 passing tests.
- Post-correction: 2,137 passing tests.
- 43 additional regression tests.
- Zero failures, errors or skipped tests with debug=false.
- Verified internal and final output boundaries, malformed input,
  numeric fidelity, privacy, safety and resource handling.

### Targeted real-provider verification

| Scenario | Duration | Technical outcome |
| --- | --- | --- |
| MIXED English | 15.59 s | Passed with narrative limitations |
| MIXED Arabic | 18.94 s | Passed with narrative limitations |
| KFT English | 23.98 s | Passed with narrative limitations |

All three requests returned successful natural explanations with
complete authoritative results and no numeric fallback or HTTP 500.

The previously observed TOO_LONG failures did not recur in these
targeted requests. Earlier accepted scenarios were not all repeated
after this correction.

### Deferred limitations

1. Lipid Profile: unsupported narrative comparisons involving bounded
   measurements and inconclusive reference relationships can escape
   presentation correction.

2. Generated clinical prose: patient-specific conclusions concerning
   organ function or glucose control can exceed the available evidence,
   even when stored numerical results are rendered correctly.

3. Missing measurements: generated prose may incorrectly describe
   unavailable stored values as tests that were not performed.

4. Structured claim validation does not guarantee semantic correctness
   of every statement in the natural explanation.

### Delivery boundary

The targeted technical integration gate passed. These results do not
constitute final clinical safety acceptance or production readiness.

The remaining narrative limitations must be communicated to the team
and addressed before final medical reliability approval.

Full repository regression testing and post-rebase verification
remain required before pushing to main.
