# Cập nhật HushFeed trong Ruslin Patch App

`upstreams.lock.json` ghi commit HushFeed làm nền cho `apps/tiktok`. Nhập các thay đổi từ đúng commit đó tới commit mới để Git có thể giữ phần burn-in và thanh tab Ruslin khi cả hai bên cùng sửa một file.

Từ thư mục gốc của Ruslin Patch App, bắt đầu trên một nhánh riêng với working tree sạch:

```sh
git switch -c tiktok/update-hushfeed
git fetch https://github.com/SysAdminDoc/HushFeed.git main
old=$(python3 -c 'import json; print(next(x["commit"] for x in json.load(open("upstreams.lock.json")) if x["app"] == "tiktok"))')
new=$(git rev-parse FETCH_HEAD)
git diff --binary --full-index "$old" "$new" -- . \
  ':(exclude).github' ':(exclude).gitignore' ':(exclude).gitattributes' \
  > /tmp/buwin-hushfeed-update.patch
git apply --3way --directory=apps/tiktok /tmp/buwin-hushfeed-update.patch
```

Xử lý các file báo xung đột trước khi cập nhật commit TikTok trong lockfile. Các file Liquid Glass gốc đã bị xóa, nên bỏ các thay đổi upstream chỉ dành cho renderer kính cũ. Các điểm cần kiểm tra khi merge gồm `VideoOverlayHider`, cài đặt burn-in, và hook thanh tab trong `NativeBottomBarHooks.kt`. `SeeThroughStatusBar.java` lấy từ HushFeed.

Build MPP chung, kiểm tra TikTok đúng version trong Morphe, rồi vá APK gốc. Trên Android 13 trở lên kiểm tra thanh đen, khoảng đệm dưới, kéo chuyển tab, burn-in, phát video và fill dưới đồng hồ.
