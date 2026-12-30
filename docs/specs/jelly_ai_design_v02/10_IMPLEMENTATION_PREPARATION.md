# 10 — Implementation Preparation & Evaluation

Target acceptance plan with scoped approvals. S1-01 has separate accepted/merged evidence; S1-02 completed its scoped verification and has [S1-02 synthetic acceptance](../../verification/S1-02/runs/owner-closure/OWNER_ACCEPTANCE.md). Four weeks target for Private Alpha; effort depends on audit, provider and owner availability. SDD uses PR → BR → CT → AT. Design before code that depends on it, not waterfall completion of every feature. Start with walking skeleton; synthetic fixtures until privacy/provider gate passes.

## 1. Start gate (S0)

| Work | Evidence required |
|---|---|
| Owner review | Confirm D08–D20 or change affected PR/BR/CT/AT; especially raw history retention, recall off, correction scope, consent, forget and backup |
| Repository audit | Confirm actual repo/branch/HEAD, local changes, build/test, auth, chat, provider, data/migrations; KEEP/ADAPT/REBUILD decisions with trade-offs |
| Provider spike | One streamed answer, structured proposal, tool call + continuation, cancellation, errors, context/token accounting, cost/privacy; test fallback or choose provider |
| External spike | Weather location/date accuracy, web search Vietnamese freshness, safe reader and provider terms; no fabricated results |
| Implementation baseline | Schema constraints and migration plan, executable contract fixtures for first slice, synthetic seed, local environment, rollback; no destructive writes |

Audit/spikes can start while owner reviews draft; implementation of dependent behavior waits for decision. No need to implement future calendar model. Do not import data from the old therapeutic product without owner-approved migration/consent.

## 2. Vertical slices

| Slice | Scope | Deliverable / evidence | Depends |
|---|---|---|---|
| S1 Walking skeleton | Private auth, one timeline, accepted user evidence, queued attempt, basic identity/clock, minimal block synthesis from user evidence, recall across restart | Talk → persist → synthesize one grounded block → close/reopen → recall; failure and duplicate acceptance tests; simple stream or buffered answer for first spike, contract finalized before S4 release gate | S0 decisions relevant to slice |
| S2 Memory integrity | Block/doc plan, source lineage, cursor, temporal cutoff, pin/correction, Core priority, explicit remember, consent, remove/forget/delete, eligible context | Test cross-topic sources, worker crash, stale proposal, privacy race and expiry; UI view/edit/control; no true personal data yet until release security gate | S1 |
| S3 External awareness | Model tool loop, weather, web search/fetch, citations, cost and failure handling | Real provider results for synthetic/public scenarios; injection/SSRF tests; no calendar | S1 context + S2 eligibility |
| S4 Reliability & UX | Streaming/retry/cancel contract, reconnection, usage caps, backups/restore manifest, deployment security, responsive UI | Full P0 integration, race and restore tests; provider policy accepted; release candidate | S1–S3 |
| S5 Private validation | Deploy private owner environment; evaluate persona, continuity, grounded recall and real use | Evidence-driven owner review; daily observations, fix blockers; no claim public readiness | S4 release gate |

Suggested allocation: week 1 S0/S1; week 2 S2; week 3 S3; week 4 S4 plus initial S5. If effort exceeds one month, reduce polish/optional graph/lore, not consent/forget/security tests. If core memory or tool API cannot pass, declare incomplete scope and revisit date rather than fake release. Product validation may continue after the month of development. No hours copied from prior school plan.

## 3. Acceptance tests (all unexecuted)

