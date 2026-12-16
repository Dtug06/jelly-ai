# S1 Walking Skeleton plan

S1-01 implementation is **COMPLETE**, owner review **ACCEPTED** for the approved synthetic slice, release **NOT_RELEASED**. S1-02, S1-03 and S1-04 remain **DRAFT**. See the [decision register](S1_DECISION_REGISTER.md) and [workflow](../engineering/DEVELOPMENT_WORKFLOW.md) before changing readiness. S1-01 has executed acceptance only for its approved synthetic subset; later slices list planned coverage. Full product acceptance requires every applicable canonical scenario, including later surfaces.

Baseline S1 outcome: private owner → persisted message and evidence → identity/runtime context → mock generation → grounded synthesis → restart → eligible recall. For D16/D17 review, buffered delivery couples response waiting to the client request, polling avoids stream wiring but increases read requests, and minimal SSE exercises framing sooner. Prefer enqueue plus snapshot polling for the synthetic slice if approved. Polling and SSE read one persisted attempt lifecycle with one generation path and one state machine. GET is observational. SSE can be added without domain or persistence changes. The canonical contract still describes SSE. Treat late attach and replay as later coverage unless the owner includes them in S1. Preserve owner scope, provenance and durable terminal state. Full replay, multi-tool loops, Vault mutation DSL and backup orchestration are later work.

| Task | Implementation | Owner review | Release | Ready when / current gate | Evidence and residual coverage |
|---|---|---|---|---|---|
| S1-01 | COMPLETE | ACCEPTED | NOT_RELEASED | Scoped owner acceptance recorded; publication/merge requires final mandatory gates | [Detailed task](S1-01_PRIVATE_AUTH_TIMELINE.md), [owner acceptance](../verification/S1-01/runs/owner-closure/OWNER_ACCEPTANCE.md) and [current verification](../verification/S1-01/runs/owner-closure/FINAL_VERIFICATION.md). F1–F4 resolved; verified synthetic auth, principal-derived identity isolation, owner-scoped timeline existence, PostgreSQL provisioning/concurrency and browser reload. Partial AT-05/06/22. |
| S1-02 | DRAFT | NOT_REQUESTED | NOT_RELEASED | S1-01 accepted, D08/D14/D16/D17, the chat Evidence write boundary of D11/D18 and initial D20 budget approved, mock lifecycle fixtures available | Contract and integration tests for idempotent accept, durable completion, mock failure and clock. Scope AT-07/08/09/17 to exercised scenarios. Full streaming/reconnect, cancellation-race and release coverage remain separate unless approved in S1. |
| S1-03 | DRAFT | NOT_REQUESTED | NOT_RELEASED | S1-02 accepted, D09/D10/D11/D15/D18 approved for the exercised path and synthetic evidence fixtures ready | PostgreSQL worker claim/restart and atomic validation cases, policy/read-set rejection and assistant excluded as evidence. Partial AT-10/12/14/23/24. Wider Vault, consent and lifecycle scenarios remain open. |
| S1-04 | DRAFT | NOT_REQUESTED | NOT_RELEASED | S1-03 accepted, D09/D15/D18/D20 policy and budgets approved, restart fixture available | Mock-provider E2E restart and recall, irrelevant/expired/foreign evidence controls and recall-off behavior. Partial AT-04/09/11/15/16/28. Full privacy mutation and restore coverage remain open. |

S1-01 is implemented within its approval scope; S1-02/03/04 remain proposed tasks. Use synthetic fixtures and the deterministic provider mock for acceptance. Proposed contracts need owner review before dependent implementation. Each slice adds only its required migrations via Flyway. Document forward repair and compatibility with existing schema before applying a migration. No production personal data, external web tools, public signup or full 17-table schema.

## S1-01 — Private owner opens an empty conversation

