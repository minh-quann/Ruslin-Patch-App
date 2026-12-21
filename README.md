# Ruslin Patch App

Monorepo đóng gói một bundle Morphe (`.mpp`) duy nhất cho **TikTok**, **Facebook**, **Instagram**, **Messenger**, **Telegram** và **Ruslin Keyboard**. Mỗi ứng dụng giữ ranh giới package/version, namespace runtime và thông tin bản quyền riêng, nhưng được biên dịch chung để cài đặt thuận tiện trong Morphe Desktop.

## Kiến trúc & Công nghệ lõi

- **Patcher & Compiler**: Sử dụng **Morphe Patcher API `2.0.1`**, trình biên dịch **Kotlin (`K2JVMCompiler` 2.4.10)**, **JDK 21** và **Android D8/R8** để đóng gói toàn bộ patch vào một `classes.dex` duy nhất và các payload extension `.mpe`.
- **Cô lập đa ứng dụng (`scripts/build.py`)**:
  - Patch Kotlin được tự động đổi namespace sang `app.buwin.bundle.<app>.patches` và `app.buwin.bundle.<app>.util` trong thư mục build để không xung đột class giữa các app.
  - Extension runtime của từng app được tách riêng theo đường dẫn `extensions/<app>/<app>.mpe` và `extensions/<app>/shared.mpe`, cho phép mỗi app dùng phiên bản thư viện `shared` độc lập.
- **Công nghệ giao diện kính (`Liquid Glass`)**:
  - **Jetpack Compose + Kyant0 (`AndroidLiquidGlass`)**: Dựng thanh điều hướng dạng viên thuốc (capsule) nổi, hiệu ứng lò xo (spring) khi chuyển tab và khúc xạ nền thời gian thực trên Facebook, Instagram và Messenger.
  - **AGSL (`RuntimeShader`) / `RenderEffect` (Android 12+)**: Xử lý làm mờ, khúc xạ và tán sắc (chromatic dispersion) trực tiếp trên GPU (dùng trong `shared/glass-core` cho Ruslin Keyboard và renderer kính của các app).
  - **Chuyển pha sáng/tối tự động (`RegularGlassAppearance` & `RegularGlassTransition`)**: Đồng bộ theo theme native của từng app (chuyển mượt 250 ms, tạm dừng khi chạm và chờ 700 ms sau khi nhả), không dùng công tắc chọn sáng/tối thủ công tách rời.

## Chi tiết từng ứng dụng & Tùy biến

