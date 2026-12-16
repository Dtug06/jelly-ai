# Jelly AI — System Design v0.2

**Ngày:** 2026-12-15 · **Trạng thái:** Draft for owner review / chưa triển khai. **Phạm vi:** Private Alpha, một người dùng. Tài liệu này thay thế v0.1 về thiết kế mục tiêu nếu được duyệt, không phải bản vá hay kế hoạch nộp thầy. Không thay đổi repository hay dữ liệu thật.

## 1. Cách đọc và thẩm quyền

[C] đã thống nhất ở cấp sản phẩm; [P] đề xuất kỹ thuật cần review; [V] cần bằng chứng thực nghiệm. Tất cả schema, contract, ngưỡng, chính sách retention chi tiết dưới đây là [P] trừ khi nói rõ [C]. Từ ngữ "phải" trong đặc tả biểu thị invariant của phương án đề xuất, không có nghĩa đã implement.

| Tài liệu | Nguồn chuẩn cho |
|---|---|
| 01_PRODUCT_FOUNDATION.md | PR, phạm vi, tiêu chí giá trị |
| 02_CHARACTER_BEHAVIOR.md | Identity canon, hành xử |
| 03_DOMAIN_MODEL.md | BR, ownership, lifecycle chung |
| 04_SYSTEM_ARCHITECTURE.md | Dependency, topology, transaction/worker |
| 05_MEMORY_ARCHITECTURE.md | Evidence, block, synthesis, correction, forget |
| 06_CONTEXT_ENGINEERING.md | Context, tool loop và budget |
| 07_DATA_ARCHITECTURE.md | Schema logic, constraint, index |
| 08_API_TOOL_CONTRACTS.md | CT, HTTP/SSE/tool schemas |
| 09_SECURITY_RELIABILITY.md | Threat model, failure, recovery |
| 10_IMPLEMENTATION_PREPARATION.md | AT, traceability, slices, release gates |

Nếu xung đột: quyết định [C] thắng đề xuất; PR/BR xác định nghiệp vụ, tài liệu chuyên trách xác định hiện thực. Dừng implementation bị ảnh hưởng và sửa đồng bộ PR → BR → CT → AT, không tự bù bằng code. Không tạo thêm module chỉ vì một mục tài liệu.

## 2. Phân tích gốc và quyết định tái thiết kế

v0.1 trộn vòng đời hội thoại, nguồn bằng chứng, hiểu biết AI và context; Core có kho riêng, job phụ thuộc TurnCompleted, nguồn gắn toàn tài liệu, forget khó xác định phạm vi. Chỉ thêm các job hoặc bảng sửa từng lỗi sẽ tăng số bản sao và trạng thái. v0.2 chọn một chuỗi chung: **Evidence → Knowledge → Authorized View → Inference → Output**. Mọi nhánh recall và synthesis dùng chung tiêu chí eligibility; quyền ghi do backend giữ. Memory không phải toàn bộ lịch sử; inference không phải bằng chứng.

| Quyết định thiết kế | Phương án đã cân nhắc | Lý do lựa chọn / trade-off |
|---|---|---|
| Document + block có lineage | Markdown một khối; fact/habit schema; block văn bản | Một khối khó xóa chọn lọc; fact schema cứng; block là đơn vị nhỏ nhất truy xuất và vô hiệu hóa, thêm metadata nhưng không định nghĩa trước nội dung con người |
| Core là nhãn ưu tiên của block | Core projection riêng; không Core; cùng Vault | Không cần hai bản sao hay worker Core; budget phải chọn một phần Core; Core không tự trở thành nguồn sự thật |
| Durable scan theo user source | TurnCompleted event; polling toàn bộ history; cursor bền | Không bỏ tin khi assistant lỗi, không cần broker; một cursor và worker bounded; cần xử lý gap minh bạch |
| Invalidation theo lineage + owner fence | Xóa record; semantic classifier; global floor | Có thể chứng minh loại nguồn đã biết; với phạm vi mơ hồ không hứa quên tuyệt đối; default không chặn vô cớ toàn lịch sử |
| Hybrid retrieval đơn giản | Keyword-only; embedding ngay; context-aware + tools | Tiết kiệm chi phí, benchmark để chọn pgvector; có thể bỏ sót ngữ nghĩa, cần đo |
| Monolith một instance | Nhiều service; agent framework | Giảm distributed consistency; giới hạn một process hoạt động, chưa thiết kế HA |
| Synchronous privacy barrier | Chỉ check epoch; distributed locks | Chặn enqueue output sau revoke, cancel attempt cũ; không thu hồi bytes đã gửi; trade-off hủy lượt chat khi policy đổi |

## 3. Decision register