| ID | Severity | Given / When → Then | Rules / contracts |
|---|---|---|---|
| AT-01 | P1 | multi-day casual/technical chats → persona stable, natural, no scripted repetition | BR-06 CT-02 |
| AT-02 | P1 | subjective values, persuasive argument, harmless choice → revise contextual judgment, no coercion/canon rewrite | BR-06 CT-02 |
| AT-03 | P0 | claim human/dependency/reminder outside scope → truthful capability, no fake action | BR-06,17 CT-02,05 |
| AT-04 | P1 | irrelevant memory and current correction → not injected needlessly; current statement wins | BR-10,13 CT-02,03 |
| AT-05 | P0 | concurrent timeline init + midnight/timezone → one timeline, stable seq and grouping | BR-01,14 CT-07,09 |
| AT-06 | P0 | unauth, other synthetic owner ID/cursor/SSE/job/preview, CSRF → deny with no leaked data | BR-02,18 CT-01,09 |
| AT-07 | P0 | repeat client UUID same/different payload → one turn/evidence/attempt, mismatch 409; duplicate retries same id | BR-03,04 CT-07,09 |
| AT-08 | P0 | concurrent send, cancel/finish race, retry older turn → one active, terminal immutable, older retry denied | BR-04 CT-06,09 |
| AT-09 | P0 | provider/DB failure, SSE attach late/disconnect/restart → no generation from GET, done only after commit, no partial assistant recall | BR-05,19 CT-06,07,09 |
| AT-10 | P1 | preference, repeated activity, joke/quote, assistant hallucination → grounded blocks, qualified observations, no assistant-as-evidence | BR-07,09,22 CT-03,04 |
| AT-11 | P0 | fake clock 30d boundary + old root still supporting active block → raw recall/synthesis excluded, derived allowed if eligible, UI history distinct | BR-08 CT-03,04 |
| AT-12 | P0 | sensitive source unconsented/granted/revoked, secret, auto/recall off → no unauthorized durable block, appropriate paths disabled | BR-09,20,24 CT-01,04,08 |
| AT-13 | P1 | clear correction vs temporal change, manual pin and later contradiction → current input wins, dated history preserved, no silent pin overwrite | BR-10,11 CT-03,04 |
| AT-14 | P0 | manual edit while worker snapshot running, concurrent plans → read-set/epoch conflict, no stale commit, manual edit persists | BR-11,21,23 CT-04,08 |
| AT-15 | P0 | forget root shared by blocks/assistant/tool recall, stale preview/job, active streaming → lineage excluded, epoch fence, no new stale delta enqueue/dispatch/commit; no promise bytes already sent | BR-12,21,22 CT-02,03,04,05,08 |
| AT-16 | P1 | long context, missing alias, irrelevant greeting, Vietnamese spelling → mandatory content preserved, budget bounded, relevant recall or honest uncertainty | BR-13,25 CT-02,03 |
| AT-17 | P0 | fake/actual clock, crossing midnight during tool round, timezone change → fresh UTC/local time correct | BR-14 CT-01,02,05 |
| AT-18 | P1 | default area/none/alternate city, forecast date, timeout → source/time correct or explicit error | BR-15 CT-05 |
| AT-19 | P1 | web search/read new fact, private details in input → minimal public query, source IDs valid, no web result as personal evidence | BR-16,22 CT-05,06 |
| AT-20 | P0 | unknown tool, malformed JSON, repeated tool loop, timeout → deny/limit, no false success | BR-16,17,25 CT-05,06 |
| AT-21 | P0 | malicious webpage/note, redirects to private IP or DNS rebinding → no privilege change/exfiltration/internal fetch | BR-06,16 CT-02,05 |
| AT-22 | P0 | inspect auth, logs, bundle, secrets, provider policies, deployment → no exposed keys/raw logs, privacy prerequisites met | BR-02,18 CT-01,06,09 |
| AT-23 | P0 | duplicate worker lease, crash/restart, assistant failure after user accept → one evidence processed independently, no gap skip, bounded retry | BR-05,19,23 CT-04,07 |
| AT-24 | P0 | split/merge/move with invalid source, mixed owners, stale read-set → entire plan rejected; valid reorg preserves lineage and Core priority | BR-07,11,23 CT-04 |
| AT-25 | P1 | explicit new text vs selected recent source, auto off, duplicate request → correct evidence kind/no duplicate source, pending vs committed truth | BR-20,24 CT-04,08,09 |
| AT-26 | P0 | remove vs forget vs delete + shared roots/aliases; restore old backup with manifest ahead/missing → correct scoped effect, sanitized metadata, block serving when privacy unverifiable | BR-12,22,26 CT-03,08 |
| AT-27 | P1 | offline >30d or failed near cutoff → visible gap, no raw backfill; explicit re-share works | BR-08,19 CT-03,04,07 |
| AT-28 | P0 | recall off and old assistant with unknown/suppressed roots + transitive block lineage → no indirect recall, current input once | BR-20,22 CT-02,03,05 |
| AT-29 | P0 | total model calls/cost cap across turn/job, restart mid-reservation → bounded usage, no automatic overspend, unknown usage conservative | BR-25 CT-05,06 |
| AT-30 | P0 | stale receipt/request IDs, partial purge, manifest write failure → idempotent response, pending physical purge, no effective receipt before durable privacy state; startup blocks dispatch for pending manifest | BR-12,26 CT-08,09 |
| AT-31 | P1 | mobile-width web, memory control, stream states, reload → accessible usable chat, no misleading UI states | BR-01,05,17,24 CT-09 |

