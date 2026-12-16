# S1-02 Readiness Review — Persisted synthetic conversation

Status: DRAFT — NOT READY. Preparation only; no S1-02 code, route, migration or owner approval is created by this document. The F5 gate for S1-01 passed before this review was written; S1-01 still awaits final owner acceptance and commit/merge. The combined documentation snapshot must be verified again before handoff.

## Authority and context loaded

This is an analysis of the [Walking Skeleton](S1_WALKING_SKELETON.md), [task convention](TASK_TEMPLATE.md), [decision register](S1_DECISION_REGISTER.md), [domain rules](../specs/jelly_ai_design_v02/03_DOMAIN_MODEL.md), [system architecture](../specs/jelly_ai_design_v02/04_SYSTEM_ARCHITECTURE.md), [memory architecture](../specs/jelly_ai_design_v02/05_MEMORY_ARCHITECTURE.md), [context engineering](../specs/jelly_ai_design_v02/06_CONTEXT_ENGINEERING.md), [data model](../specs/jelly_ai_design_v02/07_DATA_ARCHITECTURE.md), [API contracts](../specs/jelly_ai_design_v02/08_API_TOOL_CONTRACTS.md), [security/reliability](../specs/jelly_ai_design_v02/09_SECURITY_RELIABILITY.md), [acceptance references](../specs/jelly_ai_design_v02/10_IMPLEMENTATION_PREPARATION.md), [engineering standards](../engineering/ENGINEERING_STANDARDS.md), [test strategy](../engineering/TEST_STRATEGY.md) and [ADR 0002](../adr/0002-model-gateway.md). Existing implementation context is S1-01 V1 account/settings/timeline and its session/CSRF/error contract.

Canonical sources and the existing decision register retain authority. Candidate contract examples below describe what owner review must resolve, not an effective parallel specification. Once approved, synchronize affected canonical sources, fixtures and the detailed implementation task together before READY. Do not renumber decisions or treat a proposal here as approval.

## 1. Business objective

Exercise PR-02/03/04/08 through a synthetic private conversation: the authenticated owner sends a message, acceptance durably records the user message and personal evidence before mock generation, and a complete answer becomes visible only after durable completion. Reload and restart preserve authoritative state without duplicate turns, sources or hidden regeneration. No grounded-memory synthesis/recall is delivered here; that remains S1-03/04. Real providers, tools accessing the Internet and personal data remain blocked.

## 2. User flow

1. Owner signs in using accepted S1-01 authentication and sees the existing timeline.
2. Web creates one clientMessageId UUID for a deliberate send and submits text with current session/CSRF. Network uncertainty reuses that ID; a new intentional message uses a new ID.
3. Backend resolves principal, validates input and replay rules, and atomically accepts input/evidence/queued attempt. Conflicting reuse returns a safe conflict, not another message.
4. Application worker claims the persisted attempt. Context supplies approved versioned identity, server clock and bounded authorized input. Deterministic mock adapter produces a controlled success or failure outside database transactions.
5. Web observes the same attempt using the owner-approved delivery mechanism. GET never dispatches generation. Completed output is read from durable state; UI must not imply success for partial/failed output.
6. On reload or process restart, reconcile persisted state; explicit retry/cancel follow the approved lifecycle. Disconnect is not implicit cancellation.

No composer/worker/paging implementation exists yet. Default timezone, locale, identity version, context scope and retry/cancel inclusion require owner decisions before executable fixtures can be finalized.

## 3. Domain ownership

| Responsibility | Canonical owner / proposed boundary | Constraint |
|---|---|---|
| Authenticated identity and settings/policy snapshot | Account/Policy, CT-01 | Principal supplies owner; client/model never selects owner or epoch |
| Timeline, turn, message, attempt, sequence, replay and terminal outcome | Conversation, CT-07/09 | Private persistence; public application-facing use cases |
| Shared provider-neutral model execution | Gateway under D14 and Proposed ADR 0002, CT-06 | Adapter owns transport/provider DTOs only; no domain writes |
| Versioned canon | Identity, CT-02 / BR-06; D08 persona decision | User/history/tool data cannot rewrite instructions |
| Authorized transient context and orchestration | Companion/Context, CT-02/05/06 | No second prompt store; current input exactly once; refresh time per dispatch |
| User Evidence and owner source sequence | D11/D18 ownership still Proposed | One append contract, one logical writer, shared transaction with turn acceptance |
| Future source processing | Memory worker, CT-03/04/07 | Reads committed sources independently of assistant success; not implemented here |