| Ứng dụng | Nguồn nền tảng | Phiên bản mục tiêu | Công nghệ chính | Tùy biến nổi bật |
|---|---|---|---|---|
| **TikTok** | [SysAdminDoc/HushFeed](https://github.com/SysAdminDoc/HushFeed) | `47.7.3` | Morphe Patches (Kotlin), Java Extension, `SeeThroughStatusBar` | Bộ patch HushFeed + thanh Ruslin Liquid Glass nền đen + chống burn-in |
| **Facebook** | Ruslin (`buwin-facebook-patch`) | `584.0.0.51.56` | Morphe Patches, Jetpack Compose, Kyant0 Liquid Glass | Thanh tab capsule nổi, đọc `DarkMode` native, giữ màu accent Facebook |
| **Instagram** | [SysAdminDoc/HushGram](https://github.com/SysAdminDoc/HushGram) | `453.0.0.55.79` | Morphe Patches, HushGram bridge, Compose/Kyant0 (Android 12+) | Dùng chung renderer kính với Facebook, 3 chế độ thanh khi cuộn |
| **Messenger** | [SysAdminDoc/HushMessenger](https://github.com/SysAdminDoc/HushMessenger) | `584.1.0.61.98` | Compose/Kyant0, Litho mount-store adapter, `PixelCopy` (SurfaceView), outline rasterizer | Ẩn hàng tab Litho native, nội dung chạy sau kính, tự vẽ glyph outline |
| **Telegram** | [SysAdminDoc/HushTelegram](https://github.com/SysAdminDoc/HushTelegram) | `13.1.1` (Play) / `13.1.0` (web) | Morphe Patches, Java Extension (`javac` + `d8`) | Bộ patch HushTelegram, cài đặt Ruslin, sửa hook `ProxyPromotions` cho D8 |
| **Ruslin Keyboard** | Ruslin (`viettype-patches`) | — | Morphe CLI, D8, Hermes bytecode (`setup.hbc`), `shared/glass-core` (AGSL), ADB SurfaceFlinger bridge | Thẻ **Liquid Glass** xem thử thời gian thực (Kyant0), nền trực tiếp Android 14+ |

### 1. TikTok (`apps/tiktok`)
- **Công nghệ**: Morphe Bytecode/Resource Patches (Kotlin) + Java Extension (`app.morphe.extension.tiktok`), giữ cấu trúc fill dưới thanh trạng thái (`SeeThroughStatusBar`) của HushFeed.
- **Tùy biến**:
  - TikTok 48.3.3 mở màn hình Ruslin riêng. Chống burn-in mặc định giảm độ hiển thị của các nút xuống 25% sau 5 giây không chạm. Cài đặt đã lưu được giữ nguyên.
  - Thay renderer kính cũ bằng thanh **Ruslin Liquid Glass nền đen**, tối ưu hiệu năng cuộn đen, khoảng đệm dưới, kéo chuyển tab, bảo vệ **burn-in** và điều chỉnh vị trí các nút/overlay feed.
  - Chi tiết quy trình nhập cập nhật từ HushFeed xem tại [docs/tiktok-upstream.md](docs/tiktok-upstream.md).

### 2. Facebook (`apps/facebook`)
- **Công nghệ**: Morphe Patches + Java/Kotlin Extension + **Jetpack Compose / Kyant0 Liquid Glass** + hook đọc trạng thái `DarkMode` native.
- **Tùy biến**:
  - Thanh điều hướng dạng capsule nổi với hiệu ứng khúc xạ, phản chiếu và chuyển tab đàn hồi (spring).
  - Tự động đổi polarity sáng/tối theo giao diện Facebook, giữ nguyên màu accent của app.
  - Tích hợp các patch dọn feed, chặn quảng cáo, tải media, tùy biến Reels/Stories/Comments và trang cài đặt Ruslin.

### 3. Instagram (`apps/instagram`)
- **Công nghệ**: Morphe Patches + HushGram bridge + **dùng chung renderer Jetpack Compose/Kyant0 của Facebook** trên Android 12+ (Android 11 trở xuống giữ đường vẽ Java upstream). Bắt buộc xác thực build identity (`hg1:...`) qua `buwin/canonical-inputs.json`.
- **Tùy biến**:
  - Thay thế bố cục nút Search tròn cũ bằng một thanh capsule Liquid Glass đồng bộ với Facebook, phản chiếu đúng glyph và badge đếm thông báo từ native.
  - Trong **Ruslin settings → Feed → Thanh Liquid Glass khi cuộn**, hỗ trợ 3 chế độ loại trừ lẫn nhau: **Thu nhỏ** (mặc định), **Ẩn khi cuộn**, và **Giữ nguyên**; vẫn giữ đầy đủ tùy chỉnh độ mờ, độ trong suốt, chiều cao, haptics và chế độ ẩn theo thời gian chờ của Reels.
  - Chi tiết xem tại [docs/instagram-liquid-glass.md](docs/instagram-liquid-glass.md).

### 4. Messenger (`apps/messenger`)
- **Công nghệ**: Morphe Patches + bản thích nghi độc lập của **Compose/Kyant0**, kết hợp:
  - **Litho mount-store adapter**: Trích xuất glyph trực tiếp từ `ComponentHost` (qua `ConstantState.newDrawable().mutate()` hoặc snapshot đồng bộ) mà không phụ thuộc tên class bị obfuscate.
  - **Outline rasterization tự vẽ**: Vẽ nét outline đồng bộ kích thước/tâm với glyph đặc native cho bộ tab chính (Chats, People, Notifications), giữ nét mảnh sẵn có (Menu) và vẫn làm đặc icon khi lens đi ngang qua.
  - **Capture nền thời gian thực**: Giữ đường vẽ GPU cho `TextureView`, dùng `PixelCopy` bất đồng bộ cho `SurfaceView` và ghi nhận nội dung Litho/`TextView`.
- **Tùy biến**:
  - Ẩn toàn bộ hàng tab Litho gốc (`alpha = 0`), gắn kính vào overlay của container cha để nội dung/video mở rộng xuyên ra phía sau thanh nổi; chỉ capsule nhận chạm đổi tab, vùng trong suốt xung quanh xuyên touch về nội dung.
  - Đồng bộ dark mode từ bộ điều khiển của Messenger.
- Messenger chỉ có Ruslin Liquid Glass và Hide Meta AI. Cả hai được chọn mặc định trong Morphe.

### 5. Telegram (`apps/telegram`)
- **Công nghệ**: Morphe Patches + Java Extension (`app.hushtelegram.extension`), biên dịch qua `scripts/extensions.py` (`javac` + `d8`). Hiện chưa tích hợp Liquid Glass.
- **Tùy biến**:
  - Đổi tên mục cài đặt sang **Ruslin** trong khi vẫn giữ nguyên package, khóa cấu hình và ghi nhận nguồn HushTelegram.
  - Sửa lỗi hợp đồng upstream cho bản build D8 (`ProxyPromotions.isSponsoredProxyDialog` bắt buộc là `public static` để patch mặc định không bị lỗi).

### 6. Ruslin Keyboard (`apps/keyboard` + `shared/glass-core`)
- **Công nghệ**:
  - **Morphe CLI + D8**: Biên dịch patch Java (`viettype-patches/src/patch`) và extension (`viettype-patches/src/extension` + `shared/glass-core`).
  - **Hermes Bytecode Patching (`hermes/setup.hbc`)**: Chèn trực tiếp giao diện thẻ cài đặt vào bundle React Native/Hermes của bàn phím thông qua `add_glass_tile.py`.
  - **AGSL Shader (`KyantLensShaders`, `LiquidGlass`)**: Tạo hiệu ứng khúc xạ, tán sắc và làm mờ Kyant0 trên `RenderNode`/`HardwareBuffer`.
  - **ADB GPU Backdrop Bridge (tùy chọn, `scripts/keyboard-gpu-bridge.sh`)**: Theo dõi metadata layer của SurfaceFlinger và chụp nền GPU qua `ScreenCaptureInternal`/`ScreenCapture`/`SurfaceControl`, truyền `HardwareBuffer` qua Binder (không dùng `MediaProjection` hay đọc bitmap CPU).
- **Tùy biến**:
  - Trên trang chính Ruslin Keyboard, thẻ **Liquid Glass** tích hợp trực tiếp bảng điều khiển kính: khi bật sẽ mở rộng khung **xem thử thời gian thực** cùng các thanh kéo tùy chỉnh thông số và điều khiển nền trực tiếp.
  - Chế độ nền trực tiếp tiêu chuẩn yêu cầu **Android 14+** và người dùng chọn **Một ứng dụng** trong hộp thoại chia sẻ của hệ thống.

## Cấu trúc thư mục

```text
.
├── apps/                  # Mã nguồn patch & extension của từng ứng dụng
│   ├── facebook/
│   ├── instagram/
│   ├── keyboard/          # viettype-patches, tools (morphe-cli, r8) & tài liệu GPU bridge
│   ├── messenger/
│   ├── telegram/
│   └── tiktok/
├── shared/
│   └── glass-core/        # Core AGSL LiquidGlass & KyantLensShaders dùng chung
├── scripts/               # build.py, bundle-keyboard.py, CheckBundle.java, check-upstreams.py...
├── docs/                  # Tài liệu kiến trúc & ghi chú kỹ thuật chi tiết
├── build/                 # Sản phẩm build trung gian và bundle 5 app
├── dist/                  # Bundle hoàn chỉnh (đã gộp Ruslin Keyboard) và file .sha256
└── upstreams.lock.json    # URL và commit nguồn upstream đã nhập
```

## Build local

### Yêu cầu môi trường

- **JDK 21**
- **Android SDK** với platform `android-37.0` và `build-tools 37.0.0` (riêng Ruslin Keyboard dùng `android-34`)
- **Morphe Desktop** (Patcher API `2.0.1`) cùng các thư viện Kotlin/Compose đã cache trong `~/.gradle/caches`
- Quá trình build chạy hoàn toàn offline/local, không yêu cầu đăng nhập GitHub.

### 1. Build bundle 5 ứng dụng gốc

```sh
python3 scripts/build.py
```

Kết quả xuất ra tại `dist/Buwin-Patch-App.mpp`. Hỗ trợ các cờ `--apps <tên app...>`, `--patches-only`, `--skip-patches`.

### 2. Gộp Ruslin Keyboard vào bundle chung

```sh
python3 scripts/bundle-keyboard.py
```

Đọc MPP gốc tại `build/Buwin-Patch-App-base-0.1.1-local.mpp` (hoặc đường dẫn truyền qua `--base`), biên dịch extension/patch bàn phím, vá `hermes/setup.hbc` và xuất ra `dist/Buwin-Patch-App.mpp` kèm `dist/Buwin-Patch-App.mpp.sha256`.

### Cài đặt vào Morphe

Thêm file `.mpp` vào **Morphe Desktop** qua nguồn **Local**, sau đó chọn file APK đúng phiên bản của từng ứng dụng cần patch.

## Kiểm tra & Bảo trì

- **Kiểm tra Liquid Glass của Messenger**:
  ```sh
  python3 apps/messenger/scripts/test-local-glass.py
  ```
- **Xác thực toàn bộ bundle `.mpp`** (nạp mọi patch, kiểm tra ranh giới package, tên patch duy nhất, resource extension và `HushGram-Build-Identity`):
  ```sh
  javac -cp "$HOME/.local/share/morphe-desktop/morphe-desktop.jar" -d build/check scripts/CheckBundle.java
  java -cp "build/check:$HOME/.local/share/morphe-desktop/morphe-desktop.jar" CheckBundle dist/Buwin-Patch-App.mpp
  ```
- **Kiểm tra cập nhật upstream từ SysAdminDoc**:
  ```sh
  python3 scripts/check-upstreams.py
  ```

> [!NOTE]
> Các bài kiểm tra trên JVM và quá trình patch APK không thay thế cho việc kiểm tra hiển thị thực tế trên điện thoại. Không tự ý gỡ hoặc cài đè Messenger đang dùng để tránh mất dữ liệu đăng nhập.

## Tài liệu tham khảo & Bản quyền

- Kiến trúc cô lập patch & xử lý giao diện kính: [docs/architecture.md](docs/architecture.md)
- Liquid Glass trên Instagram: [docs/instagram-liquid-glass.md](docs/instagram-liquid-glass.md)
- Quy trình nhập cập nhật HushFeed (TikTok): [docs/tiktok-upstream.md](docs/tiktok-upstream.md)
- Cầu nối GPU backdrop qua ADB cho Keyboard: [apps/keyboard/GPU-BACKDROP.md](apps/keyboard/GPU-BACKDROP.md)
- Khóa commit nguồn upstream: [upstreams.lock.json](upstreams.lock.json)

Mỗi ứng dụng trong `apps/` đều giữ nguyên `LICENSE` và `NOTICE` của nguồn gốc; thông tin bản quyền cũng được đóng gói bên trong `buwin/licenses/` của file `.mpp`. Các remote upstream chỉ dùng để fetch cập nhật nguồn, không dùng để push dự án Ruslin.
