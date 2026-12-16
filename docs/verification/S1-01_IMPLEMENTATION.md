# S1-01 implementation and acceptance — 2026-12-16

Scope: synthetic, single-instance S1-01 on `feat/s1-01-private-auth-timeline`, uncommitted working tree. Foundation base: `v0.0.1-foundation`. This report covers the approved D12/D13 subset, not full product or deployment acceptance. No S1-02, real provider request, real personal data, commit, push or merge.

## Context and authority

Loaded AGENTS.md, Context Guide, Development Workflow, Engineering Standards, Test Strategy, active task, decision register, canonical PR-01/02, BR-01/02/18, CT-01/09, data/security requirements, AT-05/06/22, ADR 0001, source/tests and working diff. D12/D13 are approved only within the recorded synthetic S1 scope. Other decisions remain proposed. The task passed Ready: contracts, atomic provisioning, error precedence, ownership, session/CSRF/throttle rules and disposable PostgreSQL dependency are available.

The owner explicitly accepted missing historical RED evidence as a process deviation in the Complete Implementation & Acceptance request. No historical RED was recreated and no valid implementation was discarded. This acceptance of the deviation does not assert that the affected behavior was developed test-first.

## Behavior classification and traceability

All rows below are implemented and verified in the S1-01 subset. At resumption the additional scenarios listed in the last column were implemented but insufficiently verified; they now have executable regression evidence. No in-scope behavior remains Not implemented or Blocked. Broader product ATs remain partial as described below.

| Requirement / behavior | Executable selector or boundary | Evidence and meaningful assertions |
|---|---|---|
| BR-01, atomic owner/settings/timeline | `s1-01-smoke.mjs`: forced timeline CHECK failure | CLI fails; all three tables remain empty; later retry succeeds |
| BR-01, simultaneous provisioning | `concurrentProvision()` | External PostgreSQL lock barrier holds both CLI transactions; `pg_locks` confirms two waiters before release; both succeed with one account/settings/timeline |
| Idempotency and explicit single owner | smoke provisioning section | Repeated provision with different password preserves original credential; different owner rejected; normalized username persisted; defaults version=1 and next_seq=1 |
| Database invariants | smoke `rejected()` statements | Duplicate username/settings owner/timeline owner rejected; orphan settings/timeline rejected; zero version/next_seq rejected by PostgreSQL |
| BR-02, principal-derived ownership, CT-01 | HTTP two-owner fixture | Different authenticated owners receive their own display names; foreign account without timeline cannot borrow the original timeline; reads do not repair it |
| BR-18, credential handling | smoke and source review | Stored BCrypt hash, password UTF-8 length bound, blank input rejection, original credential still works after repeated CLI and restart; process logs checked for generated password, hash and captured session/CSRF tokens |
| CT-09, authentication and safe errors | HTTP `hasError()`, `SecurityConfigurationTest` | Exact envelope keys, request ID, no-store, 400/401/403/429/503; missing session before logout CSRF; login CSRF before credentials; connectivity failure retryable; schema/SQL/integrity/internal failure non-retryable; inconsistent owner state non-retryable |
| Session lifecycle | HTTP login/logout/restart/2-second fixture | ID rotates; old cookie cannot authenticate; HttpOnly/SameSite=Lax; logout expires cookie and replay is denied; short configured inactivity expires; restart revokes session |
| CSRF | security tests and HTTP | Missing/old token denied; token bootstrap no-store; refreshed post-login token permits logout |
| Throttling | `LoginThrottleTest`, HTTP | Fifth failure 401, subsequent 429/Retry-After; independent username/direct-address keys; injected-clock expiry and ceiling; success clears counters; 12 simultaneous calls perform only five verifications; 4096-key capacity fails closed then recovers after expiry |
| Read-only history, BR-01/02, CT-09 | HTTP snapshot comparison and repeated GET (empty-page subset) | Exact empty page; default and bounded limit; unavailable cursors rejected; account/hash/settings/timeline IDs and sequence unchanged by reads |
| Missing settings/timeline consistency | HTTP and `OwnerApiTest#meRejectsIncompleteOwnerWithoutRepairingTimeline` | Both /me and history return 503 OWNER_STATE_INVALID; CLI refuses partial state; no automatic repair or new row |
| Frontend acceptance | `s1-01-browser.mjs` via actual Edge/Vite/backend | Wrong password shows safe error and clears password; form login, owner timeline, reload, logout, anonymous reload |
| Restart durability | HTTP plus database snapshot | Old session 401; account ID/hash, settings version, timeline ID and next_seq retained; original credential authenticates again |
| Local/deployment transport boundary | `DeploymentSecurityTest`, local security test | Deployment profile rejects loopback HTTP despite spoofed X-Forwarded-Proto; HTTPS request reaches authentication; local HTTP denies remote clients; deployment config defaults Secure cookie |

