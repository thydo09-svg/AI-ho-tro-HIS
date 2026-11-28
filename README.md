# Medical Time Guard v3 — GitHub-ready Android project

**Status: source package, NOT yet end-to-end tested.** This is a complete Android Gradle project with an Apps Script backend source file. It is not a deployed server or a signed production APK.

## Contents
- `app/` Android WebView application, existing scheduling/CLS/procedure UI, local records and notification classes.
- `apps-script/Code.gs` Google Sheets backend, six users BS001–BS006, admin BS001 remote device management, 6-digit activation, 24-hour visual calendar.
- `.github/workflows/build.yml` GitHub Actions APK build.

## Setup (Vietnamese)
1. **Backup** the existing Google Sheet, Apps Script and v2 APK data. Test with a **copy** of the spreadsheet and a separate Apps Script deployment.
2. Paste `apps-script/Code.gs` into the copied Sheet's bound Apps Script project. Run `setupSixUsersV2` to initialize missing accounts; run `refreshViewsV3_` to create `LICH_24H` and `LICH_CHI_TIET`. Inspect account properties before using existing v2 data.
3. Deploy the Apps Script as Web App, copy the `/exec` URL. Ensure deployment access matches the intended authenticated architecture; do not assume the Apps Script deployment is private merely because it requires an application key.
4. In GitHub repository **Settings → Secrets and variables → Actions → New repository secret**, add `MTG_APPS_SCRIPT_URL` with the `/exec` URL. The build fails if missing.
5. Upload **all files including `.github/workflows/build.yml`** to the root of a NEW GitHub repository, preserving paths. Run **Actions → Build Medical Time Guard v3 APK → Run workflow**; download the APK artifact.
6. Install/test on a test phone. Activate BS001, test admin status/issue/revoke for BS002, expired code, wrong code, offline behavior and no loss of records before production.

## Important constraints
- **No automatic migration of v2 account secrets or historical records.** Apps Script Script Properties are not automatically copied between projects. Android local records are not automatically backed up.
- The existing v2 snapshot sync model can overwrite a doctor's sheet after explicit upload confirmation; it is **not** a complete two-way sync. Do not approve upload from an empty/new device.
- Remote revocation stops future authenticated server requests; it cannot erase data already stored offline on another device.
- `LICH_24H` displays 288 five-minute slots for the active 07:00-to-07:00 period; `LICH_CHI_TIET` is derived from sheet slot data. They are display views, not the source of truth.
- BS001 admin privileges rely on the authenticated BS001 device/key, not on a user-provided role flag. Limit access to the Sheet and Apps Script project.
- Debug APK is not a production signed release. No Android build or Apps Script integration test has been executed in this environment.

## v3.1 — Admin BS001, không dùng ACTIVATION_USER_ID
- **Lần đầu**: chủ sở hữu Apps Script chạy `setupSixUsersV2` rồi `bootstrapAdminBS001V3` để lấy mã kích hoạt BS001 (chỉ khi BS001 chưa liên kết thiết bị).
- BS001 vào ứng dụng → **Kích hoạt bằng mã 6 số** → chọn BS001 và nhập mã.
- Trong Android BS001: **Quản trị thiết bị v3** → chọn BS002–BS006 → `Thu hồi + cấp mã mới`, `Chỉ cấp mã`, `Chỉ thu hồi`, hoặc `Xem trạng thái`.
- Sau khi xác nhận, bấm **Xem kết quả**; mã chỉ xuất hiện một lần, trong 5 phút. Gửi mã riêng cho bác sĩ để họ kích hoạt trên điện thoại mới.
- `replace` thu hồi ngay thiết bị cũ và cấp mã mới. `issue` giữ thiết bị cũ hoạt động cho đến khi mã được dùng.
- Không cấp mã BS001 từ menu quản trị để tránh tự khóa tài khoản quản trị. Khôi phục BS001 bị mất thiết bị đòi hỏi quy trình khôi phục riêng với quyền chủ dự án; không xóa thủ công khóa khi chưa sao lưu.
- Không còn `ACTIVATION_USER_ID` và không chạy `issueActivationCodeV2`.
- Tab lịch `LICH_24H` và `LICH_CHI_TIET` được giữ; không xóa lịch BS001–BS006.
- **Giới hạn bảo mật**: mã kích hoạt 6 số có thể bị đoán nếu endpoint công khai và không có giới hạn thử theo IP; bản này giới hạn 5 lần thử cho từng mã, nhưng cần đánh giá bổ sung trước triển khai sản xuất.
