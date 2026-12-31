# TapFlow

Ứng dụng Android hỗ trợ tự động **chạm (Tap)**, **nhấn giữ (Long Press)**, **vuốt (Swipe)** và **nhấn các phím điều hướng hệ thống** (Back, Home, Recents, Notifications) trên màn hình theo kịch bản tùy chỉnh.

- **Phiên bản:** `1.1`
- **Tác giả:** `admindaj`
- **Nền tảng:** Android (`minSdk 24` – `targetSdk 36`)

---

## Tính năng chính

- **Chế độ tự động linh hoạt**
  - **Một điểm (Single Point):** Lặp lại thao tác chạm tại một vị trí cố định.
  - **Đa điểm / Kịch bản (Multi Sequence):** Chuỗi nhiều bước kết hợp chạm, nhấn giữ, vuốt và phím hệ thống với thời gian trễ tùy chỉnh từng bước.
  - **Mô phỏng hành động (Action Simulation):** Ghi lại toàn bộ thao tác thật của người dùng trong cùng 1 lần ghi (chạm, nhấn giữ, vuốt theo quỹ đạo tự do, thao tác đa ngón / phóng to thu nhỏ 2 ngón, phím Back/Home/Đa nhiệm cùng thời gian nghỉ chính xác) rồi phát lặp lại.
  - Hỗ trợ 3 chế độ lặp: **Vô hạn**, **Theo số lần**, hoặc **Theo thời lượng (giây)** (chỉnh được cả trong app lẫn trực tiếp trên thanh nổi `⏱`).
- **Thanh điều khiển nổi (Floating Overlay)**
  - Hoạt động trực tiếp thông qua `TYPE_ACCESSIBILITY_OVERLAY` của Android Accessibility Service (không yêu cầu quyền root).
  - Nút **Ghi hành động (`●` / `■`)** ngay trên thanh nổi kèm phím tắt hệ thống (`◀ Back`, `⌂ Home`, `▢ Đa nhiệm`) khi đang ghi.
  - Hỗ trợ kéo thả vị trí điểm chạm, chỉnh sửa nhanh thông số bước, chạy/tạm dừng trực tiếp trên bất kỳ ứng dụng nào.
  - Nút **Thu gọn / Mở rộng** (`▴` / `▾`): Khi thu gọn sẽ ẩn các điểm chạm đã cài đặt để tránh chạm nhầm trong khi vẫn giữ nguyên trạng thái đang chạy/dừng.
  - Thông báo xác nhận ngay trên thanh nổi khi nhấn **Lưu**.
- **Cơ chế an toàn chống va chạm (Collision Safety)**
  - Tự động kiểm tra tọa độ trước khi thực hiện thao tác chạm, nhấn giữ hoặc dọc theo đường vuốt.
  - Nếu điểm tự động chạm trúng thanh điều khiển nổi, ứng dụng sẽ **cưỡng ép dừng ngay lập tức**, rung cảnh báo và hiển thị thông báo cảnh báo.
- **Quản lý kịch bản & Sandbox thử nghiệm**
  - Lưu trữ kịch bản bền vững bằng **Room Database** (tạo mới, nhân bản, chỉnh sửa, xóa, chọn nhanh).
  - Màn hình **Sandbox** tích hợp sẵn để kiểm thử tọa độ và tốc độ thao tác ngay trong app.
- **Tùy biến giao diện & Ngôn ngữ**
  - Hỗ trợ chuyển đổi song ngữ **Tiếng Việt / Tiếng Anh**.
  - Hỗ trợ **Dark Mode / Light Mode** và bật/tắt **Phản hồi rung (Haptic Feedback)** (lưu bằng DataStore).

---

## Công nghệ sử dụng

- **Ngôn ngữ:** Kotlin
- **Giao diện:** Jetpack Compose & Material Design 3
- **Dịch vụ tự động hóa:** Android `AccessibilityService` (`dispatchGesture` & `performGlobalAction`)
- **Lưu trữ dữ liệu:** Room Database (với KSP) & Jetpack DataStore Preferences
- **Điều hướng & Tuần tự hóa:** Navigation Compose (Type-safe routes) & `kotlinx-serialization`
- **Bất đồng bộ:** Kotlin Coroutines & StateFlow / SharedFlow
- **Kiểm thử:** JUnit 4 & Robolectric