Evidence alternatives remain the two already documented in Domain Model §2: (A) Conversation owns the public append capability, economical for chat but coupling future explicit remember/edit to Conversation; (B) Evidence is logically independent, with the first implementation colocated with chat persistence, offering a neutral write contract at the cost of explicit ownership. Logical ownership, physical PostgreSQL placement, package location and application transaction coordination are separate decisions. Recommend evaluating B without new deployment/module infrastructure; this is Proposed, not selected. Neither option permits independent duplicate append/sequence paths. Future explicit remember/edit are consumers, not implemented now.

## 4. Sequence diagram — canonical candidate

```mermaid
sequenceDiagram
    participant U as Authenticated Web
    participant A as Application API
    participant C as Conversation
    participant E as Evidence capability (owner TBD)
    participant D as PostgreSQL
    participant W as Worker / Orchestrator
    participant X as Context + Identity + Clock
    participant G as Shared Mock Gateway
    U->>A: POST turn(clientMessageId, text, CSRF)
    A->>C: accept(principal owner, request)
    C->>D: BEGIN; scope + replay + serialization checks
    C->>E: append CHAT_USER_MESSAGE in same transaction
    E->>D: allocate owner source_seq + evidence reference
    C->>D: turn + user message + QUEUED attempt; COMMIT
    A-->>U: persisted IDs/status (canonical streamUrl)
    W->>D: claim QUEUED with lease + epoch; COMMIT
    W->>X: build authorized bounded snapshot
    X-->>W: identity version, fresh clock, input once, lineage/budget
    W->>G: normalized request outside DB transaction
    G-->>W: mock finish or typed failure
    W->>D: guarded TX assistant + lineage + COMPLETED; COMMIT
    U->>A: GET snapshot or approved subscription
    A-->>U: authorized durable result, never new work
```

Polling versus SSE changes only observation. Buffered model output could be a presentation choice over this same lifecycle, but blocking generation inside POST would replace the canonical queue/worker contract and cannot be silently substituted.

## 5. Database entities and migration requirements — planning only

Current V1 contains account, settings(owner/version) and timeline(id/owner/next_seq). Do not edit V1 or create a migration in this batch. A future minimal additive migration after V1 must be reviewed against actual PostgreSQL constraints and approved scope, not instantiate all candidate relations.

| Candidate change | Necessary invariant / approval dependency |
|---|---|
| turn | Owner/timeline linkage; unique timeline/client_id; exact accepted-payload identity; selected_attempt nullable and completed/same-turn |
| message | One user message per turn, at most one assistant per attempt; unique timeline/seq; server timestamp; owner-scoped parent links; assistant completion/recall eligibility distinct from UI state |
| attempt | QUEUED/RUNNING/terminal status, owner/turn/timeline, epoch, lease token/expiry, identity version, normalized failure and bounded usage metadata; partial unique active per timeline; retry request uniqueness |
| evidence | One CHAT_USER_MESSAGE reference to the user message with no duplicate text; owner/source_seq unique; timestamp/kind/state/eligibility-at-ingest; minimum durable processing metadata needed for later scan |
| attempt_evidence | Root lineage and use purpose for all admitted sources before dispatch and atomic finalization; no assembled prompt persistence |
| settings extensions | next_source_seq and policy/context snapshot fields actually required: epoch, timezone/locale and ingest policy defaults must be approved; no inferred real-user settings |
| usage_day | Required if approved D20 daily hard budget/reservation spans restart; mock accounting and any deferred real-cost gate must be explicit, not an in-memory substitute for the canonical durable cap |

Composite owner/parent keys prevent foreign links. Allocate timeline sequence and source sequence under durable row serialization, not count-before-insert. Reject invalid source-role links. One active attempt includes QUEUED and RUNNING; terminal transition and selected_attempt constraints require executable PostgreSQL checks. Do not add document/block/job/consent/tool-artifact tables unless the approved slice introduces a real consumer. Memory storage is not a prerequisite merely to append durable user evidence.

