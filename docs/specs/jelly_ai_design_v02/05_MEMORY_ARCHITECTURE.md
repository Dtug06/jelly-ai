# 05 — Memory Architecture

**Authority:** evidence, knowledge mutation, processing and recall policy. [P] implements BR-07–12,19–24. No Behavior Engine. LLM performs understanding, backend performs data integrity and authorization.

## 1. One model of knowledge

```mermaid
flowchart LR
 E[User evidence] --> B[Knowledge blocks]
 B --> D[Topic documents: Vault]
 B --> V[Authorized view]
 E -->|recent only| V
 V --> X[Context]
 X --> A[Assistant output + lineage]
 E -->|owner only| H[History]
```

Evidence is what user said or explicitly entered, not proof of objective reality. One source has stable ID and owner, timestamp, kind, processing status and policy. Personal evidence only `CHAT_USER_MESSAGE`, `USER_EXPLICIT_TEXT`, `USER_EDIT_TEXT`; external content and assistant text are never independent personal evidence. Assistant may be context to interpret a recent user response, only if authorized; if meaning depends on assistant's context, record its root user sources as well or skip unsupported assertion. No model-generated summary used as independent evidence. Root refs always point to actual user evidence; no graph of recursive derived facts. A new block derived from other blocks inherits all their supporting roots; do not drop refs without evidence/revalidation. This makes invalidation one hop from roots, rather than arbitrary propagation graph.

Document groups blocks by topic; title, aliases and order editable. Block = coherent paragraph/short section with independent sources, stable ID, version, priority CORE/NORMAL, state, epistemic label (USER_REPORTED / OBSERVATION), timestamps and optional temporal wording. Labels describe provenance, not a taxonomy of human habits. A document is rendered Markdown on read, not duplicated Markdown text stored elsewhere. If a block has unrelated assertions with different sources, split it. Core is only priority metadata on existing blocks: e.g. communication style, current goals; not a separate copy. AI may reorganize documents and Core labels; developer does not create fixed personal categories. At most bounded blocks returned; document grouping is not an authorization boundary.

Synthetic example:

```text
Document: Learning backend; aliases: Java, Spring, internship
b1 CORE USER_REPORTED: User prefers to discuss design before coding. [s1]
b2 NORMAL USER_REPORTED: As of Dec 12 user is preparing for an internship. [s2]
b3 NORMAL OBSERVATION: Recent chats suggest project-based study is helpful, not confirmed as preference. [s1,s3]
```

Do not represent one-off mood, fictional roleplay, quoted third-party facts, speculative diagnoses or secrets as stable facts. User statements can be false or outdated; use attributed language when needed. Store dated changes when useful, not contradiction-as-error. No arbitrary confidence score. Backend validates shape, refs and ownership, not semantic truth; tests and review detect grounding errors.

## 2. AI knowledge maintenance contract (CT-04)

Input: bounded eligible source handles, relevant current blocks/doc metadata, read-set versions, epoch, budget. Output a mutation plan; use temporary handles only inside plan. Primitive operations: `CREATE_DOCUMENT`, `UPDATE_DOCUMENT` (title/aliases), `UPSERT_BLOCK` (full block content/root refs, expected version or new local ID), `MOVE_BLOCK` (doc/order), `ARCHIVE_BLOCK`, `ARCHIVE_DOCUMENT` (only empty of active blocks). Merge/split/rename are compositions of primitives in same transaction, not independent subsystems or destructive deletes. Empty plan = NOOP. No agent restore suppressed blocks, hard deletion, consent, identity mutation or unrestricted SQL.

```json
{
  "changes": [
    {"op":"UPSERT_BLOCK","id":"b1","expectedVersion":3,"documentId":"d1","text":"User now reports preferring design discussions.","priority":"CORE","epistemic":"USER_REPORTED","sourceRefs":["S1","S2"]}
  ]
}
```