---

## Cấu trúc dự án

```text
app/src/main/java/com/example/
├── MainActivity.kt                  # Entry point, NavHost & giao diện khung chính
├── data/
│   ├── AppDatabase.kt               # Khởi tạo Room Database
│   ├── AutomationDao.kt             # Truy vấn Profile & Step
│   ├── AutomationModels.kt          # Entities, Enums (ActionType, RepeatMode, AppLanguage...)
│   ├── AutomationRepository.kt      # Tầng trung gian quản lý dữ liệu kịch bản
│   └── UserPreferencesStore.kt      # Lưu cài đặt ngôn ngữ, giao diện, rung
├── service/
│   ├── ActionRecorderOverlay.kt     # Lớp phủ ghi chuỗi thao tác thật & chuyển tiếp cảm ứng
│   ├── AutoTapAccessibilityService.kt # Thực thi cử chỉ chạm/vuốt/phím & kiểm tra va chạm
│   ├── AutoTapOverlayManager.kt     # Quản lý thanh nổi, điểm chạm & cảnh báo overlay
│   └── AutomationBridge.kt          # Kênh giao tiếp StateFlow/SharedFlow giữa UI & Service
└── ui/
    ├── AppStrings.kt                # Chuỗi song ngữ VI / EN
    ├── MainViewModel.kt             # Quản lý trạng thái màn hình & Sandbox
    ├── Navigation.kt                # Định nghĩa các route điều hướng
    ├── screens/
    │   ├── DashboardScreen.kt       # Màn hình chính, trạng thái dịch vụ & cài đặt nhanh
    │   ├── ScriptsScreen.kt         # Danh sách kịch bản đã lưu
    │   ├── ScriptEditorScreen.kt    # Trình chỉnh sửa chi tiết từng bước kịch bản
    │   └── SandboxScreen.kt         # Khu vực thử nghiệm thao tác trong ứng dụng
    └── theme/                       # Color, Type, Theme (Material 3)
```

---

## Yêu cầu hệ thống & Cài đặt

### Yêu cầu môi trường phát triển
- **JDK:** Java 11 trở lên (khuyên dùng JDK 17+)
- **Android SDK:** Compile SDK 36 (Android Gradle Plugin `9.1.1`, Kotlin `2.2.10`)
- **IDE:** Android Studio hoặc Antigravity IDE (có cấu hình `ANDROID_SDK_ROOT`)

### Clone & Build dự án

```bash
git clone https://github.com/nguyendaj36/TapFlow.git
cd TapFlow
```

Biên dịch file APK debug bằng Gradle:

```bash
./gradlew assembleDebug
```

File APK đầu ra sẽ nằm tại:
`app/build/outputs/apk/debug/app-debug.apk`

Chạy Unit Test (Robolectric):

```bash
./gradlew :app:testDebugUnitTest
```

---

## Hướng dẫn sử dụng nhanh trên điện thoại

1. Cài đặt file APK lên thiết bị Android (Android 7.0 / API 24 trở lên).
2. Mở **TapFlow** → nhấn nút cấp quyền **Trợ năng (Accessibility)** và bật dịch vụ cho **TapFlow** trong phần Cài đặt hệ thống.
3. Quay lại ứng dụng, chọn chế độ **Một điểm** hoặc **Đa điểm** (hoặc chọn kịch bản có sẵn) rồi bật **Thanh điều khiển nổi**.
4. Kéo các điểm chạm đến vị trí mong muốn trên màn hình, nhấn **Lưu** và nhấn **Chạy** để bắt đầu tự động hóa.

---

## Quyền ứng dụng sử dụng

- `BIND_ACCESSIBILITY_SERVICE`: Thực hiện thao tác chạm, vuốt và nhấn phím điều hướng theo kịch bản người dùng cấu hình (không thu thập nội dung cửa sổ `canRetrieveWindowContent="false"`).
- `VIBRATE`: Phản hồi rung khi thao tác hoặc cảnh báo dừng khẩn cấp.

---

Phiên bản `1.1` • Được tạo bởi **admindaj**
