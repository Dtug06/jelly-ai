# Open decisions for S1

All statuses retain the v0.2 register classification. Owner approval is required before relying on a proposed decision in the affected slice.

## Authority and effective revision

For each D08–D20 row the current design reference is the [canonical v0.2 draft](../specs/jelly_ai_design_v02/00_README.md). None of these open changes has an approval scope, approval evidence or replacement effective revision. Git has an unborn HEAD. Accepted foundation ADR scope is separate. Effective application behavior is scaffold-only. Agents implement only approved behavior effective within the active task. On approval record ID, status, current behavior, approved change, affected rules/contracts/tasks, owner evidence, approval scope, effective spec/contract revision and Git SHA when available. Update affected canonical sources together and recheck readiness.

| Open decision | Existing candidate and proposed change | Affected task, rules and contract |
|---|---|---|
| D11/D18 | Atomic evidence and durable scan. Compare Conversation-owned capability with independently owned Evidence and a colocated first implementation. See Domain Model §2. | S1-02/03/04, BR-03/07/19/22/23, CT-03/04/07 |
| D12/D13 | Private owner and same-origin cookie candidate. Scaffold exists, auth does not. Approve the initial session contract using the S1-01 draft fixtures. | S1-01, BR-01/02/18, CT-01/09 |
| D16 | Queued attempt and SSE candidate. API Contracts §3 proposes exact-text identity, replay precedence and terminal transitions. | S1-02, BR-03–05, CT-06/07/09 |
| D16/D17 | Simple stream or buffered spike contemplated. Polling proposed as synthetic delivery over the same attempt state. | S1-02/04, CT-07/09 |
| D14/D15 | Read-only tools and durable privacy receipt candidate. Security and Reliability §4 proposes disclosure authorization and pending receipt status/reconcile boundaries. | S1-03/04 as applicable, S2–S4, BR-12/16/18/21/26, CT-05/08/09 |

| ID | v0.2 decision | Modules and dependency | Evidence and trade-off | Blocks S1? / proposal |
|---|---|---|---|---|
| D08 P | Understanding drives relationship, no score, tôi/bạn | Identity, Context; persona review | Character spec only. Fixed pronouns simplify consistency but constrain style | Identity slice only. Approve persona baseline |
| D09 P | Owner history until deleted, 30×24h raw recall/synthesis, eligible old roots may support derived recall | History, Memory, Context; clock and lineage | AT-11 design only. Clear boundary costs explicit expiry logic | Synthesis/recall. Approve fixed-clock fixtures and distinct history view |
| D10 P | One Vault, free blocks with direct sources, Core priority without graph/projection | Memory; source ownership | Schema draft only. Fewer stores, stricter grounding | Memory slice. Approve one grounded block and no extra projection |
| D11 P | Worker scans durable user sources with cursor, manual corrections win, configurable batch | Worker, Conversation; transaction and epoch | Flyway scaffolding works, job logic untested. Durable replay adds cursor coordination | Synthesis. Approve bounded scan and crash fixtures |
| D12 P/V | Single-instance modular monolith, PostgreSQL, candidate Java/Spring and React/TS, audit reuse/rebuild | All; foundation review | Builds and DB smoke pass. Simple operation limits horizontal scaling | Architecture baseline. Approve current scaffold for synthetic S1 |
| D13 P | One provisioned account, authentication and ownership, no signup, same-origin cookie if suitable | Security, UI, Conversation; auth review | Deny-by-default tested, session lifecycle unbuilt. Cookie is convenient and requires CSRF controls | First slice. Approve provisioning and session path |
| D14 P/V | Shared gateway and read-only tool loop, validate provider before choice | Gateway, Conversation, Memory; ADR 0002 | Live smoke twice. Adapter isolation helps, privacy/reliability remain open | Approve mock-first port for synthetic S1, defer provider commitment |
| D15 P | Separate remove, forget sources and delete history, policy barrier and limits | Policy, Memory, Conversation; epoch, restore policy | Draft only. Strong invalidation costs coordination | Memory use needs approved eligibility/fence; full lifecycle later |
| D16 P | POST queues, worker generates, GET SSE observes, one active, retry latest unsuccessful | Conversation, Gateway, UI; idempotency and lifecycle | SSE sample only. Restart-safe state costs orchestration | Turn slice. Approve lifecycle and race fixtures |
| D17 P | Walking skeleton first, release by tests and quality, four-week target | Planning; owner prioritization | S1 plan prepared. Small slice defers breadth | No technical block. Approve scope and schedule |
| D18 P | User-only evidence; assistant history needs valid lineage | Memory, Context; source and epoch checks | Draft only. Less recall in exchange for trustworthy grounding | Synthesis/recall. Approve user-only evidence and lineage tests |
| D19 P | Explicit remember uses authoritative UI/card, normally no second confirm | UI, Memory, Policy; consent and deduplication | No implementation. Fewer prompts require clear consent semantics | No, defer explicit remember to its owning slice |
| D20 P | Bounded adaptive context, measure tokenizer, cost and retrieval before adding complexity | Context, Gateway, Memory; usage and limits | Basic token metadata seen. Conservative caps may omit useful material | Approve fixed synthetic caps for turn/recall; adaptive tuning later |

No confirmed cross-spec contradiction found. Keep dependencies explicit: PR-03/BR-03–05/CT-06–09 with AT-07–09 requires durable outcomes beyond provider SSE. PR-05–07/BR-07–13,19–24 requires Data Architecture lineage and policy state, Context admission and CT-01–04/08 checks tested by AT-10–15 and AT-28. PR-11/BR-18,25 requires protected storage and bounded dispatch through CT-01/06/09, with AT-22/29. Resolve policy or lifecycle changes across those surfaces before implementing. The previous S0.2 readiness statement is superseded by the owner-authorized synthetic development scope; real-data and release acceptance stay separate.