SourceRefs resolve to root IDs in authorized input only. Existing block root refs may be carried as lineage without reading expired raw text; a new assertion must be supported by new eligible user evidence or already grounded eligible block content. The backend rejects adding a suppressed or correction-excluded root to a new assertion; unchanged eligible blocks may be moved/reordered without changing their roots. Each affected doc/block version + source/epoch is checked, including read dependencies used to derive new content. Atomic apply or reject; no partial commit. Validate limits, state transitions, title/alias normalization, final doc membership, allowed evidence and consent per block. Retained statements retain supporting roots; new statements need supplied roots. Move/reorder preserves roots. Cannot archive or overwrite user-pinned/manual block without explicit owner action; when newer evidence contradicts pinned content create a separate dated observation and surface conflict; no false current claim. This pin is an ownership protection, not confidence. Explicit owner correction may unpin/replace. Reject sensitivity uncertain rather than auto-save. Model should propose conservative NOOP for unsupported changes. A malformed plan gets one repair within budget, otherwise retry/fail job visibly. No user-level confirmation for ordinary automatic facts, only sensitive grant or ambiguous consequential operations.

## 3. Durable processing independent of assistant

Source seq allocated monotonically per owner inside TX with acceptance of user message or explicit text. Auto cursor processes ordered `CHAT_USER_MESSAGE` sources; explicit text sources have their own jobs, auto scanner marks those entries NOT_AUTO (never skips an earlier user message). A source accepted while auto-memory off or when excluded is recorded as non-auto-eligible; enabling auto later does not retroactively ingest that source unless explicit owner selection (within current rules). Explicit remember can run with auto off. Recall off suppresses cross-turn model context, not history UI; auto-memory is independent and its separate processing purpose is explained in UI; if owner turns both off, no background synthesis or recall. Consent applies regardless of both flags.

Default cadence candidate: run after 10 minutes idle or 12 new eligible user messages, whichever first, plus daily catch-up and priority for sources nearing cutoff. One auto job active per owner. Read up to 20 contiguous source records, bounded tokens, ending at fixed highwater; defer a very recent user message with active generation briefly (not required to wait for success). Source becomes eligible immediately on durable acceptance; assistant failure does not exclude. Source with explicit skip/gap outcome advances cursor; transient failure does not. Commit plan, each source outcome (PROCESSED/NOOP/SKIP/GAP), job success and next contiguous cursor atomically. A successful NOOP is a real processing outcome, not discarded evidence. If permanently failed or expired unprocessed, record visible GAP with reason and owner review; no silent cursor advance. Failed batch can retry or split deterministically to isolate poison source; cap retries; no endless blocking. Explicit job uses idempotency key, source ID and epoch; never moves auto cursor. Manual re-share creates fresh evidence; no silent backfill older raw. Worker runs only when backend awake; recovery catch-up on restart.

Cutoff = server UTC now minus 30×24h. Recheck on dispatch/commit; if crossed while processing, discard proposal using expired pending raw, record gap. Existing long-term block can cite older root evidence (eligibility for derived differs from raw). If a root is old, worker may use authorized block as prior understanding, but not read raw text from expired source to synthesize new details. Merge/move can carry existing roots; update with new current evidence. Upcoming cutoff monitoring makes omissions visible but cannot guarantee every source gets distilled if server offline or model fails. No artificial extension of 30-day policy.

## 4. Correction, explicit remember, consent

- Clear correction in current user message wins in response immediately; agent later updates current understanding, keeps old dated statement if still useful. Manual edit creates new USER_EDIT_TEXT evidence, pins affected block by default, and marks replaced block's old roots excluded from automatic synthesis (source-level conservative, may require re-share for unrelated portions). Other existing blocks with same roots are not automatically suppressed for correction unless their content is stale; owner sees affected blocks and may correct/forget. Do not conflate correction with forget. Old raw within cutoff can appear only as dated history; context instructions prefer current correction. If contradictory automatic source is already in job snapshot, version/epoch CAS rejects it. New contradictory evidence to pinned block surfaces conflict rather than silently overriding. Explicit user edit may set new current content and unpin later.
- Explicit remember endpoint is user action with exact text/scope and request ID, not arbitrary model write. Chat proposes an action card, click is explicit authorization for ordinary information (no further confirmation). Direct Memory UI submit equivalent. Receipt 202 pending, only report saved after job succeeded and resulting block(s) active. If no useful change or denied say so; never claim saved. `USER_EXPLICIT_TEXT` is standalone new user-provided text; if user selects existing recent message, job references that same evidence (no duplicated text or new evidence root), and explicit action metadata records authorization. If selecting old history, require re-share as new text; warn effect.
- Sensitive long-term memory: grant tied to explicit source IDs and purpose DURABLE_MEMORY; no blanket permission. Consent requested only when useful, not by repeated prompts; denied/revoked source excluded. Store minimal pending scope, no separate sensitive draft. If block combines mixed roots, all need permission. Consent to send current message to hosted model is distinct from durable memory consent. If classifier uncertain skip durable content; residual risk disclosed. No secrets in Vault even via explicit remember.

