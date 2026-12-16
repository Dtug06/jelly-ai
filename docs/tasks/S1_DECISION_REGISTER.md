# Open decisions for S1

Statuses follow the v0.2 register and the scoped owner approvals below. An open decision still requires owner approval before an affected slice relies on it.

## Authority and effective revision

Owner approval for D12 and D13 was provided in the S1-01 implementation request after baseline `5f5db436874c628341fceb60bc74ab9a4a3ac79c`. Scope: synthetic, single-instance Private Alpha S1-01 only. D12 approves the current scaffold. D13 approves the username/password, BCrypt, explicit idempotent provisioning and server-session design in the [S1-01 task](S1-01_PRIVATE_AUTH_TIMELINE.md), including its owner-supplied atomic provisioning corrections. No unrelated decision is approved. Effective documentation revision: working tree on `feat/s1-01-private-auth-timeline`; implementation and acceptance evidence is recorded in [S1-01 verification](../verification/S1-01_IMPLEMENTATION.md); changes remain uncommitted for owner review.

For D08–D11 and D14–D20 the current design reference remains the [canonical v0.2 draft](../specs/jelly_ai_design_v02/00_README.md); no approval is implied. The baseline HEAD is `5f5db436874c628341fceb60bc74ab9a4a3ac79c`. Accepted foundation ADR scope is separate. Agents implement only approved behavior effective within the active task. On approval record ID, status, current behavior, approved change, affected rules/contracts/tasks, owner evidence, approval scope, effective spec/contract revision and Git SHA when available. Update affected canonical sources together and recheck readiness.

| Open decision | Existing candidate and proposed change | Affected task, rules and contract |
|---|---|---|
| D11/D18 | Atomic evidence and durable scan. Compare Conversation-owned capability with independently owned Evidence and a colocated first implementation. See Domain Model §2. | S1-02/03/04, BR-03/07/19/22/23, CT-03/04/07 |
| D12/D13 | Scoped owner approval recorded above. S1-01 carries the accepted auth and atomic provisioning contract. | S1-01, BR-01/02/18, CT-01/09 |
| D16 | Queued attempt and SSE candidate. API Contracts §3 proposes exact-text identity, replay precedence and terminal transitions. | S1-02, BR-03–05, CT-06/07/09 |
| D16/D17 | Simple stream or buffered spike contemplated. Polling proposed as synthetic delivery over the same attempt state. | S1-02/04, CT-07/09 |
| D14/D15 | Read-only tools and durable privacy receipt candidate. Security and Reliability §4 proposes disclosure authorization and pending receipt status/reconcile boundaries. | S1-03/04 as applicable, S2–S4, BR-12/16/18/21/26, CT-05/08/09 |

| ID | v0.2 decision | Modules and dependency | Evidence and trade-off | Blocks S1? / proposal |
|---|---|---|---|---|
| D08 P | Understanding drives relationship, no score, tôi/bạn | Identity, Context; persona review | Character spec only. Fixed pronouns simplify consistency but constrain style | Identity slice only. Approve persona baseline |
| D09 P | Owner history until deleted, 30×24h raw recall/synthesis, eligible old roots may support derived recall | History, Memory, Context; clock and lineage | AT-11 design only. Clear boundary costs explicit expiry logic | Synthesis/recall. Approve fixed-clock fixtures and distinct history view |
| D10 P | One Vault, free blocks with direct sources, Core priority without graph/projection | Memory; source ownership | Schema draft only. Fewer stores, stricter grounding | Memory slice. Approve one grounded block and no extra projection |
| D11 P | Worker scans durable user sources with cursor, manual corrections win, configurable batch | Worker, Conversation; transaction and epoch | Flyway scaffolding works, job logic untested. Durable replay adds cursor coordination | Synthesis. Approve bounded scan and crash fixtures |
| D12 approved for synthetic S1 | Single-instance modular monolith, PostgreSQL, current Java/Spring and React/TS scaffold | All; foundation review | Owner approval in S1-01 request, baseline `5f5db436874c628341fceb60bc74ab9a4a3ac79c`. Limits horizontal scaling | Approved only for synthetic S1 |
| D13 approved for synthetic S1-01 | One explicitly provisioned owner, username/password, BCrypt, server session and owner-scoped access | Security, UI, Conversation; S1-01 contract | Owner approval in S1-01 request. Atomic provisioning and read-only history override the older proposal | Approved within synthetic S1-01 scope |
| D14 P/V | Shared gateway and read-only tool loop, validate provider before choice | Gateway, Conversation, Memory; ADR 0002 | Live smoke twice. Adapter isolation helps, privacy/reliability remain open | Approve mock-first port for synthetic S1, defer provider commitment |
| D15 P | Separate remove, forget sources and delete history, policy barrier and limits | Policy, Memory, Conversation; epoch, restore policy | Draft only. Strong invalidation costs coordination | Memory use needs approved eligibility/fence; full lifecycle later |
| D16 P | POST queues, worker generates, GET SSE observes, one active, retry latest unsuccessful | Conversation, Gateway, UI; idempotency and lifecycle | SSE sample only. Restart-safe state costs orchestration | Turn slice. Approve lifecycle and race fixtures |
| D17 P | Walking skeleton first, release by tests and quality, four-week target | Planning; owner prioritization | S1 plan prepared. Small slice defers breadth | No technical block. Approve scope and schedule |
| D18 P | User-only evidence; assistant history needs valid lineage | Memory, Context; source and epoch checks | Draft only. Less recall in exchange for trustworthy grounding | Synthesis/recall. Approve user-only evidence and lineage tests |
| D19 P | Explicit remember uses authoritative UI/card, normally no second confirm | UI, Memory, Policy; consent and deduplication | No implementation. Fewer prompts require clear consent semantics | No, defer explicit remember to its owning slice |
| D20 P | Bounded adaptive context, measure tokenizer, cost and retrieval before adding complexity | Context, Gateway, Memory; usage and limits | Basic token metadata seen. Conservative caps may omit useful material | Approve fixed synthetic caps for turn/recall; adaptive tuning later |

No confirmed cross-spec contradiction found. Keep dependencies explicit: PR-03/BR-03–05/CT-06–09 with AT-07–09 requires durable outcomes beyond provider SSE. PR-05–07/BR-07–13,19–24 requires Data Architecture lineage and policy state, Context admission and CT-01–04/08 checks tested by AT-10–15 and AT-28. PR-11/BR-18,25 requires protected storage and bounded dispatch through CT-01/06/09, with AT-22/29. Resolve policy or lifecycle changes across those surfaces before implementing. The previous S0.2 readiness statement is superseded by the owner-authorized synthetic development scope; real-data and release acceptance stay separate.

## Scoped review correction authority

Owner Review Corrections accepts the existing S1-01 architecture/scope and approves F1–F4 in this uncommitted revision: ephemeral fixture safety, explicit transient availability versus internal failure classification, sanitized correlated fallback and precise traceability. D12/D13 approval scope is unchanged. Evidence covers principal-derived identity isolation and owner-scoped timeline existence, not foreign resource lookup; history is an empty page. AT-05/06/22 remain partial. S1-02 security dependency: protected mutation endpoints must enforce anonymous authentication-before-CSRF precedence; current pre-CSRF handling explicitly covers logout. No S1-02 approval or implementation is implied.
