# Glucose Intelligence — Phase 2: Canonical Data & Storage

Status: implemented and validated on `feature/glucose-intelligence`. Phase 3 has not started.

## In one paragraph (for the defense)

RepoCare will receive glucose data from more than one place: a Nightscout site (live, every few minutes) and
CareLink CSV exports (older history). Phase 2 builds the common foundation both will use. Every incoming record is
checked by fixed rules (no AI), converted to one standard shape in mg/dL and UTC, and given a stable identity, so
loading the same data twice never creates duplicates. Records are stored per user and per source in small 6-hour
Firestore documents. When a source later corrects a record, the newest version becomes the active one and the old
version is kept as history, even if the correction moved it to another day. When data is uncertain, for example two
different values for the same moment, RepoCare keeps both and marks them instead of guessing or overwriting.
Anything that could be counted twice is marked so analytics count it once, and anything genuinely ambiguous is kept
visible but left out of confirmed totals.

## Scope

Built: canonical models, normalization and validation, deterministic identity, idempotent Firestore persistence,
revision tracking across buckets, size limits, ingestion metadata and checkpoints, read-time cross-source
reconciliation, tests.

Not built (later phases): Nightscout API calls or sync, CareLink CSV parsing or upload, statistics, pattern
detection, meal response analysis, Flutter screens, AI. No endpoint, scheduler or network client was added. No
existing code was modified; the only existing file changed is the collection list in `docs/FIREBASE_STRUCTURE.md`.

## 1. Storage decision

### Options considered

| Option | Verdict |
| --- | --- |
| Reuse `healthSamples` (parallel `t[]`/`v[]` arrays) | Rejected. Points are keyed by timestamp only: no per-record source id, revision time, provenance, quality flags or conflict record. Treatments do not fit. Changing it would risk Google Health. |
| One Firestore document per reading (PoC recommendation) | Rejected for cost. A 30-day view is 8,640 document reads per user per load; six loads a day pass the 50,000-reads free quota. |
| **Bucket documents of full records (chosen)** | One document per user, source and 6-hour UTC window, holding complete canonical records. A 30-day read is 120 documents. Follows the bucketing precedent of `healthSamples` (design G6) without its limitations. |

### Why it satisfies the requirements

- **Identity per record:** every record keeps its own key, source id, revision time, provenance and flags.
- **Idempotency:** bucket IDs and record keys are deterministic; a merge that changes nothing writes nothing.
- **Revisions across buckets:** see §6. A corrected record is active in exactly one bucket.
- **Concurrency:** each merge is one Firestore transaction (read, look up, plan, write), so concurrent writers are
  serialized and none loses records.
- **Bounded reads, no composite index:** a range read fetches exactly the bucket documents of the range by ID with
  `getAll` (at most 92 days = 368 documents). Results are chronological by construction.
- **Size:** bounded per record and per bucket (§7).
- **No regression:** new collections only. `healthSamples`, `providerConnections` and every Google Health and
  RepoCare Band path are untouched.

## 2. Firestore schema (backend-only; Flutter never reads these)

### `glucoseReadings` and `glucoseTreatments`

Document ID: `{uid}_{PROVIDER}_{connectionId}_{yyyyMMddHH}` (UTC start of the 6-hour bucket), for example
`abc123_NIGHTSCOUT_site-1_2026113006`.

```text
uid, provider, connectionId
bucketStart, bucketEnd        UTC timestamps
bucketSize                    PT6H
recordCount, countableCount
records[]                     chronological canonical records (below)
recordKeyTokens[]             "{uid}_{recordKey}" of every ACTIVE source-id record (indexed; see §6)
updatedAt, schemaVersion      1
```

Reading record (`records[]` in `glucoseReadings`; absent optional fields are omitted):

```text
key, sourceRecordId?, identity (SOURCE_RECORD_ID | FINGERPRINT)
valueMgDl, originalValue, originalUnit, measurementType (CGM | METER | UNKNOWN)
observedAt, originalTimestamp?, originalTimeZone?
trend?, sourceTrend?
sourceModifiedAt?, ingestedAt, revisedAt?
provenance? { platform, deviceDisplayName, recordingMethod }
qualityFlags[], countable
conflict? { detectedAt, valueMgDl, observedAt, sourceModifiedAt? }
```

