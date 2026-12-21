# Ruslin-Patch-App

- Khi build hoặc cập nhật bundle Ruslin, ghi đè đúng `dist/Buwin-Patch-App.mpp` mà Morphe đang dùng. Không tạo thêm file `.mpp` ở đường dẫn hoặc tên khác.
- Cập nhật `dist/Buwin-Patch-App.mpp.sha256` và chạy `sha256sum -c Buwin-Patch-App.mpp.sha256` từ thư mục `dist` trước khi báo xong.
- Chỉ tạo APK hoặc giữ file chẩn đoán khi người dùng yêu cầu. Dọn các file tạm do mình tạo sau khi kiểm tra.
