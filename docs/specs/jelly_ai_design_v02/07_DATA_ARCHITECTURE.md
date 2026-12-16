# 07 — Data Architecture

[P] Logical model, not executable DDL. PostgreSQL candidate; UUID ids, timestamptz UTC, owner-scoped keys, row versions. No schema by personality/habit, no Core projection, no graph table. Avoid duplicate text and dual writes. [V] audit existing DB before migration; naming can adapt if invariants unchanged.

```mermaid
erDiagram
 ACCOUNT ||--|| SETTINGS : owns
 ACCOUNT ||--o| TIMELINE : owns
 TIMELINE ||--o{ TURN : has
 TURN ||--o{ MESSAGE : contains
 TURN ||--o{ ATTEMPT : tries
 MESSAGE ||--o| EVIDENCE : user_source
 ACCOUNT ||--o{ EVIDENCE : owns
 ACCOUNT ||--o{ DOCUMENT : owns
 DOCUMENT ||--o{ BLOCK : groups
 BLOCK ||--o{ BLOCK_EVIDENCE : cites
 EVIDENCE ||--o{ BLOCK_EVIDENCE : supports
 ATTEMPT ||--o{ ATTEMPT_EVIDENCE : admitted
 EVIDENCE ||--o{ ATTEMPT_EVIDENCE : root
 ATTEMPT ||--o{ TOOL_ARTIFACT : returns
 ATTEMPT ||--o{ ATTEMPT_BLOCK : admitted
 BLOCK ||--o{ ATTEMPT_BLOCK : version_ref
 ACCOUNT ||--o{ JOB : owns
 EVIDENCE ||--o{ CONSENT : scoped
```

## 1. Data dictionary and responsibilities

| Logical relation | Fields (minimum) | Constraint / role |
|---|---|---|
| account | id, login/external subject, credential hash if local, status | unique login, no public signup |
| settings | owner PK, timezone, locale, area_ref, auto_enabled, recall_enabled, epoch, version, next_source_seq, auto_cursor | IANA; epoch monotonic; cursor contiguous; privacy/worker fields not client writable |
| timeline | id, owner, next_seq | unique owner; atomic sequence |
| turn | id, owner, timeline, client_id, payload_hash, selected_attempt nullable | unique timeline/client_id; selected attempt same turn, completed |
| message | id, owner, timeline, turn, attempt nullable, seq, role, content nullable, state, created_at | one user per turn; assistant per attempt max one; unique timeline/seq; history order |
| attempt | id, owner, turn, timeline, retry_id nullable, status, epoch, lease_token, lease_until, identity_version, usage, error_code, timestamps | partial unique active per timeline; unique retry id per turn; terminal immutable |
| evidence | id, owner, source_seq, kind, message_id nullable, text nullable, observed_at, state, auto_allowed_at_ingest, synthesis_excluded, processing_outcome, reason | unique owner/seq; unique user message link; one variant; text only for explicit/edit; suppressed never usable; metadata tombstone |
| document | id, owner, title, aliases, state, version, updated_at | active topic normalized key unique; no duplicated content; no sensitive titles/aliases without consent |
| block | id, owner, document_id, sort_key, text, priority, epistemic, pinned, state, version, created_at, updated_at | active needs roots; title/aliases not separate evidence; archive no recall; current content only, no full revision store in Alpha |
| block_evidence | owner, block_id, evidence_id | composite FK same owner; root index; update with block atomically |
| attempt_evidence | owner, attempt_id, evidence_id, use_purpose | lineage union of all dispatched calls; index evidence_id; roots cannot disappear while referenced |
| attempt_block | owner, attempt_id, block_id, block_version | identifies admitted derived view for remove/manual edit invalidation; stores IDs not text |
| tool_artifact | id, owner, attempt_id, call_id, source_id nullable, provider, tool, status, url/title nullable, fetched_at, valid_until, bounded_payload nullable | unique attempt/call/source; source IDs registry; private query/results restricted; weather no history GPS |
| consent | id, owner, evidence_id, purpose, state, granted/revoked_at, version | current scoped decision unique; group action creates per-source records atomically |
| job | id, owner, kind, state, idempotency_key, source range/refs, epoch, attempts, run_after, lease_token, lease_until, reason_code | unique owner/key; partial unique running auto; input refs only; no raw prompt; purge jobs use same runner |

No physical revision snapshots required for Alpha; versions, current root links and metadata suffice for CAS/invalidation. Manual edit creates new user source. Previous user statements remain in history subject to policy; retain old observations in separate active blocks when useful, not a hidden revision store. Undo of arbitrary past AI versions is out of scope. Document titles/aliases may themselves reveal sensitive/forgotten content: on block suppression or removal invalidate document searchable metadata (replace with neutral title, clear aliases, increment version; archive empty docs), regenerate only from remaining eligible blocks. Owner can rename later. Do not include unsupported sensitive metadata in recall. Block text index follows eligibility. No independent cached Core.

## 2. Constraints and atomic operations

**D13 approved S1-01 subset.** Flyway V1 creates only account, settings and timeline. Username is normalized and unique. Settings uses owner PK/FK and starts at version 1. Timeline uses a unique owner FK and starts with next_seq 1. The CLI use case creates all three rows in one transaction using a PostgreSQL transaction-scoped advisory lock for the Alpha one-owner provisioning policy. The Account table can hold synthetic isolation fixtures. Existing state is not rewritten or silently repaired, and history GET performs no persistent write.

