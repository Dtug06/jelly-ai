# 04 — System Architecture

[P] Một deploy backend, một PostgreSQL, một web client; một backend process active (threads riêng cho chat và memory), không HA/distributed locks ở Alpha. Stack Java/Spring + React/TS + PostgreSQL/Flyway candidate, không chốt version hay reuse trước audit. Không thêm Kafka, Redis, vector store, MCP hoặc multi-agent framework nếu chưa có nhu cầu.

```mermaid
flowchart TB
 U[Private Web] --> A[Application API]
 A --> O[Companion Orchestrator]
 A --> P[Account and Policy]
 A --> M[Memory Application]
 O --> C[Conversation]
 O --> X[Context Builder]
 X --> I[Identity Canon]
 X --> C
 X --> M
 X --> P
 O --> G[Shared Model Gateway]
 O --> T[Read-only Tool Gateway]
 T --> M
 T --> E[Clock / Weather / Web]
 W[Memory Worker] --> M
 W --> C
 W --> G
 M --> P
 C --> P
 C --> D[(PostgreSQL)]
 M --> D
 P --> D
 G --> L[Hosted LLM]
```

Mỗi domain có public service/port; repository private. Diagram là dependency calls, không phải deploy units. Account/Policy không gọi ngược Companion: application use case điều phối privacy mutation qua các domain và publication fence. Memory Worker đọc Conversation qua port; Conversation chỉ ghi user source/message trong TX (evidence port cùng transaction, không gọi Memory Agent). Không cần event bus; durable scan của Memory phát hiện nguồn committed theo owner cursor. Tool Gateway gọi Memory read port, không thực thi write qua model. Model Gateway dùng chung nhưng conversation/synthesis có instructions, budget và tool permissions khác nhau.

## 1. Foreground flow

Approved S1-02 ownership is in [Domain Model](03_DOMAIN_MODEL.md). The following broad SSE/tool flow remains future design context, not this slice; the effective S1-02 path is specified below.

```mermaid
sequenceDiagram
 participant U as Web
 participant A as Chat API
 participant D as DB
 participant W as Generation worker
 participant X as Context
 participant G as Model
 participant T as Tools
 U->>A: POST turn(clientMessageId,text)
 A->>D: TX turn + user message/evidence + QUEUED attempt
 A-->>U: attemptId, streamUrl
 U->>A: GET SSE subscribe
 W->>D: claim lease, snapshot epoch
 W->>X: authorized context
 X-->>W: data + lineage + budget
 W->>G: model call under dispatch fence
 loop bounded tool loop
 G-->>W: parsed tool call
 W->>T: authorize, execute, record lineage
 T-->>W: typed result
 W->>G: result + refreshed time
 end
 G-->>W: text delta / finish
 W-->>U: validated deltas under publication fence
 W->>D: TX final assistant + lineage + citations + terminal
 W-->>U: done only after commit
```

POST creates generation independent of SSE. Worker claims queued attempts; GET subscribe only. No DB transaction during model/network IO. No replay on unknown provider outcome; explicit retry latest failed/cancelled turn. User evidence is durable at acceptance, even if generation fails. Use server sequence; no duplicate user input in context. Assistant output stores transitive source lineage conservatively (all admitted sources, not only model-claimed citations); recent recall validates roots. Unknown imported assistant lineage: view only until validated, never auto-recall.

## 2. Background flow

Worker scans owner user-source sequence after cursor, at bounded cadence and catch-up. Gets contiguous source range (including terminal skip reasons), checks eligibility, current block versions and epoch, uses model outside transaction. Proposes atomic changes across documents/blocks; backend validates read-set and output. Commit mutations + source processing outcomes + cursor + job terminal in one transaction, or none. Separate explicit requests do not advance auto cursor. Expired source pending → visible gap, not silently resurrect raw data. Details 05. No continuous inference.

## 3. Privacy mutation and publication coordination