Treatment record (`records[]` in `glucoseTreatments`):

```text
key, sourceRecordId?, identity
type (CARBOHYDRATE | MEAL_BOLUS | CORRECTION_BOLUS | BOLUS | OTHER), sourceEventType?
occurredAt, originalTimestamp?, originalTimeZone?
carbsGrams?, insulinUnits?, insulinMeasure? (DELIVERED | PROGRAMMED | UNSPECIFIED), programmedInsulinUnits?
bolusInitiation? (AUTOMATIC | MANUAL | UNKNOWN), classificationEvidence[] { field, value }
sourceModifiedAt?, ingestedAt, revisedAt?, provenance?, qualityFlags[], countable
conflict? { detectedAt, type, occurredAt, carbsGrams?, insulinUnits?, sourceModifiedAt? }
```

A missing amount is omitted; a zero amount is stored as `0.0`. They stay distinct after a round trip.

### `glucoseSources`

Document ID: `{uid}_{PROVIDER}_{connectionId}`. No health values, credentials or source ids.

```text
uid, provider, connectionId, createdAt, updatedAt
readings | treatments:
  watermark?, checkpointVersion, checkpointUpdatedAt?
  coverageFrom?, coverageTo?, lastSuccessAt?
  lastRun { at, status, received, accepted, updated, duplicate, stale, conflicting, rejected, failed,
            failedBuckets, rejectionReasons { REASON: count }, coverageFrom?, coverageTo?, error? }
```

Credentials and the fenced sync lease of a live Nightscout connection will stay on the existing
`providerConnections` collection in Phase 3; `glucoseSources` only describes what was ingested.

## 3. Canonical models

Code: `backend/src/main/java/com/repocare/backend/glucose/model/`.

- **`GlucoseReading`:** one measurement from one source, with the fields of the reading record above.
- **`TreatmentEvent`:** one treatment. Carbohydrates and insulin are independent nullable amounts, and one event may
  carry both. `CARBOHYDRATE` means carbohydrates were entered, never that a meal was eaten.
- **`GlucoseSource`:** provider (`NIGHTSCOUT`, `CARELINK_CSV`) plus a connection id (`[A-Za-z0-9-]{1,40}`).
- **`QualityFlag`:** see §5 and §6. A record with an excluding flag is stored and visible, but `countable()` is false.
- **Ingestion metadata (`glucose/ingest/`):** `IngestionReport` (per-record outcome), `RunSummary` (counts saved as
  `lastRun`), `CheckpointAdvance` / `CheckpointStatus` (compare-and-set checkpoint), `IngestionStatus`.

## 4. Normalization rules

Code: `glucose/normalize/`. Pure functions; same input and clock give the same result.