## 5. Retrieval (CT-03)

A single authorized recall service applies BR-08/09/12/20/22 before ranking or model dispatch. Recent user messages in 30 days, completed assistant messages only if root lineage valid; exclude partial and stale/unknown lineage. Current message injected once. Long-term active blocks with eligible roots; Core is prioritized within soft budget, not always all. Keyword search over title, aliases and content + recent conversational terms, exact boosts and freshness tie-break; use PostgreSQL normalized case/diacritic matching with FTS candidate; test Vietnamese. Bounded query variants; model can call `search_memory` with improved terms (same policy). No mandatory planner call for every turn; no graph/vector DB until recall benchmark warrants. Return block/section plus date and source handles; rank eligible blocks, not entire documents. Titles/aliases are navigation and ranking metadata only; do not inject them as independent claims into conversational model context. Worker sees doc metadata only for authorized eligible documents; titles/aliases must be grounded in permitted active blocks, and invalidation sanitizes metadata. No cross-owner, stale or suppressed fallback. User history view is separate from model recall; if user manually re-shares text it is new evidence with current policy. Tool search may not fetch old raw archive.

## 6. Remove, forget, delete: one policy system

| User action | Scope | Effect |
|---|---|---|
| Remove block/document | selected derived content | archive/suppress selected blocks; exclude their roots from future auto synthesis to avoid immediate recreation; invalidate assistant recall that used selected blocks via transitive attempt_block lineage; raw recent recall remains allowed; related blocks unchanged; UI explains this is NOT forget |
| Forget sources | explicit source IDs and affected blocks/outputs | block raw recall and synthesis for selected roots; invalidate all blocks and assistant outputs whose lineage intersects; prevent future replay; history still viewable if not deleted |
| Delete history | selected message IDs/turn/history scope | forget intersecting source IDs first; remove selected message bodies and affected derived content/lineage payload by purge; retain metadata tombstones as needed; user-visible status for pending physical purge |
| Revoke sensitive consent | grant/source scope | block derived recall and durable synthesis for affected roots; conservative suppression of affected cross-turn raw/assistant recall for privacy; current newly provided input only subject to fresh permission |

All mutation scopes are previewed with exact root IDs, block IDs, outputs and collateral impact. Document-level action expands to selected blocks; source shared across topics can affect them all, not just the requested label. Preview owner-bound/versioned/short-lived, stale preview rejected. Natural-language topic requests are proposals: search likely matches, show selection; not an assertion that every semantic mention is discovered. If unable to determine safe scope, offer explicit larger source/date range or recall off, not silent global cutoff. For proven scope, transaction under OwnerFence updates source eligibility, invalidates active blocks (whole block if one root suppressed), flags affected assistant outputs ineligible, invalidates active attempts, increments epoch and writes purge job where needed. Search only active eligible rows, no async stale projection. User-visible original archive may still contain words; mark this clearly. No dependency scan over arbitrary prose; known root lineage provides deterministic exclusion. Rebuild eligible unaffected content only from permitted evidence and never from suppressed text; user can re-share unrelated information if conservative suppression removed it. No guarantee about unknown paraphrases, new user messages, model priors, historical user copies or external provider copies. Durable receipt `EFFECTIVE` means selected sources not used by supported model paths, not physical purge complete. See 09 for backup and output limits.

## 7. Evaluation

