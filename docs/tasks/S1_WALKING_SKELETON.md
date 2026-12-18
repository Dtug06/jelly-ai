# S1 Walking Skeleton plan

S1-01 and S1-02 are COMPLETE and ACCEPTED within their approved synthetic scopes. Both remain NOT_RELEASED. S1-03 implementation is COMPLETE with final gate receipts; S1-04 implementation COMPLETE in its approved synthetic scope; verification is indexed by the [handoff](../verification/S1-04/HANDOFF.md). See the [decision register](S1_DECISION_REGISTER.md) and [workflow](../engineering/DEVELOPMENT_WORKFLOW.md). Wider product acceptance requires all applicable canonical scenarios.

Baseline S1 outcome: private owner → persisted message and evidence → identity/runtime context → mock generation → grounded synthesis → restart → eligible recall. For D16/D17 review, buffered delivery couples response waiting to the client request, polling avoids stream wiring but increases read requests, and minimal SSE exercises framing sooner. Owner approved enqueue plus snapshot polling for synthetic S1-02; use the effective canonical API subset. Polling and SSE read one persisted attempt lifecycle with one generation path and one state machine. GET is observational. SSE can be added without domain or persistence changes. The broader future canonical contract describes SSE, deferred in S1-02. Treat late attach and replay as later coverage unless the owner includes them in S1. Preserve owner scope, provenance and durable terminal state. Full replay, multi-tool loops, Vault mutation DSL and backup orchestration are later work.

| Task | Implementation | Owner review | Release | Ready when / current gate | Evidence and residual coverage |
|---|---|---|---|---|---|
| S1-01 | COMPLETE | ACCEPTED | NOT_RELEASED | Scoped owner acceptance recorded; publication/merge requires final mandatory gates | [Detailed task](S1-01_PRIVATE_AUTH_TIMELINE.md), [owner acceptance](../verification/S1-01/runs/owner-closure/OWNER_ACCEPTANCE.md) and [current verification](../verification/S1-01/runs/owner-closure/FINAL_VERIFICATION.md). F1–F4 resolved; verified synthetic auth, principal-derived identity isolation, owner-scoped timeline existence, PostgreSQL provisioning/concurrency and browser reload. Partial AT-05/06/22. |
| S1-02 | COMPLETE | ACCEPTED | NOT_RELEASED | S1-01 PR #2 verified, synthetic M1–M4 approved | [Task](S1-02_PERSISTED_SYNTHETIC_CONVERSATION.md), [owner acceptance](../verification/S1-02/runs/owner-closure/OWNER_ACCEPTANCE.md) and [verification](../verification/S1-02/runs/owner-closure/FINAL_VERIFICATION.md). Wider coverage remains partial. |
| S1-03 | COMPLETE | ACCEPTED | NOT_RELEASED | S1-02 accepted, D09/D10/D11/D15/D18 approved for the exercised path and synthetic evidence fixtures ready | PostgreSQL worker claim/restart and atomic validation cases, policy/read-set rejection and assistant excluded as evidence. Partial AT-10/12/14/23/24. Wider Vault, consent and lifecycle scenarios remain open. |
| S1-04 | COMPLETE | ACCEPTED | NOT_RELEASED | S1-03 accepted, D09/D15/D18/D20 policy and budgets approved, restart fixture available | Mock-provider E2E restart and recall, irrelevant/expired/foreign evidence controls and recall-off behavior. Partial AT-04/09/11/15/16/28. Full privacy mutation and restore coverage remain open. |

S1-01 is implemented within its approval scope; S1-02 is implemented and accepted in synthetic scope. S1-03 has an approved synthetic specification. S1-04 implementation COMPLETE in its approved synthetic scope; verification is indexed by the [handoff](../verification/S1-04/HANDOFF.md). Use synthetic fixtures and the deterministic provider mock for acceptance. Proposed contracts need owner review before dependent implementation. Each slice adds only its required migrations via Flyway. Document forward repair and compatibility with existing schema before applying a migration. No production personal data, external web tools, public signup or full 17-table schema.

## S1-01 — Private owner opens an empty conversation

- Lifecycle: implementation COMPLETE; owner review ACCEPTED within the approved synthetic slice; release NOT_RELEASED. [Owner acceptance provenance](../verification/S1-01/runs/owner-closure/OWNER_ACCEPTANCE.md). Actual final gates and merge outcome are recorded separately; acceptance does not imply deployment.
- Approval: D12/D13 are approved for synthetic, single-instance S1-01. No additional D12/D13 approval is awaited for this slice. Deployment and real-personal-data acceptance remain separate and blocked.
- Objective and ownership: an application provisioning use case coordinates Account/settings and Conversation/timeline atomically through public contracts; the authenticated principal observes an empty history page. PR-01/02, BR-01/02/18, CT-01/09, partial AT-05/06/22. CT-07 turn handling belongs to S1-02.
- Evidence: [detailed task](S1-01_PRIVATE_AUTH_TIMELINE.md) and [acceptance report](../verification/S1-01_IMPLEMENTATION.md), including F1–F4 corrections, durable provisioning rollback/concurrency, session/CSRF/throttle/security, read-only history and browser login/reload/logout.
- Boundaries: identity isolation and owner-scoped timeline existence were exercised; actual foreign resource lookup was not verified because no owner-addressed resource route exists. History is an empty page. No production, provider-privacy or real-data acceptance is implied.
- Residual debt: process-local sessions/throttle, serialized BCrypt, frontend Fast Refresh/Mockito warnings, explicit local integration/browser command rather than CI, and unverified deployment TLS/backup/provider/privacy gates. Historical missing RED remains an owner-accepted process deviation; current evidence does not retroactively claim test-first development.
- Handoff: S1-01 synthetic acceptance/merge is recorded; S1-02 scoped packet and fixture preparation now have separate direct approval in the register, not approval inferred from S1-01 completion. S1-02 later completed scoped execution and owner acceptance. See its linked closure records. Public registration, account recovery and multiple real owners remain outside S1-01.

## S1-02 — Persisted synthetic turn and offline response

- [Task](S1-02_PERSISTED_SYNTHETIC_CONVERSATION.md), [register](S1_DECISION_REGISTER.md#effective-s1-02-decision-packet) and [acceptance](../verification/S1-02/runs/owner-closure/OWNER_ACCEPTANCE.md).
- One accept transaction for turn/user/Evidence/attempt, independent logical append owner, CURRENT_INPUT rights, typed offline one-call/no-tool gateway, persisted polling/cancel/manual retry, guarded deadline/lease/restart, durable daily quota. No parallel SSE generation path.
- [Verification and limits](../verification/S1-02/runs/owner-closure/FINAL_VERIFICATION.md) cover PostgreSQL, HTTP, Edge and regression. Memory, real providers, full privacy and deployment remain outside scope.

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


S1-03 resumed under a snapshot-bound RED exception; [resolution](../verification/S1-03/RED_EXCEPTION.md). The synthetic scope is ACCEPTED under delegated authority and remains NOT_RELEASED.

The current scoped S1-03 verification is indexed by the [handoff](../verification/S1-03/HANDOFF.md); the old process blocker was resolved only through the [limited RED exception](../verification/S1-03/RED_EXCEPTION.md). No owner acceptance or release is asserted.
