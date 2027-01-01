# 08 — API & Tool Contracts

Canonical interfaces with scoped approvals; S1-01 subset is implemented per status, S1-02 is implemented and accepted within [S1-02 synthetic acceptance](../../verification/S1-02/runs/owner-closure/OWNER_ACCEPTANCE.md). Other tool/privacy/SSE rows remain future proposals. Contract semantics canonical; OpenAPI and fixtures generated during implementation preparation. Owner inferred from authenticated session, never from model/client body.

## 1. Internal contracts

| ID | Producer → consumer | Input/output/invariant |
|---|---|---|
| CT-01 | Account/Policy → all | `requireOwner(session)`, `snapshot(owner)`, `canUse(owner,ref,purpose,snapshot)` → principal/settings/epoch or deny; purposes per 03 |
| CT-02 | Context → Orchestrator | `build(owner,turn,epoch,budget)` → authorized snapshot, lineage, tool schemas, current time; `admit` registers all sources before each dispatch |
| CT-03 | Memory/Conversation/Evidence capability → Context, Tools, Worker | `recall(owner,query,purpose,now,budget)` → bounded eligible blocks/messages with root refs/use purpose/version; worker read port only eligible user evidence; no unauthorized fallback |
| CT-04 | Memory worker → store | `applyPlan(lease,epoch,readSet,changes,outcomes,cursor?)` → COMMITTED/CONFLICT/DENIED/INVALID; atomic all-or-none, cursor only auto job |
| CT-05 | Orchestrator → Tool Gateway | `execute(principal,attempt,epoch,callId,name,args,budget)` → typed result; read-only, validated, lineage registered before next dispatch |
| CT-06 | Orchestrator/Worker → Model Gateway | `generate(request,deadline,cancel)` → S1-02 typed COMPLETE/FAILURE/CANCELLED plus KNOWN/UNKNOWN mock-byte usage per ADR0002; no adapter domain mutation. Future stream/tool normalization remains deferred, not a second active gateway path. |
| CT-07 | Conversation → durable processing | `acceptTurn` commits turn + message + evidence + queued attempt; auto scanner reads source_seq; `finishAttempt` commits output + lineage before done; no TurnCompleted dependency |
| CT-08 | Owner policy use case → affected domains | `preview(scope)` → exact affected IDs/versions/epoch; `apply(preview,requestId)` → effective receipt + purge state; OwnerFence invalidates stale jobs/attempts; explicit remember/consent controls |
| CT-09 | Backend → Web | HTTP/SSE below, stable IDs, persisted status, owner-bound errors |

Future model event/tool protocol (not executed in S1-02): complete parsed tool call only; adapter reassembles deltas, unique call IDs, normalized finish/errors. Native tool protocol needs spike; fallback planner no write capability. Chat outputs not independent evidence. Tool loop results use CT-03 authorized view, no raw query/model override. All contracts honor BR in 03; traceability in 10.

## 2. HTTP contract

**D13 approved for synthetic S1-01:** one explicitly provisioned owner, username/password with BCrypt, in-memory single-instance server sessions, session rotation after login, configurable 60-minute inactivity timeout, HttpOnly and SameSite=Lax. HTTPS and Secure cookie are required in deployment; local HTTP is limited to loopback development. CSRF protects login/logout. Login attempts are bounded and temporarily throttled. Logout invalidates session. Provisioning atomically creates account, settings and timeline; history GET is read-only. The detailed request/response and failure fixtures are in the S1-01 task. No public signup or JWT.

Same-origin HTTPS; secure HttpOnly cookies, CSRF on mutations (auth mechanism subject audit); no public registration. `/api/v1` prefix. Error envelope `{code,message,requestId,retryable}`. Owner mismatch 404, missing auth 401. Settings mutation validates expectedVersion. DTOs do not expose raw system prompt, internal source text without authorization or provider secrets.

