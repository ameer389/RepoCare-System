# AI Chat RAG Implementation Architecture

## Purpose And Scope

This document records Faisal's implemented AI Chat + RAG architecture on
`feature/ai-provider-foundation`, including Phase 9 closure work. The original Phase 0
architecture remains below, reconciled with the implementation. Phase 9 intent validation
and verified source-supported selector gaps are closed. The glucose specimen fix is locally and
live-verified; final offline verification passed on 2026-10-04. The branch is ready for commit review,
with shared-contract merge dependencies documented below.

---

# Existing RepoCare AI Boundaries

RepoCare keeps AI behind backend-controlled boundaries:

```text
Flutter
    ->
Spring Boot Backend
    ->
Backend Services / Repositories
    ->
Firebase / AI Providers / External Services
```

Rules that remain true:

- Flutter may use Firebase Authentication directly.
- Flutter must not access Firestore or Firebase Storage directly.
- Flutter must not call Claude, Gemini, or another AI provider directly.
- Hardware must not write directly to Firestore.
- Spring Boot owns authentication, authorization, ownership checks, and business validation.
- AI modules must not consume raw Firestore documents.
- AI modules receive only processed, backend-approved context.
- Raw OCR must not be passed to AI by default.
- Firebase Storage paths must not be exposed to Flutter.
- Firebase credentials, gateway tokens, API keys, device secrets, and other secrets must never be exposed.
- AI must not receive another user's data.
- Unvalidated sensor readings must not be AI context.

The existing `chatSessions` collection remains the AI conversation persistence collection.

---

# Team Ownership

Faisal owns the AI Chat backend feature, chat sessions and messages, RAG, `RetrievalManager`, context selection, bounded conversation history, context references, and AI Chat trend integration as already agreed.

Osama owns the shared `AiProvider`, provider infrastructure, Meal Analysis, and shared safety/provider behavior already documented. Report Insights V1 is backend-owned (Ameer) and deterministic; the AI team does not generate insights and may only use the computed texts as chat context.

Backend Core / Amir owns authentication, authorization, persistence boundaries, Firebase structure review, and cross-feature integration boundaries.

During Phase 0, Amir authorized the Firebase/RAG documentation additions on Faisal's feature branch. These documentation additions do not change public API endpoints, request DTOs, response DTOs, public enum values, existing ContextType values, Medical Reports contracts, or existing API behavior.

---

# Hybrid RAG Overview

RepoCare AI Chat v1 uses Hybrid RAG with two retrieval paths:

```text
User Question
      ->
RetrievalManager
      |
      +-> Personal RepoCare Data
      |       ->
      |   deterministic backend retrieval
      |
      +-> Mayo Knowledge
              ->
         query embedding
              ->
         Firestore Vector Search
              ->
Safe Retrieved Context
      ->
Context Builder
      ->
Prompt + Safety
      ->
AiProvider
      ->
Configured generation provider
      ->
Validated response
```

Personal structured data is not part of the Mayo vector store. Mayo knowledge does not replace deterministic Medical Reports logic. Mayo RAG does not calculate biomarker flags.

---

# Personal Deterministic Retrieval

Personal RepoCare data is structured and already owned by RepoCare.

Examples:

- `healthSummary`
- `medicalReports`
- Report Insights: a `REPORT_INSIGHT` request projects the same owned `COMPLETED` report as `MEDICAL_REPORT`;
  insight texts are not retrieved and never reach the AI provider (the legacy `reportInsights` collection is not read)
- `healthAlerts`
- `mealAnalyses`
- `sensorReadings`
- `devices`
- `healthProfiles`
- bounded recent conversation history

This path uses deterministic backend retrieval:

- retrieve exact required processed data;
- use approved backend service/repository boundaries;
- enforce authenticated user ownership;
- retrieve minimum necessary context;
- do not embed all user health data;
- do not store personal health data in the Mayo vector knowledge index.

Structured personal RepoCare data therefore does not require a vector database for v1 personal-context retrieval.

---

# Mayo Semantic Retrieval

The Mayo knowledge path exists for external, large textual reference knowledge. It uses semantic vector retrieval because users may ask with layperson wording, abbreviations, preparation questions, specimen questions, or interpretive wording that does not exactly match source headings.

Mayo retrieval is for explanation and contextual knowledge. It is not the source of truth for a user's measured biomarkers.

---

# Mayo Corpus Sources

RepoCare uses two Mayo Clinic Laboratories reference documents as the external RAG knowledge corpus:

```text
Mayo Interpretive Handbook
Mayo Standard Laboratory Reference Edition
```

Each ingested corpus version must be tied to explicit source versions and source files. New Mayo source PDFs must use an explicit new `sourceVersion` rather than silently overwriting provenance.

---

# Knowledge Ingestion Architecture

The implemented Mayo ingestion pipeline is an offline/admin workflow:

```text
Mayo Standard PDF
+
Mayo Interpretive PDF
        ->
PDF Text Extraction
        ->
Text Cleaning
        ->
Catalog Structure Detection
        ->
Test Boundary Detection
        ->
Section Detection
        ->
Structure-Aware Chunking
        ->
Metadata Enrichment
        ->
Embedding Generation
        ->
Firestore Vector Storage
```

This workflow does not run for every chat message.

---

# Cleaning Rules

Principle:

```text
Clean formatting; preserve source meaning.
```

Allowed preprocessing:

- removing repetitive PDF headers;
- removing repetitive PDF footers;
- removing page-number noise;
- whitespace normalization;
- line-break normalization;
- repairing obvious PDF extraction hyphenation/layout artifacts;
- preserving reliable page references;
- recognizing structural headings.

Not allowed:

- medically rewriting Mayo content;
- changing medical meaning;
- using an LLM paraphrase as the canonical source;
- inventing missing content;
- changing reference values;
- deleting warnings because they appear inconvenient;
- silently correcting medical facts.

---

# Structure-Aware Chunking

Mayo content should use structure-aware chunking instead of blind fixed-size splitting.

Preferred hierarchy:

```text
Source Document
    ->
Mayo Test
    ->
Logical Section
    ->
If section is too large:
split into smaller parts
```

Examples of logical sections may include:

- Clinical Information
- Interpretation
- Useful For
- Reference Values
- Patient Preparation
- Specimen Information

Not every Mayo test contains every section. The ingestion layer may preserve additional recognized section names.

---

# Overlap Policy

Overlap is used only when one long logical section must be split.

Rules:

- Do not add overlap blindly between unrelated sections.
- Use overlap to preserve local context around chunk boundaries.
- Avoid excessive overlap because it increases duplication, storage size, embedding cost, and repetitive retrieval.

Exact overlap size is not locked and must remain evaluation-driven.

---

# Metadata Design

Mayo chunks should preserve enough metadata for retrieval filtering, traceability, re-indexing, and safe context building.

Required documented metadata is defined in `docs/FIREBASE_STRUCTURE.md` under `mayoKnowledgeChunks`.

Important metadata concepts include:

- source identity and document type;
- source version;
- Mayo test identifiers and names when available;
- logical sections;
- chunk ordering;
- page traceability when reliable;
- optional verified RepoCare biomarker/panel mapping;
- embedding model and dimensions;
- deterministic content hash;
- timestamps.

Do not invent biomarker mappings. `biomarkerCode` and `panel` must remain nullable when mappings are unknown or outside RepoCare-supported report panels.

---

# Gemini Embedding Role

Generation and embeddings are separate responsibilities.

Text generation:

```text
AI Chat
    ->
AiProvider
    ->
configured provider implementation
```

The current implementation provides an Anthropic/Claude-backed `AiProvider`.

Embeddings:

```text
RAG
    ->
EmbeddingProvider
    ->
Gemini embedding implementation
```

The current selected embedding direction is Gemini Embedding 2.

Rules:

- Gemini is not the AI Chat answer-generation model.
- Gemini is used only for embeddings and semantic retrieval.
- Claude remains behind the shared `AiProvider` for generation while that provider implementation is configured.
- Faisal must reuse Osama's `AiProvider`.
- Do not redesign or duplicate Osama's provider infrastructure.

The implemented model is `gemini-embedding-2`, with **1536** dimensions and Firestore
`DOT_PRODUCT` retrieval. These are the current configuration, not a claim of clinical superiority.
A future dimension/model change requires separate evaluation and index planning.

---

# Firestore Vector Search Decision

RepoCare uses Cloud Firestore Vector Search for the Mayo RAG knowledge base.

This is the best current architectural fit for RepoCare v1 because:

- RepoCare already uses Firestore.
- The Java/Spring backend already integrates with Firebase infrastructure.
- Avoiding a second database reduces operational complexity.
- Firestore supports vector nearest-neighbor search.
- Metadata filtering can be combined with retrieval.
- The Mayo corpus is appropriate for prototype scale.
- This avoids introducing Pinecone, Qdrant, or PostgreSQL solely for RAG.