Preparation still lacks exact approved DDL/backfill/defaults. A future V2 may combine the necessary additive changes in one atomic migration; precise files/count are not approved here. Existing V1 owner/settings/timeline and credentials must survive migration/restart. Verify rollback on disposable tmpfs fixtures; applied migration repair is forward-only, preserving the development volume.

## 6. API contracts and fixtures to approve

The [canonical API §2](../specs/jelly_ai_design_v02/08_API_TOOL_CONTRACTS.md) remains the candidate; no new route is effective in S1-01.

| Candidate endpoint | Canonical request / result | Readiness issue |
|---|---|---|
| POST /api/v1/chat/turns | {clientMessageId: UUID, text}; 201 new / 200 identical replay; {turnId,userMessageId,attemptId,status,streamUrl}; 409 busy or payload conflict; 422 invalid | Confirm exact text comparison/normalization, replay-before-busy precedence and ambiguous whitespace rule |
| GET /api/v1/chat/attempts/{id} | Authoritative owner-scoped persisted snapshot, message/content if retained, error/sources | Approve exact DTO field/null/state fixtures and foreign/absent 404 behavior |
| GET /api/v1/chat/attempts/{id}/events | SSE observes existing attempt only | Decide S1-02 inclusion; framing/reconnect/late attach coverage explicit |
| POST /api/v1/chat/attempts/{id}/cancel | Terminal no-op; active transitions to CANCELLED; 200 snapshot | Decide inclusion now versus later; race invariant cannot be replaced with a second state machine |
| POST /api/v1/chat/turns/{id}/retry | {retryRequestId: UUID}; latest unsuccessful only; no duplicate user message/evidence; same-ID replay | Decide exact statuses/DTO and replay authorization/state precedence |
| GET /api/v1/chat/messages?before=&limit= | Owner-scoped stable opaque cursor, range 1–50, ascending page with nextCursor and attempt status/citations | S1-01 currently returns only an empty page and rejects cursors; adding real paging is an explicit S1-02 contract change |

Illustrative request fixture for review: {"clientMessageId":"d7a0bea5-8b3d-490f-a65d-64362fc42b84","text":"Synthetic hello"}. Expected IDs are generated UUIDs; replay returns the same persisted IDs and current authorized state, not a second queued attempt. This is a proposed fixture, not an executed S1-02 test.

Polling proposal reuses GET attempt snapshot and the same worker/state machine. Whether the POST response replaces/adds streamUrl with another observation reference requires explicit D16/D17 approval and synchronized canonical contract changes. No alternate DTO is silently made effective by this review. Login/logout/CSRF/error envelope remain S1-01 contracts. Protected anonymous mutations must return 401 before CSRF, authenticated invalid CSRF 403, then approved validation/replay/busy/ownership precedence; precise multi-error cases must be fixtures, not inferred product requirements.

## 7. Transaction boundaries

- Accept: resolve owner/settings and acquire the approved serialization order; check matching replay and authorization; validate exact input/budget; serialize timeline and source sequence; write turn/user message/evidence/QUEUED attempt together. Any failure rolls back all writes and allocations. No external/model I/O.
- Claim: guarded QUEUED→RUNNING with lease/epoch in a short transaction. A lease gives dispatch rights only while current; stale claims cannot publish or commit.
- Admission: register every actually admitted root and use purpose before each dispatch, union across rounds; snapshot settings/identity/clock/budget through public contracts. Model call occurs after transaction completion and under a short owner dispatch fence where applicable.
- Finish: recheck current lease, epoch, eligibility and expected RUNNING state; commit final assistant, lineage, usage reconciliation, selected attempt and terminal status atomically before done. Failed commit cannot produce success; reconcile durable state after uncertain outcome.
- Cancel/retry/recovery: same owner and serialization/CAS boundary; first committed terminal transition wins; retry is a new attempt on the same user turn/evidence. Claim/recovery never duplicates accepted input.

Domain Model §2 lock ordering is still a proposal: owner boundary/settings before timeline/attempt/source, stable key order. Final ordering must be agreed across the approved write paths, including provisioning compatibility. Do not claim an in-memory lock alone enforces durable absence/uniqueness invariants.

## 8. State machine

