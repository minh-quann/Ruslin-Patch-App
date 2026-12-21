# Kiến trúc Ruslin Patch App

Repo giữ năm dự án dưới `apps/`. Các thư mục là mã nguồn thật đã nhập vào Git, không phải submodule và không phụ thuộc vào thư mục Honor cũ khi build. `upstreams.lock.json` ghi URL và commit nhập; LICENSE/NOTICE của từng nguồn được giữ nguyên.

## Bundle chung

`scripts/build.py` biên dịch patch Kotlin sang namespace riêng `app.buwin.bundle.<app>` trong thư mục build. Các namespace runtime trong APK và khóa SharedPreferences giữ nguyên. Helper `app.morphe.util` cũng được cô lập theo app.

Các extension nằm trong `extensions/<app>/<payload>.mpe` của một MPP. Vì vậy Facebook và TikTok có thể dùng các phiên bản shared runtime khác nhau mà không đè entry `shared.mpe` của nhau. Patcher chỉ nạp closure phụ thuộc của app được chọn. Một bộ classes JVM và một `classes.dex` của patch được dựng cùng nguồn; không ghép bytecode patch từ các MPP tải sẵn.

TikTok còn một helper không dùng được viết cho API patcher cũ; generator bỏ helper đó và bộ sinh catalog upstream khỏi bản compile. Overload thêm smali được chuyển sang API có chỉ số chèn rõ ràng. Các chế độ tràn viền/nền đen, thông số kính và hook video của TikTok/Facebook giữ cách xử lý riêng.

## Core giao diện kính chung

Facebook/Messenger dùng `RegularGlassAppearance` và `RegularGlassTransition`: thanh kính tự theo trạng thái sáng/tối của app, không có công tắc hoặc menu chọn mode riêng. Facebook đọc đáp án native `DarkMode`; Messenger ưu tiên đáp án bộ điều khiển dark mode của app khi hook đó có mặt, nếu chưa có thì đọc theme của context thanh tab (`isLightTheme`) rồi mới fallback cấu hình context đó. Không lấy uiMode từ application context để áp lên mọi Activity.

Màu ảnh/video phía dưới không được đảo chế độ kính. Đã bỏ probe luminance/readback và bỏ helper lưu lựa chọn thủ công khỏi runtime hai app. Khóa cấu hình thủ công cũ bị bỏ qua. Icon và tint chuyển đồng bộ 250 ms, tạm dừng khi chạm và chờ 700 ms sau nhả; shadow/reflection theo cùng polarity. Accent Facebook vẫn giữ. Native backdrop, video và spring/gesture không đổi. TikTok tiếp tục dùng chính sách cũ và payload byte-identical trong bundle này.

## Hình học outline Messenger

Outline tự vẽ dùng cùng canvas/aspect và bounding box nét với glyph đặc native. Vector được căn trước rasterization, cache theo slot/kích thước/vùng nét và chấp nhận sai số anti-aliasing một pixel. Không đổi cơ chế cả hàng glyph đặc phía dưới lens: icon kính đi ngang qua vẫn đặc lên. Lỗi canvas đã được tái hiện bằng fixture; chưa xác nhận nó giải quyết nguyên nhân pill giãn ngang. Audit gesture tại `outputs/PHAN-TICH-PILL-KYANT0.md` trong workspace chỉ ra khác biệt giữa full-bar DOWN tuyệt đối và click/drag của Kyant0 gốc; chưa áp dụng một sửa motion chưa kiểm chứng.

## Messenger

