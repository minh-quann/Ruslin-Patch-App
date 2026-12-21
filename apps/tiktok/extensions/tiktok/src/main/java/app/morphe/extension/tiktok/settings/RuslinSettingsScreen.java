package app.morphe.extension.tiktok.settings;

import android.app.Activity;
import android.graphics.Typeface;
import android.widget.*;
import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.IntegerSetting;
import static app.morphe.extension.tiktok.settings.Settings.*;

final class RuslinSettingsScreen extends ScrollView {
    private final LinearLayout rows;

    RuslinSettingsScreen(Activity host) {
        super(host);
        rows = new LinearLayout(host);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(20), dp(12), dp(20), dp(28));
        addView(rows);
        label("‹   Quay lại", 16, 0xff80e6db).setOnClickListener(v -> host.finish());
        label("Ruslin", 28, 0xffffffff);
        label("Thay đổi được lưu tự động. Mở lại TikTok để áp dụng đầy đủ.", 14, 0xffbec1cc);
        section("Giao diện");
        toggle("Ruslin Liquid Glass", LIQUID_GLASS_BOTTOM_BAR)
                .setEnabled(android.os.Build.VERSION.SDK_INT >= 33);
        if (android.os.Build.VERSION.SDK_INT < 33) label("Liquid Glass cần Android 13 trở lên.", 14, 0xffbec1cc);
        toggle("Thanh trạng thái trong suốt", SEE_THROUGH_STATUS_BAR);
        toggle("Dùng phông chữ hệ thống", SYSTEM_FONT);
        section("Chống lưu ảnh màn hình");
        slider("Độ hiển thị khi làm mờ", FADE_CONTROLS_OPACITY, 0, 100, "%");
        Switch dim = control("Làm mờ khi không chạm", !"off".equals(BURN_IN_GUARD.get()));
        SeekBar timeout = slider("Thời gian chờ", BURN_IN_IDLE_TIMEOUT, 1, 10, " giây");
        SeekBar opacity = slider("Độ hiển thị khi không chạm", BURN_IN_IDLE_LEVEL, 0, 100, "%");
        timeout.setEnabled(dim.isChecked());
        opacity.setEnabled(dim.isChecked());
        dim.setOnCheckedChangeListener((button, on) -> {
            BURN_IN_GUARD.save(on ? "dim" : "off");
            timeout.setEnabled(on);
            opacity.setEnabled(on);
        });
        section("Bảng tin");
        toggle("Chặn quảng cáo", REMOVE_ADS);
        toggle("Bỏ quảng cáo khởi động", SKIP_SPLASH_AD);
        toggle("Ẩn biểu tượng nhận quà", HIDE_HOMEPAGE_COIN);
        toggle("Ẩn CAPTCHA khi lướt video", HIDE_CAPTCHA_POPUPS);
        toggle("Chặn thông báo video đề xuất", BLOCK_SUGGESTED_VIDEO_NOTIFICATIONS);
        section("Video và bình luận");
        toggle("Hiện thanh tua video", SHOW_SEEKBAR);
        toggle("Hiện ảnh xem trước khi tua", SHOW_SEEKBAR_THUMBNAIL);
        toggle("Ghi nhớ tốc độ phát", REMEMBER_SPEED);
        toggle("Tiếp tục phát sau khi cuộn", RESUME_VIDEO_AFTER_SCROLL);
        toggle("Sao chép bình luận không kèm tên", COPY_COMMENTS_WITHOUT_USERNAME);
        toggle("Hiện ngày đăng", ALWAYS_SHOW_PUBLISH_DATE);
        toggle("Hiện trạng thái theo dõi", SHOW_FOLLOW_STATUS);
        toggle("Luôn tải video lên HD", ALWAYS_UPLOAD_HD);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView label(String text, int size, int color) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, dp(12), 0, dp(10));
        rows.addView(view);
        return view;
    }

    private void section(String title) {
        label(title, 17, 0xff80e6db).setTypeface(Typeface.DEFAULT_BOLD);
    }

    private Switch control(String title, boolean value) {
        Switch view = new Switch(getContext());
        view.setText(title);
        view.setTextSize(16);
        view.setTextColor(0xfff4f5fa);
        view.setMinHeight(dp(52));
        view.setSwitchPadding(dp(12));
        view.setChecked(value);
        rows.addView(view, -1, -2);
        return view;
    }

    private Switch toggle(String title, BooleanSetting setting) {
        Switch view = control(title, setting.get());
        view.setOnCheckedChangeListener((button, value) -> setting.save(value));
        return view;
    }

    private SeekBar slider(String title, IntegerSetting setting, int min, int max, String unit) {
        TextView value = label(title + " · " + setting.get() + unit, 15, 0xfff4f5fa);
        SeekBar bar = new SeekBar(getContext());
        bar.setContentDescription(title);
        bar.setMax(max - min);
        bar.setProgress(setting.get() - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
            public void onProgressChanged(SeekBar bar, int position, boolean user) {
                value.setText(title + " · " + (position + min) + unit);
                if (user) setting.save(position + min);
            }
        });
        rows.addView(bar, -1, dp(48));
        return bar;
    }
}
