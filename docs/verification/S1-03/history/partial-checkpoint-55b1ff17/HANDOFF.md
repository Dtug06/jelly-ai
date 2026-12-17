# S1-03 — partial implementation handoff for independent review

Implementation: BLOCKED. Owner review: NOT_REQUESTED. Release: NOT_RELEASED. **S1-03 is not complete and this is not owner acceptance.**

## Blocking condition and next decision

The implementer added several worker/recovery/security branches before executing their separate behavior-level RED selectors. Later passing tests do not establish test-first evidence. This is an implementer-caused process deviation, not an environment failure. The repository TDD_WORKFLOW.md explicitly requires: “Owner resolution is required for a new exception that would weaken an applicable behavior-first gate.” No exception is granted or inferred. Do not reconstruct RED by deleting working behavior. Independent review must assess the patch and identify missing increments; any decision to continue with weakened test-first evidence needs explicit owner resolution first. No further feature implementation is authorized by this handoff alone.

## Identity and readiness

- Worktree: <verification-checkout>; branch codex/s1-03-spec-readiness; HEAD/base 90d5a62fd84444bccbae3894a75a84338d0aa1cd; base tree ed7b8d4b31901e6f54ed8506a2d0606c35034cee. Worktree is attached to this chat. No staged files.
- Initial context fingerprint b6a0c8423b5efa6a1c7820735502f40235d305a743711fe1f495d6c4fbc15eb3 matched all 76 listed raw-byte hashes. This is the aggregate, not the JSON file's hash. The original manifest/readiness/owner approval and historical packet were preserved.
- Final partial source fingerprint **55b1ff17f32632f734b6f1e6146516b41038c45c36d722677c2d40bea5e7286d**, 187 files. [Source manifest](runs/2026-12-17-partial/SOURCE_MANIFEST.json) defines hashes and generated-evidence exclusions. [Results](runs/2026-12-17-partial/RESULTS.json) binds commands/times to this fingerprint. Source inventory/content and empty index were checked before and after every recorded final gate.
- Only this writer changed the worktree: no sub-agents; local Jelly chats inspected idle, process inventory inspected, exclusive writer marker acquired and removed on closing source edits. This is session-local evidence, not a distributed lock guarantee.
- Current signed-in Plus quota initially allowed ordinary usage, 91% five-hour / 83% weekly remaining, zero purchased credits. Current five-hour window began 2026-12-17 12:12:39 UTC, after approval. No Bootstrap Goal was resumed.
- Disposable PostgreSQL 17.7 image sha256:2006493727bd5277eece187319af1ef82b4cf82cf4fc1ed00da0775b646ac2a4. Pre-write TCP preflight confirmed empty public schema, unique container a23085e16eb5bb47b420daaf0a7b76d48325eaeff504f03d5d60ed64c2194e70, loopback 49260, tmpfs and no persistent mounts. That container was removed. Each database gate also independently verifies its fresh fixture before SQL writes; run logs retain actual identity/version/loopback/tmpfs metadata. Existing databases/volumes were not modified.

## Patch present, not complete acceptance

- Added finite synthetic fixture binding and independent exact plan oracle; purpose-specific Evidence consume via a Conversation USER body boundary; cutoff/eligibility checks and coarse skip/gap outcomes.
- Added a shared injected OwnerFence and preserved the old Conversation constructor for direct test construction. Existing generate/chat quota paths and V1/V2 bytes are unchanged. S1-02 actual PostgreSQL regression was rerun.
- Added V3 settings cursor, source metadata, jobs, durable phase/ordinal/deadline/lease, Memory-only call accounting, neutral document, block and direct root constraints. Added bounded synchronous worker tick logic, retry/quota wait paths and owner metadata projection.
- Added read-only authenticated /api/v1/memory-jobs routes and synthetic-memory scheduling profile. No settings mutation, recall, Vault UI, privacy API or S1-04 was added.
- New behavior tests cover positive create/replay, unregistered/mismatched fixture, ingest/auto/cutoff/future checks, projection, quota/repair rollover and expiry, revision/epoch/document/token rejection, lease equality, rollback injection, competing claims, NOOP/sensitive exclusion, sequence hole and selected constraints. These are finite synthetic software checks, not general grounding or privacy proof.

The pre-existing owner preparation delta remains in place. Existing runtime files changed by this execution: SecurityConfiguration.java and conversation/AttemptLifecycle.java. New runtime files are MemoryJobApi, account/OwnerFence, conversation/ConversationBodies, evidence/SynthesisSources, gateway/MemoryGateway and OfflineMemory, memory/{MemoryEngine,MemoryJobs,MemoryPlan,SyntheticMemoryFixtures}, worker/MemoryWorkerConfiguration and V3__grounded_memory.sql. New tests/runner are MemoryJobApiTest, MemoryPlanTest, S103PostgresTest and the three s1-03 fixture scripts. Current status documents were marked BLOCKED. Historical acceptance records were not rewritten.

## Actual final gate results

Environment: Windows, Java 24.0.1 (target 21), Node 22.18.0, Docker 29.7.2, PostgreSQL 17.7, Edge 159.0.4402.55. Commands, exact timestamps and logs are in the results file; all ran against the fingerprint above.

