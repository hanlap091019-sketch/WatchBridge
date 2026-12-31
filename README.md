# WatchBridge

[English](#english) | [Tiếng Việt](#tieng-viet)

---

<a name="english"></a>

## English

Forward **Google Maps** turn-by-turn navigation and incoming **Zalo, Messenger, Telegram** (plus any custom calling app) notifications to your smartwatch via **Huawei Health** or **Haylou Fun**.

- **Privacy-first** — no tracking or background network calls. Internet access is only used when you manually tap **Check for Updates** (GitHub Releases).
- **Bilingual UI** — automatically switches between English and Vietnamese based on your phone's language.
- Download the latest `.apk` directly from [**Releases**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest) or update right inside the app.

### Features

- **Google Maps navigation on your watch:** converts pinned navigation notifications into clean, dismissible alerts with direction (including bitmap turn-arrow recognition), distance, and street name (supports both **Google Maps** and **Google Maps Go**).
- **Quick Stop Navigation action:** tap **Stop navigation** directly on WatchBridge's notification to stop the trip on Google Maps and clear the watch alert.
- **2 watch display modes:**
  - **Unicode Arrows** (`↑ ↖ ↗ ← → ↓`) — ideal for Huawei Band 7 and watches with arrow fonts.
  - **Text Mode** (`STRAIGHT`, `LEFT`, `RIGHT`, `U-TURN`…) — ideal for Haylou RT3 and watches that don't render arrow glyphs.
- **Smart anti-spam:** only sends a new alert when the turn direction or street changes, the distance drops by your threshold (`20m – 300m`, default `100m`), or resets onto the next maneuver.
- **OTT call alerts:** built-in support for Zalo, Messenger (including Facebook app), and Telegram; repeats the alert every `4s` (capped at `60s`) until the call ends. Regular chat messages are ignored.
- **Add your own OTT apps:** tap **Add More OTT Apps** in the app to select WhatsApp, Viber, Line, Discord, or any installed calling app without editing code.
- **In-app updates:** tap **Check for Updates** to download and install the latest GitHub Release APK directly inside WatchBridge.

### Quick Setup

1. Download and install `WatchBridge-v1.0.x.apk` from [**Releases**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest).
2. Open **WatchBridge** and grant the required permissions:
   - Enable **Notification Access**.
   - Disable **Battery Optimization** for WatchBridge.
   - Allow **Notifications** (Android 13+).
3. In **Huawei Health** or **Haylou Fun**, enable app notifications for **WatchBridge** (on Haylou RT3, disable the raw **Google Maps** notification to avoid duplicates).
4. Tap **Test Navigation** (or **Test in 5s** with your screen locked) and **Test OTT Call** to verify vibration and display on your watch.

---

<a name="tieng-viet"></a>

## Tiếng Việt

Nhận chỉ đường **Google Maps** và cuộc gọi **Zalo, Messenger, Telegram** (cùng bất kỳ ứng dụng gọi nào bạn chọn thêm) ngay trên đồng hồ thông minh qua **Huawei Health** hoặc **Haylou Fun**.

- **An toàn & riêng tư** — không theo dõi, không chạy ngầm kết nối mạng. Quyền Internet chỉ dùng khi bạn chủ động bấm **Kiểm tra cập nhật** từ GitHub Releases.
- **Hỗ trợ song ngữ Anh / Việt** — tự động đổi theo ngôn ngữ máy.
- Tải file `.apk` trực tiếp tại [**Releases**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest) hoặc cập nhật thẳng ngay trong ứng dụng.

### Tính năng

- **Chỉ đường Google Maps ngay trên đồng hồ:** tự rút gọn thành hướng rẽ (hỗ trợ đọc thẳng hình mũi tên `largeIcon`), khoảng cách và tên đường để vừa màn hình nhỏ (hỗ trợ cả **Google Maps Go**).
- **Nút Tắt dẫn đường nhanh:** bấm **Tắt dẫn đường** ngay trên thông báo WatchBridge để thoát chỉ đường Google Maps và xóa thông báo đang hiện.
- **2 kiểu hiển thị linh hoạt:**
  - **Mũi tên** (`↑ ↖ ↗ ← → ↓`) — phù hợp Huawei Band 7 và các đồng hồ có font mũi tên.
  - **Chữ** (`THẲNG`, `TRÁI`, `PHẢI`, `QUAY ĐẦU`…) — phù hợp Haylou RT3 và các đồng hồ không hiển thị được ký tự mũi tên.
- **Chống rung liên tục (chống spam):** chỉ đẩy thông báo mới khi đổi hướng, sang đường khác, khoảng cách giảm đủ ngưỡng (`20m – 300m`, mặc định `100m`) hoặc chuyển sang ngã rẽ mới.
- **Nhắc cuộc gọi OTT:** hỗ trợ sẵn Zalo, Messenger (kể cả trong app Facebook), Telegram; tự nhắc lại mỗi `4 giây` (tối đa `60 giây`) cho tới khi hết chuông. Tự loại trừ tin nhắn chat thông thường.
- **Tự chọn thêm app gọi khác:** bấm **Chọn thêm app OTT** ngay trong ứng dụng để tick thêm WhatsApp, Viber, Line, Discord… mà không cần cài lại.
- **Cập nhật ngay trong app:** bấm **Kiểm tra cập nhật** để tải và cài thẳng bản Release mới nhất trên GitHub.

### Cài đặt nhanh

1. Tải và cài `WatchBridge-v1.0.x.apk` từ [**Releases**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest).
2. Mở **WatchBridge** và cấp quyền:
   - Bật **Quyền đọc thông báo**.
   - Tắt **Tối ưu pin** cho WatchBridge.
   - Bật **Quyền hiện thông báo** (Android 13+).
3. Trong **Huawei Health** hoặc **Haylou Fun**, bật nhận thông báo từ **WatchBridge** (riêng trên Haylou RT3 nên tắt thông báo gốc của **Google Maps** để tránh báo đúp).
4. Bấm **Test chỉ đường mẫu** (hoặc **Test trễ 5s** rồi tắt màn hình) và **Test cuộc gọi mẫu** để kiểm tra rung trên đồng hồ.

---

<details>
<summary>Developer Notes / Thông tin dành cho lập trình viên</summary>

- **Build requirements:** JDK 17+, Android SDK API 35, Gradle 8.9+ (CI uses `8.10.2`).
- **Local build:** `gradle testDebugUnitTest assembleDebug --no-daemon`
- **CI/CD:** Pushes to `main` automatically run unit tests, build the APK (signed via GitHub Secrets), and publish a new Release.
- **Architecture:**
  - `WatchBridgeListenerService.kt` — listens to Maps (`extras`, `RemoteViews`, `largeIcon`) and OTT call notifications.
  - `MapsArrowBitmapClassifier.kt` — geometric classifier for Google Maps maneuver arrow bitmaps.
  - `MapsNotificationParser.kt` — extracts turn direction, distance, and street name (EN & VI).
  - `NavThrottleEngine.kt` — anti-spam filter by cooldown, direction/street change, distance drop, and maneuver reset.
  - `WatchNotifier.kt` — posts dismissible alerts with rotating IDs and a Stop Navigation action.
  - `NavActionReceiver.kt` — handles the Stop Navigation notification button.
  - `UpdateChecker.kt` — on-demand GitHub Releases checker, downloader, and `FileProvider` installer launcher.
  - `MainActivity.kt` — settings UI, live diagnostics, custom OTT app picker, and in-app updater dialog.

</details>
