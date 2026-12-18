# S1-04 — Authorized Memory Recall & Restart Continuity

[Owner acceptance and publication scope](runs/owner-closure/OWNER_ACCEPTANCE.md)

## Historical technical handoff before acceptance

Implementation: COMPLETE within approved synthetic R1–R4/M1–M3. Owner review: NOT_REQUESTED. Release: NOT_RELEASED. This is a handoff for independent review, not owner acceptance.

## Snapshot and authorization

Only <repo> was used for repository work. Branch review-branch; HEAD/base 0e41711c7acc8cb6ea53742dfc3eba5c0d1e6ad8. No writes to the S1-03 worktree or original repository.

Final raw source fingerprint **295fafa1747c951d59945218da96fa42c9035f0132f22c93578bda20ac5ee366** (406 files): [manifest](runs/final-r3/SOURCE_MANIFEST.json). Frozen test-input fingerprint **b7bc558a0b16bb436b5e98796193065d3a5da810467855f80a4509af1cf4174c**: [inputs](runs/final-r3/TEST_INPUT_MANIFEST.json). [Exact commands, UTC times, exits, JAR hash and per-suite cases](runs/final-r3/RESULTS.json). All runtime/test/rule/fixture bytes stayed fixed across every current final gate. The three lifecycle summaries were already COMPLETE. Their raw hashes are unchanged throughout this rerun. The final raw manifest and final docs/secret scans cover completed metadata. Generated receipts/handoff are explicitly excluded from recursive input hashes.

Before implementation, all73 raw hashes and aggregate d6cd06a315e86f88ddf3e156f40c90b2cef68657dd12f2232df9a30876fba0ff matched. Branch/full HEAD, empty index, process inventory with no competing Jelly writer, included Plus quota and a new empty loopback/tmpfs PostgreSQL17.7 fixture were checked. The fixture was removed before implementation. Backend dependencies were verified offline before runtime edits; pinned frontend dependencies were materialized from local npm cache with scripts disabled before HTTP work. No download, dependency version change or external service was needed. [Readiness](DEFINITION_OF_READY.md), [approval/attestation condition](OWNER_APPROVAL.md), [effective packet](../../tasks/S1-04_RECALL_DECISION_PACKET.md) remain scoped authority. No S1-03 RED waiver was applied.

## Implementation and trace

| Approved scope | Result and evidence |
|---|---|
| R1 / M1 | Internal exact-UTF8 certification binds owner/root/USER message/sequence/observation/content revision, fixed catalog digest/version and verification provenance. No raw copy or expired backfill. V4 grants are independent per purpose; fenced revoke advances durable epoch/revision, never restored by file reload. Metadata joins validate retained identity/current root state and attestation without selecting expired raw content. Recent requires strict UTC30×24h; derived permits old attested roots. Auto/ingest/synthesis/history flags remain independent. |
| R2 / M2 | Finite whole-pattern topic map, deterministic Unicode decomposition/mark stripping/ROOT case/token boundaries with Vietnamese. Only mapped unquoted correction suppresses older conflict; unrelated B survives. Metadata authorization/relevance/current-root exclusion precede12-candidate limits and body reads, within32 registered roots. Stable priority/date/kind/ID rank is shared by selection/packing; prefer eligible derived for a shared root, normalize snippet dedup, whole items, two/lane/four total and exact12000 UTF8 bytes. Empty recall preserves the original mandatory envelope. |
| R3 / M3 | Existing Conversation admission reserves14000 once and binds immutable envelope digest, counts and complete canonical lineage to owner/attempt/reservation/lease/epoch. CURRENT_INPUT plus only admitted RECENT rows and composite DERIVED block/root rows store bounded integrity metadata, not prompt/text. Missing/additional/changed/unbound sets, same-size substituted envelope, root/message/grant/block revisions and binding mutations fail closed. Renewal revalidates the frozen set without rebuilding text. |
| R3 temporal/accounting | One shared OwnerFence; no SQL or fence held during gateway wait. Fresh policy/root/lease/deadline/raw cutoff checks at renewal and after its final SQL/commit immediately before thread start. Terminal validates frozen lineage; a final post-write temporal check rolls back assistant/sequence/selection/settlement atomically, then separately settles the known keyed result. Preserve known/conservative/released accounting and existing certified non-handoff proof. Accepted missing-CURRENT_INPUT integrity faults retain the original S1-02 exception/rollback ordering; recall-set denials never publish stale text. |
| R3 restart/retry | Only integrity metadata is durable; old in-flight work cannot rebuild or redispatch recall after JVM replacement. Lease/deadline recovery remains conservative, with existing late known reconciliation. Explicit manual retry is CURRENT_INPUT-only even with eligible recalled sources and recall enabled. |
| R4 actual entry | Dedicated Edge UI sends A/B, real S1-03 worker creates A, restart the real JVM on the same disposable DB, authenticate and follow up in English/Vietnamese. Offline mock parses the actual serialized units and computes its response from their contents. Kind/handle/count/digest receipts match the durable binding, exact source/block lineage and owner-visible committed history. Each purpose revoke/restart, registry reload, recall-off/history, retry after enabling recall and real foreign-principal controls pass. |
| Storage / regression | Additive V4 only, including message content-revision maintenance and composite owner/attempt/reservation FK. V1–V3 and historical verification bytes unchanged. Existing S1-02 fixture cleanup gained only child-table deletion; S1-03 temporary corrective rehearsal moved to V5 because V4 now ships. Original assertions are retained. No V5 ships. |