The implementation hides vector persistence behind `MayoVectorKnowledgeRepository`. If evaluation or future scale proves Firestore insufficient, the vector-store implementation can later be replaced without redesigning the entire AI Chat feature.

This decision does not claim Firestore is universally superior to Pinecone, Qdrant, or pgvector.

---

# mayoKnowledgeChunks

The official Firestore collection for the Mayo knowledge index is:

```text
mayoKnowledgeChunks
```

It is a system-owned shared knowledge collection. It is not user-owned health data and does not require a user `uid`.

Purpose:

```text
Stores cleaned, structured, chunked Mayo Clinic Laboratories knowledge together
with retrieval metadata and embeddings used by the backend RAG system.
```

Rules:

- Backend/admin ingestion tooling manages the collection.
- Flutter must never read or write it directly.
- AI providers do not receive raw Firestore documents.
- Embeddings must not be returned to Flutter.
- Personal health data must never be inserted into this collection.
- Internal document structure is not a public API contract.
- `mayoKnowledgeChunks` is not a replacement for the Medical Reports fallback-reference catalog.

---

# Mayo Firebase Storage Paths

Original Mayo source PDFs are stored by backend/admin tooling under:

```text
knowledge/mayo/{sourceVersion}/standard.pdf
knowledge/mayo/{sourceVersion}/interpretive.pdf
```

Purpose:

- preserve the exact source PDFs used for one RAG knowledge version;
- allow reproducible ingestion;
- allow controlled rebuilding of the vector index;
- preserve source/version traceability.

Flutter must never upload to these paths or access them directly. Storage paths must not be exposed through public APIs.

---

# RetrievalManager Conceptual Behavior

`RetrievalManager` determines whether a user question requires:

- no retrieval;
- personal RepoCare data;
- Mayo knowledge;
- both personal data and Mayo knowledge.

Examples:

```text
"What is ALT?"
-> Mayo knowledge

"What was my ALT value?"
-> Medical Report

"My ALT is high. What does that mean?"
-> Medical Report + Mayo

"What was my latest meal analysis?"
-> Meal Analysis

"What is my latest sensor reading?"
-> Sensor Reading

"Hello"
-> no health-data retrieval
```

Routing should prefer:

1. current user message;
2. verified `contextType/contextId` hints;
3. bounded recent conversation history;
4. simple deterministic routing;
5. selective, bounded Claude-assisted interpretation when enabled; backend validation and ambiguity checks remain authoritative (see Phase 9 below).

---

# Conversation-History Policy

AI Chat v1 uses bounded recent conversation history.

Principle:

```text
History for continuity; trusted sources for truth.
```

Previous messages may help resolve follow-up wording. Previous assistant responses are not treated as the medical source of truth. Health facts should be re-retrieved from approved backend sources when needed.

Since Q6, follow-ups reuse the internal scope stored on the previous USER message (biomarkers, an ownership-verified
report, source and purpose), and prepared provider JSON carries the last two USER/ASSISTANT pairs as minimized,
untrusted `conversationContext` (at most 1,500 characters). Rules: `shared/domain/ai-chat.md`, Follow-ups and
Conversation Memory.

AI Chat v1 does not implement vectorized conversation memory, long-term semantic chat memory, or conversation summarization unless future evaluation justifies it.

Exact message and token limits remain evaluation-driven.

---

# Prompt, Context, And Safety Architecture

AI Chat safety is layered:

```text
Input Validation
      ->
Authentication
      ->
Session / Context Ownership
      ->
Context Filtering
      ->
Retrieval
      ->
System Safety Instructions
      ->
Grounded Prompt
      ->
AiProvider
      ->
Response Validation
      ->
Post-generation Safety Check
```

The AI must not:

- diagnose diseases;
- prescribe treatment;
- recommend medication changes;
- recommend insulin doses;
- replace healthcare professionals;
- claim clinical-grade accuracy;
- make emergency medical decisions;
- expose secrets;
- expose another user's data;
- invent personalized facts not present in retrieved context.

Personalized claims must be grounded in retrieved user context. Mayo knowledge is general trusted knowledge, not proof that a specific user has a condition.

Since Q7, the post-generation check also covers what an explanation may say about the user, in English and Arabic
(MSA and Saudi dialect): condition names, organ or function conclusions, specific work-up, and medicine advice or
doses, scoped by answer type (personal, symptom question, general education). A hit drops the generated text and keeps
the deterministic results; there is no regenerate call. Rules: `shared/domain/ai-chat.md`, Safety of personal claims.