```mermaid
stateDiagram-v2
    [*] --> QUEUED: atomic accept or explicit retry
    QUEUED --> RUNNING: current lease claim
    QUEUED --> FAILED: deadline or recovery failure
    QUEUED --> CANCELLED: authorized cancel or policy invalidation
    RUNNING --> COMPLETED: final output and lineage committed
    RUNNING --> FAILED: model / budget / lease failure
    RUNNING --> CANCELLED: cancel wins or epoch invalidation
    COMPLETED --> [*]
    FAILED --> [*]
    CANCELLED --> [*]
```

Turn status is derived from its latest attempt; no second generation state machine. Retry creates a new QUEUED attempt rather than reopening a terminal attempt. Only a completed attempt can be selected. Delivery mechanisms do not introduce independent generation paths.

## 9. Failure handling

Database failure before acceptance means no accepted turn/source. Duplicate same-ID same-text returns persisted state; changed text conflicts. Concurrent sends yield at most one active attempt using database enforcement. Mock failure, malformed finish/tool proposal, EOF without valid completion, deadline or cancellation must never commit a completed assistant. Partial text is non-recallable and cannot masquerade as final output.

Canonical Security §2 allows at most one safe transient retry before visible output, within the same deadline/budget; unknown outcome and after-visible-output cases must not replay. Proposed minimal mock S1-02 policy is zero automatic dispatch retries (within that upper bound), with explicit latest-turn retry only; owner must choose it. Restart may claim eligible queued work, fails expired RUNNING without hidden redispatch, and preserves terminal outcomes. A late stale worker cannot commit after another terminal outcome. Poll/SSE disconnect does not create/cancel work. Memory processing failures cannot roll back already accepted chat evidence.

## 10. Security requirements

- Reuse S1-01 session, rotation, CSRF, no-store safe errors and principal-derived ownership. Extend the current logout-only pre-CSRF handling when new protected mutations are approved, with anonymous-without-CSRF and expired-session cases before implementation.
- Owner-scope every turn/attempt/cursor lookup; foreign IDs return canonical 404 without disclosing existence. This is new S1-02 coverage, not inherited S1-01 acceptance.
- Keep adapter credentials/model selection server-side. Mock-only mode must make zero real-provider/network requests. Do not persist assembled prompts or raw provider errors, session/CSRF tokens, user text in logs.
- Backend enforces tool allowlist, arguments, owner/purpose and total budget. Unknown model tool call is denied even if the mock emits it. Recommend no external tool execution in the first approved slice; a clock can be trusted context, not a fictional tool result. Tool-loop inclusion still needs D14 approval.
- Preserve mandatory identity/current input, data-versus-instruction separation, fresh injected clock, eligible lineage and policy epoch. No privacy/recall bypass through retry/replay. If privacy mutation APIs are deferred, do not claim tested revocation/restore guarantees; document how the scoped snapshot/fence remains extensible without changing approved semantics.
- Deployment, provider privacy, sensitive consent, backup restore and real data remain separate release gates.

## 11. Proposed TDD test matrix — NOT RUN

Each row is a future RED→GREEN→REFACTOR increment after READY; these are not S1-02 execution results. Meaningful assertions and deterministic mock/barrier/fake-clock fixtures must exist before implementation.

