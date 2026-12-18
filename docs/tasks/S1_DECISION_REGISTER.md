# S1 Decision Register

Authority: existing register for scoped decision status and approval provenance; no task/status/test grants product approval.

## Authority and effective revision

D12/D13 retain S1-01 scoped owner approval and accepted implementation merged by PR2 at57f47b1352b6fe7e7aa395f51fb178793671fd99. Actual merge tree matches tested head; S1-01 partial AT-05/06/22 and NOT_RELEASED boundaries remain. Other earlier S1-01 correction history is retained in existing task/verification sources.

## Effective S1-02 Decision Packet

The owner approved the consolidated packet and M1–M4 within synthetic S1-02. [Scope and chronology](../verification/S1-02/runs/owner-closure/OWNER_ACCEPTANCE.md) distinguish preparation, implementation and acceptance. No wider architectural approval is inferred.

Current effective behavior = scoped Approved rows below, within their explicit limits. Remaining Proposed behavior is not a parallel active contract and must not be implemented. Owner approval scope is distinct from implementation lifecycle READY/COMPLETE and owner acceptance of delivered behavior. Implementation still requires readiness verification and explicit orchestrator Goal.

| ID and status | Effective or remaining proposed behavior | Affected rules/contracts/modules | Approval evidence, trade-off and limits |
|---|---|---|---|
| D08 Approved for synthetic S1-02 | Verbatim Character §4 canon jelly-canon-v1 pinned by hash per attempt; retry pins currently approved canon; mock proves wiring only. | Identity/Context; BR-06 CT-02/06 | Pin verbatim canon vs mutable prompts; no persona-quality proof; direct owner confirmation, scope below |
| D09 P | History owner có thể xem cho đến khi xóa; raw recall và synthesis tự động chỉ 30×24h; dữ liệu nguồn được phép có thể hỗ trợ long-term sau cutoff | Memory/Context; BR-08 CT-03/04 | Retention and raw/derived recall remain Proposed |
| D10 P | Một Vault, block tự do có nguồn trực tiếp, Core là priority, không Core projection/graph riêng | Memory; BR-07/11 CT-03/04 | Vault/block/synthesis outside S1-02 |
| D11 Approved for S1-02 Evidence boundary | Independent logical Evidence append owner, initial persistence colocated; atomic source sequence and committed scan contract; no Memory worker implementation approval. | Evidence/Conversation/Account; BR-03/19/22 CT-03/04/07 | Independent logical owner + colocated implementation avoids future caller coupling; worker scheduling/explicit policy remain Proposed; direct owner confirmation, scope below |
| D12 Approved for synthetic S1 | Use the existing single-instance Java/Spring, React/TS and PostgreSQL scaffold for synthetic S1. Deployment readiness remains separate. | Existing scaffold | S1-01 approval retained; synthetic single instance only |
| D13 Approved for synthetic S1-01 | Explicit single-owner provisioning, BCrypt, in-memory server sessions, CSRF and owner-scoped read-only timeline. See HTTP contract and S1 decision register for approval scope. | Account/Security/Conversation; CT-01/09 | S1-01 accepted/merged; no registration/multi-user administration |
| D14 Approved for synthetic S1-02 | Provider-neutral typed offline mock, one call/zero tools. Real adapter and future tool loop remain deferred. | Gateway/Context; CT-06, ADR0002 | Offline mock vs live adapter keeps provider/data gate closed; future tool loop extension preserved; direct owner confirmation, scope below |
| D15 P | Phân biệt remove / forget sources / delete history; consent/policy barrier; giới hạn semantic forget và external copies | Policy/privacy; BR-12/21/26 CT-08 | Only existing owner/source/epoch eligibility guards consumed by M1/M2; full privacy/retention/restore still Proposed |
| D16 Approved for synthetic S1-02 | POST enqueue, persisted polling, explicit cancel/manual latest unsuccessful retry, durable deadline/lease/recovery; SSE deferred. | Conversation/Web; BR-03/04/05 CT-06/07/09 | Persisted lifecycle vs request waiting; exact text/replay/error precedence now scoped effective; direct owner confirmation, scope below |
| D17 Approved for synthetic S1-02 | Scoped walking skeleton with active polling1s/backoff5s; one persisted lifecycle, no schedule/release promise. | Walking skeleton/Web; CT-07/09 | Polling rather than SSE simplifies synthetic delivery; no separate state machine/schedule/release acceptance; direct owner confirmation, scope below |
| D18 Approved for S1-02 current-input lineage | User-only root, atomic append and CURRENT_INPUT admission; retry not recall permission; ingest auto eligibility not retroactive. | Evidence/Policy/Context; BR-20/21/22 CT-01/02/07 | User roots and CURRENT_INPUT lineage; retry not recall grant, no Memory policy expansion; direct owner confirmation, scope below |
| D19 P | Cơ chế explicit remember: hành động UI có thẩm quyền, chat hiện action card; thông thường không đòi confirm lần hai sau khi bấm | Memory/UI; BR-24 CT-08 | Explicit remember is future consumer, not current route |
| D20 Approved for synthetic S1-02 | UTF8-byte mock units,8000 codepoints/12000 envelope/2000 output/14000 attempt,1call/0tools/120s; durable140000 owner/UTC-day quota; real budgets pending. | Account/Context/Gateway/Conversation; BR-13/14/25 CT-01/02/06/09 | Byte mock units/durable reserve vs inaccurate token/cost claims; conservative unknown charging, real budgets separate; direct owner confirmation, scope below |