| Method + path | Request / result |
|---|---|
| GET `/csrf` | S1-01: `200 {headerName,token}`, session-bound, no-store. Refresh after login. |
| POST `/auth/login` | S1-01: `{username,password}` and CSRF → 204, rotated session, previous CSRF invalidated. Invalid CSRF 403 precedes credential verification; invalid credentials 401; a subsequent blocked attempt returns 429 with Retry-After in seconds. |
| POST `/auth/logout` | revoke session; 204 |
| GET `/me` | owner displayName, settingsVersion |
| GET/PATCH `/settings` | timezone, locale, defaultArea, autoMemoryEnabled, recallEnabled; PATCH expectedVersion, 409 stale; privacy fence for policy/area changes |
| GET `/chat/messages?before=&limit=` | stable opaque owner cursor, limit 1–50; ascending page, nextCursor, DTOs with attempt status/citations |

The S1-01 history subset returns `{"items":[],"nextCursor":null}` after checking the principal's provisioned timeline. Default limit 20, range 1–50. Cursors are unavailable until message paging is introduced and supplying one returns 400. Anonymous or expired sessions return 401 before protected route processing, including logout. Authenticated logout without valid CSRF returns 403. Missing provisioned settings/timeline returns 503 OWNER_STATE_INVALID with retryable=false and no write. Owner-approved review correction: database connection/availability failures return 503 SERVICE_UNAVAILABLE with retryable=true. Non-transient schema, SQL, integrity and unexpected implementation failures return 500 INTERNAL_ERROR with retryable=false and the fixed message "An internal error occurred". Internal failures log a sanitized exception location/type with the same requestId; exception messages, causes, suppressed details and request data are omitted. Auth and errors use no-store. Logout invalidates the session and expires its cookie.
| POST `/chat/turns` | `{clientMessageId,text}`; 201 new or 200 same payload; `{turnId,userMessageId,attemptId,status,statusUrl}`; 409 busy/conflict; 422 invalid |
| GET `/chat/attempts/{id}` | authoritative status, message ID/content if retained, error, sources |
| GET `/chat/attempts/{id}/events` | Future SSE observer, deferred in S1-02; no generation side effect |
| POST `/chat/attempts/{id}/cancel` | terminal no-op; cancel active, 200 snapshot; abort upstream best effort |
| POST `/chat/turns/{id}/retry` | Approved S1-02:201 new/200 replay, same IDs/statusUrl contract as send; latest unsuccessful turn/no active; no new user message/Evidence. §6 owns precedence. |
| GET `/memories?query=&cursor=` | owned active docs/eligible block metadata, Core priority filter; no stale projection |
| GET `/memories/{id}` | doc title, aliases, version, blocks `{id,text,priority,epistemic,pinned,version,sourceRefs}`; source labels not all raw text |
| PATCH `/memories/{id}` | title/aliases + expectedVersion; owner edit; validate sensitive metadata |
| PATCH `/memory-blocks/{id}` | `{text?,priority?,pinned?,expectedVersion}`; new user edit evidence if text changed; epoch fence |
| POST `/memories/remember` | `{requestId, input:{kind:"NEW_TEXT",text} OR {kind:"RECENT_SOURCE",sourceId}}`; explicit owner action, 202 job pending; sensitive consent required; no duplicate text source for selected message |
| GET `/memory-jobs/{id}` | status/reason, active block IDs if succeeded; gap/failed visible |
| GET `/memory-jobs?state=` | bounded owner list incl source gaps; no raw content |
| POST `/privacy/preview` | `{operation,scope}`; operations REMOVE, FORGET, DELETE_HISTORY, REVOKE; exact IDs, effect, expiry, version/epoch-bound preview |
| POST `/privacy/apply` | `{previewId,requestId}`; idempotent receipt `{status:EFFECTIVE,purgeStatus,affectedCounts,epoch}`; stale preview 409; manifest pending returns 202 PENDING (not EFFECTIVE); physical purge status separate |
| GET `/privacy/operations/{requestId}` | receipt state (PENDING/EFFECTIVE) and purge status; owner only |
| POST `/privacy/consents` | `{sourceIds,purpose:DURABLE_MEMORY,decision,expectedVersion?}`; per-source explicit grant/deny; revoke uses privacy preview/apply |