- Lifecycle: implementation COMPLETE; owner review ACCEPTED within the approved synthetic slice; release NOT_RELEASED. [Owner acceptance provenance](../verification/S1-01/runs/owner-closure/OWNER_ACCEPTANCE.md). Actual final gates and merge outcome are recorded separately; acceptance does not imply deployment.
- Approval: D12/D13 are approved for synthetic, single-instance S1-01. No additional D12/D13 approval is awaited for this slice. Deployment and real-personal-data acceptance remain separate and blocked.
- Objective and ownership: an application provisioning use case coordinates Account/settings and Conversation/timeline atomically through public contracts; the authenticated principal observes an empty history page. PR-01/02, BR-01/02/18, CT-01/09, partial AT-05/06/22. CT-07 turn handling belongs to S1-02.
- Evidence: [detailed task](S1-01_PRIVATE_AUTH_TIMELINE.md) and [acceptance report](../verification/S1-01_IMPLEMENTATION.md), including F1–F4 corrections, durable provisioning rollback/concurrency, session/CSRF/throttle/security, read-only history and browser login/reload/logout.
- Boundaries: identity isolation and owner-scoped timeline existence were exercised; actual foreign resource lookup was not verified because no owner-addressed resource route exists. History is an empty page. No production, provider-privacy or real-data acceptance is implied.
- Residual debt: process-local sessions/throttle, serialized BCrypt, frontend Fast Refresh/Mockito warnings, explicit local integration/browser command rather than CI, and unverified deployment TLS/backup/provider/privacy gates. Historical missing RED remains an owner-accepted process deviation; current evidence does not retroactively claim test-first development.
- Handoff: S1-01 synthetic acceptance is recorded; S1-02 still requires scoped review of D08/D14/D16/D17, an approved D11/D18 Evidence write boundary and initial D20 context budget, plus ready mock lifecycle fixtures. None is automatically approved by S1-01 completion. Public registration, account recovery and multiple real owners remain outside S1-01.

## S1-02 — Send a turn and receive a persisted answer

- Objective and ownership: Conversation accepts a message, Context supplies identity and runtime time, Gateway supplies mock generation, frontend subscribes and reloads. PR-02/03/04/08, BR-03–06/14/19/25, CT-02/06/07/09, AT-07/08/09/17.
- Dependencies: S1-01 and the approvals in the readiness table. Input: owner, client message UUID, text and clock. Output: durable turn/attempt, approved delivery and persisted answer.
- Transactions: commit user input, evidence and attempt before model I/O. Model I/O outside transaction. Finalize assistant output and attempt atomically before publishing done.
- Failures and security: duplicate matching UUID returns original state, changed payload conflicts, partial output cannot become recall, GET never dispatches. Enforce owner scoping, one active attempt, deadline and cancellation.
- Acceptance: repeated accept, provider failure and restart preserve correct durable state. If the owner includes cancel/finish and late SSE attach in this slice, verify them against the same persisted lifecycle. No live external tools or production rollout.

## S1-03 — Synthesize one grounded memory from committed evidence

- Objective and ownership: Memory worker consumes one committed synthetic user source and creates a retrievable block. PR-05/07, BR-07/09/11/19/21–24, CT-01/03/04/07/08, AT-10/12/14/23/24.
- Dependencies: S1-02 and D09/D10/D11/D15/D18 decisions for the exercised path. Input: eligible source and revision, cursor, mock proposal. Output: validated block with lineage or explicit failed/pending job.
- Transactions: claim and snapshot separately, model I/O outside transaction, commit accepted block and cursor together after owner, policy epoch and read-set recheck.
- Failures and security: reject invalid schema, unknown evidence and stale policy. Crash/retry cannot duplicate an accepted block or advance past unprocessed evidence. Assistant text is excluded as evidence.
- Acceptance: targeted user source yields one grounded block even if assistant generation fails. Malformed and stale proposals leave durable state intact. Out of scope: rich Vault editing and broad reorganization.

## S1-04 — Restart and continue with eligible memory

- Objective and ownership: Memory supplies an authorized view to Context, Conversation continues through the mock adapter. PR-03/05/06/07, BR-08/10/12/13/20–22/25, CT-01/02/03/06/07/08/09, AT-04/09/11/15/16/28.
- Dependencies: S1-03 and policy, lineage and budget decisions from D09/D15/D18/D20. Input: persisted block, owner session and new prompt. Output: relevant bounded context and committed continuation.
- Transactions: read scoped memory with lineage and policy snapshot, recheck before dispatch and final commit. Network I/O outside database transaction.
- Failures and security: missing or ineligible memory is omitted, stale lineage cannot reach the model, recall off applies to indirect recall, current correction wins.
- Acceptance: authenticate, send, see response, synthesize, restart with preserved DB, send follow-up and observe eligible recall. Negative controls cover recall off, expiry and foreign owner. Out of scope: semantic forgetting guarantees and release-grade restore drills.
