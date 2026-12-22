# Ruslin Patch App

Ruslin cung cấp **36 bản vá cho Facebook, Instagram, TikTok và Messenger** trong một gói Morphe (`.mpp`) dành cho Android ARM64.

## Phiên bản được hỗ trợ

Chọn tệp gốc có đúng định dạng, phiên bản và mã bản dựng. Các tệp cùng phiên bản có thể dùng mã bản dựng khác nhau.

| Ứng dụng | Tệp gốc | Phiên bản | Mã bản dựng | Số bản vá |
|---|---|---|---|---:|
| [Facebook](apps/facebook) | XAPK | 591.1.0.61.56 | `708120120` | 11 |
| [Instagram](apps/instagram) | XAPK | 459.1.0.56.68 | `386514807` | 3 |
| [TikTok](apps/tiktok) | APK | 48.3.3 | `2024803030` | 17 |
| [Messenger](apps/messenger) | APK | 591.1.0.72.94 | `348119572` | 5 |

## Tính năng

Cả bốn ứng dụng đều chọn sẵn **Ruslin Liquid Glass** trong Morphe. Hiệu ứng kính cần Android 12 trở lên trên Facebook, Instagram và Messenger, Android 13 trở lên trên TikTok.

- **Facebook** có nền đen AMOLED, sáu bộ lọc quảng cáo, tùy chọn ẩn Dating và mở khóa biểu tượng ứng dụng. Nút nhắn tin ở thanh trên mở Messenger nếu đã cài, hoặc mở phần chat trong Facebook.
- **Instagram** có nền đen AMOLED và chặn quảng cáo. Thanh Liquid Glass giữ ảnh đại diện thật.
- **TikTok** có màn hình cài đặt Ruslin riêng để chỉnh giao diện, chống lưu ảnh, bảng tin, phát video và bài đăng. Mặc định, các nút mờ dần về 0% sau 2 giây không chạm và hiện lại khi chạm. Cấu hình đã lưu được giữ nguyên. Bản vá ngôn ngữ giữ tiếng Việt và tiếng Anh dự phòng.
- **Messenger** có Ruslin Liquid Glass, ẩn Meta AI, ẩn nút nổi “Tạo ảnh tức thì” ở danh sách chat, ẩn gợi ý gửi nhanh ảnh hoặc video gần nhất và mở liên kết Facebook trong ứng dụng Facebook khi có thể.

Nền AMOLED của Facebook và Instagram áp dụng khi ứng dụng dùng giao diện tối.

## Sử dụng với Morphe Desktop

1. Thêm `dist/Buwin-Patch-App.mpp` làm nguồn cục bộ trong Morphe Desktop. Tên tệp được giữ để các cấu hình hiện có tiếp tục hoạt động.
2. Mở tệp gốc theo bảng trên và kiểm tra nguồn **Ruslin**. Nếu Morphe vẫn hiển thị phiên bản cũ sau khi cập nhật bundle, đóng tất cả cửa sổ Morphe rồi mở lại.
3. Chọn bản vá và giữ kiến trúc `arm64-v8a`. Morphe có thể hiển thị thêm bản vá từ các nguồn khác đang bật.

## Build local

### Yêu cầu môi trường

- **JDK 21**
- **Android SDK** với platform `android-37.0` và `build-tools 37.0.0`
- **Morphe Desktop** (Patcher API `2.0.1`) cùng các thư viện Kotlin/Compose đã cache trong `~/.gradle/caches`
- Quá trình build chạy hoàn toàn offline/local, không yêu cầu đăng nhập GitHub.

### Build bundle cho bốn ứng dụng

```sh
python3 scripts/build.py --reuse-extensions tiktok instagram messenger
```

Lệnh trên dùng lại DEX của các extension không thay đổi từ bundle có checksum hợp lệ. Khi đổi mã extension, bỏ tên app đó khỏi danh sách. Để biên dịch từ đầu, chạy `python3 scripts/build.py` với đầy đủ thư viện đã cache, gồm `de.sciss:jump3r:1.0.5` cho TikTok.

Kết quả xuất ra tại `dist/Buwin-Patch-App.mpp`. Hỗ trợ các cờ `--apps <tên app...>`, `--patches-only`, `--skip-patches`.

## Kiểm tra và bảo trì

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

## Tài liệu và bản quyền

- Kiến trúc cô lập patch & xử lý giao diện kính: [docs/architecture.md](docs/architecture.md)
- Liquid Glass trên Instagram: [docs/instagram-liquid-glass.md](docs/instagram-liquid-glass.md)
- Quy trình nhập cập nhật HushFeed (TikTok): [docs/tiktok-upstream.md](docs/tiktok-upstream.md)
- Khóa commit nguồn upstream: [upstreams.lock.json](upstreams.lock.json)

Mỗi ứng dụng trong `apps/` đều giữ nguyên `LICENSE` và `NOTICE` của nguồn gốc; thông tin bản quyền cũng được đóng gói bên trong `buwin/licenses/` của file `.mpp`. Các remote upstream chỉ dùng để fetch cập nhật nguồn, không dùng để push dự án Ruslin.
