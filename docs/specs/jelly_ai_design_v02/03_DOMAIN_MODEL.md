# 03 — Domain Modeling & Business Rules

**Authority:** canonical invariants và lifecycle. [P] hiện thực cho PR đã xác định.

## 1. Bounded responsibilities

| Domain / capability | Owns | Public interface | Không sở hữu |
|---|---|---|---|
| Account & Policy | account, settings, consent, eligibility, privacy epoch | CT-01,08 | suy luận hành vi |
| Conversation | timeline, turn, user message, attempt, assistant output, citations | CT-07,09 | nội dung memory |
| Memory | document, block, evidence references, job/cursor, manual edits; not source append ownership | CT-03,04,07,08 | đồng hồ, lịch, canon |
| Evidence capability | append user root and owner source sequence | CT-07 append / committed scan boundary | generation or synthesized knowledge |
| Companion application | request orchestration, context assembly, publish/cancel | CT-02,05,06 | bản sao dữ liệu chủ |
| Identity | versioned canon & safety instructions | CT-02 | memory user |
| Runtime/Tools | clock, weather, web, normalized tool results | CT-05 | trạng thái calendar chưa có |

Conversation là nguồn gốc lời user đã nói, không phải xác nhận khách quan. Explicit user text được lưu như một evidence riêng. Memory là hiểu biết có thể sai, không phải fact database. Assistant output có lineage đầu vào, không tự trở thành user evidence. Context là authorized view tại thời điểm gọi, không là bảng chứa prompt. Tools tạo external facts có timestamp, không tự đi vào Memory. Future life domain sở hữu trạng thái nghiệp vụ của nó.

## 2. Business Rules (canonical)

### Effective S1-02 Evidence ownership and eligibility

