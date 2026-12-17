# S1-03 — final implementation handoff

Implementation: COMPLETE within approved synthetic A–G/M1–M5. Owner review: NOT_REQUESTED. Release: NOT_RELEASED. This handoff requests independent review; it is not owner acceptance.

## Identity and authority

Worktree <verification-checkout>, branch codex/s1-03-spec-readiness, HEAD/base 90d5a62fd84444bccbae3894a75a84338d0aa1cd. Final raw source fingerprint **06abaed07df5039ccc6e263dbeae1104fabba44c2e6d2c1227cbb42baa475e2c**; [source manifest](runs/2026-12-17-final/SOURCE_MANIFEST.json). [Test inputs](runs/2026-12-17-final/TEST_INPUT_MANIFEST.json) and [actual results](runs/2026-12-17-final/RESULTS.json) bind code, tests, fixtures and rules to every command. All runtime/test inputs stayed unchanged. Only four named lifecycle summary/task files changed completion metadata after runtime gates; rule content is preserved by recorded before/after hashes and normalized content checks. Final documentation and secret scans include the completed metadata. Generated receipts/handoff are explicitly excluded from recursive source hashing.

Initial readiness aggregate b6a0c8423b5efa6a1c7820735502f40235d305a743711fe1f495d6c4fbc15eb3 matched all 76 original files. The 187-file partial checkpoint 55b1ff17f32632f734b6f1e6146516b41038c45c36d722677c2d40bea5e7286d was rechecked unchanged before resumption. Its [old handoff](history/partial-checkpoint-55b1ff17/HANDOFF.md) and original receipts are historical, not current acceptance.

The [limited RED exception](RED_EXCEPTION.md) records owner resolution relayed from dtug at 19:57 ICT, [private reference withheld], through source thread [private reference withheld]. The implementer did not directly witness that original Sentinel message. It covers only already-present branches lacking separate RED on the partial snapshot: eligibility/denial, claim/retry/quota/repair/recovery, cursor/apply/rollback, lease/epoch/revision/document guards, call accounting and metadata/concurrency constraints. Those branches received test-after verification. No tests were waived and no RED was reconstructed. Every later runtime fix below had actual failing assertions before its implementation. This resolution is not acceptance/release.

## What changed and what proves it

| Scope | Implementation and executed evidence |
|---|---|
| A / M1 | Exact server-owned owner/source fixture binding, input match, active USER authorization, ingest/exclusion/current auto, exact rolling cutoff. Unknown/mismatched/sensitive/uncertain inputs fail closed before mock. Tests cover cutoff equality/future/hole, zero body read for expired sources, denial and nonretroactive ingest. |
| B / M1 | Exact independent declarative oracle permits only empty plan or one NORMAL USER_REPORTED create with S1/d1 local handles. Strict duplicate/extra/foreign-root/unsupported-claim rejection. Correction is a separately dated one-root block; prior block remains unchanged. |
| C / M3 | Captured committed high-water outside writes, contiguous cursor CAS, one durable job/key, four ordinals, explicit phase/due/lease, fair rotation and restart recovery. Tests exercise 5–7 ordering, late append deferred to next tick, live-lease refusal, exact expiry, quota/midnight repair, exhaustion without a fifth backoff, and eight conservative slots/80000 bytes. |
| D / M2/M4 | Shared OwnerFence, SQL lock order and validated read set, no SQL/fence across result wait, fresh check after SQL before handoff and at apply. Tests exercise pre/post-handoff policy changes, independent claimers, stale epoch/revision/token/document, forced lineage rollback and ambiguous committed outcome reconciliation. |
| E / M3/M4 | Typed offline Memory gateway separate from chat; 8000/2000-byte bounds, 30s absolute plus monotonic cap, two calls including one schema repair, Memory-only 16 slots/owner/UTC-day, keyed known/conservative/released accounting and late settlement. Real-precision deadline round-trip is floored to PostgreSQL microseconds without extending the cap. |
| F | Additive V3 with owner-composite job/source/message identity, root/origin uniqueness and deferred required-root constraint. Seeded V2 upgrade preserves owner/message/evidence/attempt/usage/CURRENT_INPUT lineage. Actual rollback and temporary additive V4 corrective rehearsal run only on disposable PostgreSQL; no V4 ships. V1/V2 bytes remain immutable. |
| G / M5 | Authenticated read-only job GET/list, limit20/newest-first/exact state filter, no content/title/plan/lease exposure. Old, auto-off and recall-off metadata checks are independent; suppressed/purged/missing/permission-lost roots omit block IDs, foreign owner gets404, anonymous parsing gets401. |
| Normal entry / regression | Real Edge UI/API send → failed assistant → scheduled Memory → authenticated job metadata → owner-scoped fixture store/root read. Live second send, JVM restarts, foreign principal, auto-off/nonretroactive ingest, successful chat retry, visible expired GAP and exact no-duplicate call/block counts pass. S1-01/S1-02 actual PostgreSQL, HTTP/Edge and security regressions pass. |

