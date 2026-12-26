# WatchBridge

[English](#english) | [Tiếng Việt](#tieng-viet)

---

<a name="english"></a>

## English

Forward **Google Maps** turn-by-turn navigation and incoming **Zalo, Messenger, Telegram** (plus any custom calling app) notifications to your smartwatch via **Huawei Health** or **Haylou Fun**.

- **100% offline** — no `INTERNET` permission, no tracking, no data ever leaves your phone.
- **Bilingual UI** — automatically switches between English and Vietnamese based on your phone's language.
- Download the latest `.apk` directly from [**Releases**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest).

### Features

- **Google Maps navigation on your watch:** converts pinned navigation notifications into clean, dismissible alerts with direction, distance, and street name (supports both **Google Maps** and **Google Maps Go**).
- **2 watch display modes:**
  - **Unicode Arrows** (`↑ ↖ ↗ ← → ↓`) — ideal for Huawei Band 7 and watches with arrow fonts.
  - **Text Mode** (`STRAIGHT`, `LEFT`, `RIGHT`, `U-TURN`…) — ideal for Haylou RT3 and watches that don't render arrow glyphs.
- **Smart anti-spam:** only sends a new alert when the turn direction or street changes, or when the remaining distance drops by your chosen threshold (`20m – 300m`, default `100m`).
- **OTT call alerts:** built-in support for Zalo, Messenger, and Telegram; repeats the alert every `4s` until the call ends.
- **Add your own OTT apps:** tap **Add More OTT Apps** in the app to select WhatsApp, Viber, Line, Discord, or any installed calling app without editing code.
- **Built-in diagnostics:** quick watch test buttons, a manual **Scan Running Maps Notification** button, and a live log of the latest Maps capture.

### Quick Setup

1. Download and install `WatchBridge-v1.0.x.apk` from [**Releases**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest).
2. Open **WatchBridge** and grant the required permissions:
   - Enable **Notification Access**.
   - Disable **Battery Optimization** for WatchBridge.
   - Allow **Notifications** (Android 13+).
3. In **Huawei Health** or **Haylou Fun**, enable app notifications for **WatchBridge**.
4. Tap **Test Navigation** and **Test OTT Call** to verify vibration and display on your watch.

---

<a name="tieng-viet"></a>

## Tiếng Việt

Nhận chỉ đường **Google Maps** và cuộc gọi **Zalo, Messenger, Telegram** (cùng bất kỳ ứng dụng gọi nào bạn chọn thêm) ngay trên đồng hồ thông minh qua **Huawei Health** hoặc **Haylou Fun**.

- Hoạt động **100% ngoại tuyến** — không cần quyền Internet, không thu thập dữ liệu.
- **Hỗ trợ song ngữ Anh / Việt** — tự động đổi theo ngôn ngữ máy.
- Tải file cài đặt `.apk` trực tiếp tại mục [**Releases**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest).

### Tính năng

- **Chỉ đường Google Maps ngay trên đồng hồ:** tự rút gọn thành hướng rẽ, khoảng cách và tên đường để vừa màn hình nhỏ (hỗ trợ cả **Google Maps Go**).
- **2 kiểu hiển thị linh hoạt:**
  - **Mũi tên** (`↑ ↖ ↗ ← → ↓`) — phù hợp Huawei Band 7 và các đồng hồ có font mũi tên.
  - **Chữ** (`THẲNG`, `TRÁI`, `PHẢI`, `QUAY ĐẦU`…) — phù hợp Haylou RT3 và các đồng hồ không hiển thị được ký tự mũi tên.
- **Chống rung liên tục (chống spam):** chỉ đẩy thông báo mới khi đổi hướng, sang đường khác hoặc khoảng cách giảm đủ ngưỡng bạn chọn (`20m – 300m`, mặc định `100m`).
- **Nhắc cuộc gọi OTT:** hỗ trợ sẵn Zalo, Messenger, Telegram; tự nhắc lại mỗi `4 giây` cho tới khi hết chuông.
- **Tự chọn thêm app gọi khác:** bấm **Chọn thêm app OTT** ngay trong ứng dụng để tick thêm WhatsApp, Viber, Line, Discord… mà không cần cài lại.
- **Kiểm tra & chẩn đoán nhanh:** nút test chỉ đường, test cuộc gọi, quét thông báo Maps đang chạy và nhật ký nhận gần nhất ngay trên màn hình chính.

### Cài đặt nhanh

1. Tải và cài `WatchBridge-v1.0.x.apk` từ [**Releases**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest).
2. Mở **WatchBridge** và cấp quyền:
   - Bật **Quyền đọc thông báo**.
   - Tắt **Tối ưu pin** cho WatchBridge.
   - Bật **Quyền hiện thông báo** (Android 13+).
3. Trong **Huawei Health** hoặc **Haylou Fun**, bật nhận thông báo từ **WatchBridge**.
4. Bấm **Test chỉ đường mẫu** và **Test cuộc gọi mẫu** để kiểm tra rung trên đồng hồ.

---

<details>
<summary>Developer Notes / Thông tin dành cho lập trình viên</summary>

- **Build requirements:** JDK 17+, Android SDK API 35, Gradle 8.9+ (CI uses `8.10.2`).
- **Local build:** `gradle testDebugUnitTest assembleDebug --no-daemon`
- **CI/CD:** Pushes to `main` automatically run unit tests, build the APK (signed via GitHub Secrets), and publish a new Release.
- **Architecture:**
  - `WatchBridgeListenerService.kt` — listens to Maps (`extras` + `RemoteViews`) and OTT call notifications.
  - `MapsNotificationParser.kt` — extracts turn direction, distance, and street name (EN & VI).
  - `NavThrottleEngine.kt` — anti-spam filter by cooldown, direction/street change, and distance threshold.
  - `WatchNotifier.kt` — posts dismissible notifications with rotating IDs and permission/channel diagnostics.
  - `MainActivity.kt` — settings UI, live diagnostics, and in-app custom OTT app picker.

</details>
