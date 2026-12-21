package app.morphe.extension.tiktok.settings;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import app.morphe.extension.shared.settings.BooleanSetting;
import app.morphe.extension.shared.settings.IntegerSetting;
import app.morphe.extension.tiktok.settings.preference.SettingsHeader;
import app.morphe.extension.tiktok.settings.preference.SettingsMenuPreference;
import app.morphe.extension.tiktok.settings.preference.SettingsMenuPreference.Icon;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;
import static app.morphe.extension.tiktok.settings.Settings.*;

/** HushFeed's native header, menu rows and switch styling with only the Ruslin controls. */
@SuppressWarnings("deprecation")
final class RuslinSettingsScreen extends LinearLayout {
    private final Activity host;
    private final ScrollView scroll;
    private final LinearLayout rows;
    private final TextView title;
    private int menuPosition;
    private boolean inSection;

    RuslinSettingsScreen(Activity host) {
        super(host);
        this.host = host;
        setTag(RuslinSettingsScreen.class);
        setOrientation(VERTICAL);
        LinearLayout toolbar = new LinearLayout(host);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("‹", 36, SettingsUi.textPrimary());
        back.setContentDescription("Quay lại");
        back.setGravity(Gravity.CENTER);
        back.setBackground(SettingsUi.groupedRow(host, true, true));
        back.setOnClickListener(v -> { if (!backToMenu()) host.finish(); });
        toolbar.addView(back, dp(52), dp(52));
        title = text("", 19, SettingsUi.textPrimary());
        title.setTypeface(Typeface.DEFAULT_BOLD);
        SettingsUi.markHeading(title);
        toolbar.addView(title, new LayoutParams(0, -2, 1));
        addView(toolbar, -1, -2);
        scroll = new ScrollView(host);
        rows = new LinearLayout(host);
        rows.setOrientation(VERTICAL);
        rows.setPadding(0, 0, 0, dp(32));
        scroll.addView(rows, -1, -2);
        addView(scroll, new LayoutParams(-1, 0, 1));
        menu();
    }

    private void menu() {
        inSection = false;
        title.setText("");
        rows.removeAllViews();
        rows.addView(new SettingsHeader(host).getView(null, rows), -1, -2);
        category("Giao diện", "Liquid Glass, thanh trạng thái và phông chữ", Icon.LAYOUT, () -> {
            toggle("Ruslin Liquid Glass", LIQUID_GLASS_BOTTOM_BAR).setEnabled(android.os.Build.VERSION.SDK_INT >= 33);
            if (android.os.Build.VERSION.SDK_INT < 33) note("Liquid Glass cần Android 13 trở lên.");
            toggle("Thanh trạng thái trong suốt", SEE_THROUGH_STATUS_BAR);
            toggle("Dùng phông chữ hệ thống", SYSTEM_FONT);
        });
        category("Chống lưu ảnh màn hình", "Làm mờ các nút khi không chạm vào màn hình", Icon.SCREEN_TIME, this::idle);
        category("Bảng tin", "Quảng cáo, nhận quà và thông báo đề xuất", Icon.FILTER, () -> {
            toggle("Chặn quảng cáo", REMOVE_ADS);
            toggle("Bỏ quảng cáo khởi động", SKIP_SPLASH_AD);
            toggle("Ẩn biểu tượng nhận quà", HIDE_HOMEPAGE_COIN);
            toggle("Ẩn CAPTCHA khi lướt video", HIDE_CAPTCHA_POPUPS);
            toggle("Chặn thông báo video đề xuất", BLOCK_SUGGESTED_VIDEO_NOTIFICATIONS);
        });
        category("Phát video", "Thanh tua, ảnh xem trước và tốc độ phát", Icon.PLAYBACK, () -> {
            toggle("Hiện thanh tua video", SHOW_SEEKBAR);
            toggle("Hiện ảnh xem trước khi tua", SHOW_SEEKBAR_THUMBNAIL);
            toggle("Ghi nhớ tốc độ phát", REMEMBER_SPEED);
            toggle("Tiếp tục phát sau khi cuộn", RESUME_VIDEO_AFTER_SCROLL);
        });
        category("Bài đăng và bình luận", "Ngày đăng, trạng thái theo dõi, sao chép và tải lên HD", Icon.COMMENTS, () -> {
            toggle("Hiện ngày đăng", ALWAYS_SHOW_PUBLISH_DATE);
            toggle("Hiện trạng thái theo dõi", SHOW_FOLLOW_STATUS);
            toggle("Sao chép bình luận không kèm tên", COPY_COMMENTS_WITHOUT_USERNAME);
            toggle("Luôn tải video lên HD", ALWAYS_UPLOAD_HD);
        });
        note("Cài đặt được lưu tự động. Mở lại TikTok để áp dụng đầy đủ.");
    }