| Gate | Outcome | Log under runs/2026-12-17-partial |
|---|---|---|
| maven | PASS | maven.log |
| s103-postgres | PASS | s103-postgres.log |
| s102-postgres | PASS | s102-postgres.log |
| frontend-typecheck | PASS | frontend-typecheck.log |
| frontend-lint | PASS | frontend-lint.log |
| frontend-build | PASS | frontend-build.log |
| node-tests | PASS | node-tests.log |
| docs-tests | PASS | docs-tests.log |
| provider-offline | PASS | provider-offline.log |
| s101-s102-http-edge | PASS | s101-s102-http-edge.log |
| docs | PASS | docs.log |
| diff | PASS | diff.log |

Maven lists 94 tests: 44 executed, 50 database tests explicitly skipped without fixture variables. Separate guarded PostgreSQL runs execute S1-03's 17 and S1-02's 33 tests with no skips; do not count stale XML reports as extra execution. Node tests: 36 pass; doc-rule tests: 34 pass; provider-probe suite: 28 pass, including simulated reliability fixtures. Frontend lint has two pre-existing Fast Refresh warnings, zero errors. The legacy HTTP/Edge gate proves S1-01/S1-02 journeys against the real backend/database, **not the S1-03 scheduled Memory journey**.

## TDD receipts and limitations

Preserved phase logs are in the run folder. Plan RED: 1 assertion failure (CREATE vs INVALID); migration RED: 1 assertion failure after real V2 setup; positive worker RED: 2 tests, 1 assertion failure; metadata projection RED: 9 tests, 1 business-boundary NOT_FOUND error from its skeleton; HTTP RED: 2 assertion failures (403 vs expected 401/200); mixed plan precedence RED: 1 assertion failure (REPAIRABLE vs DENIED). Corresponding GREEN commands passed. The mixed-plan fix rejects unauthorized roots/unsupported claims even when schema errors coexist. Compilation/setup failures are not classified as RED.

Several eligibility, recovery, quota, concurrency and security branches preceded their own specific assertions. The 17-test suite therefore combines witnessed positive-path TDD with later verification. Exact per-phase source manifests were not retained; the final fingerprint cannot retroactively identify each RED snapshot. No full A–G/M1–M5 TDD claim is made. Owner resolution is required for an exception.

## NOT RUN / PARTIAL / known risks

- S1-03 normal HTTP send → scheduled Memory → authenticated job GET → authorized store read, JVM restart and foreign-principal journey have not run. No new S1-03 browser smoke harness was completed.
- Pre-handoff policy barrier and independent monotonic deadline/wall-clock rollback tests, delayed repair deadline boundary, reliably keyed late settlement, complete contiguous 5–7 scenario, correction-only fixture, retained/missing/foreign root variants and full migration/recovery constraints are incomplete. Seeded V2 upgrade has USER evidence and usage but does not seed every attempt-lineage combination required by the packet. Additive corrective migration rehearsal has not run.
- Worker late results are not yet wired to a durable late reconciliation entry after FutureTask cancellation. Recovery does conservatively settle RESERVED slots after expired leases, but full crash/ambiguous commit/late known usage behavior is not proven. Monotonic timers begin near reservation completion; exact reservation-to-terminal timing needs review. These are implementation review concerns, not waived requirements.
- The S1-03 fixture safety helper is a dedicated copy; its complete mutation-denial test matrix and dedicated scheduling test are incomplete. Existing S1-01/S1-02 guards remain unchanged.
- AT-10/12/14/23/24 remain PARTIAL. No promotion of wider Vault/consent/privacy, real provider/data, production quota, deployment or owner acceptance follows. S1-01/S1-02 historical acceptance is inherited only; current regression results are separate.
- Initial sandbox Docker/CIM denial was resolved with authorized escalation. Two early socket-based fixture probes hit PostgreSQL's initialization window; corrected TCP preflight passed and all temporary containers were cleaned. Initial final-gate runner had ENOENT for a hardcoded PowerShell path before Maven started; rerun used the resolved bundled executable. These are setup observations, not business RED.

## Efficiency from existing telemetry

Account-wide usage observed at preflight and later checkpoint: five-hour used 9% → 28%, weekly 17% → 20%; these shared counters are not task-specific costs. No credits purchased, live provider calls or extra paid services. No additional telemetry instrumentation was added.

## Safe resumption

Review source fingerprint, initial delta, actual tests and missing TDD independently. Keep publication disabled and synthetic fixtures isolated. Resolve the process gate through the owner before weakening it; then plan the remaining test-first increments and normal-entry tests. Re-freeze and rerun all mandatory gates after any runtime/source change. Do not stage, commit, push, merge, deploy or release. No owner acceptance was requested or asserted.

Final safety evidence: offline Gitleaks 8.30.0 PASS on all tracked/unignored source and generated evidence plus the built frontend bundle, using an inspected local image, --pull never and --network none. Scope/hash check PASS: 187 source files unchanged, V1/V2 and pinned historical evidence intact, frontend and existing chat gateway unchanged, index empty, verification containers removed. See runs/2026-12-17-partial/SCOPE_CHECK.json and secret-scan.log. Documentation validation was rerun after handoff finalization.