### Approval scope, proposed remainder and affected sources

- D08: Character02 §4 jelly-canon-v1, pinned version/hash at attempt creation; retry uses currently approved canon. Mock wiring only, no AT-01–04 persona-quality acceptance.
- D11/D18 (M1/M2): Domain03 public Evidence append and committed scan, Account sequence/ingest policy, Data07 same accept transaction and API08 CT-07. Initial persistence colocation is not Conversation domain ownership. CURRENT_INPUT rights on original input/manual retry are distinct from recall/synthesis; source/epoch/owner/eligibility checked again. auto ingestfalse not retroactive. Future Memory/explicit remember/edit and privacy API policies remain pending; CT-03/04 consumers only a boundary here.
- D14: ADR0002/Architecture04/API08 CT-06 typed deterministic offline mock, success/failure/EOF/timeout/cancel, zero executed tools, no adapter writes. Future real adapter/tool-loop contract extension remains Proposed, not removed.
- D16/D17 (M3): Domain03/Architecture04/Data07/API08/Security09 one queue/claim/admission/finish lifecycle; polling1s active/backoff5s, cancel/manual latest unsuccessful retry; statusUrl replaces streamUrl; SSE deferred without data/state-model fork. Deadline120s persisted including queue, lease30s/renew10s, monotonic runtime and guard at claim/admission/finish, no hidden RUNNING replay.
- D20 (M4): Context06/Data07/API08/Security09 approved defaults and exact UTF8-byte mock caps; durable140000 owner/UTC-day reservation/accounting, unique ID/day/state, idempotent known/conservative reconciliation, old-day/late outcome adjusts quota only. Real tokens/prices/provider policies require separate approval.
- D09/D10/D15/D19 and wider D11/D18/D14/D20 scopes remain Proposed. No S1-03/04 implementation, privacy/memory/tool routes, real data/provider or release.

Sources must stay synchronized: canonical index00, Product01 slice note, Character02, Domain03, Architecture04, Memory05 boundary, Context06, Data07, API08, Security09, Acceptance10, ADR0002, current readiness/detailed task and derived fixtures. Source responsibility controls subject authority; fixture copies are derived, not canonical policy.

## Effective synthetic S1-03 decision packet

Owner dtug approved A–G and M1–M5 on 17 December 2026 at 15:20 ICT. D09 permits the strict raw cutoff and independent owner metadata projection. D10 permits one neutral document and one direct-root NORMAL block per source. D11 permits the bounded committed scanner, job and contiguous cursor. D15 permits synthetic fixture policy transitions under the shared fence. D18 authorizes only registered USER roots and the scoped correction/grounding rules. D14 and D20 authorize only the deterministic Memory operation and bounded mock accounting. All other scopes retain their prior status.

[Provenance](../verification/S1-03/OWNER_APPROVAL.md) · [Effective packet](S1-03_DECISION_PACKET.md)

## Effective synthetic S1-04 decision packet

R1–R4 and M1–M3 approved 18 December 2026 at 01:32 ICT: D09/D15 — bounded dual-purpose recall with preverified exact USER content, independent durable grants, cutoff and fresh barriers; D18 — deterministic fixture matching, correction and immutable exact lineage; D20 — existing synthetic chat budget and settlement. See [packet](S1-04_RECALL_DECISION_PACKET.md) and [owner approval](../verification/S1-04/OWNER_APPROVAL.md). Wider proposed scopes and prior acceptances are unchanged.