| Dependency order | Planned selector / layer | Boundary assertion | Trace |
|---|---|---|---|
| 1 | ProtectedMutationContractTest / HTTP security | Anonymous or expired session 401 before missing CSRF; authenticated bad token 403; owner never from body | BR-02/18 CT-01/09; new partial AT-06 |
| 2 | AcceptTurnPostgresTest / real PostgreSQL | Atomic turn/message/source/queued attempt; forced source/attempt failure rolls everything back | BR-03/05 CT-07; AT-07/09 subset |
| 3 | AcceptReplayTest / API+PostgreSQL | Same ID/payload same persisted IDs; mismatch 409; matching replay allowed under approved busy precedence | BR-03/04 CT-07/09; AT-07 |
| 4 | ConcurrentAcceptTest / barrier | Simultaneous same/different IDs, one active attempt, no duplicate source or sequence | BR-01/03/04; AT-07/08 subset |
| 5 | ContextSnapshotTest / fake Clock | Approved canon/version and fresh UTC/local time, input once, correct timezone and no truncation | BR-06/13/14 CT-02; AT-17 subset |
| 6 | GatewayContractTest / deterministic mock | Normalized text/tool/finish/failure; unknown usage remains unknown; no domain mutation or live network | D14 CT-06; AT-09/20 subset |
| 7 | CompletionPostgresTest / integration | Final output+lineage+terminal commit before done; rollback/failure has no completed assistant | BR-05/22 CT-07/09; AT-09 subset |
| 8 | LeaseRecoveryTest / fake Clock+restart | Queued claim once, expired running fails without replay; stale lease cannot finish | BR-04/05 CT-06/07; AT-09 subset |
| 9 | CancelFinishRetryTest / barrier | First terminal commit wins, terminal immutable, latest unsuccessful only, same retry ID idempotent, no new evidence | BR-04 CT-06/09; AT-07/08 if approved |
| 10 | DeliveryObservationTest / API | Repeated GET/late attach/disconnect never dispatch; polling/SSE see same durable state | CT-09; AT-09 exercised delivery only |
| 11 | HistoryOwnershipTest / API+PostgreSQL | Actual foreign attempt/turn/cursor denied; completed/failed state survives reload; stable sequence | BR-01/02/05 CT-09; AT-05/06 subset |
| 12 | BudgetDeadlineTest / fake counters+clock | Mandatory input rejection, aggregate caps and deadline across rounds, unknown usage conservative, durable reservation across restart if in scope | BR-13/25 CT-02/06; AT-16/29 subset |
| 13 | BrowserSyntheticTurnSmoke / E2E | Login→send→observe completed/failed→reload/restart; no duplicate send after uncertainty | PR-02/03/08; selected AT-07/09/17 |

Mock fixtures must name normal completion, failure-before-output, partial/EOF, timeout, cancellation and stale lease outcomes. SSE/reconnect/tool-loop cases are required only if approved for this slice; deferral must preserve core durable invariants and disclose partial AT coverage. AI persona quality would additionally need a versioned synthetic evaluation set/rubric, not mock success or test count.

## 12. Acceptance criteria to approve

Given an accepted owner and approved synthetic settings, when one valid send is replayed with the same UUID and text, exactly one turn/user message/evidence and initial attempt exist. Given changed payload or concurrent other send, the approved conflict wins without data corruption. Given mock completion, output and lineage are committed before observed done. Given failure/restart/cancel, accepted user evidence remains, no partial assistant is eligible for recall and no hidden replay occurs. Given a foreign authenticated fixture, owner-addressed IDs/cursors cannot expose another owner's data. Given injected time and bounded context, the model sees trusted fresh time and input once.

Only exercised AT-07/08/09/17 scenarios may be accepted; full streaming/tool/privacy/product coverage is not implied. S1-01 AT-05/06/22 remain partial. No current S1-02 criterion has executed or passed.

## 13. Dependencies

Owner acceptance of S1-01 remains outstanding. D08/D14/D16/D17, chat Evidence boundary D11/D18 and initial D20 budget remain open. D12 is scaffold approval, not approval of these behaviors; D13 auth approval does not authorize chat routes. Need effective canon/settings defaults, normalized mock gateway fixtures, persisted lifecycle/lease/replay contracts, scope-specific migration/rollback review, PostgreSQL/barrier fixtures and browser delivery fixtures. Live-provider capability/privacy evidence is not a prerequisite for mock-first preparation but remains a real-data/release gate. S1-03/04 dependencies are unchanged.

## 14. Open owner decisions and conflicts

The existing decision register is the sole approval record. The following are review questions, not new decision IDs or an alternative registry.