Logical write ownership and the transaction ordering proposal are tracked in the [Domain Model](03_DOMAIN_MODEL.md). Physical colocation of fields does not grant multiple modules write authority. No revised placement or migration has been approved.

- Scope owner via authenticated principal or verified job claim; composite keys/FKs enforce ownership along parent and lineage paths. User evidence linked to user role only (service + constraint/trigger if required). One active attempt (QUEUED/RUNNING) per timeline. Turn and accepted user evidence same TX; sequence allocation locked row. Attempts created with current epoch. No external network calls in transaction.
- Source kind CHAT_USER_MESSAGE has message FK and no separate text; USER_EXPLICIT_TEXT/USER_EDIT_TEXT has text and no message FK. For selected existing message explicit action stores only source reference in job, no duplicate explicit text; if user re-shares older text as new evidence, it is a new explicit source by intent. For direct explicit text referencing a recent message, normalize to selecting that message or require standalone new text (UI makes distinction). This prevents hidden duplicate evidence routes.
- Memory mutation locks settings epoch and validates lease, read-set doc/block versions, root eligibility; all writes including source outcomes and cursor advance commit atomically. Normal block update increments version, not epoch; manual changes use OwnerFence + epoch. Block links replaced atomically. Keep root tombstones, not forgotten text. Attempt lineage records purpose, block version; may be conservative union. If root suppressed, old assistant recall ineligible even if text does not mention root. Remove/manual edit excludes outputs that admitted affected blocks; persist assistant recall suppression flag/state separate from UI display state. Add `message.recall_allowed` boolean default true for newly tracked complete assistant; false for legacy unknown, partial or invalidated. No re-enable by worker.
- For auto cursor, source_seq monotonic allocated in settings row; scan contiguous records after cursor even if explicit/skip. `processing_outcome` values PENDING/PROCESSED/NOOP/SKIP/GAP; no silent gap. Job lease fenced; crash/retry cannot commit stale writes. Permanent gap surfaced, owner re-share, no implicit old raw backfill.
- Use `document.version` for preview/metadata changes; block version for content. Preview includes epoch + selected versions and exact ids; stale version returns conflict. Policy transaction suppresses affected evidence/blocks, marks assistant recall false, cancels active attempts and increments epoch; physical purge follows. Source-level synthesis exclusion for remove/correction differs from full suppression. `state=SUPPRESSED` takes priority over all eligibility. For a source shared across topics, suppression invalidates all dependent blocks; not delete all history by default.

## 3. Search and storage

Use SQL exact/alias + normalized Unicode case and accent matching; PostgreSQL FTS simple + optional trigram evaluated on Vietnamese. Index active block text and document aliases; join eligibility and root refs BEFORE ranking/return. No stale asynchronous search projection; transactional index updates. For small dataset use deterministic SQL fallback, no external vector db. Retrieval by block, doc rendering uses eligible block list. Index `(owner,source_seq)`, `(owner,timeline,seq DESC)`, `(owner,state)`, block_evidence/attempt_evidence reverse indexes, job(state,run_after), attempts(state,lease_until). Full-text config/normalization benchmark before migration.

## 4. Retention and migration

History proposed owner-view until deletion, raw model recall cutoff separate. Suppressed/purged evidence retains opaque IDs/status only as needed to avoid resurrection; delete associated text, affected block payload/aliases and invalidated assistant text if selected or contains potentially forgotten data from affected lineage (conservative purge with preview). For forget-only owner may retain history, not model-visible. Tool artifacts: body/snippet candidate TTL 7d, metadata for citations as long as owning message retained unless deleted/affected; do not keep personal location/query in logs. Backup proposed encrypted 7d; independent deletion manifest and restore before serving per 09. Actual retention owner review and provider contract required.

Audit actual data, active repo, migration versions, privacy/consent scope. KEEP/ADAPT/REBUILD by cost and evidence, not assume legacy schema. Existing sessions may adapt primary timeline or use new aggregate. No silent import of sensitive legacy analysis into Vault. Additive migration/backfill with counts/order/ownership, backup + restore test; if greenfield, owner-approved export only, isolated DB, reversible cutover. Never rewrite applied migrations. No migration executed by this document.

## 5. Operational metadata required by contracts

`privacy_operation` (owner, request_id unique, payload_hash, epoch, opaque affected IDs, operation, receipt_state, purge_job_id, manifest_sequence) persists idempotency and receipt. `usage_day` (owner, UTC date, reserved/actual units and cost, version) enforces budget across restarts; reserve before dispatch, reconcile usage/unknown conservatively, expire unused reservation only with evidence. These are operational metadata, not new Memory layers. If audited infrastructure already provides equivalent atomic semantics, reuse it. Durable external deletion manifest stores opaque IDs/operation sequence independent of DB backup; consistency protocol in 09. Document aliases/title are sanitized by the same invalidation transaction. Explicit remember with recent source stores only its ref in job, not a duplicated evidence record; direct new text creates USER_EXPLICIT_TEXT. Operation idempotency for explicit jobs via job unique key/payload hash (add field). `attempt_block` lineage is transitive across recalled assistant outputs, not just direct current retrieval. Output invalidation on remove/manual edit propagates via these block IDs; root suppression propagates via attempt_evidence. Conservative recall suppression remains even if later reorganization moves blocks.