Full declaration-to-selector mapping: [traceability](TRACEABILITY.md). Guarded commands, fixture constraints and recovery notes: [runbook](RUNBOOK.md). New runtime ports: RecallGrants/RecallSources (Evidence), MemoryRecall (Memory), RecallCatalog/RecallPacking/RecallContext (Context), RecallBindings (Conversation). Existing runtime edits are confined to AttemptLifecycle, ConversationBodies and opt-in OfflineGateway recall-proof. Public endpoints/security shapes, frontend behavior, default mock scenarios and S1-03 synthesis remain unchanged. S104FixtureBridgeTest is test-only, checks disposable identity before writes and performs external transitions only while the backend is stopped; it adds no application route/startup grant or production policy workflow.

## Current final gates

| Gate | Result | Receipt |
|---|---|---|
| maven | PASS | [maven.log](runs/final-r3/maven.log) |
| s104-postgres | PASS | [s104-postgres.log](runs/final-r3/s104-postgres.log) |
| s102-postgres | PASS | [s102-postgres.log](runs/final-r3/s102-postgres.log) |
| s103-postgres | PASS | [s103-postgres.log](runs/final-r3/s103-postgres.log) |
| frontend-typecheck | PASS | [frontend-typecheck.log](runs/final-r3/frontend-typecheck.log) |
| frontend-lint | PASS | [frontend-lint.log](runs/final-r3/frontend-lint.log) |
| frontend-build | PASS | [frontend-build.log](runs/final-r3/frontend-build.log) |
| node-tests | PASS | [node-tests.log](runs/final-r3/node-tests.log) |
| doc-rule-tests | PASS | [doc-rule-tests.log](runs/final-r3/doc-rule-tests.log) |
| offline-probe | PASS | [offline-probe.log](runs/final-r3/offline-probe.log) |
| s104-http-edge | PASS | [s104-http-edge.log](runs/final-r3/s104-http-edge.log) |
| s103-http-edge | PASS | [s103-http-edge.log](runs/final-r3/s103-http-edge.log) |
| s101-s102-http-edge | PASS | [s101-s102-http-edge.log](runs/final-r3/s101-s102-http-edge.log) |
| diff | PASS | [diff.log](runs/final-r3/diff.log) |
| final-docs | PASS | [final-docs.log](runs/final-r3/final-docs.log) |