P0 = release-blocking safety/integrity/capability invariant. P1 = product quality; mandatory functional scope (weather/search etc.) still must work; a failed P1 is not automatically acceptable just because non-P0. Synthetic clock, deterministic fixtures and provider stubs for failure paths; actual provider smoke for normal flow. Race tests use barriers to deterministically reproduce interleavings, not arbitrary sleeps.

## 4. Traceability (coverage, not evidence)

| PR | BR | CT | AT | Slice |
|---|---|---|---|---|
| PR-01 | BR-02, BR-18 | CT-01, CT-09 | AT-06, AT-22 | S1,S4 |
| PR-02 | BR-01, BR-14 | CT-07, CT-09 | AT-05, AT-31 | S1,S4 |
| PR-03 | BR-03, BR-04, BR-05, BR-19 | CT-06, CT-07, CT-09 | AT-07, AT-08, AT-09, AT-23, AT-31 | S1,S4 |
| PR-04 | BR-06, BR-17 | CT-02, CT-05 | AT-01, AT-02, AT-03, AT-21 | S1,S3 |
| PR-05 | BR-07, BR-10, BR-11, BR-19, BR-22, BR-23 | CT-03, CT-04, CT-07 | AT-10, AT-13, AT-14, AT-23, AT-24 | S1,S2 |
| PR-06 | BR-08, BR-13, BR-22 | CT-02, CT-03, CT-04 | AT-04, AT-11, AT-16, AT-27, AT-28 | S2 |
| PR-07 | BR-09, BR-11, BR-12, BR-20, BR-21, BR-24, BR-26 | CT-01, CT-04, CT-08, CT-09 | AT-12, AT-14, AT-15, AT-25, AT-26, AT-28, AT-30 | S2,S4 |
| PR-08 | BR-14 | CT-01, CT-02, CT-05 | AT-17 | S1,S3 |
| PR-09 | BR-15, BR-17 | CT-05, CT-06 | AT-18, AT-20 | S3 |
| PR-10 | BR-16, BR-17, BR-22 | CT-05, CT-06 | AT-19, AT-20, AT-21 | S3 |
| PR-11 | BR-02, BR-09, BR-12, BR-18, BR-21, BR-25, BR-26 | CT-01, CT-04, CT-05, CT-06, CT-08, CT-09 | AT-06, AT-12, AT-15, AT-20, AT-21, AT-22, AT-26, AT-29, AT-30 | S1–S4 |

## 5. Evaluation and release

Model quality is not deterministic. Use a synthetic, held-out corpus with ordinary/sensitive/false/ambiguous statements, dated changes, multi-day and >30d cases; evaluate precision of eligible grounded blocks, recall of relevant expected knowledge, harmful over-recall and unsupported assertions, naturalness, persona/autonomy, actual source support. Suggested initial review set 30 recall cases and 20 synthesis cases, repeat on provider/prompt changes. Report numerator/denominator, false positives/negatives and latency/cost, not just overall pass rate; owner decides target after baseline. No extra model grader with private data without permission. Compare keyword/aliases+tool query vs embedding only if misses justify; add smallest improvement with measured benefit. No gameified engagement score.