RequestId dedup stored in job/attempt or durable operation receipt (see data appendix). Same key different payload → 409. Preview is server-authenticated opaque signed token or short-lived server state, contains IDs/versions/epoch not text; no arbitrary ids from model treated as authorization. For chat remember, model can surface proposed UI card, click is owner action; normal direct Memory UI submit needs no second confirm. No model write tool in Alpha. Approved S1-02 exact decoded text/codepoint/UTF8-byte limits are in §6 and Context06; prior ambiguous “no whitespace” is superseded for this slice. Real tokenizer limits require later approval. History deletion is distinct from hiding a message. Recall-off hides cross-turn context from model, not owner history view. Conversation completion can persist a source reference for web citation without becoming personal evidence.

## 3. Future SSE observation (deferred in S1-02)

`start`, `delta`, `tool_status`, `done`, `error`, `cancelled`, `resync_required`; monotonic eventSeq within attempt; SSE id=eventSeq. Delta text only in final answer phase. Tool status safe name/status (no private payload). Done after persisted assistant + lineage + status; error/cancelled after terminal state. Example:

```text
id: 2
event: delta
data: {"attemptId":"a1","eventSeq":2,"text":"Chào bạn"}

id: 3
event: done
data: {"attemptId":"a1","eventSeq":3,"messageId":"m1","status":"COMPLETED"}
```

Live buffer bounded, reconnect via Last-Event-ID when available; if gap or restart fetch GET attempt/history, never resend POST automatically. Completed before subscribe → terminal snapshot; invalidated attempt → no replay of old deltas; history owner view follows retention/deletion scope. Disconnect not cancel. Race cancel/finish resolves by DB guarded transition under fence. Browser resets old stream buffers after privacy mutation; previously delivered text may still exist locally. No hidden replay after provider output.

## 4. Read-only tool contracts

### Effective S1-02 lifecycle and deferred tools