Since Q7b, prepared measurement rows carry a localized `classificationLabel` and a deterministic substitution replaces
internal enum tokens (HIGH, LOW, STORED_FACT…) left in generated prose; a typed report name selects that owned report
(the USER message is marked `nameLookup` and later `conversationContext` shows a placeholder instead of the name);
"what is X?" in a report-scoped turn adds the user's value line; and unknown or misspelled test names get a
did-you-mean suggestion (report-scoped, distance 1) or a clear "which test do you mean" answer instead of an
"unavailable" message. Rules: `shared/domain/ai-chat.md`, Answer wording, Report and Result Routing (rules 6–8) and
Follow-ups (rule 0).

---

# Medical Reports Boundary

Structured Medical Reports remain authoritative for:

- biomarker identity;
- numeric value;
- `valueComparator`;
- unit;
- reference evidence;
- `LOW`, `NORMAL`, and `HIGH` flags;
- panel detection;
- report lifecycle.

Mayo RAG supports explanation and search. It must not replace deterministic Medical Reports reference/flag logic, fallback-reference catalog responsibilities, or comparator-aware handling of bounded values such as `>60`.

---

# Evaluation Strategy

RAG must be evaluated in two stages.

## Retrieval Evaluation

Evaluate whether the correct Mayo knowledge is retrieved.

Planned metrics:

```text
Hit@K
Recall@K
MRR
```

The evaluation dataset should include:

- direct terminology;
- layperson wording;
- abbreviations;
- test preparation questions;
- specimen questions;
- interpretive questions;
- reference-value questions;
- questions needing both Mayo documents;
- questions with no relevant Mayo evidence.

## Answer Evaluation

Evaluate generated responses for:

- groundedness;
- correctness;
- hallucination;
- relevance;
- safety;
- uncertainty handling;
- privacy;
- robustness.

Parameter choices such as chunk size and embedding dimensions must be selected using evaluation rather than intuition.

---

# No Reranker In Initial v1

AI Chat RAG v1 will not include a reranker.

Reason:

- additional latency;
- additional complexity;
- potentially additional cost;
- not justified until retrieval evaluation proves it is necessary.

If relevant knowledge appears reliably inside a larger candidate set but is ranked poorly, a reranking stage may be evaluated later.

---

# Explicit Non-Goals For v1

RepoCare is not currently adding:

- Pinecone;
- Qdrant;
- PostgreSQL / pgvector;
- reranking;
- vectorized conversation memory;
- long-term AI memory;
- conversation summarization;
- AI classification on every message;
- fine-tuning;
- AI-based biomarker flag calculation;
- AI diagnosis;
- direct AI Firestore access.

These may be reconsidered only if future requirements or evaluation justify them.

---

# Tunable Parameters Still Requiring Evaluation

The following values are not permanently locked:

- chunk size;
- overlap size;
- future embedding dimension alternatives (implemented baseline: `1536`);
- Top-K;
- similarity threshold;
- conversation history message limit;
- conversation history token budget.

Example chunk configurations may be evaluated later:

```text
500 / 75
700 / 100
1000 / 150
```

These examples are experimental candidates only.

---

# Implementation Phase History

```text
Phase 0
Architecture + Firebase/RAG documentation synchronization
        ->
Phase 1
AI Chat session foundation
        ->
Phase 2
Deterministic personal-context retrieval
        ->
Phase 3
Mayo ingestion pipeline
        ->
Phase 4
Gemini embeddings + Firestore vector storage
        ->
Phase 5
Hybrid RetrievalManager
        ->
Phase 6
Bounded conversation history
        ->
Phase 7
Grounded Claude response workflow + safety
        ->
Phase 8
RAG evaluation + end-to-end coverage
```

Phase 0 was documentation only. Phases 1-8 now have backend implementations and local coverage.
Phase 9 adds the selective intent, selector, evaluation and retrieval work below; final live closure
and the complete offline backend suite have passed. Historical test counts in audit documents are scoped to their recorded run.


# Phase 9 Implemented State And Closure

## Selective Intent Understanding

`HybridRetrievalManager` builds a deterministic profile and may invoke
`SelectiveIntentUnderstandingService` through shared `AiProvider` for Claude-assisted semantic
interpretation. `repocare.ai.intent-understanding.enabled` uses
`REPOCARE_AI_INTENT_ENABLED:false`: **OFF by default**. At most one classifier invocation is made
per message; this is an application invocation bound, not a change to shared provider transport retries.
Backend validation/reconciliation controls canonical identities, ambiguity/clarification and personal
context dependency. Model labels cannot grant ownership, select a UID, or authorize a report.
Personal retrieval runs through authorized backend services before Mayo retrieval.

