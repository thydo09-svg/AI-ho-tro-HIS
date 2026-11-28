# MTG Hybrid v1 — TEST 0.1 (giai đoạn cách ly)
Không dùng dữ liệu thật. Không ghi đè repository, Apps Script hay Sheet đang dùng.

## 1. Backend riêng
- Tạo Google Sheets TRỐNG mới, tên MTG HYBRID TEST. Không sao chép Script Properties thật.
- Extensions > Apps Script. Dán google-apps-script/Code.gs. Thay DIEN_ID_SHEET_TEST bằng ID bảng mới. Backend từ chối ID bảng thật.
- Chạy setupSixUsersV2, bootstrapAdminBS001V3, installCleanupTest. Xem mã BS001 trong execution log; mã hết hạn sau 5 phút, có thể chạy bootstrap lại khi chưa kích hoạt.
- Deploy > New deployment > Web app, execute as Me, access Anyone (API tự xác thực). Sao chép URL /exec. Chỉ sử dụng tài khoản/dữ liệu giả.
- Không dán code vào project thật. Không chia sẻ URL hoặc mã kích hoạt công khai.

## 2. APK riêng
- Tạo repository GitHub PRIVATE mới medical-time-guard-hybrid-test. Upload toàn bộ nội dung ZIP, kể cả .github.
- Settings > Secrets and variables > Actions > New repository secret: MTG_TEST_APPS_SCRIPT_URL = URL TEST.
- Actions > Build MTG Hybrid TEST APK > Run workflow. Tải artifact MTG-Hybrid-TEST-apk, giải nén APK và cài song song.
- Application ID com.example.locktest.hybridtest, nhãn MTG Hybrid TEST. Không gỡ bản thật.
- APK kiểm tra service MTG_HYBRID_TEST trước khi POST, endpoint gốc đã bỏ.
- Kích hoạt BS001 bằng mã test; cấp BS002–006 từ quản trị v3 như cũ.

## 3. Kiểm thử
- Hai APK tồn tại song song; bản thật không đổi quyền và dữ liệu.
- BS002 không cấp quyền; mã hết hạn, mã dùng lại, thu hồi và thay thiết bị bị xử lý như v3.
- Đặt giờ trên APK, kiểm tra tab tương ứng. Thêm dòng thủ công riêng (A ngày yyyy-MM-dd, B HH:mm, C/D/E loại, J để trống hoặc MANUAL); đồng bộ lại, dòng này còn nguyên. Không sửa dòng J=ANDROID_TEST vì là dòng xuất từ APK.
- Dòng quá 48h được dọn mỗi giờ nếu ngày/giờ đúng định dạng. Dữ liệu local được lọc khi đọc. Lịch tương lai không bị xóa.
- Thông báo màn hình khóa: kiểm tra giữ chỗ, hoàn tác, đồng bộ; thông báo giữ cục bộ không phải xác nhận server.
- Kiểm tra quyền và lịch trên Sheet thật không đổi.

## Giới hạn
Đây là bản thử cách ly giai đoạn 0.1, không phải Hybrid hoàn chỉnh. APK vẫn gửi snapshot, chỉ thay dòng ANDROID_TEST; chưa pull lịch thủ công về APK, chưa chống xung đột liên thiết bị, chưa có web PC/Vercel/ghép nối web. Có thể xem lịch qua Sheet TEST. Không có widget AppWidget trong mã nguồn gốc; giữ thông báo màn hình khóa hiện có. Chưa build Android hay chạy Apps Script thực tế; chỉ kiểm tra cú pháp JS và cấu hình. Không dùng lâm sàng. Nhật ký quản trị không bị dọn theo 48h. Dòng nhập thủ công sai định dạng không tự xóa. Không sửa trực tiếp dòng ANDROID_TEST. Việc ghi snapshot không có transaction rollback nếu lỗi giữa chừng.