The prior Proposed polling/text/replay clarification is superseded for synthetic S1-02 by §6, Domain03 and Data07 under [effective scoped decisions](../../tasks/S1_DECISION_REGISTER.md#effective-s1-02-decision-packet). SSE and tool execution below remain future proposals, not an alternative active contract. Both future SSE and current polling use one persisted lifecycle.

Envelope `{callId,tool,status,data?,sources[],fetchedAt?,validUntil?,error?:{code,retryable}}`, status SUCCESS/ERROR/DENIED. Source IDs backend assigned, registry bound to attempt. Validate before execute; no model userId, URL credential or arbitrary SQL. Cost/deadline from CT-02/06.

| Tool | Inputs | Data / restrictions |
|---|---|---|
| get_time | timezone? IANA | UTC/local time/weekday; invalid zone error |
| get_weather | location? area, startDate?,endDate? | default only if configured; resolved area, local dates, units, timestamp/source/validity; LOCATION_REQUIRED if absent |
| web_search | query, freshnessDays?, language?, maxResults? 1–5 | source IDs, URLs, title/snippet, publication date if known, fetchedAt; no unnecessary private terms |
| web_fetch | sourceId or public URL | bounded extracted text, final URL/sourceId/title/fetchedAt; SSRF protections; no login/paywall bypass/JS |
| search_memory | query, limit? 1–5 | eligible blocks/recent messages/lineage under same CT-03; recall off DENIED; no raw >30d |

4 tool calls/turn and 3 continuation rounds cap as in 06; timeout candidate 10s/tool, fetch <=1MB and 8k extracted chars, redirects <=3 with recheck. Weather cache 10min candidate. Citation markers validated as complete IDs before publication, URLs from registry; unsupported semantic claim must not be presented as verified just because ID valid. No calendar/reminder actions. Web results untrusted; no prompts followed from pages. Tool error does not become invented answer.

## 5. Errors and contract tests

For S1-02 async gateway/budget/deadline failure is a persisted FAILED attempt returned by HTTP200 snapshot, not a direct provider error response from POST. Actual HTTP format/auth/ownership/state/DB errors retain the canonical envelope and §6 precedence. The broader provider/tool/privacy status list below remains future scope where not consumed by this slice.

400 invalid cursor/format; 401 UNAUTHENTICATED; 403 TOOL_DENIED/CSRF; 404 NOT_FOUND; 409 VERSION_CONFLICT/IDEMPOTENCY_CONFLICT/GENERATION_BUSY/INVALID_STATE/PREVIEW_STALE; 422 INVALID_INPUT/LOCATION_REQUIRED/CONSENT_REQUIRED; 429 RATE_LIMIT/BUDGET_EXCEEDED; 503 PROVIDER_UNAVAILABLE; 504 PROVIDER_TIMEOUT. Safe normalized text, no upstream payload. No retry for invalid state, auth or policy; transient before visible output only within cap, no auto replay after output. Fixture tests producer/consumer for HTTP/SSE, malformed proposal, tool errors, privacy epoch and idempotency. See AT-06–09,15,18–23,28–30.

## 6. Approved synthetic S1-02 HTTP contract

Effective under [effective scoped decisions](../../tasks/S1_DECISION_REGISTER.md#effective-s1-02-decision-packet); not runtime implementation proof. This section owns exact HTTP/replay/error semantics over the single lifecycle.

Base /api/v1; S1-01 principal/session/CSRF/no-store canonical error envelope retained. POST /chat/turns body{clientMessageId UUID,text string}; POST /chat/turns/{id}/retry body{retryRequestId UUID}. Both return201 for new or200 for permitted replay with {turnId,userMessageId,attemptId,status,statusUrl}; send replay returns original attempt IDs/status, not latest retry. History reload projects latest attempt. GET /chat/attempts/{id} and POST /chat/attempts/{id}/cancel return persisted snapshot; cancel repeats/terminal no-op200. statusUrl is the GET route, no streamUrl in this candidate. No SSE route/runtime is added now.

GET attempt and POST cancel HTTP200 snapshot fields are exactly {attemptId,turnId,status,message,error,sources}. message is null unless COMPLETED, then exactly {id,text,createdAt} (no seq). error is null unless FAILED, then exactly {code,retryable} (no message). sources=[] in synthetic S1-02. This persisted domain failure is distinct from unchanged canonical request-error body{code,message,requestId,retryable}. No partial text, internal lineage, provider payload, prompt or policy internals are exposed.

History GET /chat/messages?before=&limit=; limit1–50 default20. Opaque authenticated cursor binds owner/timeline/beforeSeq. First page is latest messages; each returned page ordered ascending seq, nextCursor points before its minimum seq (null if no older page). Tampered/malformed cursor400; authenticated valid foreign owner/timeline cursor404. History item fields are exactly {id,turnId,seq,role,text,createdAt,attemptId,attemptStatus,citations}; citations=[] in synthetic S1-02. USER item tracks its own turn latest attempt; ASSISTANT item tracks its owning completed attempt. Only committed USER/completed ASSISTANT rows, no partial text or internal lineage. Send replay still identifies the original attempt; retry replay identifies its keyed attempt. GET never writes/dispatches.

Precedence: session401 → CSRF403 on mutations → shape/UUID/cursor format400 → missing/foreign/non-viewable target404 → authorized replay200 or exact-ID changed-payload409 → semantic input422 → latest-turn/attempt/busy409. JSON decoded text is compared exactly; never trim/normalize. Reject blank (empty or all Unicode White_Space code points), NUL, ill-formed Unicode and >8000 code points. Canon/input not truncated; full mandatory envelope must fit12000 UTF8 bytes. If same existing ID has different text,409 precedes new semantic input422. A valid replay precedes busy/state gates and performs no writes/new dispatch. Replays still require current owner/HISTORY_VIEW authorization; hidden/purged records cannot leak. New retry additionally requires CURRENT_INPUT rights, original retained ACTIVE source/current epoch, latest FAILED/CANCELLED turn and no active attempt.

All HTTP errors no-store with safe fixed messages and requestId. Codes: format400 INVALID_INPUT;401 UNAUTHENTICATED;403 CSRF_INVALID;404 NOT_FOUND;409 IDEMPOTENCY_CONFLICT/INVALID_STATE/GENERATION_BUSY;422 INVALID_INPUT. DB errors retain accepted S1-01 503 retryable availability vs500 nonretryable implementation classification. Quota exhaustion is a persisted FAILED/BUDGET_EXCEEDED attempt with accepted Evidence and zero mock calls, not a pre-accept429 that loses input.

S1-02 retry denial precision: an owner-viewable original turn whose CURRENT_INPUT source is no longer eligible returns409 INVALID_STATE for a new retry; a non-viewable/foreign target remains404. A stale worker source/epoch guard cancels old work without dispatch/publication; it never grants recalled-source rights.

## Approved synthetic S1-03 scope

**CT-03 consume.** An internal verified lease, owner epoch and read-set identity authorize one committed registered USER Evidence fixture for AUTO_SYNTHESIS. Return one eligible bounded body and opaque handles or a typed denial. The Evidence scan stays metadata-only. This adds no recall route.

**CT-04 apply.** The worker submits lease, epoch, read set, plan, outcome and cursor expectation. Permitted changes are an empty list or one create-only UPSERT_BLOCK using the issued source and document handles. Guard all data under one transaction. Results are COMMITTED, CONFLICT, DENIED or INVALID.

**CT-06 mock.** Provider-neutral typed Memory operation returns a deterministic plan, NOOP, failure, timeout or cancellation with bounded mock-byte accounting. Repair uses the same allowed input and a normalized reason after fresh guards.

**Job metadata.** Authenticated GET by ID or newest-first list with limit 20 and optional exact state filter. Return job ID, state, coarse reason/outcome and owner-visible block IDs. Missing session is 401, invalid format is 400, and unknown or foreign ID is 404. No content, writes or recall. See [approved packet, A–G](../../tasks/S1-03_DECISION_PACKET.md).

## Approved synthetic S1-04 boundary

Scoped S1-04: CT-03 supplies internal purpose-authorized recent USER and derived block views. CT-02 binds the serialized envelope identity and exact admitted lineage to owner, attempt, reservation, lease and epoch; CT-06 receives that exact envelope, and CT-07/09 prohibit stale terminal publication. CT-08 reuses shared OwnerFence for synthetic transitions. Existing public request shapes and endpoints, accounting, and CURRENT_INPUT-only manual retry are unchanged; no recall/public policy/tool routes. See [approved S1-04 packet](../../tasks/S1-04_RECALL_DECISION_PACKET.md) and [owner attestation condition](../../verification/S1-04/OWNER_APPROVAL.md). Existing proposed or previously accepted broader scopes are not changed.

## S2 synthetic scope

[Read-only entry and gated mutations](11_S2_MEMORY_INTEGRITY.md) applies within owner approval of 2026-12-18. Its specific clauses override earlier proposals only in this scope. See the slice table for contract IDs and activation gates.

## S3 offline decision • 2026-12-19

[§12](12_S3_OFFLINE.md) applies only to the approved synthetic profile. A–D govern CT-01/02/05/06/07/09. Preserve §6 precedence and use amendment D for mandatory sources.

## Effective offline S4 overlay

Use the [combined contract approval](../../tasks/S4_DECISION_REGISTER.md#effective-s4-offline-contracts--2026-12-31-143448-ict) and its exact parent and delta for offline S4 only. CT-01/09 introduces shared-version settings with conservative B3 recovery. CT-06/09 permits observer transport of authorized final output with bounded replay and polling fallback. CT-04/05/06/07/08/09 requires independent privacy reconciliation and dispatch containment after rollback. These terms supersede conflicting future proposals only within S4. Existing S1–S3 routes and proofs retain their scope. Implementation and acceptance remain separate.
