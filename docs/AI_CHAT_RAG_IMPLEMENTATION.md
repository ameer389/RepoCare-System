# AI Chat RAG Implementation Architecture

## Purpose And Scope

This document records the Phase 0 architecture decision for Faisal's AI Chat + RAG feature.

Phase 0 is documentation and architecture synchronization only. It does not implement chat sessions, controllers, services, repositories, AI clients, vector search, ingestion, tests, Firebase resources, Storage uploads, or deployed configuration changes.

The goal is to align RepoCare's internal architecture before implementation begins.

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

Osama owns the shared `AiProvider`, provider infrastructure, Report Insights, Meal Analysis, and shared safety/provider behavior already documented.

Backend Core / Amir owns authentication, authorization, persistence boundaries, Firebase structure review, and cross-feature integration boundaries.

For this Phase 0, Amir authorized the Firebase/RAG documentation additions on Faisal's feature branch. These documentation additions do not change public API endpoints, request DTOs, response DTOs, public enum values, existing ContextType values, Medical Reports contracts, or existing API behavior.

---

# Hybrid RAG Overview

RepoCare AI Chat v1 will use Hybrid RAG with two retrieval paths:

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
- `reportInsights`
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

RepoCare will use two Mayo Clinic Laboratories reference documents as the external RAG knowledge corpus:

```text
Mayo Interpretive Handbook
Mayo Standard Laboratory Reference Edition
```

Each ingested corpus version must be tied to explicit source versions and source files. New Mayo source PDFs must use an explicit new `sourceVersion` rather than silently overwriting provenance.

---

# Knowledge Ingestion Architecture

The planned Mayo ingestion pipeline is an offline/admin workflow:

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

Embedding dimensions are not permanently locked. Evaluation candidates include:

```text
768
1536
```

`1536` is the current starting candidate. It is not documented as medically or empirically proven superior; the final dimension must be selected using retrieval evaluation.

---

# Firestore Vector Search Decision

RepoCare will initially use Cloud Firestore Vector Search for the Mayo RAG knowledge base.

This is the best current architectural fit for RepoCare v1 because:

- RepoCare already uses Firestore.
- The Java/Spring backend already integrates with Firebase infrastructure.
- Avoiding a second database reduces operational complexity.
- Firestore supports vector nearest-neighbor search.
- Metadata filtering can be combined with retrieval.
- The Mayo corpus is appropriate for prototype scale.
- This avoids introducing Pinecone, Qdrant, or PostgreSQL solely for RAG.

The implementation must hide vector persistence behind an abstraction such as a future `VectorKnowledgeRepository`. If evaluation or future scale proves Firestore insufficient, the vector-store implementation can later be replaced without redesigning the entire AI Chat feature.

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

`RetrievalManager` will eventually determine whether a user question requires:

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
5. AI intent classification only as a fallback for genuinely ambiguous requests if later justified.

---

# Conversation-History Policy

AI Chat v1 uses bounded recent conversation history.

Principle:

```text
History for continuity; trusted sources for truth.
```

Previous messages may help resolve follow-up wording. Previous assistant responses are not treated as the medical source of truth. Health facts should be re-retrieved from approved backend sources when needed.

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
- embedding dimension, including `768` versus `1536`;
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

# Planned Implementation Phases After Phase 0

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

Phase 1 through Phase 8 are not implemented by Phase 0.