- Messenger chỉ có Ruslin Liquid Glass và Hide Meta AI. Cả hai được chọn mặc định trong Morphe.
- Dựa trên renderer Facebook nhưng là bản thích nghi độc lập trong module Messenger; dùng chung core màu icon, không dùng chung chính sách viewport.
- Trên APK Messenger 584.1 thật, ImageView có thể chỉ là hit target: `ComponentHost` giữ glyph trong sparse mount store, bọc bằng image drawable có matrix riêng. Adapter đọc một tầng mount store → array/list → mount content, ghép bounds với slot và lấy `getCurrent()` để snapshot glyph gốc; không dùng tên class/field bị obfuscate. Chỉ nhận drawable callback đúng host, bỏ background, label và mount đã tháo.
- Lấy mask glyph trước khi tint, kể cả drawable đang alpha 0 hoặc ImageView tự vẽ mà không trả drawable. Không cache ảnh trống, không đổi thứ tự slot khi một icon chưa sẵn sàng, giữ icon cũ trong lúc đợi artwork mới. Khôi phục toàn bộ alpha/background/foreground sau khi lấy ảnh. Log chỉ ghi số lượng glyph/mount để phân biệt lỗi nguồn artwork với lỗi renderer.
- Snapshot glyph Messenger ưu tiên `ConstantState.newDrawable().mutate()` để không đổi drawable đang mounted. Với glyph không clone được, callback tạm ngắt trong snapshot đồng bộ trên UI thread, rồi bounds/alpha/callback được khôi phục kể cả khi vẽ lỗi. Remount có pixel giống ảnh cũ giữ nguyên bitmap và danh sách Compose; ảnh trùng mới tạo được giải phóng. Ảnh native thực sự đổi vẫn cập nhật. Kiểm thử host xác nhận remount giống nhau không thay texture/list, thay một glyph không dựng lại outline độc lập. Mã spring/gesture và payload Facebook/TikTok giữ nguyên trong lượt tối ưu này. Chưa xác nhận độ mượt bản mới trên điện thoại đã cài lại.
- Glyph native Messenger đang dùng dạng đặc. Hàng bốn tab 584.1 dùng outline vẽ riêng cho Chats/People/Notifications, không khoét bitmap đặc. Outline dùng cùng kích thước bitmap, aspect ratio và bounding box alpha với glyph đặc, không ép bitmap về hình vuông hoặc giữ padding riêng của bộ path 24×24. Cache theo slot/kích thước/vùng nét; không vẽ lại mỗi frame. Kiểm thử trước sửa tái hiện fixture glyph 40×64 tạo outline 64×64; kiểm thử mới đối chiếu canvas, vùng nét và tâm ở ba tỉ lệ (cho phép sai số biên anti-aliasing 1 pixel). Cơ chế cả hàng glyph đặc bên dưới kính và mức phóng đại gốc được giữ nguyên: icon kính đi ngang qua vẫn đặc lên. Bố cục khác giữ glyph native để tránh gán nhầm biểu tượng. Lớp thường dùng outline, lớp active nằm trong lens dùng mask đặc gốc. Nét đã mảnh như Menu giữ nguyên; bitmap active không bị sửa.
- Chỉ nhận diện hàng Litho ở đáy có 2–7 ImageView tab có thao tác và trạng thái chọn, nằm cuối LinearLayout dọc. Hình dạng này được quan sát trên Messenger 585 đang cài; bản APK 584.1 có kiểm tra patch riêng. Các bố cục không nhận diện được được giữ nguyên.
- Toàn hàng Litho gốc có alpha 0. Kính được gắn vào overlay của container cha, tránh kéo nền mounted drawable của Litho vào vùng xung quanh viên thuốc. Danh sách tab, listener và accessibility gốc được giữ.
- Content sibling mở rộng phía sau kính bằng base height/margin riêng. Với child có weight và height 0, phải cấp base height bằng phần dự trữ để LinearLayout đo đúng. Scroll padding không cộng dồn và được khôi phục khi tắt.
- TextureView giữ đường vẽ GPU; SurfaceView dùng PixelCopy bất đồng bộ, chỉ một request cho mỗi producer đang hoạt động và không ép thumbnail kích thước thấp. TextView và nội dung Litho an toàn được ghi lại bằng cách vẽ native. Không scale Activity hoặc các player.
- Chỉ capsule nhận thao tác đổi tab; vùng trong suốt ngoài capsule chuyển thao tác về content native. Sheet nằm phía trên vẫn giữ quyền nhận touch.
- Pause Activity, detach hoặc tắt công tắc sẽ tháo host, khôi phục alpha/chiều cao/margin/padding và callback touch.

## Instagram và Telegram

Mục cài đặt đổi thành Ruslin; package, khóa cấu hình và thông tin ghi nhận nguồn giữ nguyên. Instagram dùng renderer Compose/Kyant của Facebook khi bật Liquid glass trên Android 12+; xem `instagram-liquid-glass.md`. Telegram chưa có kính.

Một lỗi hợp đồng upstream của Telegram được sửa: `ProxyPromotions.isSponsoredProxyDialog` phải public static, đúng như patch kiểm tra và viết lại. Bản build D8 giữ quyền truy cập Java thật nên package-private làm patch mặc định dừng.

Instagram yêu cầu build identity trong manifest. Bundle Ruslin ghi các digest nguồn, catalog và công cụ local theo schema hg1 mà runtime này hiểu. Đây là định danh build local của Ruslin, không phải chứng nhận phát hành HushGram. Chi tiết nằm trong `buwin/canonical-inputs.json` của MPP.
