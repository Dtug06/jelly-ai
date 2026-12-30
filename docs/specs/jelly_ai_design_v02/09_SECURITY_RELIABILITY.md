# 09 — Security & Reliability

[P] One owner reduces tenancy complexity, not obligations. Threat model covers client, backend, DB, hosted model, third-party tool and recovery. BR-02,09,12,18–26; CT-01,04–09.

## 1. Required controls before real data

| Threat | Control | Test |
|---|---|---|
| IDOR/unauth | principal-scoped HTTP/SSE and FK/queries; synthetic second owner tests | AT-06 |
| Session theft | HTTPS, secure cookies, CSRF, password hashing or audited identity, throttle and logout | AT-06,22 |
| Provider secrets | server env/secrets only; no raw error/body logs; scan bundle/repo | AT-22 |
| Prompt injection | data vs instructions, model cannot write DB or elevate privileges; server allowlist | AT-21 |
| SSRF | public HTTP(S) only, approved ports, DNS resolution and actual connection IP pinned/validated, block private/link-local/loopback/metadata IPv4/IPv6, redirects revalidate, bounded bytes/time, no cookies/JS | AT-21 |
| Exfiltration | minimize search query; block private identifiers/secret patterns; no arbitrary request headers; data processors reviewed | AT-19,22 |
| Sensitive memory | scoped explicit consent; classify conservatively; no secret durable memory, no claim perfect detection | AT-12 |
| Forget resurrection | shared eligibility, root lineage, epoch + fence, cursor and restore manifest | AT-15,26 |
| Resource abuse | bounded per-turn/job/cost/day, independent pools, finite retries | AT-20,23,29 |
| False identity/dependency | canon and behavioral rubric; no fabricated actions or exclusive relationship | AT-01–03 |

Hosted model processing permission distinct from durable memory consent. Review provider retention/training/data jurisdiction and weather/search privacy before personal use. Even `store:false` is not proof of provider zero retention. If unresolved, synthetic fixtures only. No guarantee deleting locally revokes already transmitted provider data. Logs technical metadata only; do not record raw prompt, memory, query, coordinates, or content. DB itself intentionally stores private history per retention; restrict access, encryption/backup controls, no telemetry exports by default.

## 2. Failure and recovery model

| Failure | Result |
|---|---|
| DB before accept | no accepted turn/evidence, safe error |
| Provider failure before visible output | at most one transient retry within same deadline/epoch and budget, only when safe; otherwise failed |
| Error after visible output | failed, optional partial labeled, no model recall; explicit retry latest turn |
| SSE disconnect | generation independent; reconnect/snapshot; no duplicate turn |
| Process crash | queued work may claim; expired RUNNING attempt fails; no hidden generation replay; memory job lease retry |
| Memory job conflict/failure | reject entire plan, fresh snapshot retry; terminal gap explicit; chat stays usable |
| Privacy mutation mid-generation/job | owner fence + epoch, stop old dispatch and publication, cancel attempt, reject stale commit, clear replay; bytes already handed to transport not retractable |
| DB final commit failure | no done; reconcile authoritative state; if completed DB wins, otherwise fail safely |
| Tool unavailable | typed error; explain limitation or allowed alternate within cap |
| Physical purge interrupted | effective suppression persists; retry purge job; show pending/failed; never claim physical completion |

Proposed knobs (measure before tune): 120s attempt deadline, 10s/tool, 30s generation lease heartbeat 10s, memory lease 90s heartbeat 20s, memory retry 30s/2m/10m max 4 incl initial; one active chat and one memory job owner, separate bounded executor; monotonic elapsed clock. Budget/cost from 06; conservative reservation before provider call; durable daily counter after restart. No external call inside DB tx. On privacy change, single-instance OwnerFence is serialization point for server dispatch initiation, delta enqueue and terminal commit. Client cleanup and upstream cancellation best effort, no guarantee of retracting bytes. Do not deploy two app processes until distributed fence redesigned.

## 3. Retention, backups, deletion

Owner chooses retention [P] original history visible until delete; recall/synthesis cutoff 30d not deletion. No hidden full revision store. Forget scope suppresses selected roots and derivatives; physical deletion only requested scope plus affected derived payload where appropriate; preview explains impact. Suppressed IDs/status minimal, no forgotten text in tombstone. Purge removes selected raw payload, affected derived text, tool snippets/citations where applicable, cache and stale buffers, and confirms actual DB state. Consent revoke or remove may invalidate payloads without claiming physical erase. PostgreSQL MVCC/backup storage means logical row erasure is not immediate disk overwriting. Backup encrypted, proposed 7d retention; deletion manifest of opaque IDs/scope and monotonic sequence retained independently from restore snapshots. For privacy-affecting operations, persist receipt as MANIFEST_PENDING with the DB transaction; the app startup and every dispatch gate must refuse serving the owner while such a pending operation is unresolved. Record manifest before confirming privacy receipt, using durable idempotent reconciliation: if DB commit succeeded but manifest write failed, do not acknowledge, block serving affected owner until manifest reconciled; if manifest ahead of restored DB, apply conservatively. Mark receipt EFFECTIVE only after manifest is durably acknowledged; retry the same request ID to reconcile pending state. The manifest must capture enough opaque scope/IDs to invalidate old backups, including removed blocks, revoked grants and synthesis exclusions, not only hard deletes. Restore offline, reapply all suppression/delete entries and verify latest manifest watermark before exposing service; fail closed if cannot establish latest state. Manifest must not carry forgotten plaintext. External copies/provider backups out of local control. Actual backup storage, manifest durability and purge schedule are verify gates; no claim implemented.

