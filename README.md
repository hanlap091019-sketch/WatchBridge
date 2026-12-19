# WatchBridge

Ứng dụng Android chuyển tiếp thông báo dẫn đường **Google Maps** và cuộc gọi đến từ **Zalo / Messenger / Telegram** sang dạng thông báo thường (không ghim `ongoing`, ưu tiên cao, có thể vuốt xóa) để **Huawei Health** và **Haylou Fun** đẩy chữ sang đồng hồ.

## Tính năng
- **Bắt dẫn đường Google Maps (`com.google.android.apps.maps`)** kể cả thông báo ghim cố định (`FLAG_ONGOING_EVENT`).
- **Rút gọn & chuyển hướng rẽ thành mũi tên Unicode**: `↑`, `↖`, `↗`, `←`, `→`, `↶` kèm khoảng cách và tên đường ngắn gọn.
- **Chống spam**: cooldown tối thiểu `5 giây`, chỉ gửi thông báo mới khi hướng rẽ/đường thay đổi hoặc khoảng cách giảm đủ ngưỡng (mặc định `100m`, chỉnh được `20m – 300m`).
- **Bắt cuộc gọi OTT**: Zalo (`com.zing.zalo`), Messenger (`com.facebook.orca`), Telegram (`org.telegram.messenger`), tự lặp lại thông báo thường mỗi `4 giây` cho tới khi cuộc gọi gốc biến mất.
- **Giao diện 1 màn hình**: cấp quyền đọc thông báo, mở cài đặt tắt tối ưu pin, bật/tắt Maps & OTT, chỉnh ngưỡng chống spam và 2 nút Test nhanh.

## Build APK bằng GitHub Actions
1. Tạo repo mới trên GitHub và đẩy toàn bộ thư mục `WatchBridge` lên nhánh `main` (hoặc `master`).
2. Vào tab **Actions** → chọn workflow **Build WatchBridge APK** mới nhất.
3. Sau khi chạy xong, tải file `WatchBridge-v1.0.<build>-debug` ở mục **Artifacts**.
4. Giải nén lấy `app-debug.apk` và cài lên điện thoại.

> Mỗi lần push code mới lên GitHub, `versionCode` tự tăng theo `github.run_number` để bạn cài đè cập nhật trực tiếp mà không mất cấu hình.

## Cấu hình thêm ứng dụng OTT hoặc quy tắc
- Thêm/bớt app OTT: sửa `SupportedApps.kt`.
- Sửa quy tắc tách mũi tên/khoảng cách/tên đường: sửa `MapsNotificationParser.kt`.
- Sửa logic chống spam: sửa `NavThrottleEngine.kt`.
- Sửa chu kỳ mặc định (`cooldownSeconds`, `callRepeatSeconds`, `distanceThresholdMeters`): sửa `Prefs.kt`.

## Lưu ý khi dùng với Huawei Health / Haylou Fun
- Cấp quyền **Notification Access** cho WatchBridge.
- Tắt tối ưu pin cho WatchBridge để hệ thống không kill service nền.
- Trong **Huawei Health** hoặc **Haylou Fun**, bật nhận thông báo từ ứng dụng **WatchBridge**.
