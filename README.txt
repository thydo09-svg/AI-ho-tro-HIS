Medical Time Guard (bản ứng dụng đầy đủ giai đoạn 1)

Cập nhật từ bản LockTest: giải nén, tải lại thư mục "app" lên repository GitHub
(Add file > Upload files), Commit, chờ job "Build APK" xong, tải APK mới.
Gỡ bản LockTest cũ trước khi cài (khác chữ ký nên không cài đè được).

Sau khi cài:
1. Mở app, cho phép thông báo.
2. Cài đặt máy > Pin > Medical Time Guard > "Không hạn chế"/cho phép chạy nền.
3. Khóa máy, bật màn hình, thử 3 nút giờ ngay trên màn hình khóa.
4. Chạm thân thông báo: mở thẳng màn hình Thủ thuật.

Cấu trúc:
- assets/index.html : giao diện web (từ trang Vercel), chỉ chạy trong app
- Store.kt  : nguồn dữ liệu duy nhất + nhật ký giữ/hủy + số thứ tự không dùng lại
- Rules.kt  : mọi quy tắc thời gian (xung đột, giờ trống, CLS) ở một nơi
- Bridge.kt : cầu nối WebView <-> mã gốc
- Notif.kt, SlotReceiver.kt, SlotService.kt : thông báo màn hình khóa, Hoàn tác 8 giây