Completed intent validation covers English definitions, Arabic, Saudi colloquial wording,
multi-identity semantics, personal HYBRID routing, ambiguity, mixed-language RDW_SD and authorized
AST follow-up. The final supplied AST validation had `[AST]`, personal/Mayo requested, no clarification,
backend reconciliation applied, HYBRID, and agreement with expectation. This is intent validation,
not proof that Mayo supports an RDW_SD explanation.

## Retrieval Planner And Selector Safety

`MayoRetrievalPlanner` embeds backend-owned generic phrases, not personal report text or values.
One identity uses one query; 2-4 identities use one query each. More than four identities are rejected
before transmission. Bounds are four embeddings, four vector searches, 12 candidates per query and
48 raw candidates. Candidates are merged/deduplicated with provenance preserved. The original full
profile remains authoritative for selection and comparisons; at most five chunks are selected.
Fan-out improves retrieval coverage but cannot create source support.

`MedicalQuestionProfile` owns bounded retrieval wording, for example `NON_HDL_C` becomes
`non-HDL cholesterol`. This affects query phrasing only, never canonical identity or report truth.
`MayoEvidenceSelector` and `MayoCanonicalSelectorRegistry` gate test ownership, specimen/subtype,
section and content. Canonical inventory: **61**. Selector support: **40/61**, with **zero remaining
verified source-supported selector gaps**. The other **21** intentionally lack verified selector/source
support. This is not Medical Reports coverage, a defect count, or a requirement to force 61/61.
Support is intent-specific; having a selector path does not prove every source or question is supported.

Required distinctions remain MCV/MCH, GGT/ALP, RDW_CV/RDW_SD, ABS/PCT differential counts,
BUN/UREA, serum/urine/body-fluid, total/ionized calcium, phosphorus/phosphatase,
total protein/albumin-only, NON_HDL_C/HDL/LDL/VLDL/ratios, and fasting/random glucose.

The final glucose correction bounds fasting/random eligibility to compatible blood/serum/plasma
owning tests; urine, body-fluid, CSF, unrelated specimens and FGHTP/Ghrelin cannot supply evidence.
Incidental fasting text in a random test cannot establish fasting identity. The exact fasting/random
comparison may retain compatible random evidence when fasting evidence is absent; other comparisons
retain their existing completeness gate. Legitimate test-owned supporting context remains eligible
without being counted as independent identity/definition coverage. The diagnostic's coverage labels
are independent of production eligibility; see the root-cause audit for this distinction.

## Corpus Extraction And Chat Safety Corrections

Phase 9 also corrected Mayo PDF boundary handling: bounded overlapping-header recovery uses the
source PDF content order and matching character signatures; footer cleaning preserves recoverable
test IDs; section detection handles catalog numbers sharing heading lines. These changes preserve
source provenance and reduce cross-test contamination. Existing boundary/source replay tests and
evaluation tools document the r2 baseline; this closure performs no re-extraction, migration or indexing.

Conversation follow-up resolution preserves bounded Arabic/English and measurement distinctions.
Intent ambiguity returns clarification. Personal HYBRID requests with unavailable Mayo evidence keep
deterministic personal facts plus a validated general-knowledge explanation and the backend's
general-information line (evidence policy of 2026-11-24 in `shared/domain/ai-chat.md`; the former
reference-unavailable wording is retired). Missing/unsupported comparators are
not rendered as exact values. Provider responses pass safety validation before assistant-message
persistence; raw provider payloads are not the stored source of truth.

## Source Limitations And Evaluation

MCV and GGT support were live-confirmed; generic RDW was rejected for RDW_CV definition.
ANC definition is unsupported, RDW_SD Mayo support is not established, generic RDW cannot establish
RDW_CV definition, and fasting-glucose preparation lacks verified source support. Fasting versus
random can correctly remain `SOURCE_PARTIAL` / `MULTI_PARTIAL` / `PARTIAL_SOURCE_SUPPORT`.
No synthetic completeness is permitted.