One owner-scoped short critical section (`OwnerFence`) for privacy mutations, model/tool dispatch initiation, output publication and final commit. Under fence recheck policy epoch and eligibility before handing payload to transport/enqueuing delta. Do not hold lock while awaiting network or LLM. Durable DB epoch checked in writes under transaction; in-memory fence only correct with one active process, non-overlapping deployment; deployment gate verifies. On mutation: stop new old-epoch dispatch/publication, commit scope suppression + epoch + block invalidation, mark active generation cancelled and invalidate replay buffer, then record durable independent deletion manifest where applicable (09) before returning receipt; cancel upstream best effort. If commit fails or manifest durability uncertain, do not report effective; cancel if uncertain, reload authoritative state and block serving owner until reconciliation. Queued generations with old epoch cancel too; new attempt uses new epoch. Already handed to transport bytes, dispatched provider requests and user copies cannot be recalled. SSE client drops old attempt buffers on privacy response; server never replays invalidated content. No promise of network atomicity. See 09.

## 4. Trade-offs and verify

Single DB transactions simplify consistency, single process fence simplifies output ordering; one owner needs neither microservices nor HA. PostgreSQL scan/FTS candidate; actual measured Vietnamese retrieval determines upgrade. Verify repo HEAD, working tree, build/test, old data/consent, auth and chat provider; choose reuse/adapt/rebuild by evidence. Verify model supports streaming, bounded JSON, tool calls/results, limits and costs; tool fallback bounded structured planning only if tested. Verify weather/search terms, availability and page fetch security. Do not silently migrate legacy mental health data to companion memory.

Dependency clarification: Account/Policy may read eligibility metadata through domain ports but must not orchestrate generation. Application use cases own cross-domain transaction boundaries. Evidence append and turn acceptance share one DB transaction; no external service/event broker. Tool Gateway read-memory port and automatic scan are different purposes of the same policy, not alternative paths around it.

## Approved S1-02 execution path

Existing single-process scaffold; independent logical Evidence append capability with colocated persistence and application transaction coordination. No new service, broker, Memory runtime or tool execution.

~~~mermaid
sequenceDiagram
 participant U as Authenticated Web
 participant A as Application/Conversation
 participant E as Evidence capability
 participant D as PostgreSQL
 participant W as Worker/Context/Policy
 participant G as Offline typed Gateway
 U->>A: POST turn(clientMessageId,text,CSRF)
 A->>D: ordered locks and replay/input/busy guards
 A->>E: append CHAT_USER_MESSAGE within same TX
 E->>D: source ref and owner source_seq
 A->>D: turn/user/QUEUED attempt; COMMIT
 A-->>U: IDs and statusUrl
 W->>D: claim TX; COMMIT
 W->>D: admission lineage and reservation TX; COMMIT
 W->>G: one call outside DB TX, zero tools
 G-->>W: typed complete/failure/EOF/timeout/cancel
 W->>D: guarded finish output+lineage+selected+terminal+quota
 U->>A: GET persisted snapshot/history
 A-->>U: committed result only
~~~

OwnerFence covers short policy/admission/dispatch-initiation/cancel/finish boundaries for one process, never gateway wait. DB transaction never spans gateway I/O. Future SSE only observes this persisted lifecycle; no POST generation waiting and no GET dispatch. Numerical deadlines and reservation details: [Data Architecture](07_DATA_ARCHITECTURE.md#approved-s1-02-additive-migration-outline).

## Approved synthetic S1-03 scope

Synthetic S1-03 specifies one shared reentrant OwnerFence for Conversation, Memory and isolated fixture policy transitions. Extract the existing Conversation lock map under implementation authority and preserve its handoff/cancel semantics. Memory claim and apply use separate transactions. The shared fence covers handoff initiation and publication. SQL and the owner fence end before awaiting mock results. See [approved packet, C/D](../../tasks/S1-03_DECISION_PACKET.md).

## S2 synthetic scope

[OwnerFence and module boundaries](11_S2_MEMORY_INTEGRITY.md) applies within owner approval of 2026-12-18. Its specific clauses override earlier proposals only in this scope. See the slice table for contract IDs and activation gates.

## S3 offline decision • 2026-12-19

[§12](12_S3_OFFLINE.md) applies only to the approved synthetic profile. A and C govern orchestration and isolated doubles.