| ID | Trạng thái | Quyết định |
|---|---|---|
| D01 | C | Web-first/chat-first, Private Alpha chỉ owner; không public launch |
| D02 | C | Stable persona, companion không trị liệu, không áp nghĩa sống hay tạo phụ thuộc |
| D03 | C | Một timeline, nhóm theo ngày |
| D04 | C | Hybrid memory; LLM tổng hợp và tự tổ chức bằng ngôn ngữ tự nhiên; không Behavior Engine độc lập |
| D05 | C | Ký ức gần khoảng 30 ngày, lâu dài chọn lọc; nhạy cảm cần consent |
| D06 | C | Ngày giờ phút thực, thời tiết khu vực, web search |
| D07 | C | Tháng đầu tập trung chat; calendar/task/reminder, notification ngoài chat, mobile/desktop về sau |
| D08 | P | Mối quan hệ phát triển từ hiểu biết, không có relationship score; đại từ tôi/bạn |
| D09 | P | History owner có thể xem cho đến khi xóa; raw recall và synthesis tự động chỉ 30×24h; dữ liệu nguồn được phép có thể hỗ trợ long-term sau cutoff |
| D10 | P | Một Vault, block tự do có nguồn trực tiếp, Core là priority, không Core projection/graph riêng |
| D11 | P | Memory worker scan nguồn user đã lưu, durable cursor; correction/manual input thắng; lịch batch cấu hình |
| D12 | Approved for synthetic S1 | Use the existing single-instance Java/Spring, React/TS and PostgreSQL scaffold for synthetic S1. Deployment readiness remains separate. |
| D13 | Approved for synthetic S1-01 | Explicit single-owner provisioning, BCrypt, in-memory server sessions, CSRF and owner-scoped read-only timeline. See HTTP contract and S1 decision register for approval scope. |
| D14 | P/V | Gateway chung cho model, tool loop đọc; smoke test API và nhà cung cấp trước chọn |
| D15 | P | Phân biệt remove / forget sources / delete history; consent/policy barrier; giới hạn semantic forget và external copies |
| D16 | P | POST queue, worker generate, GET SSE subscribe; retry chỉ latest unsuccessful turn; một active |
| D17 | P | Walking skeleton tuần đầu; release theo test và quality review; 4 tuần là mục tiêu, không cam kết |
| D18 | P | Chỉ dùng user sources làm personal evidence, assistant output không làm evidence; assistant cũ chỉ khi lineage hợp lệ |
| D19 | P | Cơ chế explicit remember: hành động UI có thẩm quyền, chat hiện action card; thông thường không đòi confirm lần hai sau khi bấm |
| D20 | P | Adaptive context bounded; đo tokenizer, chi phí và retrieval trước tăng độ phức tạp |

## 4. Điều kiện còn mở trước triển khai

Owner review D08–D20. [V] Chưa audit HEAD/code/data migration, chưa test model streaming/JSON/tools/token/cost, chưa chọn weather/search, chưa đo chất lượng Vietnamese recall; chưa kiểm chứng deletion/restore, lịch sử thật hay hiệu quả sản phẩm. Không chạy personal data trước khi provider data processing + security đạt gate. Nếu API thiếu tool calling, thử structured read-only planner với giới hạn hoặc đổi provider có phê duyệt; không giả định hỗ trợ. Không cần hoàn tất thiết kế hệ sinh thái tương lai. Calendar và notification sau này là domain nghiệp vụ mới với contract riêng, không sử dụng Memory làm scheduler.

## 5. Cross-document review checklist and residual trade-offs

| System scenario | Canonical source / contract | Expected behavior | Residual trade-off |
|---|---|---|---|
| User writes while model fails | 03 BR-03/05; CT-07 | Evidence committed before model; scanner independent | User may see failed reply, memory still pending |
| Knowledge is moved across topics | 05; CT-04 | Atomic plan, stable block IDs/roots, no separate Core rebuild | Semantic grouping quality needs evaluation |
| Old raw message still supports memory | 03 BR-08; CT-03 | Raw not sent, active grounded block still eligible | Expired unprocessed source creates visible gap |
| User corrects a fact | 05; CT-04/08 | Edit source + version/fence; current input wins; pinned manual changes protected | Source-level exclusion may be broad |
| User forgets source during tool loop | 04,05,09; CT-08 | Known lineage suppressed, stale dispatch/publication stopped, job commits denied | Already transmitted data cannot be recalled |
| User asks for new world facts | 06,08; CT-05 | Backend time + read-only tool; actual result cited | Provider coverage and semantic citation quality not guaranteed |
| Restore from backup | 09; CT-08 | Verify independent deletion manifest before serving | Operational complexity, owner approval needed |

This review does not claim semantic consistency is mathematically proven. The schema is a candidate; there are 15 core logical relations plus 2 operational relations, not a promise of minimal table count. The goal is eliminating duplicate knowledge and independent state machines, not minimizing tables at expense of traceability. Owner approval and executable tests are the next gate.
