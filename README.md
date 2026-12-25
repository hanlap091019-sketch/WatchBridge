# WatchBridge

Ứng dụng Android mã nguồn mở giúp chuyển tiếp chỉ đường **Google Maps** và cuộc gọi đến từ các ứng dụng **OTT (Zalo, Messenger, Telegram và mọi app bạn tự thêm)** sang dạng thông báo thường (không ghim `ongoing`, ưu tiên cao, có thể vuốt xóa) để **Huawei Health**, **Haylou Fun** và các app đồng hồ tương tự đẩy nội dung sang màn hình đồng hồ.

> **Quyền riêng tư:** WatchBridge hoạt động **100% ngoại tuyến** trên thiết bị — không khai báo quyền `INTERNET`, không thu thập và không gửi bất kỳ dữ liệu nào ra ngoài.

---

## Tải APK mới nhất

Tải trực tiếp file `.apk` (không cần giải nén) tại mục **Releases**:

- [**Tải WatchBridge APK mới nhất**](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest)

Mỗi lần push code lên nhánh `main`, GitHub Actions sẽ tự động chạy unit test, build APK (ký bằng cùng một keystore để cài đè giữ nguyên cấu hình) và xuất bản Release mới kèm file `.apk`.

---

## Tính năng chính

### 1. Chuyển tiếp chỉ đường Google Maps
- Hỗ trợ **Google Maps** (`com.google.android.apps.maps`) và **Google Maps Go** (`com.google.android.apps.mapslite`), kể cả thông báo ghim cố định (`FLAG_ONGOING_EVENT`).
- Đọc đầy đủ mọi trường dữ liệu (`EXTRA_TITLE`, `EXTRA_TITLE_BIG`, `EXTRA_TEXT`, `EXTRA_BIG_TEXT`, `EXTRA_TEXT_LINES`, `EXTRA_SUB_TEXT`, `tickerText`) **và** trích xuất chữ từ custom `RemoteViews` (`contentView` / `bigContentView`).
- Tự bỏ qua các dòng nhãn chung (`"Đang chỉ đường"`, `"Google Maps"`) và dòng chỉ có ETA để tách chính xác hướng rẽ, khoảng cách và tên đường.
- **2 chế độ hiển thị** cho màn hình đồng hồ hẹp:
  - **Mũi tên Unicode** (phù hợp Huawei Band 7…): `↑`, `↖`, `↗`, `←`, `→`, `↓`.
  - **Chế độ chữ tiếng Việt** (phù hợp Haylou RT3 / đồng hồ thiếu font mũi tên): `THẲNG`, `C.TRÁI`, `C.PHẢI`, `TRÁI`, `PHẢI`, `QUAY ĐẦU`.
- **Chống spam thông minh**: cooldown tối thiểu `5 giây`, chỉ gửi thông báo mới khi hướng rẽ/tên đường thay đổi hoặc khoảng cách giảm đủ ngưỡng (tùy chỉnh `20m – 300m`, mặc định `100m`).
- **Xoay vòng Notification ID** (`post` ID mới trước, `cancel` ID cũ sau) để tránh Android hoặc app đồng hồ gộp/nuốt thông báo trùng ID.

### 2. Chuyển tiếp cuộc gọi OTT
- Hỗ trợ sẵn: **Zalo**, **Messenger** (bao gồm Facebook / Lite), **Telegram**.
- **Tự chọn thêm app OTT ngay trong ứng dụng** (WhatsApp, Viber, Line, Discord…) bằng nút **Chọn thêm app OTT** mà không cần sửa code hay build lại APK.
- Tự động lặp lại thông báo thường mỗi `4 giây` cho tới khi cuộc gọi gốc kết thúc / biến mất.
- Tự lọc bỏ thông báo cuộc gọi nhỡ, cuộc gọi đi và cuộc gọi đã kết thúc.

### 3. Chẩn đoán trực tiếp ngay trên màn hình chính
- Phân biệt rõ trạng thái quyền đọc thông báo: **Chưa bật** / **Đã bật (đang nối…)** / **Đã bật** kèm tự gọi `requestRebind()` khi cần.
- Cảnh báo trực tiếp nếu thiếu quyền `POST_NOTIFICATIONS` (Android 13+), tắt thông báo ứng dụng hoặc tắt kênh thông báo.
- Ô **Nhật ký Maps gần nhất** cập nhật theo thời gian thực kèm mốc giờ `[HH:mm:ss]` và nút **Quét thông báo Maps đang chạy**.