No owner-addressed resource route, message store, cursor issuer or SSE exists in S1-01. Foreign cursor input is rejected as unavailable (400), rather than claiming a tested 404 lookup. History is empty by the approved subset. Messages, sequence allocation, ordering across midnight/timezones, SSE/jobs/preview and provider privacy are not implemented or accepted by this task.

## Functional acceptance

PASS for the approved synthetic S1-01 slice: explicit atomic provision → private login → principal-scoped empty timeline → reload → logout. Repeated/concurrent provisioning converges; failures roll back; read paths never initialize or repair data. Restart preserves durable account/settings/timeline and revokes in-memory sessions. Frontend uses same-origin API and refreshes CSRF after login.

## Security and data integrity acceptance

PASS within the synthetic single-instance scope: authentication, session rotation/replay/expiry/revocation, CSRF precedence, bounded temporary throttle, principal-derived identity isolation and owner-scoped timeline existence, safe errors, read-only behavior, rollback, constraints and concurrent provisioning are covered at their relevant boundaries. Credential/hash/token log assertions inspect the captured output of every application/CLI process in the smoke. Secret scan covers the candidate tree and generated frontend bundle. Existing PostgreSQL volumes were not used or modified; failures target only the disposable fixture container.

This does not approve production TLS termination, reverse-proxy deployment, provider privacy, backups/recovery or real personal data. AT-05/06/22 remain partially covered product ATs; the S1-01 subset is accepted by executable evidence, not by test count.

## Executed verification

Owner-correction increments passed: 16 Maven tests (including four HTTP-dispatcher error tests), 25 fixture-safety tests, and PostgreSQL/HTTP/Edge acceptance on verified tmpfs storage. The controlled outage and schema scenarios are distinct: missing relation → 500 INTERNAL_ERROR/non-retryable; paused database with bounded JDBC timeouts → 503 SERVICE_UNAVAILABLE/retryable; unpause → 200 with preserved owner identity.

The exact final commands, UTC start/finish times, exit codes, sanitized output, source-manifest digest, built-artifact hashes and per-command snapshot checks are retained in [final verification results](S1-01_FINAL_VERIFICATION.json). The [source manifest](S1-01_SOURCE_MANIFEST.json) covers the frozen tracked/nonignored candidate files, including source, tests, configuration, contracts and this report. Only the manifest and generated result JSON exclude themselves to avoid circular hashing; they are verification metadata, not application input. Functional tests run after freezing, and the same file hashes are checked before and after every final command. No source/spec/report edit occurs after the freeze. Backend warnings and frontend warnings remain as described under debt. All final checks must have exit 0; see the JSON for actual results, not inferred test counts.

Earlier foundation/acceptance results (12 backend, 28 offline tests and the 66-file scan) predate F1–F4 and are superseded for current correction acceptance by the final run above. Offline reliability fixtures remain simulations. No real provider call is authorized.

## Reproduction

Prerequisites: Docker Desktop with Linux tmpfs support, Java 21/JAVA_HOME, Node/npm, cached Maven dependencies, Microsoft Edge. Ports 55439, 8080, 18090, 18091, 5178 and 19223 must be free. Do not reuse or stop an existing named fixture: the runner refuses an occupied name. From repository root, in terminal A:

```powershell
Set-Location frontend
npm run typecheck
npm run lint
npm run build
npm run dev -- --host 127.0.0.1 --port 5178 --strictPort
```

From repository root, in terminal B:

```powershell
node --test backend/src/test/fixture-safety.test.mjs
node --test tools/provider-probe/*.test.mjs
Set-Location backend
.\mvnw.cmd -o -q verify
if ($LASTEXITCODE -ne 0) { throw 'Backend verify failed' }
.\src\test\run-s1-01-acceptance.ps1 -BackendPort 8080 -Frontend http://127.0.0.1:5178 -Browser 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
```