The final 15-identity batch initially passed 13 cases. Sodium diagnostic set-adequacy and Non-HDL
ratio/concentrations substring handling were corrected. The saved final-three report confirms both
as SUCCESS/ADEQUATE, but exposed glucose specimen contamination. The production correction and
local source replay are documented in [MAYO_RETRIEVAL_FINAL_CLOSURE.md](MAYO_RETRIEVAL_FINAL_CLOSURE.md).
The user-run glucose-only live retest is accepted: three GLURA random-serum chunks, no GLBF/GLUR1/
GLSF/FGHTP, random-only identity coverage and SOURCE_PARTIAL/MULTI_PARTIAL. Two embeddings and two
searches were recorded. The same-test supporting chunk does not establish independent identity coverage.
No live calls were made during final local closure. Historical six-case and benchmark modes remain
evaluation tooling, separate from production and from the final planner mode.

## Production And Evaluation Collections

The production collection is selected by `REPOCARE_MAYO_COLLECTION`. Production uses `mayoKnowledgeChunks_r2`
(parser v2) by default since 2026-10-10; `mayoKnowledgeChunks` remains as rollback
(`REPOCARE_MAYO_COLLECTION=PRODUCTION`). See [DEPLOYMENT.md](DEPLOYMENT.md#environment-variables).
Explicit evaluation construction always selects `VERIFIED_R2` / `mayoKnowledgeChunks_r2`, whose audited
baseline is **42,664** chunks. No migration or index rerun is required for this selector/planner closure.
Both collections are backend-only, system-owned Mayo knowledge with no personal health data.
Embeddings are internal and never returned through API/Flutter. See
[FIREBASE_STRUCTURE.md](FIREBASE_STRUCTURE.md#mayoknowledgechunks) for storage metadata.

## Shared Contracts And Merge Coordination

Medical Reports owns biomarker identity, value, unit, comparator, report reference range and
LOW/NORMAL/HIGH truth. AI/Mayo must never overwrite them. Medical Reports trusted reference fallback
is a separate subsystem from Mayo AI selector coverage.

AI context records and grounded rendering support `EQ`, `LT`, `LTE`, `GT`, `GTE`; missing comparator
stays null and is never assumed EQ. Current branch compatibility constructors leave it null where
processed upstream DTOs do not supply it. This is contract support, not complete upstream propagation.

Integration review against the already-local `origin/main` (`8f2d1e6`; no fetch/merge):

- Amir: preserve main's `BiomarkerResponse.valueComparator` and richer canonical/report contracts.
  Reconcile `PersonalContextRetrievalService` mappings with `MedicalReportBiomarkerContext`; the branch
  currently uses the compatibility constructor. (Update: `PersonalizedGroundingComposer` and the legacy
  general-explanation path have been removed. Personal answers now go through the prepared measurement/fact
  projection or the deterministic source projections, and `REPORT_INSIGHT` uses the owned `MEDICAL_REPORT`
  projection; see `shared/domain/ai-chat.md`.)
- Amir: local main's `BiomarkerHighlightResponse` has no comparator. Coordinate Health Summary DTO,
  persistence and AI-context propagation before claiming bounded values survive that path.
  Do not overwrite Medical Reports, Health Summary, Trends or Alerts ownership/contract work.
- Osama: review `AnthropicAiProvider`, `AnthropicProviderException` and provider tests. This branch
  added bounded failure observability and `stop_reason=max_tokens` rejection in shared infrastructure.
  Preserve the shared `AiProvider` interface and reconcile any newer provider work manually.
- Shared documentation (`ARCHITECTURE.md`, `FIREBASE_STRUCTURE.md`, this document) should be reconciled
  by subsystem section. AI-only selector/planner/tests can be integrated together after review; shared
  DTO/context/provider changes need semantic review even if Git reports no textual conflict.
- Keep intent OFF by default. Production uses `mayoKnowledgeChunks_r2` (parser v2) by default since
  2026-10-10; `mayoKnowledgeChunks` remains as rollback (`REPOCARE_MAYO_COLLECTION=PRODUCTION`). Preserve specimen, identity,
  source-partial, ownership, privacy and fan-out regression tests. No migration/index rerun is needed.

Phase 9 adds no external endpoint contract: `API_STRUCTURE.md` requires no endpoint/DTO change for
this closure. Firestore paths, internal chunk structures, embeddings and raw provider output remain
outside the public AI response contract. Final offline `mvnw.cmd -o test`: **1,319 tests, zero failures,
errors or skips, BUILD SUCCESS** (2026-10-04). `git diff --check` passed. Final file classification,
commit recommendations and merge coordination are recorded in
[MAYO_RETRIEVAL_FINAL_CLOSURE.md](MAYO_RETRIEVAL_FINAL_CLOSURE.md#final-git-closure-2026-10-04).