New runtime includes MemoryEngine/Jobs/Plan/Fixtures, typed mock port/adapter, Evidence consume and Conversation USER-body ports, OwnerFence, synthetic scheduling and V3. Existing runtime files changed: SecurityConfiguration and AttemptLifecycle. Existing chat gateway/context/canon, frontend behavior and V1/V2 are unchanged. Owner preparation docs remain; historical evidence is not rewritten. The allowlist file is server-owned, bounded4096 bytes and contains only existing finite case bindings, never caller-selected labels or a public mutation API. [Runbook](FIXTURE_RUNBOOK.md).

## Final gates

Java 24.0.1 targeting21; Node22.18.0; Docker29.7.2; PostgreSQL17.7; Edge159.0.4402.55; Windows. Exact commands/times and per-suite cases are in results. Source checks bracket every command; JAR SHA256 is recorded and rechecked.

| Gate | Result | Log under runs/2026-12-17-final |
|---|---|---|
| maven | PASS | maven.log |
| s103-postgres | PASS | s103-postgres.log |
| s102-postgres | PASS | s102-postgres.log |
| frontend-typecheck | PASS | frontend-typecheck.log |
| frontend-lint | PASS | frontend-lint.log |
| frontend-build | PASS | frontend-build.log |
| node-tests | PASS | node-tests.log |
| doc-rule-tests | PASS | doc-rule-tests.log |
| offline-probe | PASS | offline-probe.log |
| s103-http-edge | FAIL | s103-http-edge.log |
| s103-http-edge | PASS | s103-http-edge-retry1.log |
| s101-s102-http-edge | PASS | s101-s102-http-edge.log |
| diff | PASS | diff.log |
| final-docs | PASS | final-docs.log |

Maven lists 126 tests: 49 executed unit/component checks and 77 explicit DB skips without fixture variables. Separate guarded PostgreSQL runs execute 44 S1-03 and 33 S1-02 tests with zero skips; stale XML is not counted as extra execution. The earlier final HTTP setup failure at Docker's pre-create read guard is retained above; its latest retry passed on the same test-input fingerprint after an authorized Desktop recovery. No already-passing code gate was reclassified from a different input snapshot. Provider-probe checks include simulated reliability cases, not live provider proof. Frontend lint retains two existing Fast Refresh warnings, zero errors. Secret/scope status: PASS; offline Gitleaks and final scope receipts in results.

## Receipts, recovery and limits

New witnessed RED/GREEN pairs in 2026-12-17-resolved: deadline-late (reservation elapsed + keyed late settlement), fixture-file, job-source-identity-red2 (two FK gaps + overdue repair consume), exhaustion, scheduler-isolation, final-boundary (post-SQL handoff + cutoff at apply), high-water, timestamp-precision. Each receipt links its actual source fingerprint and log. Earlier compile failure in job-source-identity-red was setup, not RED. Two timezone-rendering assertion failures were corrected to Instant comparisons, not runtime fixes. Normal-entry initial was blocked before SQL by Docker; after recovery it exposed the timestamp precision bug, reproduced by a narrow real PostgreSQL RED, then fixed and rerun.

Docker APIs became unresponsive while Desktop still displayed running/cached container state. Direct user permission authorized whole Desktop restart despite unrelated containers. CLI restart failed to stop the old control plane; only installed Desktop/backend/build/agent processes were closed and the existing app relaunched hidden. No image/volume deletion or WSL distro termination occurred. Engine ping returned200 and version29.7.2; fresh fixture identity was re-established. [Recovery receipt](runs/2026-12-17-resolved/DOCKER_RECOVERY.json). Final runners use verified unique loopback/tmpfs/empty PostgreSQL17.7 fixtures and remove only their own containers. Scope receipt verifies no fixture remains.

No in-scope NOT RUN remains after final gates. AT-10/12/14/23/24 remain PARTIAL for the wider product. Grounding and sensitivity checks are finite synthetic allowlist/oracle proofs; no general semantic classifier, consent lifecycle, distributed fence/all-crash proof, Vault/UI, recall/S1-04, real provider/data or production budget/deployment is claimed. External smoke policy changes occur only while its backend is stopped; in-flight policy fencing is proven in-process. Synthetic aging is fixture setup. Store text/root reads are owner-filtered fixture queries, not a public block-content API. HTTP proxy reset/refused messages during intentional JVM stops are expected fixture transport observations.

Efficiency: existing account-wide Plus telemetry at resumed preflight showed35% five-hour/21% weekly used; later checkpoint88%/29%, zero credits. Shared counters are not task-specific prices or effectiveness measurements. No extra telemetry instrumentation, credit purchase or live provider call was added.

No stage, commit, push, merge, deploy or release. Index remains empty. Next action is independent review of this fingerprint, waiver provenance, code and receipts; no owner acceptance is inferred.