Synthetic cases: explicit/repeated habits, jokes and quotes, evolving goal, same topic synonyms, cross-topic shared source, multi-root block, stale lease, auto off, sensitivity grant/revoke, cutoff, failure gap, assistant hallucination feedback, duplicate job, user edit pin, merge/split, forget while streaming. Track groundedness/recall precision and missed items, job lag, duplicate rate, costs. Do not mark all memory correct just because references exist. See AT-10–16,24–28.

## 8. Cross-domain policy matrix (examples for consistency review)

| Situation | History UI | Recent AI recall | Durable synthesis / derived recall | Active attempt / job |
|---|---|---|---|---|
| User message saved, assistant fails | visible user text, failed attempt | user eligible; failed assistant excluded | eligible user may be distilled | worker independent |
| Root age >30d, active grounded block | visible if retained | raw excluded; assistant that depended on raw root excluded | block can be recalled; old raw not re-read | pending raw becomes gap |
| Auto off | unchanged | unchanged if recall on | no auto processing; existing blocks remain eligible; explicit job allowed | old auto job fenced |
| Recall off | unchanged | none outside current input | existing blocks not available to chat; auto synthesis only if separately enabled | cancel stale attempt, restart under fresh policy |
| Remove one block | unchanged | raw still eligible | selected block and auto synthesis from its roots excluded; other eligible existing blocks remain | epoch bump, invalidate outputs using block |
| Forget one root shared by two topics | visible unless delete | root and dependent assistant excluded | both dependent blocks suppressed; other blocks unaffected | epoch bump, cancel/reject stale work |
| Sensitive consent revoked | retained unless delete | selected source and dependent assistant excluded | no durable recall/synthesis for revoked roots | fence, stale job rejected |
| Delete history | selected content removed after purge | selected roots blocked immediately | impacted derived payload invalidated/purged per preview | fence + durable manifest + purge receipt |

Source-lineage conservatism can hide an assistant message that also contains useful unrelated content. This is intentional over-exclusion to make known-source policy enforceable without attempting semantic redaction of prose. Measure how often it occurs; do not weaken the policy by guessing which part of model output actually used the source.

## Approved S1-02 boundary only

Evidence append/sequence and committed scan ownership follow [Domain Model](03_DOMAIN_MODEL.md). S1-02 accepts one user-message root before generation, ingest eligibility and CURRENT_INPUT lineage. No Memory worker/blocks/recall/explicit remember/edit/consent API is implemented or approved by this slice; future S1-03/04 use the same committed source contract. Other Memory proposals retain their status.

## Approved synthetic S1-03 scope

The scoped worker processes one contiguous registered source per job on startup and at 30-second ticks. A bounded plan contains NOOP or one create-only USER_REPORTED block with a direct eligible root and NORMAL priority in a neutral document. Grounding uses an independent fixture oracle. The worker records PROCESSED, NOOP, SKIP or GAP atomically with cursor advance. Job wait, retries, correction precedence and metadata projection are defined by the [approved packet, A–G](../../tasks/S1-03_DECISION_PACKET.md). Broader batches, Core mutation, recall and privacy operations remain future scope.

## Approved synthetic S1-04 boundary

Authorized synthetic S1-04 recall adds separate RECENT_RECALL and DERIVED_RECALL views (CT-03). Authorize eligible USER metadata before any raw read; strict 30×24h for raw only. Derived recall uses independently granted direct roots and exact-content fixture attestations established while the authorized raw body was eligible; never reread expired raw for derived authorization. Recall-off and source denials fail closed. Auto, history and synthesis flags remain independent. No assistant, tool or Vault expansion. See [approved S1-04 packet](../../tasks/S1-04_RECALL_DECISION_PACKET.md) and [owner attestation condition](../../verification/S1-04/OWNER_APPROVAL.md). Existing proposed or previously accepted broader scopes are not changed.

## S2 synthetic scope

[Atomic plans and derived support](11_S2_MEMORY_INTEGRITY.md) applies within owner approval of 2026-12-18. Its specific clauses override earlier proposals only in this scope. See the slice table for contract IDs and activation gates.
