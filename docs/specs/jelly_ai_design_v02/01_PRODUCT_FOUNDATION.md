# 01 — Product Foundation

**Status:** Draft for owner review · **Authority:** Product scope / PR

## 1. Tầm nhìn và bài toán

[C] Jelly AI là AI Companion cá nhân: có bản sắc ổn định, tích lũy hiểu biết theo thời gian, trò chuyện tự nhiên, hiểu hoàn cảnh hiện tại và về lâu dài hỗ trợ lịch, việc, nhắc nhở. Người dùng không cần bắt đầu một mối quan hệ/hội thoại mới mỗi ngày. Jelly không là bác sĩ, nhà trị liệu, hay một hệ thống tối đa hóa thời gian tương tác.

Private Alpha chỉ phục vụ chủ dự án. Không giả định thị trường có nhu cầu hoặc Jelly vượt ChatGPT. Giá trị cần kiểm chứng là sự liên tục và cách vận dụng hiểu biết đúng lúc, không phải số lượng tool hay benchmark trí thông minh của model.

| Giả thuyết | Tình huống kiểm chứng | Bằng chứng mong muốn |
|---|---|---|
| H1 Identity | Chủ đề vui, kỹ thuật, triết học, chuyện cá nhân | Giọng điệu linh hoạt nhưng nguyên tắc ổn định |
| H2 Understanding | Sở thích, dự án, hành vi lặp lại, thay đổi ý định | Tóm tắt đúng nguồn, biết điều chưa chắc, cập nhật được |
| H3 Continuity | Quay lại sau 1/7/31 ngày | Không phải kể lại dữ kiện đã biết khi liên quan; không bịa |
| H4 Awareness | Hỏi ngày giờ, thời tiết, thông tin mới | Sử dụng nguồn thực, có mốc thời gian và trích dẫn |
| H5 Companion value | Sử dụng đời thường tự nguyện | Có ích và tự nhiên; ít lần phải sửa AI hoặc lặp ngữ cảnh |

## 2. Functional requirements

| ID | Yêu cầu Private Alpha | Tiêu chí cấp sản phẩm |
|---|---|---|
| PR-01 | Truy cập web riêng tư bằng một tài khoản chính | Người ngoài không đọc hoặc sửa dữ liệu |
| PR-02 | Một timeline liên tục, nhóm ngày theo timezone | Reload vẫn đúng thứ tự và tiếp tục được |
| PR-03 | Streaming, retry/cancel và trạng thái lỗi | Không nhân đôi tin nhắn, không hiện success giả |
| PR-04 | Stable identity, giao tiếp có cá tính | Không nịnh, không áp giá trị, không giả là người thật |
| PR-05 | AI tự tổng hợp hiểu biết bằng ngôn ngữ tự nhiên | Có thể nhận ra sở thích/thói quen mà không thêm schema riêng |
| PR-06 | Recall gần 30 ngày và ký ức dài hạn có chọn lọc | Truy xuất đúng dữ kiện, không lôi toàn bộ lịch sử vào model |
| PR-07 | Người dùng xem, sửa, quên/xóa; consent cho memory nhạy cảm | Thay đổi phản ánh vào recall; job cũ không hồi sinh nguồn bị loại |
| PR-08 | Ngày giờ thực từ backend, timezone có thể chỉnh | Hiểu đúng hôm nay/mai, giờ địa phương |
| PR-09 | Thời tiết theo khu vực mặc định hoặc địa điểm được hỏi | Có vị trí, thời điểm nguồn, không tự đoán khi thiếu dữ liệu |
| PR-10 | Web search và đọc trang | Tìm thông tin mới, có URL nguồn, báo lỗi khi không xác minh |
| PR-11 | Bảo mật, privacy và giới hạn chi phí | Không lộ secret, không tự gửi thông tin cá nhân vào search |

Tất cả PR trên thuộc phạm vi Private Alpha cuối kỳ; walking skeleton chỉ là lát cắt kiểm chứng sớm, không phải bản đủ tính năng; cách hiện thực chi tiết là [P]. Hạng mục có thể khác thứ tự ưu tiên nhưng không coi weather/search là đã hoàn thành nếu chỉ có mock.

## 3. Out of scope

[C] Calendar, tasks, reminders thực thi, chủ động gửi notification ngoài hội thoại, native mobile/desktop. [P] Không Home dashboard riêng, không quản trị nhiều người, signup, billing, avatar 3D, voice, graph visualization, MCP platform, fine-tuning hoặc hệ thống RAG tri thức lớn. Mối quan hệ phát triển bằng hiểu biết, không điểm thân mật, streak hoặc cơ chế giữ chân cưỡng ép.

## 4. Journey và giao diện tối thiểu [P]

- Onboarding: đăng nhập, đặt timezone, chọn khu vực thời tiết (có thể bỏ qua), giải thích memory và consent. Không thu thập hồ sơ dài.
- Chat: một timeline, composer, streaming, trạng thái stop/retry, ngày phân nhóm, nút xem nguồn web khi có. Jellyfish có thể là biểu tượng nhỏ, không cản đọc.
- Settings/Memory: một Vault với nhãn Core (không bản sao), tài liệu và các block có thể xem/sửa/remove/forget theo phạm vi, xem nguồn và trạng thái consent. Có nút tắt auto-memory; location permission riêng. Không cần graph.
- Khi thiếu dữ liệu: hỏi đúng một thông tin cần thiết hoặc nói rõ không biết. Không tự ghi lịch/nhắc việc ở Alpha.

## 5. Đánh giá chất lượng và phạm vi thực tế

Bản đầu dùng nội bộ khoảng một tháng phát triển, sau đó sử dụng thực tế để kiểm chứng. [P] Ghi nhật ký lỗi recall, dùng memory không đúng chỗ, lỗi persona, lỗi nguồn và số lần phải giải thích lại; không dùng session length làm mục tiêu. Tiêu chí release ở 10. Không đánh đồng mức đạt test với lợi thế cạnh tranh đã được chứng minh.

## 6. Ranh giới trải nghiệm

Jelly tự tổng hợp thói quen từ lời kể có nguồn, không quan sát thiết bị hay suy ra lịch trình ngoài đời. Giờ hiện tại là dữ liệu mới mỗi model call; thời tiết/web theo nhu cầu, không đồng nghĩa theo dõi liên tục. Alpha không gửi chủ động ngoài hội thoại. Nhắc việc và lịch chỉ là đề tài trò chuyện, không phải hành động thực thi. Người dùng có thể xem trạng thái memory pending/failed mà không làm gián đoạn chat. Quyền xóa được mô tả chính xác theo phạm vi; không hứa xóa mọi cách diễn đạt hoặc dữ liệu đã gửi provider.

## Approved synthetic S1-02 boundary

S1-02 is a bounded implementation of PR-02/03/04/08/11. PR-03 streaming is deferred in this slice in favor of approved persisted polling under D16/D17; final durable outcomes/retry/cancel remain required and there is only one generation lifecycle. This does not complete all product PR/AT coverage or approve Memory/privacy/tools/release. See [effective scoped decisions](../../tasks/S1_DECISION_REGISTER.md#effective-s1-02-decision-packet).

## S2 synthetic scope

[Independent controls and explicit Allow/Withdraw](11_S2_MEMORY_INTEGRITY.md) applies within owner approval of 2026-12-18. Its specific clauses override earlier proposals only in this scope. See the slice table for contract IDs and activation gates.
