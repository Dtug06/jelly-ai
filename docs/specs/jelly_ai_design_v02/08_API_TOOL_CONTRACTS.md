# 08 — API & Tool Contracts

[P] Candidate v1, no endpoints implemented by this spec. Contract semantics canonical; OpenAPI and fixtures generated during implementation preparation. Owner inferred from authenticated session, never from model/client body.

## 1. Internal contracts

| ID | Producer → consumer | Input/output/invariant |
|---|---|---|
| CT-01 | Account/Policy → all | `requireOwner(session)`, `snapshot(owner)`, `canUse(owner,ref,purpose,snapshot)` → principal/settings/epoch or deny; purposes per 03 |
| CT-02 | Context → Orchestrator | `build(owner,turn,epoch,budget)` → authorized snapshot, lineage, tool schemas, current time; `admit` registers all sources before each dispatch |
| CT-03 | Memory/Conversation → Context, Tools, Worker | `recall(owner,query,purpose,now,budget)` → bounded eligible blocks/messages with root refs/use purpose/version; worker read port only eligible user evidence; no unauthorized fallback |
| CT-04 | Memory worker → store | `applyPlan(lease,epoch,readSet,changes,outcomes,cursor?)` → COMMITTED/CONFLICT/DENIED/INVALID; atomic all-or-none, cursor only auto job |
| CT-05 | Orchestrator → Tool Gateway | `execute(principal,attempt,epoch,callId,name,args,budget)` → typed result; read-only, validated, lineage registered before next dispatch |
| CT-06 | Orchestrator/Worker → Model Gateway | `generate(request,deadline,cancel)` → normalized TextDelta/ToolCall/Finish/Failure; model adapter has no domain mutation; memory calls tools disabled |
| CT-07 | Conversation → durable processing | `acceptTurn` commits turn + message + evidence + queued attempt; auto scanner reads source_seq; `finishAttempt` commits output + lineage before done; no TurnCompleted dependency |
| CT-08 | Owner policy use case → affected domains | `preview(scope)` → exact affected IDs/versions/epoch; `apply(preview,requestId)` → effective receipt + purge state; OwnerFence invalidates stale jobs/attempts; explicit remember/consent controls |
| CT-09 | Backend → Web | HTTP/SSE below, stable IDs, persisted status, owner-bound errors |

Model events: complete parsed tool call only; adapter reassembles deltas, unique call IDs, normalized finish/errors. Native tool protocol needs spike; fallback planner no write capability. Chat outputs not independent evidence. Tool loop results use CT-03 authorized view, no raw query/model override. All contracts honor BR in 03; traceability in 10.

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
| POST `/chat/turns` | `{clientMessageId,text}`; 201 new or 200 same payload; `{turnId,userMessageId,attemptId,status,streamUrl}`; 409 busy/conflict; 422 invalid |
| GET `/chat/attempts/{id}` | authoritative status, message ID/content if retained, error, sources |
| GET `/chat/attempts/{id}/events` | SSE subscription only; no generation side effect |
| POST `/chat/attempts/{id}/cancel` | terminal no-op; cancel active, 200 snapshot; abort upstream best effort |
| POST `/chat/turns/{id}/retry` | `{retryRequestId}` UUID; latest turn only, latest attempt failed/cancelled, no active; same id returns same attempt even if now terminal; no duplicate user message |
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

RequestId dedup stored in job/attempt or durable operation receipt (see data appendix). Same key different payload → 409. Preview is server-authenticated opaque signed token or short-lived server state, contains IDs/versions/epoch not text; no arbitrary ids from model treated as authorization. For chat remember, model can surface proposed UI card, click is owner action; normal direct Memory UI submit needs no second confirm. No model write tool in Alpha. 8k chars plus verified token cap; no whitespace; text-only. History deletion is distinct from hiding a message. Recall-off hides cross-turn context from model, not owner history view. Conversation completion can persist a source reference for web citation without becoming personal evidence.

## 3. Streaming and lifecycle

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

### Conversation lifecycle and precedence (D16/D17, Proposed)

The HTTP/SSE table above remains the canonical v0.2 candidate. These clarifications await owner review, as tracked in the [S1 decision register](../../tasks/S1_DECISION_REGISTER.md).

Proposed text input clarification for CT-07/09: reject empty or all-whitespace text with 422, allow spaces and newlines within valid text, and preserve the accepted string. Compare the parsed semantic request fields using the exact accepted text. JSON key order and JSON escaping do not change payload identity. A change to the accepted text does. Retain the character and verified token caps. This explicitly proposes a replacement for the ambiguous “no whitespace” wording above and requires approval before implementation.

| Actor and request | Preconditions / precedence | Atomic result and failure |
|---|---|---|
| Owner accepts or retries | Resolve principal and owner first. Look up matching operation ID before checking new-request gates. Check payload identity and current authorization/eligibility before returning existing data. | Identical replay returns the same IDs and authorized snapshot, with no new writes. Mismatched payload returns 409. Hidden data stays hidden. |
| Owner accepts a new turn | Valid input, no active attempt | Atomically commit turn, message, evidence and QUEUED attempt. Failure rolls back all writes. |
| Owner explicitly retries | Existing owner turn is latest unsuccessful, latest attempt failed/cancelled, no active attempt | Atomically create one QUEUED attempt with request ID and original user evidence. Reject invalid state. |
| Worker claims | QUEUED, eligible epoch, valid claim | Guarded transition to RUNNING with lease. Perform network I/O outside the transaction. A lost claim grants no dispatch right. |
| Worker finishes or fails | RUNNING, current lease and eligible epoch | Commit assistant, lineage and COMPLETED together before emitting done. Failure records FAILED without eligible partial text. A stale completion cannot overwrite a terminal outcome. |
| Owner cancels | Owner-scoped active attempt | Guarded transition to CANCELLED. The first durable terminal transition wins against finish. Return the persisted terminal snapshot on a losing or repeated cancel. Cancel upstream best effort. |
| Client polls, subscribes or disconnects | Authorized observation of an existing attempt | Read persisted snapshot or observe permitted events. No new attempt, dispatch or implicit cancellation. Late clients use the persisted terminal outcome or resync. |
| Recovery worker restarts | Committed state and valid policy | Claim eligible QUEUED work. Fail expired RUNNING work without hidden replay. Preserve terminal state. Explicit retry follows the rules above. |

Polling is a proposed delivery option for synthetic Walking Skeleton, while SSE remains the canonical delivery candidate. Both observe the same persisted attempt lifecycle. POST creates work through the same generation path. No GET starts work. Adding SSE later must not change domain transitions or the persistence model.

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

400 invalid cursor/format; 401 UNAUTHENTICATED; 403 TOOL_DENIED/CSRF; 404 NOT_FOUND; 409 VERSION_CONFLICT/IDEMPOTENCY_CONFLICT/GENERATION_BUSY/INVALID_STATE/PREVIEW_STALE; 422 INVALID_INPUT/LOCATION_REQUIRED/CONSENT_REQUIRED; 429 RATE_LIMIT/BUDGET_EXCEEDED; 503 PROVIDER_UNAVAILABLE; 504 PROVIDER_TIMEOUT. Safe normalized text, no upstream payload. No retry for invalid state, auth or policy; transient before visible output only within cap, no auto replay after output. Fixture tests producer/consumer for HTTP/SSE, malformed proposal, tool errors, privacy epoch and idempotency. See AT-06–09,15,18–23,28–30.