The [fixture runner](../../backend/src/test/run-s1-01-acceptance.ps1) creates only a new postgres:17.7 container with --rm, --tmpfs /var/lib/postgresql/data:rw,size=256m, explicit PGDATA, random fixture identity label/database/password and loopback mapping 127.0.0.1:55439:5432. It restores environment variables and stops only its captured container ID afterward. The smoke inspects the actual container, image ID/tag, PostgreSQL version 170007, local Docker endpoint, all exposed bindings, AutoRemove, tmpfs config and absence of persistent mounts; confirms the expected database, postgres role, data directory and zero user relations using a read-only probe before launching Flyway or executing destructive SQL. Unsafe configurations fail closed. Docker exec/pause/unpause use the inspected container ID, not a mutable name. Application child environments strip inherited Spring/server/database/Jelly/JVM overrides and add only the verified fixture configuration. No persistent-storage fallback is allowed if tmpfs is unavailable. The application URL adds only fixture-specific connectTimeout/socketTimeout=2; the controlled outage has a 10-second HTTP test bound and always restores the database in finally.

Stop Vite with Ctrl+C after acceptance. Re-run on a new empty container. Never point this runner at the development database. Final secret scan uses cached Gitleaks 8.30.0 with network disabled, redaction and a read-only candidate/bundle copy; exact scan and integrity commands are in the final verification JSON.

## TDD process deviations

Historical evidence exists for security error/precedence failures and concurrent CLI failure. It does not establish test-first development for every implemented behavior. Rollback, isolation, browser and initial fake-clock tests were added after implementation. They are regression/integration evidence, not fabricated RED evidence. The owner accepted this process deviation in the current request.

The /me missing-timeline bug has a genuine test-before-fix increment: `OwnerApiTest#meRejectsIncompleteOwnerWithoutRepairingTimeline`, RED received 200 instead of required 503, GREEN added the read-only timeline check, affected regression passed. Command: `mvnw.cmd -o -q verify`. Earlier acceptance additions strengthened existing coverage and passed immediately; no claim of RED is made for those additions. Documentation changes use semantic consistency review.

## Definition of Done and remaining debt

- Approved S1-01 behavior and boundary/failure acceptance: verified.
- PostgreSQL migration, rollback, constraints and coordinated concurrency: verified on disposable state.
- HTTP and frontend vertical acceptance: verified; final run referenced above.
- Regression, secret scan, traceability and status: final results referenced above.
- RED/GREEN process: genuine retained evidence reported separately; missing historical RED is an explicitly owner-accepted deviation, not a functional blocker.
- Scope and data gates: preserved. No S1-02, real LLM call, personal data, existing-volume changes, staging, commit, push or merge.

Technical debt: single-instance in-memory sessions/throttle intentionally reset at restart; throttle serializes BCrypt verification and caps 4096 keys (no distributed support); two frontend Fast Refresh warnings; Mockito dynamic-agent setup warning; TLS deployment and backup/recovery drills remain future release gates. The integration/browser smoke is an explicit local command rather than wired into CI. Applied V1 is immutable once deployed; future changes require forward migrations. Inconsistent provisioned state fails closed and requires operator repair; automated credential recovery is outside scope.

Review disposition: S1-01 implementation ready for owner review with the accepted process deviation. Product-wide AT-05/06/22 and real-data/deployment release gates remain open. No automatic transition to S1-02.

## Owner review correction results F1–F4

- F1: guarded inspected, image/version-checked, port-matched, loopback-only, identity-bound tmpfs fixture. Safety tests reject wrong image/image ID/version, host port/public/additional binding, persistent/bind mounts, missing tmpfs, wrong PGDATA/data directory/database/role/identity, existing relations, stopped/non-ephemeral container, remote/missing Docker endpoint and missing mount inventory. A separate test rejects inherited configuration redirection.
- F2: explicit classification below; actual connectivity outage/recovery and missing-relation scenarios run through the current HTTP route. No SQL/table/stack details are returned.
- F3: HTTP-dispatcher test throws unexpected IllegalStateException with a sensitive synthetic marker in message, cause, suppressed exception, request cookie, CSRF header and body. The 500 response and correlated log omit it. Logs retain only exception type/location plus requestId, using a sanitized throwable with no original message/cause/suppressed graph. Specific invalid-input and database handlers keep precedence.
- F4: two synthetic principals verify principal-derived identity isolation; history checks only that principal's timeline existence. No owner-addressed resource lookup is implemented or verified. History is an empty page. Product AT-05/06/22 remain partial.