| Rule | Behaviour |
| --- | --- |
| Units | `mg/dL` kept; `mmol/L` × 18.0156, rounded to 0.1, original kept, flagged `CONVERTED_FROM_MMOL`. Other or missing units rejected. |
| Values | Missing, NaN, infinite or negative: rejected. Below 20 or above 600 mg/dL: rejected as not measurable. |
| Device status codes | Only for providers in `deviceErrorCodeProviders` (default Nightscout) AND CGM entries: whole mg/dL 0–12 are `DEVICE_ERROR_CODE`. The same value from a meter, an unknown type or another provider is never relabelled as a code; it is only rejected as below the measurable range. Every value from 20 mg/dL up is accepted for every provider and type. |
| Unusual values | 20–40 and 400–600 mg/dL are accepted and counted, flagged `OUTSIDE_TYPICAL_SENSOR_RANGE`. Nothing is dropped for being clinically unusual. |
| Time | Epoch milliseconds used as given. Text with an offset converted to UTC with full precision. Text without an offset needs an IANA zone, otherwise `MISSING_TIMEZONE`; never guessed. DST gap rejected; DST overlap uses the earlier offset and is flagged. Epoch and text disagreeing by more than 1 s: epoch wins, flagged. Stored at microsecond precision (Firestore's), original text kept. |
| Time range | Before 2000-01-01 or more than 1 hour in the future: rejected. History of any age in between is accepted (no 7-day limit). |
| Field lengths | Source id ≤ 128, labels (event type, trend) ≤ 64, time text and zone ≤ 64, provenance fields ≤ 128, at most 16 evidence items of ≤ 128 characters. Longer input is rejected (`FIELD_TOO_LONG`), never truncated, because a cut identifier would be a different record. |
| Trend | Parsed from the source label only, never inferred. Unknown labels kept as text and flagged. |
| Treatments | Type required. Carbohydrate entries need carbs, boluses need insulin. Amounts finite, non-negative, ≤ 500 g / 100 U. A programmed amount is only accepted beside a delivered one. |
| Bolus initiation | `AUTOMATIC` only on the verified marker `carelink.activationType=AUTOCORRECTION`. `MANUAL` only on a configured manual marker (none is verified, so none is configured). No evidence, or contradictory evidence, is `UNKNOWN`. A missing automatic marker never means manual. |

All numeric limits and marker lists are configurable under `repocare.glucose.validation.*`
(`GlucoseValidationProperties`); the defaults above need no configuration in any environment. The field-length caps
are fixed, because the bucket size guarantee depends on them.

## 5. Identity and conflicts within one bucket

Keys: first 128 bits of SHA-256 over a versioned identity string (`CanonicalIds`).

- With a source id: provider + connection + source id. Stable across revisions, including time changes.
- Glucose without one (CSV): provider + connection + observation time + measurement type. The value is not part of
  the key, so an edited value at the same time is a conflict, not a second reading.
- Treatment without one: provider + connection + time + type + label + amounts + an ordinal among identical events
  at the same time in one batch. Two identical rows stay two records; re-importing reproduces the same keys.

Per incoming record, compared with its ACTIVE copy (`BucketMerger`):

| Situation | Outcome |
| --- | --- |
| No active copy anywhere | `ACCEPTED` |
| Same content | `DUPLICATE`, nothing written |
| Different content, strictly newer `sourceModifiedAt` | `UPDATED` (first ingestion time kept) |
| Different content, older `sourceModifiedAt` (late arrival) | `STALE`, ignored |
| Different content, equal or missing modification times | `CONFLICTING`: active content kept, alternative recorded in `conflict`, flagged `REVISION_CONFLICT`, not counted |
| Bucket full (records or bytes, §7) | `REJECTED` (`BUCKET_CAPACITY`) |

Bucket-level flags are recomputed from all records after every merge, so arrival order never matters:

| Same source, same second | Glucose | Treatments (same type) |
| --- | --- | --- |
| Equal content | `POSSIBLE_DUPLICATE` on all but the lowest key: counted once | with source ids: distinct events, all counted (`SAME_TIME_DISTINCT_EVENT`); fingerprinted: `POSSIBLE_DUPLICATE`, counted once |
| Different content | `CONFLICTING_VALUES_AT_SAME_TIME`: none counted | with source ids: distinct, all counted; fingerprinted: `AMBIGUOUS_IDENTITY`, none counted |

## 6. Revisions that move a record to another bucket

Problem: a source can correct a record's time so that it falls into a different 6-hour bucket. Without handling, the
old bucket would keep an active, outdated copy, visible to any query of that window alone.

Decision: each bucket lists the keys of its ACTIVE source-id records in the indexed array `recordKeyTokens`
(`{uid}_{recordKey}`). Inside the merge transaction, every incoming source-id record that has no active copy in the
target bucket is looked up with `array-contains-any` (30 keys per query). The lookup is a transactional read.

| Found active copy elsewhere | Result |
| --- | --- |
| Incoming revision is newer | It becomes the active copy in the new bucket (first ingestion time kept). The old copy stays in its bucket, unchanged, flagged `SUPERSEDED_BY_REVISION`, not counted, and removed from that bucket's tokens. Both documents are written in the same transaction. |
| Incoming revision is older | `STALE`, nothing written. |
| Same or missing modification times | `CONFLICTING`, recorded on the active copy; nothing moves. |

Guarantees, all tested (§10):

- **Old window only:** shows the superseded history copy, never as countable.
- **New window only:** shows the active revision.
- **Both windows:** the record appears once, as the active revision (`latestPerKey` prefers active copies).
- **Moves of any distance** (tested across 20 days) and moves back to the original window keep exactly one active
  copy. Moving back replaces that bucket's history copy with the active revision; the other bucket keeps its copy as
  history.
- **Concurrent revisions** of one record into six different windows end with exactly one active copy, the newest
  (verified on the Firestore emulator).

Why not alternatives: a separate key-to-bucket index would rewrite large shard documents on every backfill; a
bounded neighbour search would miss larger moves. The token array needs only Firestore's automatic single-field
index (the uid prefix scopes lookups to one user without a composite index). Fingerprinted (CSV) records include
the time in their key, so a time change is a different record by design and is not looked up.

Cost: one lookup query per 30 new source-id records in a bucket (a 30-day backfill of 8,640 readings adds about 360
query reads; a 5-minute sync adds one). On the emulator, which has no real indexes, the 30-day backfill took about
3 minutes instead of 8 seconds; production Firestore serves the lookups from its index.

## 7. Size limits

- **Per record:** fixed field-length caps (§4) bound a record to a few kilobytes even with maximal text.
- **Per bucket:** at most 1,000 records AND at most 850,000 bytes of records, measured with Firestore's storage-size
  rules on exactly the maps that are written (`FirestoreDocumentSizes`). New or growing records that would exceed
  either limit are rejected with `BUCKET_CAPACITY`, counted in the run summary; nothing is dropped silently.
- **Hard check:** before any write, every document of the transaction is measured; over 1,000,000 bytes aborts the
  whole transaction (Firestore's limit is 1,048,576). The margin covers bucket fields, recomputed flags and conflicts
  recorded on other buckets.
- **Transaction writes:** at most 100 other buckets per merge, far under Firestore's 500-write limit.
- **Real densities:** 5-minute CGM = 72 readings per bucket; 1-minute CGM = 360 (well under both limits). Tested:
  1,001 small treatments in one bucket (1,000 stored, 1 rejected); 1,000 maximal-size treatments (the byte budget
  stops them, the document stays under the limit); a budget-filled bucket written to the Firestore emulator.

## 8. Cross-source reconciliation policy

Nightscout and CSV data for the same days are stored separately, each with its own provenance; storage never merges
them. `CrossSourceReconciler` decides at read time, deterministically, what analytics may count.

- It works on **facts**: a glucose value, an insulin amount, a carbohydrate amount. A treatment's insulin and carbs
  are reconciled independently, because a Nightscout meal bolus may carry both while a CSV lists them as two rows.
- Only facts of the same kind, from different sources, both counted within their own source, and at most 60 s apart
  are candidates. Facts of one source are never paired with each other.
- **One-to-one:** each fact joins at most one pair. Equal amounts pair first (glucose within 1 mg/dL, insulin within
  0.05 U, carbs within 0.5 g), then the smallest time gap. Two equal doses present in both sources stay two doses; a
  dose missing from one source is still counted from the other.
- **Same:** counted once, in the preferred source (Nightscout before CSV, then connection id).
- **Ambiguous** (nearby, different amounts): unknown whether it is one dose reported twice or two doses. Neither is
  merged into the other and neither is counted in confirmed totals; both stay visible for analytics to report as
  uncertain. Distinct events are never collapsed into one.
- The result does not depend on input order (tested with shuffled input).

## 9. Ingestion and checkpoints

`GlucoseIngestionService.ingestReadings / ingestTreatments(uid, source, rawRecords, checkpointAdvance?)`:

1. Normalize every record; rejections get an explicit reason and are counted, never stored.
2. Group valid records by bucket and merge each bucket in its own transaction, oldest first. If one bucket fails,
   the others are still stored and its records are reported `FAILED`.
3. Save the run summary in one transaction on `glucoseSources`. The checkpoint moves only if every bucket was stored,
   the caller's expected version still matches (otherwise `REJECTED_STALE_VERSION`), and the watermark does not go
   backwards (`REJECTED_REGRESSION`).

Because every merge is idempotent, re-running the same input after any failure is safe and fills in only what is
missing. Every read and write is scoped to the given Firebase UID; documents owned by someone else are never read
into a result or written.

How Phase 3 uses this:

- The **Nightscout adapter** maps API v3 `entries` and `treatments` into `RawGlucoseRecord` and `RawTreatmentRecord`
  (identifier → `sourceRecordId`, `date` → epoch time, `srvModified` → `sourceModifiedAt`, the `carelink.*` fields →
  initiation evidence). It reads the checkpoint version and watermark from `glucoseSources`, fetches an overlapping
  window, calls the service with `CheckpointAdvance(version, newWatermark)`, and keeps the existing fenced lease on
  `providerConnections` around the run.
- The **CareLink CSV importer** maps rows with no source id, passes local times with the user's IANA zone, sends a
  whole export at once (so identical-row ordinals are stable), and passes no checkpoint.
- **Analytics** read with `findReadings` / `findTreatments`, keep `countable()` records, and run
  `CrossSourceReconciler` when more than one source covers the range.

## 10. Tests executed

All results below were actually executed on 2026-11-30 (Java 17, Maven wrapper), after the correctness review.
All test data is synthetic.

| Suite | Kind | Result |
| --- | --- | --- |
| `GlucoseNormalizerTests` | Pure unit (incl. source-aware error codes, field limits) | 23 passed |
| `TreatmentNormalizerTests` | Pure unit | 7 passed |
| `BucketMergerTests` | Pure unit (incl. cross-bucket moves, byte budget) | 24 passed |
| `CrossSourceReconcilerTests` | Pure unit (incl. one-to-one, no-collapse, order independence) | 12 passed |
| `GlucoseIngestionServiceTests` | Service + in-memory repository double (real Firestore maps, emulated token lookup) | 26 passed |
| `FirestoreGlucoseRepositoryTests` | Firestore adapters against a **mocked** Firestore client | 9 passed |
| `FirestoreGlucoseEmulatorIT` | **Real Firestore semantics, local emulator** (`demo-repocare-glucose`, no production access) | 7 passed |
| Full backend suite `./mvnw -B test` | Regression, incl. shared repositories, Google Health, RepoCare Band paths | 6,116 run, 0 failures, 0 errors, 2 skipped (the same 2 skipped before Phase 2) |

Coverage of the required scenarios:

| Scenario | Where |
| --- | --- |
| Valid glucose and treatment normalization; timestamp and unit conversion | normalizer suites |
| Invalid and missing input; source-aware device codes; over-long fields | normalizer suites; `GlucoseIngestionServiceTests.Validation` |
| History beyond seven days | `historicalReadingsFarBeyondSevenDaysAreAccepted`, `historicalCsvDataFromAYearAgoIsStored` |
| Idempotent re-ingestion | `BucketMergerTests.Identity`, `reIngestingTheWholeMonthIsANoOp`, emulator 30-day test |
| Overlapping and out-of-order batches | `OverlapAndOrder`, `outOfOrderArrivalsEndInTheSameStateAsInOrderOnes` |
| Revisions and conflicting values | `BucketMergerTests.Revisions`, CSV edited-value test |
| Revisions that move windows: old, new, combined window, late arrivals, 20-day move and back, treatments | `BucketMergerTests.CrossBucketRevisions`, `GlucoseIngestionServiceTests.CrossWindowRevisions`, emulator move test |
| Concurrent revisions of one record | emulator: 6 concurrent revisions into 6 windows leave exactly one active copy (the newest) |
| Distinct treatments at equal timestamps | `BucketMergerTests.SameTimeTreatments`, service treatment test |
| Cross-source one-to-one, no collapse, split meal bolus | `CrossSourceReconcilerTests` |
| User isolation | `Isolation`, mocked ownership tests, emulator isolation test |
| Partial failure and retry | `aFailedBucketHoldsTheCheckpointAndARetryFillsOnlyTheGap`, `everyBucketFailingIsAFailedRun` |
| Bounded, chronological retrieval | `theMonthReadsBackChronologicallyWithBoundedDocumentReads` (120 document reads for 30 days) |
| 30 days, 8,640 five-minute readings | `ThirtyDayDataset` (in-memory) and the emulator round trip |
| Size limits, dense treatment buckets | `DenseBuckets` (count cap; byte budget with maximal records), emulator budget-filled bucket |
| Concurrency of merges and checkpoints | emulator: 16 concurrent merges lose nothing; 6 concurrent checkpoint advances, exactly one wins |
| Shared repository regression | full backend suite |

How to repeat the emulator test (it is excluded from `mvn test` and CI):

```text
firebase emulators:start --only firestore --project demo-repocare-glucose   # firebase-tools needs Java 21
FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 ./mvnw test -Dtest=FirestoreGlucoseEmulatorIT
```

Flutter was not run: no Flutter file or shared API contract changed in this phase.

## 11. Important files (simple explanations)

| File | What it does |
| --- | --- |
| `glucose/model/GlucoseReading.java` | The standard shape of one glucose measurement. |
| `glucose/model/TreatmentEvent.java` | The standard shape of one carbohydrate entry or insulin bolus. |
| `glucose/model/QualityFlag.java` | The warning labels a record can carry, and which ones stop it being counted. |
| `glucose/normalize/GlucoseNormalizer.java` | Checks one incoming glucose value and converts it to mg/dL and UTC, or explains why it was refused. |
| `glucose/normalize/TreatmentNormalizer.java` | The same for treatments, including who started a bolus. |
| `glucose/normalize/CanonicalIds.java` | Gives each record a fixed fingerprint so the same record is always recognised. |
| `glucose/ingest/BucketMerger.java` | Decides, for each record, whether it is new, a repeat, a newer version (possibly moved to another time), an old version or a conflict. |
| `glucose/ingest/GlucoseIngestionService.java` | The front door: takes a batch, stores it safely, and reports exactly what happened. |
| `glucose/ingest/CrossSourceReconciler.java` | Makes sure a reading or dose present in both Nightscout and a CSV is counted only once, and that uncertain ones are not counted as confirmed. |
| `firebase/repository/FirestoreGlucoseRecordRepository.java` | Saves and loads the 6-hour documents in Firestore, finds moved records, and enforces the size limits. |
| `firebase/repository/FirestoreGlucoseSourceRepository.java` | Saves where each source's synchronization got to and how the last run went. |
| `firebase/repository/FirestoreDocumentSizes.java` | Measures a document the way Firestore does, so no write can exceed Firestore's limit. |

## 12. Limitations and risks

- **Production Firestore is not verified.** Persistence was tested with mocks, an in-memory double and the local
  emulator only, never against the project's Firestore.
- **Firestore calls have no timeout (existing shared code), for Phase 3:** `FirestoreValues.await` waits without a
  deadline. During testing a misconfigured emulator client hung on its first call. Phase 2 did not change this shared
  helper. Phase 3 should add a bounded wait for the glucose repositories before any unattended sync runs, and decide
  with the team whether to apply it to every repository.
- **Lookup cost:** every new source-id record is looked up in case it moved (§6). Phase 3 can skip lookups for
  records the source marks as never revised (Nightscout `srvCreated == srvModified`).
- **Fingerprinted identity is heuristic:** for CSV data, two genuinely different same-second events of one type are
  treated as ambiguous and not counted, and identical rows are counted once.
- **Ambiguous cross-source facts** are left out of confirmed totals; analytics must show them as uncertain rather
  than ignore them.
- **Revision history depth:** each bucket keeps the latest copy of a record. A record that moves away and later back
  keeps one history copy per bucket it left, not every intermediate version.
- **Manual bolus initiation** cannot be classified until a manual marker is verified on real data.
- **Treatment batches:** identical fingerprinted events at the same time must arrive in one call; splitting them
  across calls could renumber them.

## 13. Configuration for Amir

- No environment variable, secret or Render setting is required.
- No composite index is required. Keep Firestore's automatic single-field index on `recordKeyTokens` (do NOT exempt
  it; moved-record lookups depend on it).
- Recommended, optional: a single-field index exemption for `records` on `glucoseReadings` and `glucoseTreatments`,
  to avoid indexing record arrays (cost only).
- If the console security rules are not already deny-all for clients, add the three collections to the deny list;
  only the backend (Admin SDK) may access them.