| Existing ID / source pair | Current meaning / finding | Owner resolution needed and cross-module impact |
|---|---|---|
| D08 naming: owner F5 request Objective D versus canonical README §3 D08 and S1 register D08 | Request calls D08 Model Gateway; both canonical registers use D08 for evolving relationship/persona. Shared Gateway is D14 and Proposed ADR 0002. | Confirm use of canonical IDs: D08 persona/versioned canon and D14 gateway/tool execution. Do not silently renumber. Impacts Identity, Context, Gateway, API acceptance and readiness approvals. |
| D14 / Proposed ADR 0002 | Shared neutral gateway, adapter DTO/transport isolation and deterministic mock are candidates; real adapter/provider choice is not approved. | Approve mock-only port/normalization/failure/cancel and allowed tool scope; decide whether S1-02 permits any tool call. No external tool/provider infrastructure implied. |
| D16/D17: API §2/3 and Architecture foreground flow versus Walking Skeleton delivery proposal | Canonical candidate POST queues and GET SSE observes; polling is explicitly Proposed. D17 canonical meaning is walking-skeleton/release planning, not an independent delivery state machine. | Select delivery scope and exact DTO/fixtures; preserve one persisted lifecycle and observational GET. Approve any delta to streamUrl, late attach, cancel/retry inclusion and recovery/error precedence. |
| D11/D18: Domain §2 proposal versus Conversation→Evidence→Memory diagram and Data §2 source allocation | Atomic chat/evidence transaction is consistent, but logical Evidence owner versus physical colocation remains open. | Choose public append capability ownership and coordinator; allocate source_seq in the same transaction, support future explicit/edit consumers, define committed-read scan contract. Impacts Conversation, Account/settings, Evidence and Memory worker. |
| D20: Context §3 versus present V1 settings/schema and unverified tokenizer/cost | Candidate caps: 8k input characters plus token validation, up to 12k input/2k output per call, 40k aggregate turn tokens, four model calls, four tool calls, 120s; actual cost/day amount and tokenizer are not approved. | Approve mock token estimator/accounting, precise caps/deadline, overflow policy, daily reservation amount and whether real-cost enforcement is explicitly blocked pending live adapter. Select timezone/locale/settings defaults and identity version; no invented product defaults. |
| API §2 text “no whitespace” versus API §4 Proposed exact-text clarification | Existing candidate wording is ambiguous; proposal rejects blank-only text, preserves internal spaces/newlines and compares exact accepted text. | Approve clarification, canonical update and Unicode/whitespace fixtures before validation/idempotency implementation. Affects HTTP, payload identity, message persistence and replay tests. |
| Canonical broad headers: Domain §2 “No S1 domain behavior is implemented” / Implementation Preparation header “No task implemented or test run” versus scoped S1-01 task/report and approved D12/D13 entries | Historical design-status wording is stale; it does not revoke scoped S1-01 approval/evidence. | Record as an out-of-F5 documentation finding. Propose narrow status annotations linking scoped evidence, without rewriting proposed BR/CT/AT or marking product ATs passed. Not changed in this batch because the requested F5 consistency correction targets Walking Skeleton and already-related current records. |

Canonical safety caps and invariants are not waived by the smaller slice. If the owner defers a candidate capability, record exactly which contract/AT portion remains unavailable and preserve the shared lifecycle/data semantics. D09/D15 policy choices needed by any introduced eligibility/recall path must be approved before that dependent path; this review does not extend S1-02 into memory/privacy implementation.

## 15. Definition of Ready assessment

NOT READY. Objective and canonical references are identifiable, but owner approval/effective contracts and executable fixtures are incomplete.

| Ready condition | Current status |
|---|---|
| S1-01 accepted by owner | OPEN: implementation verified; final acceptance/commit/merge pending |
| D08/D14/D16/D17 meanings and scoped choices | OPEN: D08 naming mismatch and delivery/tool/lifecycle choices require owner resolution |
| Evidence append owner, source sequencing and transaction | PROPOSED: no logical ownership approval |
| D20 budgets, settings/timezone/canon defaults and accounting | OPEN: candidates only |
| Exact API/error/replay/delivery fixtures | NOT READY until decisions become effective |
| Mock lifecycle, PostgreSQL/barrier and browser fixtures | PLANNED, NOT IMPLEMENTED / NOT RUN for S1-02 |
| Minimal migration and recovery/backfill reviewed | PLANNED, no migration created |
| Real personal data | BLOCKED, not needed for synthetic readiness |

Next steps in dependency order: owner resolves the existing decision questions and accepts S1-01; synchronize canonical sources/register and narrow the S1-02 detailed task; finalize fixtures/schema/locking/recovery; pass Ready; only then start small test-first increments in the order above. Current authorization ends with this review and F5 handoff, not implementation. No S1-02 branch, code, migration or API was created.
