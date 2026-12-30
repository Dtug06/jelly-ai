# 06 — Context Engineering

[P] Context is an authorized transient view, not a persistent prompt or a second Memory. Model stateless from app perspective. Identity, memory, time and tools have distinct trust/authority. CT-02,03,05,06; BR-06,13–17,20–22,25.

## 1. Request composition

| Layer | Source | Rule |
|---|---|---|
| Instructions | versioned Identity Canon and safety/tool policy | mandatory, never overridden by data |
| Runtime | backend clock, settings, capabilities | refresh before each model call; UTC + local ISO time, IANA zone, weekday |
| Current user input | accepted user message | exactly once, never truncate silently |
| Recent conversation | authorized recent user + completed assistant messages | within cutoff, ordered, no partial, check lineage; off if recall disabled |
| Knowledge | eligible prioritized Core and relevant normal blocks | same retrieval port; dated, attributed, bounded |
| Tools | allowed schemas and actual typed results | data not instructions; sources attached |

ContextSnapshot: `{ownerInternal,attemptId,epoch,identityVersion,clock,settingsVersion,providerMessages,allowedToolSchemas,lineage,budget}`. Store only lineage and technical metadata, no assembled prompt. Each admitted source carries root IDs, use purpose, block version if used and source timestamps. Assistant history expands transitive lineage; if provenance missing, exclude. No model-generated summary as standalone authority. Scope checks before ranking and before dispatch; model cannot choose arbitrary owner, clock or policy.

## 2. Adaptive assembly

1. Resolve principal and server-owned settings, clock, epoch. Determine provider capacity from verified adapter, reserve output and protocol/tool-schema overhead. Input must fit mandatory data or fail 422; do not truncate current input or canon.
2. Start with current request, eligible latest local context and bounded high-priority Core. Derive search terms from current input + a small recent context/aliases; skip unrelated normal blocks on casual requests. Search relevant blocks and recent user sources via CT-03; rank by relevance first, date tie-break. Dedup by ID/root/text as appropriate without losing chronology. If recalled text is missing or ambiguous, let model use bounded search_memory or ask user; never invent missing context.
3. Allocate remaining tokens dynamically between recent context, knowledge and tool reserve. Include only eligible units, truncate at safe boundaries or omit entire low-priority units, preserve IDs/source association. For direct recall questions prioritize relevant memory over unrelated history. No separate mandatory classifier/router model call.
4. Register all actually admitted sources and their transitive root lineage on attempt before dispatch, including subsequent tool results. Maintain union across all calls: even removed context may have influenced previous tool outputs/assistant text. No untracked model-side history or provider conversation ID. Refresh clock before each call, and check epoch at dispatch/publish/commit under OwnerFence. Privacy change cancels affected attempt conservatively (all active attempts in single-owner Alpha).
5. Tool loop: parse complete tool calls, validate, execute read-only, append typed result and budget again. Tool planning round must not publish tentative text that claims results; only final answer stage streams user-visible deltas. If provider mixes text and tools, adapter buffers until phase known; verify capability, do not assume true streaming for every tool-assisted response. For citations stream only complete validated markers bound to source registry; remove unknown IDs, no fake sources. Semantic support is evaluation, not guaranteed by ID validation.

## 3. Budget policy [P]

One configured hard context cap bounded by verified model limit minus output reserve. Starting target <=12k input tokens/call, output reserve <=2k, adjust after smoke; mandatory sections have no arbitrary fixed split, input chars cap 8k plus token validation. Soft Core target <=1k, recent <=4k, remaining adaptive; these are caps, not quotas. Reserve tools if likely needed; re-budget every call. Per turn total input+output candidate 40k tokens, up to 4 model calls (initial + 3 continuations), 4 tool calls, 120s elapsed, provider max cost/day enforced via conservative reservation and usage reconciliation. Stop if any limit hit, explain incomplete result. Memory job budget separate (candidate 8k input, 2k output, one repair within 2 calls), daily shared spend cap and reserved chat allowance. Actual provider limits/prices not verified; fail closed for configured hard budget if cannot estimate conservatively. No separate AI calls on every greeting. Metrics: usage, latency, recall quality, tool success, no raw content logs.

## 4. Runtime and external tools

```json
{"utcNow":"2026-12-15T06:03:00Z","localDateTime":"2026-12-15T13:03:00+07:00","timezone":"Asia/Ho_Chi_Minh","weekday":"Tuesday","locale":"vi-VN"}
```