| Failure | HTTP / code | retryable |
|---|---|---|
| Validated input / unreadable JSON | 400 INVALID_INPUT | false |
| Missing/expired auth; invalid credentials | 401 UNAUTHENTICATED | false |
| Invalid CSRF | 403 CSRF_INVALID | false |
| Temporary login throttle | 429 RATE_LIMIT + Retry-After | true |
| Missing provisioned settings/timeline | 503 OWNER_STATE_INVALID | false |
| Known connection/availability exception; connection SQLState 08 or server unavailable 57P01/02/03 in resource-failure wrapper | 503 SERVICE_UNAVAILABLE | true |
| Non-transient schema/SQL/integrity/configuration or unknown DataAccessException (including auth SQLState 28) | 500 INTERNAL_ERROR | false |
| Unexpected server exception | 500 INTERNAL_ERROR | false |

All errors use code/message/requestId/retryable and no-store. Internal message is fixed: An internal error occurred. Unrecognized database exceptions default to non-retryable internal failure. Transient resource/recoverable connection types with no contrary SQLState are considered availability failures; a non-availability SQLState overrides that classification.

### New correction TDD evidence

1. F1, command node --test backend/src/test/fixture-safety.test.mjs: initial meaningful RED had 20 unsafe configurations accepted (assert.throws: Missing expected exception), 2 controls passed. GREEN: 22/22 passed after actual metadata/state validation. Inherited configuration test was then added: RED 1 failed/22 passed because private overrides survived; GREEN 23/23 after environment filtering. Missing endpoint/mount-inventory tests then produced RED 2 failed/23 passed; strict metadata checks made all 25 pass. The smoke integrates the tested guard before backend startup. Runner changes are fixture configuration, verified through actual tmpfs acceptance.
2. F2/F3, from backend: .\mvnw.cmd -o -q '-Dtest=ApiErrorsTest' test. RED: schema expected 500 but got 503; unexpected runtime exception escaped DispatcherServlet with no canonical response. Connection and specific input controls already passed. GREEN after classification and sanitized fallback: 4/4 passed. Additional lost-query-connection case first failed expected 503/got 500, then passed after SQLState-aware resource-failure handling. These are new genuine RED observations, not recreated historical evidence. An initial incorrect test output path caused setup failure and is excluded from RED evidence.
3. REFACTOR/regression: minimal shared internalFailure builder; guard and child-environment filtering kept in a test helper, no production abstraction/module added. Full boundary and final frozen-source regression are recorded in the final verification JSON.

The first controlled-outage integration attempt exposed an ineffective driver timeout (environment-map key case); the fixture was manually unpaused to recover and the cleanup then reported already-unpaused. Two subsequent fixture configuration attempts failed startup because Hikari rejected late map/JDBC URL binding. These failed runs are not counted as PASS or product RED. Root cause was corrected by supplying bounded driver options in the verified fixture datasource URL; a fresh tmpfs acceptance run then passed, including actual outage/recovery. The final frozen run must pass independently. No existing development volume was involved.

### Git and verification identity

Fetch origin main completed in this correction batch. Local main and origin/main have zero divergence; HEAD remains the foundation baseline on feat/s1-01-private-auth-timeline. No rebase, overwrite, stage, commit, push, merge or tag. The exact SHAs, final file inventory/hashes and verification timestamps are in the source manifest and final result JSON. Earlier sibling review export is a historical package and has not been overwritten; it predates F1–F4.

### S1-02 dependency and remaining debt

Anonymous protected mutations such as POST /api/v1/chat/turns must enforce authentication-before-CSRF precedence. Current pre-CSRF code explicitly covers logout only. Extend and test that boundary when S1-02 is approved; no route is added here. Other decisions remain unapproved and S1-02 remains untouched.

Retained debt: process-local sessions/throttle, serialized BCrypt and bounded counters, frontend Fast Refresh and Mockito agent warnings, manual integration/browser CI wiring, production TLS/proxy and backup/restore validation, provider/privacy gates. Sanitized exception logging deliberately omits original messages/causes to protect secrets, reducing diagnostic detail. Smoke requires local Docker/tmpfs/Edge and fixed free ports, so unsupported hosts fail closed. Full AT-05/06/22 and real-data/deployment acceptance remain open.

## F5 — Documentation Consistency Correction

Walking Skeleton incorrectly declared all four tasks DRAFT, described the S1-01 detailed task as a draft and awaited D12/D13 review. It now records S1-01 IMPLEMENTATION COMPLETE — PENDING OWNER REVIEW and S1-02/03/04 DRAFT, scoped D12/D13 approval, the actual empty-page acceptance, partial AT-05/06/22, technical debt and uncommitted/unmerged status. S1-02 still requires owner acceptance of S1-01 and all original decision/fixture prerequisites. S1-03/04 dependencies are unchanged. No business implementation, test behavior, migration or unapproved canonical decision was changed.