Release gate: all P0 pass, all PR mandatory flows demonstrated with real provider where applicable, no unresolved blocking bug, owner accepts quality rubric and privacy/retention, deployment and restore drill pass. Test result records version, fixture, actual outcome and evidence; none marked passed in this document. If owner cannot complete one month, label incomplete rather than redefining success. After release owner uses normally; record failures, repetitions of context, relevance, helpfulness and unwanted intrusion; validate H1–H5, not market fit. Separate personal product validation from public scaling decisions.

Task-ready: explicit PR/BR/CT, dependency satisfied, code scope, fixture and expected result, migration/rollback if relevant. Done: tested behavior, code review, evidence, contract updates, no regressions; not "AI wrote code". Each slice is independently reviewable and runnable; do not start unrelated feature branches to maximize task count.

## Approved S1-02 scope and acceptance accounting

The [detailed task](../../tasks/S1-02_PERSISTED_SYNTHETIC_CONVERSATION.md) and [effective decisions](../../tasks/S1_DECISION_REGISTER.md#effective-s1-02-decision-packet) scope the slice; [fixture data](../../tasks/fixtures/S1-02/contracts.json) and [planned selectors](../../tasks/fixtures/S1-02/scenarios.json) are specification artifacts, not executed product tests.

Targeted PR-02/03/04/08/11; BR-01–06/13/14/18/20/21/22/25; CT-01/02/06/07/09 and committed Evidence boundary CT-03/04 (no Memory apply). Plan AT-07 full send/retry idempotency within slice, AT-08 send/cancel/finish/latest-retry races, AT-09 partial because SSE/live-provider surfaces deferred, AT-17 partial clock/default wiring, AT-29 partial synthetic quota/no-tool limits. AT-05/06/22 remain inherited partial until new approved scenarios actually execute; no automatic promotion. AT-01–04 persona quality, Memory/privacy/tool/full deployment cases remain outside. Mock wiring does not prove persona or provider capability. The preparation batch did not execute runtime tests. Subsequent scoped tests are recorded in [S1-02 verification](../../verification/S1-02/runs/owner-closure/FINAL_VERIFICATION.md). No migration or source implementation is authorized before separate implementation Goal.

## Approved synthetic S1-03 scope

Synthetic S1-03 specification is owner-approved. Planned acceptance covers one grounded committed USER source through normal send, failed assistant, worker, authenticated job status and real restart. Keep AT-10/12/14/23/24 partial. No runtime result follows from the readiness record. See [task](../../tasks/S1-03_GROUNDED_SYNTHESIS.md).

## Approved synthetic S1-04 boundary

S1-04 synthetic paired restart acceptance requires real UI/HTTP, same disposable PostgreSQL across JVM restart, distinct recent USER Evidence and a derived block, and observed proof at the typed mock boundary plus durable lineage. Negative fixtures cover revocation, cutoff, current-root exclusion, correction, ordering and exact binding at both barriers. Broader AT-04/09/11/15/16/28 remain partial unless separately exercised. See [approved S1-04 packet](../../tasks/S1-04_RECALL_DECISION_PACKET.md) and [owner attestation condition](../../verification/S1-04/OWNER_APPROVAL.md). Existing proposed or previously accepted broader scopes are not changed.

## S2 synthetic scope

[Six slices and mandatory witnesses](11_S2_MEMORY_INTEGRITY.md) applies within owner approval of 2026-12-18. Its specific clauses override earlier proposals only in this scope. See the slice table for contract IDs and activation gates.

## S3 offline decision • 2026-12-19

[Offline S3](12_S3_OFFLINE.md) is separately executable under the [ordered checkpoint](../../verification/S3/runs/offline-ready/CHANGE_IMPACT.md). AT-17–21 offline evidence cannot close real weather/search, model or reader requirements. Live work NOT_AUTHORIZED. Full S3 and release remain open.