Approved D11/D18 and M1/M2 scope: [effective scoped decisions](../../tasks/S1_DECISION_REGISTER.md#effective-s1-02-decision-packet). Evidence owns one public append/committed-scan contract independently in the logical domain. Its initial persistence implementation is colocated with Conversation in the existing monolith, not a separate service or required empty module. Account owns settings/policy; Conversation owns timeline/turn/message/attempt; application coordinates one PostgreSQL transaction for chat acceptance. Physical storage and application transaction coordination do not transfer Evidence logical ownership.

CHAT_USER_MESSAGE references the user message without copying text; source_seq allocates per owner and rolls back with turn acceptance. User Evidence survives model/quota failure and never depends on TurnCompleted. Assistant is not root. Later explicit remember/edit are consumers of the same append contract under their future approval, not implemented here; committed scan is available to future S1-03/04 consumers. autoMemory=false captures auto_allowed_at_ingest=false and later enabling is not retroactive. Persistence/lock/transaction realization: [Data Architecture](07_DATA_ARCHITECTURE.md#approved-s1-02-additive-migration-outline).

CURRENT_INPUT processing rights differ from synthesis/recall. Current turn may be processed with auto/recall off. Explicit manual retry reauthorizes only that turn's original source, not RECENT_RECALL/DERIVED_RECALL/EXPLICIT_REMEMBER. Recheck owner, ACTIVE retained source, epoch and purpose eligibility at retry creation/admission/finish; suppressed/purged or hidden input cannot be resurrected. Retry pins new current canon/epoch/deadline, not new user message/Evidence. M1/M2 do not approve D15 full privacy APIs or D09 retention/Memory behavior.

Alternative Conversation-owned append was considered cheaper for chat but would couple future explicit/edit callers to Conversation. Approved independent logical ownership plus colocation keeps one write path without new deployment infrastructure. Other mutation/Memory proposals retain their prior status.

| ID | Invariant | Owner |
|---|---|---|
| BR-01 | Một timeline/owner, ngày là presentation; sequence ổn định | Conversation |
| BR-02 | Owner lấy từ principal/job lease, mọi truy cập scope owner | Account |
| BR-03 | User message bền trước generation; client ID + payload idempotent | Conversation |
| BR-04 | Một active attempt; terminal immutable; retry chỉ latest unsuccessful turn, không thêm user message | Conversation |
| BR-05 | Final output persisted trước done; partial/failed/cancelled assistant không vào recall; user message hợp lệ độc lập kết quả assistant | Conversation |
| BR-06 | Canon versioned; dữ liệu không thành instruction; contextual judgment không tự sửa canon | Identity |
| BR-07 | LLM duy trì block tự do có user evidence; backend kiểm tra policy/version/nguồn, không schema riêng cho habit | Memory |
| BR-08 | Raw recall/auto synthesis chỉ 30×24h; derived hợp lệ có thể sống lâu; history riêng; gap không âm thầm bỏ qua | Memory |
| BR-09 | Sensitive durable memory cần scoped consent; secret không lưu vào Vault; inference phải có qualification; policy không chắc thì chặn | Policy |
| BR-10 | Correction rõ ưu tiên hiện tại, giữ lịch sử hữu ích có nguồn; không ép nhất quán hay tự hồi sinh assertion cũ | Memory |
| BR-11 | Một Vault; Core là priority; mọi block versioned; manual wins qua fence và nguồn/correction rules | Memory |
| BR-12 | Remove, forget sources, delete history có scope riêng; invalidation xuyên lineage trước receipt; không hứa semantic erasure toàn cục | Policy |
| BR-13 | Context adaptive có hard cap; canon/current input/clock không bị truncate; chỉ authorized view | Companion |
| BR-14 | Backend clock, UTC storage, IANA timezone, refresh mỗi call | Runtime |
| BR-15 | Weather cần location, source/time/validity; không bịa khi lỗi | Tools |
| BR-16 | Web/Memory data untrusted; tool read-only bounded; query tối thiểu, nguồn thật | Tools |
| BR-17 | Không claim success khi chưa commit/tool success; Alpha không có scheduler life actions | Companion |
| BR-18 | Secret server-only; logs metadata; provider data policy rõ trước dữ liệu thật | Security |
| BR-19 | Memory failure không block chat; durable cursor, lease, bounded retry, không skip silently | Memory |
| BR-20 | Auto off dừng auto synthesis; recall off chặn Core/recall tools và cross-turn history trong model; explicit remember qua owner action; current input vẫn dùng | Policy |
| BR-21 | Policy epoch/fence chặn stale commit và enqueue output sau revoke/forget; không thu hồi output đã gửi | Companion/Policy |
| BR-22 | Mọi đoạn memory/assistant recall mang lineage nguồn gốc; không tin assistant như evidence; invalidation cả đường tool-loop | Memory/Conversation |
| BR-23 | Mutation plan all-or-nothing, read-set version check; agent không cấp consent, không hard delete, không tự nâng quyền | Memory |
| BR-24 | Explicit remember/edit là user evidence được cấp quyền; receipt pending khác committed; sensitive phải có consent | Memory/Policy |
| BR-25 | Tool call, token, elapsed và cost cap trên cả turn/job; không unlimited loops | Companion |
| BR-26 | Physical purge/backup recovery giữ suppression; restore không phục vụ khi không xác minh được privacy state | Security |

## 3. State machines và ordering

- Turn là container, không duplicate status: status dẫn xuất từ latest attempt. Attempt QUEUED → RUNNING → COMPLETED / FAILED / CANCELLED; QUEUED cũng có thể FAILED/CANCELLED. Terminal immutable. `selected_attempt` chỉ là completed attempt; retry latest failed/cancelled khi chưa có turn mới. UI history sắp theo seq, assistant partial chỉ hiển thị có nhãn nếu lưu; không dùng làm context.
- Evidence = user message / user-provided text (explicit remember/edit). Tồn tại độc lập assistant. `ACTIVE → SUPPRESSED → PURGED` (metadata tombstone giữ theo chính sách). Auto processing outcome riêng: pending/processed/noop/gap; eligibility là policy view, không lẫn với processing state. Correction có thể exclude nguồn cũ khỏi derived synthesis nhưng vẫn cho recent raw như lịch sử đã ghi nhận; forget suppress tất cả recall paths trong scope.
- Document = container có stable id, title/aliases, active/archived; block = đoạn natural-language có id, revision và trực tiếp root source refs, priority CORE/NORMAL, ACTIVE/ARCHIVED/SUPPRESSED. Archived không recall; không tự hard delete. Thay đổi cấu trúc qua plan nguyên tử. Core không phải loại dữ liệu khác.
- Job QUEUED → RUNNING → SUCCEEDED / RETRY_WAIT / FAILED / CANCELLED, retry wait → queued. Lease token fence; crash không cấp quyền commit job cũ. Gap có reason hiển thị, không coi như đã tổng hợp.
- Consent GRANTED/DENIED/REVOKED theo scope/purpose; grant mới là action mới. Privacy epoch tăng khi thay đổi quyền, correction/manual edit, forget/delete, tắt/bật recall/auto. Normal synthesis không tăng epoch (version/CAS bảo vệ memory); attempt có snapshot đã chọn, không bắt buộc cập nhật sau mỗi synthesis. Normal agent archive/reorganization không phải privacy suppression; history assistant vẫn là lời nói đã ghi, có date, không được dùng làm fact độc lập.

## 4. Eligibility: cùng một chính sách trên mọi luồng

`canUse(owner, sourceOrBlock, purpose, snapshot)` do backend sở hữu. Purposes: HISTORY_VIEW (owner), CURRENT_INPUT, RECENT_RECALL, AUTO_SYNTHESIS, DERIVED_RECALL, EXPLICIT_REMEMBER. Phải phân biệt quyền xử lý model hiện tại và quyền lưu memory dài hạn. CURRENT_INPUT dùng message của lượt mới được chấp nhận hoặc lượt gốc được owner chủ động retry hợp lệ trong scoped S1-02; không cấp quyền recall và không cho lấy nguồn đã suppress. HISTORY_VIEW không gửi model, giữ nếu chưa delete. RECENT_RECALL raw trong cutoff, recall enabled, không suppressed; assistant chỉ khi output hoàn tất, recall_allowed và mọi root lineage còn được phép theo mục đích đã ghi khi admission (raw root hết 30 ngày làm assistant cũ không còn eligible; derived root không chịu cutoff raw nhưng phải còn quyền derived). AUTO_SYNTHESIS chỉ user evidence hợp lệ trong cutoff + auto enabled, loại correction-excluded; DERIVED_RECALL chỉ block active, refs hợp lệ, consent đủ, recall enabled, không cutoff cho root của block. EXPLICIT_REMEMBER chỉ owner action, source được user chủ động cung cấp mới hoặc chọn trong recent eligible; dữ liệu cũ cần re-share rõ ràng. Secret/sensitivity checks best effort có fail-closed khi nhận biết không chắc; không khẳng định phân loại hoàn hảo. Dữ liệu external không được cấp user evidence. Không lách policy qua tool, prompt, cache, retry hay background job.

## Approved S1-02 lifecycle boundary

Turn derives latest attempt, no second state machine. QUEUED→RUNNING→COMPLETED/FAILED/CANCELLED; QUEUED may also FAILED/CANCELLED. One active attempt per timeline; terminal immutable; only completed selected attempt. Manual retry only newest turn/latest FAILED or CANCELLED/no active; replay never regenerates. First valid terminal commit wins cancel/finish. Deadline/lease/late quota rules are owned in [Data Architecture](07_DATA_ARCHITECTURE.md#approved-s1-02-additive-migration-outline); exact HTTP/error/replay behavior is owned in [API Contracts](08_API_TOOL_CONTRACTS.md#6-approved-synthetic-s1-02-http-contract).

## S1-02 public Evidence append and committed scan contract

UserEvidence.appendChat(command{owner,userMessageId,observedAt,expectedPolicyEpoch,ingestPolicy}) returns{evidenceId,owner,sourceSeq,kind:CHAT_USER_MESSAGE,state:ACTIVE,autoAllowedAtIngest}. owner/policy/observedAt are server-derived (accepted user message UTC timestamp); model/client cannot supply them. Caller must already own the accept transaction and current owner serialization/policy snapshot; append joins that same transaction/DataSource, never REQUIRES_NEW or an asynchronous commit. Public contract does not expose JDBC/repositories across modules. Validate same-owner USER message; reference its text, never copy it. Allocate owner sequence by locked settings row update.

Repeated valid same-message append returns the existing immutable source ID/seq/ingest flags, no new sequence or retrospective policy rewrite. Invalid owner/role/current-policy snapshot is denied and enclosing acceptance rolls back. A selected existing source is reused rather than appended; future kinds remain subject to approval.

UserEvidence.scanCommitted(owner,afterSourceSeq>=0,limit1..50) returns ascending bounded metadata{id,owner,sourceSeq,kind,userMessageId,observedAt,state,autoAllowedAtIngest}, no assembled prompt or copied text. Authorized server consumer only; committed visibility, no reads of uncommitted append. Metadata scan is not permission to model-recall/synthesize every source; later consumer applies purpose/state/ingest policy and records explicit skip/gap according to its approved task. No Memory worker is implemented now.

Latest turn is determined by greatest committed USER-message sequence, not wall-clock timestamp. Within a turn, attempt ordinal starts1 and grows under the same locked turn/timeline boundary; UNIQUE(owner,turn,ordinal), latest=max ordinal. This technical ordering avoids timestamp ties without creating another status machine; send replay still addresses ordinal1/original attempt and retry replay its own operation attempt.

## Approved synthetic S1-03 scope

The synthetic S1-03 worker has a distinct AUTO_SYNTHESIS authorization. It consumes only a registered same-owner committed USER Evidence fixture with both ingest and live auto permission and fresh UTC cutoff. No recall grant follows. Owner block metadata access is checked separately. Retained old roots and disabled auto or recall alone do not hide block IDs. Missing, foreign, suppressed, purged or unauthorized roots fail closed. More detail in the [approved packet, A/B/G](../../tasks/S1-03_DECISION_PACKET.md).

## S2 synthetic scope

[Purpose authority and exact USER lineage](11_S2_MEMORY_INTEGRITY.md) applies within owner approval of 2026-12-18. Its specific clauses override earlier proposals only in this scope. See the slice table for contract IDs and activation gates.

## S3 offline decision • 2026-12-19

[§12](12_S3_OFFLINE.md) applies only to the approved synthetic profile. A and B govern ownership, authorization and accounting.
