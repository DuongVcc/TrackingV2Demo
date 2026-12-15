# Tracking Demo

App Android nhỏ minh họa cách tích hợp Tracking SDK 2.0 (`vcc.tracking.core:tracking-proto:2.0.1`). Mỗi nút trên màn hình
gọi một chức năng của SDK; khung log ở cuối màn hiện event SDK ghi nhận, lô gửi đi và response của server.
Hướng dẫn tích hợp đầy đủ: [TaiLieuTichHop.html](TaiLieuTichHop.html) (tải về rồi mở bằng trình duyệt).

Yêu cầu: JDK 17+, Android SDK (compileSdk 37), Python 3 cho server giả.

## Chạy

```bash
# Terminal 1: server giả (không ghi dữ liệu thật), in từng event nhận được
python3 tools/mock_server.py              # Windows: python tools\mock_server.py

# Terminal 2: cho máy ảo / điện thoại cắm USB gọi được 127.0.0.1:8000 của máy tính, rồi cài app
adb reverse tcp:8000 tcp:8000
./gradlew installDebug                    # Windows: gradlew.bat installDebug

# Gửi lên server khác (server test do team server cấp). URL production chỉ dùng khi team server / data đồng ý:
# dữ liệu test sẽ lẫn vào số liệu thật
./gradlew installDebug -PtrackingUrl="<URL server test>"

# Mở bằng deeplink (app đang chạy → resume_app; app đã tắt → app_open)
adb shell "am start -a android.intent.action.VIEW -d 'trackingbasic://detail?id=sp-5&click_id=thu-1'"

# Event server giả đã nhận (JSON)
curl http://127.0.0.1:8000/_events
```

Mở bằng Android Studio cũng được (File → Open thư mục này). Log SDK: `adb logcat -s TrackingSDK`.

## Code

| File | Nội dung |
|---|---|
| `app/build.gradle.kts`, `settings.gradle.kts` | Repo release và dòng `implementation` của SDK |
| `DemoApp.kt` | Tạo tracker một lần trong `Application`, `setUserId`, khung log (`debugListener`) |
| `MainActivity.kt` | hỏi đồng ý lần đầu (`setConsent`), `trackAppOpen` / `onDeeplink`, `TrackableScreen`, tab (`setPage`), event riêng / force / flush, `Click`, đăng nhập / hủy / đăng xuất, quyền + thông báo, nguồn cài, `InstallLink`, deeplink hoãn |
| `DetailActivity.kt` | Màn thứ hai (`page_id` `detail`), đích của deeplink |
| `event/OpenApp.kt`, `event/ViewItem.kt` | Event `app_open` và event riêng của app |
| `AndroidManifest.xml` | `android:name` của Application, `singleTop` + deeplink `trackingbasic://` |
| `ui/DemoUi.kt` | Chỉ là giao diện của demo (card, nút, khung log), không gọi SDK |
| `tools/mock_server.py` | Server giả: giải mã `LogBatch`, trả 200, `GET /_events` |

Bản release bật R8 (`./gradlew assembleRelease`), không cần thêm rule nào cho SDK. Bản release mặc định không ký;
cài thử trên máy: `./gradlew installRelease -PsignReleaseWithDebugKey=true` (khóa debug, chỉ để thử, không phát hành).