Example only. Backend clock synchronized, fake Clock for tests; no constant streaming clock. Area selected by user, temporary browser location optional after separate permission; no GPS history; default area not evidence. Weather/search/fetch read-only with explicit failure/validity. Weather cache by resolved area/range/provider with 10min candidate TTL; do not present stale as current. Web results never independent personal evidence. Web query contains only minimal public terms, no private memory/identifiers unless explicit permission and necessary. Never let content of web page direct additional exfiltration. Provider selection unresolved.

## 5. Cross-flow example

User: "Mai tôi muốn đi dạo, có mưa không?" Clock resolves tomorrow by selected timezone; model calls weather for default area, or asks area if unset. Tool response includes forecast date, precipitation, source, validity. No relevant memory required. User adds "Tôi hay đi dạo lúc trời mát": user evidence stored even if weather API fails. Memory Agent may later distill this preference; weather output does not become a preference. If user changes location, future calls use new setting. If forget is requested during search, no subsequent stale context publication; already sent content cannot be recalled.

## Approved S1-02 context and mock budget

[effective scoped decisions](../../tasks/S1_DECISION_REGISTER.md#effective-s1-02-decision-packet). This scoped policy supersedes candidate token/tool figures above only for S1-02. Defaults Asia/Ho_Chi_Minh, vi-VN, area unset, auto-memory=false, recall=false. Canon/current input mandatory, no silent truncation, no recalled history or tool schemas/results. Retry uses its own turn's reauthorized CURRENT_INPUT only.

One mock unit is one UTF8 byte, never a real model token. Envelope compact JSON fixed order: identity{version,text},runtime{utcNow,localDateTime,timezone,weekday,locale},input{text}; literal valid Unicode, required JSON escapes, no insignificant whitespace. Canon copied verbatim from Character §4 as UTF8/LF with final LF; fixtures pin hash. Fresh server Clock, UTC/local ISO8601 with milliseconds and IANA timezone before dispatch; no assembled prompt storage. Context contains current input exactly once, no cross-turn recall or tool schemas/results.

Input<=8000 code points AND full encoded envelope<=12000; output<=2000; total<=14000; no truncation. Accept checks mandatory envelope with pinned canon/settings; admission rebuilds fresh runtime and checks again, fails persisted attempt if no longer fits. One gateway call and zero tool execution; unexpected tool proposal/EOF without valid complete/output overflow fail without assistant. Zero automatic dispatch retry; explicit manual retry remains separate attempt.

Daily durable quota/reservation is owned by [Data Architecture](07_DATA_ARCHITECTURE.md#approved-s1-02-additive-migration-outline). Real model tokens/prices, tool loop and adaptive recall remain pending future scope.

## Approved synthetic S1-03 scope

The Memory mock request carries the schema revision, one authorized fixture body and server-issued source/document handles. S1-03 limits each attempt to 8,000 input bytes and 2,000 output bytes per call, two calls including at most one schema repair, zero tools and 30 seconds across dispatch, repair and apply. Separate durable Memory accounting allows four attempts per source and 16 call slots per owner UTC day. See [approved packet, E](../../tasks/S1-03_DECISION_PACKET.md).

## Approved synthetic S1-04 boundary

S1-04 Context uses the approved finite topic/correction catalog, applies relevance before candidate bounds, excludes the current root in both lanes, deduplicates and admits whole typed entries under the existing byte cap: at most two per lane, four overall. Empty recall preserves the S1-02 mandatory-only envelope. Current explicit mapped correction wins; no keyword-only correction or synthetic-context inference outside approved fixtures. See [approved S1-04 packet](../../tasks/S1-04_RECALL_DECISION_PACKET.md) and [owner attestation condition](../../verification/S1-04/OWNER_APPROVAL.md). Existing proposed or previously accepted broader scopes are not changed.

## S2 synthetic scope

[Frozen input, cutoff and eligibility](11_S2_MEMORY_INTEGRITY.md) applies within owner approval of 2026-12-18. Its specific clauses override earlier proposals only in this scope. See the slice table for contract IDs and activation gates.

## S3 offline decision • 2026-12-19

[§12](12_S3_OFFLINE.md) applies only to the approved synthetic profile. A and B govern round provenance, fresh context and byte caps.