## 4. Metrics and operation

**Boundary clarification under review (D15/D14, Proposed).** The pending-manifest candidate above blocks serving owner content. Proposed exception for review: allow only an authenticated owner to read minimal receipt status, and authorize reconciliation separately. Fail closed for content, model/tool dispatch, publication and replay while durability is uncertain. Keep restore fail-closed unless the current watermark is verified. No EFFECTIVE receipt before durable acknowledgment. For external tools, the backend must decide disclosure at the dispatch boundary, check eligibility and budget again for subsequent calls, and exclude private memory and identifiers by default. Any exception requires explicit owner authorization with recorded provenance and scope. Model output cannot grant permission. This proposal does not change existing security/privacy guarantees. See CT-05/08/09 and AT-15/19/21/26/30.

Metadata: request/attempt/job IDs, version/epoch, latency, counts, normalized codes, token usage, estimated cost. Metrics chat errors/first token/total time, retrieval time, recall and grounding, job lag/gaps, tool failure, invalidation/purge status, budget. Evaluation fixtures synthetic or explicitly authorized. Do not optimize for session time or dependence. Private TLS deployment, DB not public, health endpoint safe, no permissive CORS/debug, one active process, backup/restore drill, staged rollback with schema compatibility. Target history/retrieval p95 under 500ms local representative dataset [P], first token measure provider baseline; no SLA before benchmark.

## 5. Release blockers

No unauthorized access, leaked keys, unconsented known sensitive durable data, suppressed source use in supported paths, unauthorized tool calls, SSRF, fake success, unverified restore privacy state or unresolved provider data policy. All P0 tests pass with evidence; any failure NO-GO for real private data. Semantic grounding and classification remain probabilistic; report measured error rather than absolute guarantee.

## Approved synthetic S1-02 controls

[effective scoped decisions](../../tasks/S1_DECISION_REGISTER.md#effective-s1-02-decision-packet). S1-02 makes zero automatic gateway retries (within the broad candidate maximum of one safe retry); one model call/attempt, zero executed tools, deterministic offline adapter only. Current-input and manual-retry permission is purpose-scoped per Domain03, never recall permission; D15 privacy mutation APIs remain unapproved/out of scope.

Auth-before-CSRF-before-format/owner/replay/input/state precedence in API08 applies to every new protected send/retry/cancel route. Current S1-01 pre-CSRF handling covers logout only, so implementation must first reproduce that gap at HTTP boundary and extend only the approved protected routes. Source/epoch/deadline/lease checks and durable quota mechanisms follow Data07; fake-clock/fixture mutations test guards, not full privacy deletion/restore guarantees. No real data/provider, source text/prompt/token logs, tools or provider cost claims. EOF/partial/tool proposal cannot become committed assistant. Actual PostgreSQL races/restart and real browser entry are required after implementation.

## Approved synthetic S1-03 scope

Require the trusted synthetic allowlist before dispatch. Use one shared OwnerFence and a separately enforced live lease, persisted absolute and monotonic deadline, epoch and read set. Retry and quota waits preserve accounting and deadlines across restart. Expose coarse reason codes only. Synthetic S1-03 does not expose settings or privacy mutations. See [approved packet, A/C/D/E/G](../../tasks/S1-03_DECISION_PACKET.md).

## Approved synthetic S1-04 boundary

S1-04 rechecks the complete frozen set, purpose-specific durable grant, revision, root membership, epoch, lease, deadline and raw cutoff immediately before fenced handoff and again at atomic publication. Missing or extra lineage or envelope mismatch fails closed. Revoke one purpose durably without granting another; no unversioned reload, raw-expired read, stale commit, ambiguous redispatch or quota refund without certified non-handoff. No wait in a DB transaction or under the owner fence. See [approved S1-04 packet](../../tasks/S1-04_RECALL_DECISION_PACKET.md) and [owner attestation condition](../../verification/S1-04/OWNER_APPROVAL.md). Existing proposed or previously accepted broader scopes are not changed.

## S2 synthetic scope

[Durable intent before restriction and restore](11_S2_MEMORY_INTEGRITY.md) applies within owner approval of 2026-12-18. Its specific clauses override earlier proposals only in this scope. See the slice table for contract IDs and activation gates.

## S3 offline decision • 2026-12-19

[§12](12_S3_OFFLINE.md) applies only to the approved synthetic profile. C and D require offline projection, fail-closed transport policy and untrusted content handling.