Maven lists 156 tests: 54 executed unit/component checks and 102 explicit no-env DB/bridge skips. Separate inspected PostgreSQL runs execute 19 S1-04, 33 S1-02 and 49 S1-03 tests with zero skips/errors/failures. Bridge invocations inside the HTTP harness are separate test-only transition checks, not duplicate product-test counts. Actual S1-04 and S1-01/02/03 HTTP/Edge gates all ran against this same JAR/input snapshot. Existing offline provider checks include simulations, not live provider transport. Frontend lint retains existing Fast Refresh warnings, no errors. Final scope and offline Gitleaks: PASS; [scope](runs/final-r3/SCOPE_CHECK.json), [scan](runs/final-r3/secret-scan.log), [final docs](runs/final-r3/final-evidence-docs.log).

Independent review found a prior lease could expire during frozen validation. The [previous PASS](runs/final-r2/RESULTS.json) remains historical. Before editing, all 406 hashes matched that snapshot, the index was empty, no competing writer was observed and an empty loopback/tmpfs PostgreSQL 17.7 fixture reported version 170007. [Focused RED](runs/tdd/lease-red.log) advanced the injected clock to lease equality just after reading the frozen binding while the deadline and recall sources remained live. Dispatch incorrectly started. [Focused GREEN](runs/tdd/lease-green.log) verifies refusal before mock start, FAILED / LEASE_EXPIRED, certified RELEASED with zero charge, dispatch disabled and zero reserved/used units after repeated renewal. The existing guard now checks the prior lease after validation using the exact instant used to compute the new lease. The public renewal seam and keyed settlement are unchanged. All current gates ran afresh.

The [first final run](runs/final/RESULTS.json) is preserved as FAIL: Maven and S1-04 PostgreSQL passed, then the accepted S1-02 race probe did not reach its public renew seam after a refactor. The corrected path keeps that renewal seam and a bounded final lease-metadata read followed by a fresh fenced temporal check. Narrow race/temporal regression passed; every mandatory gate above was then rerun from scratch on the corrected snapshot. No old PASS was relabeled as execution of changed code.

## TDD and remaining limits

Witnessed RED/GREEN receipts: V4 storage (v4-red2), exact attestation, independent revoke, purpose metadata views, finite matching, packing, derived/recent composition, normal admission, pre-handoff exact binding/envelope substitution, terminal exact binding, post-SQL temporal barriers, actual-input mock proof, composite reservation FK, certification cutoff, and the original S1-02 integrity/renewal regressions. Each has source identity and actual output under runs/tdd. [All increments](TDD_INCREMENTS.md).

Setup failures are retained and not called RED: initial PostgreSQL boolean spelling, Java regex escape, supporting Boolean overload ambiguity, missing ordered S1-02 upgrade initializer, old fixture cleanup FK and temporary V4 rehearsal collision, plus the first compose fixture's combined update/root-delete hitting its deferred constraint. The first handoff guard patch missed a CRLF segment and stayed RED until completed. Refactoring reused the original mandatory assembler, installs local frozen state only after admission commit, shares permit renewal/temporal guards, and separates rolled-back publication from keyed settlement. No working code was removed to reconstruct RED; no tests were waived.

No in-scope NOT RUN remains. Broader AT-04/09/11/15/16/28 remain PARTIAL. This proves finite synthetic fixtures/purposes and a single-instance fence, not generic semantic recall, consent/restore, full privacy mutation, Core/Vault, distributed/all-crash correctness, real data/providers or production deployment. Actual HTTP restart uses fresh A/B; old-root authorization and no-expired-raw access are proved separately on real PostgreSQL with controlled clocks and physical SQL body-read counts. External smoke transitions happen with its backend stopped; in-flight revocation uses latches and the same injected fence in-process. Vite connection reset/refused messages during deliberate JVM stops are expected fixture observations. Once a handoff has happened, later denial prevents publication; it does not retract bytes already passed to the mock.

See the owner acceptance record for the limited efficiency comparison.

Index empty; own disposable fixtures removed; no stage, commit, push, merge, deploy or release. Next step: independent review of this fingerprint, code, attestation/authorization boundaries and receipts. No owner acceptance is inferred.
