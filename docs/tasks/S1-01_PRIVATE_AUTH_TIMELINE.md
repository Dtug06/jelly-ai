# S1-01 — Private owner authentication and one timeline

Implementation: COMPLETE
Owner review: ACCEPTED
Release: NOT_RELEASED
Owner approval evidence: [Scoped owner acceptance, 2026-12-16 19:32 Vietnam](../verification/S1-01/runs/owner-closure/OWNER_ACCEPTANCE.md)

Lifecycle values are defined in the [workflow](../engineering/DEVELOPMENT_WORKFLOW.md#canonical-task-lifecycle). Owner acceptance is explicit and scoped in the evidence above; no release is implied.

## Owner-approved S1-01 scope

D12/D13 and the synthetic S1-01 implementation plan were approved by the owner after baseline `5f5db436874c628341fceb60bc74ab9a4a3ac79c`. Override the older draft below where it proposes timeline creation on GET: a CLI application use case creates account, settings version 1 and timeline (next_seq 1) atomically through domain public contracts. GET history only reads. A PostgreSQL transaction-scoped advisory lock serializes Alpha provisioning. Unique normalized username and owner foreign keys/unique settings and timeline enforce ownership. Existing same owner is left unchanged; partial owner state is a safe error requiring explicit operator repair. A different existing owner is rejected. Test-only fixtures can insert a second synthetic owner.

Use case-insensitive username normalization via trim and lowercase Locale.ROOT, persist the normalized value and compare exactly. Accept only nonempty bounded usernames and passwords. Initial account settings contain only owner and version; timeline starts at 1 as the next allocatable sequence. D13 approves BCrypt, in-memory sessions, rotation after login, configurable 60-minute inactivity, SameSite=Lax/HttpOnly and Secure on deployment, loopback-only local HTTP, CSRF including login/logout, and temporary throttle defaulting to five failed attempts in 15 minutes, blocking for 15 minutes. At the fifth failure return 401, then reject subsequent attempts with 429 and Retry-After until the block expires. Track normalized username and direct client address separately, block if either is blocked, cap storage, expire counters and reset both keys after successful login. Never trust forwarded headers by default. In-memory throttle and sessions reset at restart.

The approved S1-01 contract is GET /api/v1/csrf → 200 headerName/token with no-store; POST /api/v1/auth/login → 204, refresh token afterward; POST /api/v1/auth/logout → 204 and invalidate session; GET /api/v1/me → displayName/settingsVersion; GET /api/v1/chat/messages?limit=20 → empty items/nextCursor with no writes. Error envelope is code/message/requestId/retryable. Protected anonymous request 401 precedes CSRF; login requires CSRF before credentials; invalid CSRF 403, invalid credentials 401, throttle 429 with Retry-After, invalid input 400, foreign scoped resource 404, transient DB availability failure 503 retryable; schema/SQL/integrity and unexpected failures 500 INTERNAL_ERROR non-retryable. Errors, CSRF and auth responses must not be cached.

**Readiness:** Scoped D12/D13 approval, effective HTTP and database contracts, fixture PostgreSQL and failure paths are recorded. AT-05/06/22 are partial coverage only. No real personal data.

1. **Metadata** — S1-01, original implementation on `feat/s1-01-private-auth-timeline`; isolated publication on `feat/s1-01-private-auth-timeline-reviewed`, design revision v0.2 plus the scoped owner approval above.
2. **Objective and outcome** — A provisioned synthetic owner opens a private web session, sees an empty timeline page, and can reload it without creating another timeline.
3. **Required context** — [v0.2](../specs/jelly_ai_design_v02/00_README.md) PR-01/02, BR-01/02/18, CT-01/07/09, AT-05/06/22, and ADR 0001. CT-07 is downstream context for durable turn handling in S1-02. The foundation originally exposed health only; the current S1-01 working tree adds the approved auth and read-only timeline subset.
4. **Required decisions** — D12/D13 approved in the scope above. See the [decision register](S1_DECISION_REGISTER.md).
5. **Dependencies** — S0.3 baseline and an available synthetic PostgreSQL test environment. S1-02 consumes the authenticated owner and existing timeline.
6. **Module ownership** — Account owns authentication and principal resolution. Conversation owns the timeline and read query. The web layer consumes CT-09. Domain repositories remain private to their module.
7. **Rules and invariants** — Exercise BR-01 for one timeline per owner, BR-02 for owner derivation and scoping, and BR-18 for safe credential handling and logs. Stable sequence, grouping, turn acceptance and finish semantics become testable as the relevant behavior lands.
8. **Normal flow** — Provision synthetic owner, establish approved session, resolve owner, obtain one timeline, read an empty history page, reload, and log out. Resolve owner on the server for every protected operation.
9. **Failure flows** — Invalid credentials receive safe errors and approved throttling. Absent or expired auth denies access. Principal-derived identity and timeline existence are scoped to the authenticated owner. Actual foreign resource lookup is outside S1-01 because no owner-addressed resource route exists. Invalid CSRF denies protected mutations under the approved auth contract. Concurrent initialization converges on one committed timeline. Persistence failure cannot produce a false success.
10. **API/internal contracts** — See the approved S1-01 subset in [API Contracts](../specs/jelly_ai_design_v02/08_API_TOOL_CONTRACTS.md).
11. **Data and transactions** — V1 creates account/settings/timeline. CLI provisioning uses one transaction and one PostgreSQL advisory lock for the single-owner policy. History only reads owner-scoped rows.
12. **State transitions** — Session moves among unauthenticated, authenticated and revoked/expired as defined by D13. Timeline moves from absent to committed once per owner. Failed initialization leaves the operation retryable without partial state.
13. **Security** — Synthetic credentials and fixtures only. Server-derived owner, CSRF on protected mutations per approved design, safe errors and metadata-only logs. Exclude credentials and tokens from frontend bundles, evidence and context.
14. **Acceptance** — Given a provisioned synthetic owner, when login and history reload succeed, then the same timeline is visible. Given simultaneous initializations for one owner, when both complete, then only one timeline exists (**partial AT-05**). Given an absent session or invalid CSRF, access is denied. Two synthetic principals resolve their own identities; a principal without its own timeline receives OWNER_STATE_INVALID and cannot borrow another timeline. Actual cross-owner resource lookup is not verified in S1-01 (**partial AT-06**). Given inspected auth behavior and logs, when synthetic credentials are used, then secrets are absent from logs and client build (**partial AT-22**). Provider privacy approval and remaining surfaces are outside this evidence.
15. **Test plan and TDD increments** — First RED/GREEN on principal-derived ownership and scoped denial. Then test approved login/logout/session/CSRF using the HTTP entry points. Add a PostgreSQL test that coordinates two initializers using a barrier and checks the durable uniqueness invariant. Finish with a web smoke covering login → timeline → reload → logout and secret/log checks. Actual selectors and results are recorded after execution.
16. **Migration/recovery** — V1 contains only approved account/settings/timeline state. Use forward Flyway migrations and existing-row compatibility review. On failure roll back the transaction, preserve the volume and use a forward repair for an applied migration.
17. **Out of scope** — User registration, account recovery, multiple real owners, turn submission, generation, SSE, memory, real personal data and release deployment.
18. **Ready** — D12/D13 and contract/failure scope approved. Test against disposable PostgreSQL.
19. **Done** — Approved behavior passes slice tests and regression. Record RED/GREEN, isolation, concurrency and normal-entry smoke evidence. Uncovered portions of AT-05/06/22 remain open.
20. **Implementation evidence and handoff** — See [Implementation Status](../IMPLEMENTATION_STATUS.md) for commands, results and limits. S1-02 waits for accepted owner resolution and timeline behavior.

## Superseded draft examples (historical)

These examples predate owner approval. The approved S1-01 scope and canonical contract above govern implementation.

| Scenario | Request or trigger | Expected response or invariant |
|---|---|---|
| Synthetic provisioning | Approved local owner provisioning action against synthetic DB | Repeating the action preserves one owner. Credential source, provisioning interface and required settings defaults remain open. |
| Login / invalid login | POST `/auth/login` with approved credential payload | Secure session on success. Invalid credentials yield a safe error and throttle behavior, with status/body, cookie, CSRF bootstrap and session lifetime pending D13. |
| Logout / expiry | POST `/auth/logout` with approved session and CSRF proof, or expire the session | Logout returns 204. Subsequent protected reads with revoked or expired session return 401. |
| Missing session / foreign data / CSRF | GET `/me` without session, valid owner with foreign history cursor, protected mutation without valid CSRF | Canonical error envelope; missing session 401, owner mismatch 404 and CSRF denial 403. Confirm multi-condition error precedence and cursor validation under D13. |
| Owner identity | GET `/me` with valid session | Illustrative 200 `{"displayName":"Synthetic owner","settingsVersion":1}`. Owner comes from principal. Provisioning initial settings version remains to be agreed. |
| Empty history and reload | GET `/chat/messages?limit=20` twice as authenticated owner | Illustrative 200 `{"items":[],"nextCursor":null}`. Confirm collection shape/cursor semantics and initialization route before coding. |
| Concurrent timeline initialization | Trigger the approved initialization entry point twice for the same owner, synchronized with a barrier | One committed owner timeline. Both successful requests observe that timeline; rollback on failed initialization. No model dispatch from history GET. |

## Historical pre-acceptance status — 2026-12-16

Approved S1-01 implementation is complete for owner review. See [behavior traceability, execution results and DoD](../verification/S1-01_IMPLEMENTATION.md). Missing historical per-behavior RED evidence is a process deviation explicitly accepted by the owner in the Complete Implementation & Acceptance request; it is not described as test-first development. New /me bug fix retains actual RED/GREEN evidence. Product AT-05/06/22 coverage remains partial. No S1-02, commit, push or merge is authorized by this status.

## Owner review corrections F1–F4

The owner accepted architecture and functional scope and authorized these targeted corrections: inspected tmpfs-only fixture preflight before Flyway/destructive SQL; explicit database error classification; safe correlated fallback; and traceability restricted to actual routes. Acceptance remains partial AT-05/06/22. For S1-02, anonymous protected mutations such as POST /api/v1/chat/turns must receive authentication denial before CSRF validation. The current pre-CSRF implementation explicitly handles logout only; S1-02 must extend/test the protected mutation boundary when its routes are approved. No S1-02 route is implemented here.

## Historical reconciled review submission

Current publication-candidate results, source identity, effective context and limits are in [S1-01 publication handoff](../verification/S1-01/runs/publication-review/HANDOFF.md). The [prior reconciled run](../verification/S1-01/HANDOFF.md), earlier acceptance and F1–F5 evidence remain historical and unchanged. The current owner request authorizes technical review corrections and isolated branch commit/push after verification; it does not authorize merge or final acceptance. Implementation COMPLETE / owner review PENDING / release NOT_RELEASED describes the submitted slice, not final owner acceptance.

## Accepted synthetic S1-01 closure

Owner accepted the existing approved synthetic slice and distinct-owner test supplement; see [acceptance provenance and exact scope](../verification/S1-01/runs/owner-closure/OWNER_ACCEPTANCE.md). Current lifecycle is COMPLETE / ACCEPTED / NOT_RELEASED. Earlier pending-review/publication prohibitions above describe previous stages and are superseded only within the explicit closure authorization. Current actual verification and source identity are in [closure handoff](../verification/S1-01/runs/owner-closure/HANDOFF.md). AT-05/06/22 remain partial, historical missing RED remains disclosed, and S1-02 remains DRAFT.