    boolean backToMenu() {
        if (!inSection) return false;
        menu();
        scroll.post(() -> scroll.scrollTo(0, menuPosition));
        return true;
    }

    private void category(String name, String summary, Icon icon, Runnable populate) {
        SettingsMenuPreference item = new SettingsMenuPreference(host, name, summary, icon, null);
        View row = item.getView(null, rows);
        row.setBackground(SettingsUi.groupedRow(host, false, false));
        row.setOnClickListener(v -> {
            menuPosition = scroll.getScrollY();
            inSection = true;
            rows.removeAllViews();
            title.setText(name);
            populate.run();
            scroll.scrollTo(0, 0);
        });
        rows.addView(row, -1, -2);
    }

    private void idle() {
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
        note("Chạm vào màn hình để hiện lại các nút.");
    }

    private int dp(int value) { return SettingsUi.dp(host, value); }

    private TextView text(String label, int size, int color) {
        TextView view = new TextView(host);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private void note(String message) {
        TextView note = text(message, 14, SettingsUi.textSecondary());
        note.setPadding(dp(18), dp(16), dp(18), dp(12));
        rows.addView(note, -1, -2);
    }

    private Switch control(String label, boolean checked) {
        Switch view = new Switch(host);
        view.setText(label);
        view.setTextSize(16);
        view.setTextColor(SettingsUi.textPrimary());
        view.setMinHeight(dp(60));
        view.setPaddingRelative(dp(18), dp(12), dp(18), dp(12));
        view.setSwitchPadding(dp(16));
        view.setChecked(checked);
        SettingsUi.styleSwitch(view);
        view.setBackground(SettingsUi.groupedRow(host, false, false));
        rows.addView(view, -1, -2);
        return view;
    }

    private Switch toggle(String label, BooleanSetting setting) {
        Switch view = control(label, setting.get());
        view.setOnCheckedChangeListener((button, value) -> setting.save(value));
        return view;
    }

    private SeekBar slider(String label, IntegerSetting setting, int min, int max, String unit) {
        LinearLayout line = new LinearLayout(host);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(18), dp(18), dp(18), 0);
        line.addView(text(label, 16, SettingsUi.textPrimary()), new LayoutParams(0, -2, 1));
        TextView value = text(setting.get() + unit, 15, SettingsUi.heading());
        value.setPaddingRelative(dp(10), 0, 0, 0);
        line.addView(value);
        rows.addView(line, -1, -2);
        SeekBar bar = new SeekBar(host);
        bar.setContentDescription(label);
        bar.setMax(max - min);
        bar.setProgress(setting.get() - min);
        ColorStateList tint = ColorStateList.valueOf(SettingsUi.accent());
        bar.setProgressTintList(tint);
        bar.setThumbTintList(tint);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
            public void onProgressChanged(SeekBar bar, int position, boolean user) {
                value.setText((position + min) + unit);
                if (user) setting.save(position + min);
            }
        });
        rows.addView(bar, -1, dp(48));
        return bar;
    }
}