Changed for F5: Walking Skeleton, this report, durable verification tooling and generated evidence/manifest. Other S1-01 task/decision/status documents were reviewed; already-consistent text is retained. S1-02 readiness analysis is a separate documentation deliverable and cannot approve implementation.

The old checker had no maintained source generator in the repository: its code and generating verification drivers were retained in the F1–F4 verification JSON and ignored backend/target. The preserved code was recovered into [maintained checker](../../tools/verification/check-s1-docs.mjs); the current verifier invokes that source, never a generated target checker. It checks six primary documents including Walking Skeleton, task states, scoped approvals, pending owner acceptance, unchanged proposed decisions, partial AT coverage, links and absence of an S1-02 route. Optional readiness review is checked when present.

Actual checker TDD evidence is retained in [F5 RED/GREEN/REFACTOR output](S1-01_F5_CHECKER_EVIDENCE.json): RED exit 1 with F5: Walking Skeleton incorrectly says all four tasks are DRAFT; GREEN exit 0 after documentation correction; REFACTOR exit 0 after removing a redundant status assertion. This is checker test-first evidence. Documentation semantic editing itself has no business-behavior RED requirement; the previously accepted historical deviation remains unchanged.

[F1–F4 manifest](history/S1-01_F1-F4_SOURCE_MANIFEST.json) and [F1–F4 execution evidence](history/S1-01_F1-F4_FINAL_VERIFICATION.json) are preserved unchanged. Their PASS results are inherited history, not current-snapshot verification. The current final verification JSON records only commands actually run on its new source fingerprint, with explicit executed/simulated/not-run/blocked classification. Offline reliability fixtures are SIMULATED PASS; deterministic API, PostgreSQL and browser checks are actual executions when reported PASS. Missing prerequisites must be NOT RUN or BLOCKED, never inherited PASS.

Reproduction of the complete maintained verification driver: start Vite as documented above; from repository root run node tools/verification/verify-s1.mjs with JELLY_VERIFY_PWSH pointing to PowerShell 7. The driver freezes all candidate files, checks hashes before/after each command, records artifact hashes and changed/untracked inventory, runs the maintained documentation checker, and records results in the regenerated current manifest/verification JSON. Generated manifest/results alone are excluded from their recursive source hash. Preserved historical metadata and checker TDD evidence remain included in the new source snapshot.

S1-01 scope remains synthetic/single-instance and pending final owner review; no commit/merge. Foreign resource lookup, production/privacy and real-data acceptance are not claimed. F5 gate verification must pass before S1-02 readiness preparation; adding that documentation then requires another final snapshot and verification, with no edits during either frozen run. Final handoff uses the latter snapshot.

### F5 gate outcome and S1-02 preparation handoff

The first F5_GATE snapshot completed all required checks with PASS on 2026-12-16; retained [gate manifest](history/S1-01_F5_GATE_SOURCE_MANIFEST.json) and [gate execution record](history/S1-01_F5_GATE_FINAL_VERIFICATION.json) distinguish it from the final combined snapshot. Maven, fixture safety, frontend, offline fixtures, tmpfs PostgreSQL/concurrency/HTTP, Edge, maintained documentation checker, diff and identity checks and secret scan actually ran in that gate. No result was borrowed from F1–F4.

After that gate passed, [S1-02 Readiness Review](../tasks/S1-02_READINESS_REVIEW.md) was prepared with all 15 requested areas, diagrams, candidate APIs/entities/transactions/state transitions, failure/security/TDD matrix, acceptance and open approval conditions. Status remains DRAFT — NOT READY. It records the owner-request D08 Model Gateway label versus canonical D08 persona / D14 gateway mismatch, proposed polling versus canonical SSE candidate, unresolved Evidence logical ownership and proposed D20 budgets/settings/tokenizer. It also records stale broad canonical headers as a separate out-of-scope documentation finding; canonical decisions were not silently changed.

The final source manifest and verification JSON are regenerated after this preparation. They cover the new readiness document, maintained checker/driver, preserved history and this final report. Functional and security acceptance remain limited to S1-01, with AT-05/06/22 partial. The current verification JSON is the source of new-snapshot result status and exact artifact hashes; prior gate/F1–F4 evidence is retained as history only. No business code/test/migration was changed during F5, and no source file may change during the final frozen run. The complete baseline diff and owner handoff copies are exported outside the application repository.