---

## Hướng dẫn cài đặt & sử dụng

1. Tải và cài `WatchBridge-v1.0.x.apk` từ [Releases](https://github.com/hanlap091019-sketch/WatchBridge/releases/latest).
2. Mở **WatchBridge** và cấp các quyền cần thiết:
   - Bật **Quyền đọc thông báo** (`Notification Access`) cho WatchBridge.
   - Tắt **Tối ưu pin** cho WatchBridge để hệ thống không đóng dịch vụ nền.
   - Cấp **Quyền hiện thông báo** (Android 13+).
3. Trong **Huawei Health** hoặc **Haylou Fun**, bật nhận thông báo từ ứng dụng **WatchBridge**.
4. Bấm **Test chỉ đường mẫu** / **Test cuộc gọi mẫu** để kiểm tra rung & hiển thị trên đồng hồ.
5. *(Tuỳ chọn)* Bật **Dùng chữ thay mũi tên (RT3)** nếu đồng hồ không hiển thị được ký tự mũi tên, hoặc bấm **Chọn thêm app OTT** để tick thêm ứng dụng gọi khác.

---

## Build tự động bằng GitHub Actions (hoặc Fork)

Workflow [`.github/workflows/main.yml`](.github/workflows/main.yml) sẽ tự động:
1. Chạy unit test (`gradle testDebugUnitTest`).
2. Build APK (`gradle assembleDebug`) với `versionCode` tự tăng theo `github.run_number`.
3. Upload artifact và tạo **GitHub Release** mới đính kèm file `WatchBridge-v1.0.<run_number>.apk`.

> **Lưu ý bảo mật khi fork / dùng công khai:** Repo sử dụng `app/debug.keystore` để đồng bộ chữ ký cho các bản cập nhật cá nhân. Nếu bạn muốn tách riêng chữ ký bảo mật khi phát hành rộng rãi, hãy tạo keystore mới và lưu dạng Base64 trong GitHub Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) rồi xoá `app/debug.keystore` khỏi repo.

---

## Cấu trúc mã nguồn

- `app/src/main/java/com/watchbridge/app/service/WatchBridgeListenerService.kt` — Lắng nghe thông báo, đọc `extras` + `RemoteViews`, xử lý vòng đời rebind và lặp cuộc gọi OTT.
- `app/src/main/java/com/watchbridge/app/parser/MapsNotificationParser.kt` — Bộ phân tích hướng rẽ, khoảng cách và tên đường (tiếng Việt & tiếng Anh, thuần Kotlin).
- `app/src/main/java/com/watchbridge/app/logic/NavThrottleEngine.kt` — Bộ lọc chống spam theo cooldown, đổi hướng, đổi đường và ngưỡng khoảng cách.
- `app/src/main/java/com/watchbridge/app/notify/WatchNotifier.kt` — Tạo channel, chẩn đoán quyền và bắn thông báo với Notification ID xoay vòng.
- `app/src/main/java/com/watchbridge/app/data/SupportedApps.kt` — Danh sách package mặc định của Google Maps và các app OTT.
- `app/src/main/java/com/watchbridge/app/data/Prefs.kt` — Lưu cấu hình người dùng, danh sách app OTT tự chọn và log chẩn đoán gần nhất.
- `app/src/main/java/com/watchbridge/app/ui/MainActivity.kt` — Giao diện chính, kiểm tra trạng thái, chọn thêm app OTT và nút test/quét nhanh.
- `app/src/test/java/com/watchbridge/app/WatchBridgeLogicTest.kt` — Unit test cho parser và throttle engine.

---

## Build cục bộ

Yêu cầu: **JDK 17+**, **Android SDK (API 35)** và **Gradle 8.9+** (dự án dùng `8.10.2`).

```bash
gradle testDebugUnitTest assembleDebug --no-daemon
```

File APK đầu ra nằm tại `app/build/outputs/apk/debug/app-debug.apk`.
