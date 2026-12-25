# WatchBridge

Nhận chỉ đường **Google Maps** và cuộc gọi **Zalo, Messenger, Telegram** (cùng bất kỳ ứng dụng gọi nào bạn chọn thêm) ngay trên đồng hồ thông minh qua **Huawei Health** hoặc **Haylou Fun**.

- Hoạt động **100% ngoại tuyến** — không cần Internet, không thu thập dữ liệu.
- Tải file cài đặt `.apk` trực tiếp tại mục [**Releases**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest).

## Tính năng

- **Chỉ đường Google Maps ngay trên đồng hồ:** tự rút gọn thành hướng rẽ, khoảng cách và tên đường để vừa màn hình nhỏ (hỗ trợ cả **Google Maps Go**).
- **2 kiểu hiển thị linh hoạt:**
  - **Mũi tên** (`↑ ↖ ↗ ← → ↓`) — phù hợp Huawei Band 7 và các đồng hồ có font mũi tên.
  - **Chữ tiếng Việt** (`THẲNG`, `TRÁI`, `PHẢI`, `QUAY ĐẦU`…) — phù hợp Haylou RT3 và các đồng hồ không hiển thị được ký tự mũi tên.
- **Chống rung liên tục (chống spam):** chỉ đẩy thông báo mới khi đổi hướng, sang đường khác hoặc khoảng cách giảm đủ ngưỡng bạn chọn (`20m – 300m`, mặc định `100m`).
- **Nhắc cuộc gọi OTT:** hỗ trợ sẵn Zalo, Messenger, Telegram; tự nhắc lại mỗi `4 giây` cho tới khi hết chuông.
- **Tự chọn thêm app gọi khác:** bấm **Chọn thêm app OTT** ngay trong ứng dụng để tick thêm WhatsApp, Viber, Line, Discord… mà không cần cài lại.
- **Kiểm tra & chẩn đoán nhanh:** nút test chỉ đường, test cuộc gọi, quét thông báo Maps đang chạy và nhật ký nhận gần nhất ngay trên màn hình chính.

## Cài đặt nhanh

1. Tải và cài `WatchBridge-v1.0.x.apk` từ [**Releases**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest).
2. Mở **WatchBridge** và cấp quyền:
   - Bật **Quyền đọc thông báo**.
   - Tắt **Tối ưu pin** cho WatchBridge.
   - Bật **Quyền hiện thông báo** (Android 13+).
3. Trong **Huawei Health** hoặc **Haylou Fun**, bật nhận thông báo từ **WatchBridge**.
4. Bấm **Test chỉ đường mẫu** và **Test cuộc gọi mẫu** để kiểm tra rung trên đồng hồ.

---

<details>
<summary>Thông tin dành cho lập trình viên</summary>

- **Yêu cầu build:** JDK 17+, Android SDK API 35, Gradle 8.9+ (CI dùng `8.10.2`).
- **Build cục bộ:** `gradle testDebugUnitTest assembleDebug --no-daemon`
- **CI/CD:** Mỗi lần push lên nhánh `main`, GitHub Actions tự chạy unit test, build APK và phát hành Release kèm file `.apk`.
- **Cấu trúc chính:**
  - `WatchBridgeListenerService.kt` — đọc thông báo Maps (`extras` + `RemoteViews`) và cuộc gọi OTT.
  - `MapsNotificationParser.kt` — tách hướng rẽ, khoảng cách và tên đường.
  - `NavThrottleEngine.kt` — lọc chống spam theo cooldown, hướng rẽ và ngưỡng khoảng cách.
  - `WatchNotifier.kt` — gửi thông báo thường với ID xoay vòng và kiểm tra quyền/kênh.
  - `MainActivity.kt` — giao diện cài đặt, chẩn đoán và chọn thêm app OTT.

</details>
