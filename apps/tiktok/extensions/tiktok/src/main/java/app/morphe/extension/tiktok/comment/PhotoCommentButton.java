package app.morphe.extension.tiktok.comment;

import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.reflect.Method;

/** Adds a shortcut to TikTok's own picker in the collapsed 48.3.3 comment panel. */
public final class PhotoCommentButton {
    private static final int ACTIONS = 0x7f0a37d4;
    private static final int STICKERS = 0x7f0a3f98;
    private static final int MENTION = 0x7f0a3e8e;
    private static final int PROMPT = 0x7f0a1888;

    public static void attach(Object panel, View root) {
        if (root == null) return;
        root.post(() -> {
            View row = root.findViewById(ACTIONS);
            View prompt = root.findViewById(PROMPT);
            if (!(row instanceof LinearLayout) || !(prompt instanceof TextView)) return;
            LinearLayout actions = (LinearLayout) row;
            if (actions.findViewById(STICKERS) == null || actions.findViewById(MENTION) == null) return;
            // Leave existing native photo buttons and alternative toolbars alone.
            for (int i = 0; i < actions.getChildCount(); i++) {
                View child = actions.getChildAt(i);
                if (child.getVisibility() == View.VISIBLE && child.getId() != STICKERS
                        && child.getId() != MENTION) return;
            }
            final Method open;
            try {
                open = panel.getClass().getMethod("XY1");
            } catch (ReflectiveOperationException | SecurityException unavailable) {
                return;
            }
            ImageView button = new ImageView(root.getContext());
            button.setImageResource(android.R.drawable.ic_menu_gallery);
            button.setColorFilter(((TextView) prompt).getCurrentTextColor());
            button.setContentDescription("Bình luận bằng ảnh");
            int size = Math.round(36 * root.getResources().getDisplayMetrics().density);
            int pad = size / 6;
            button.setPadding(pad, pad, pad, pad);
            button.setOnClickListener(v -> {
                if (!prompt.isEnabled() || !prompt.isShown()) return;
                try {
                    open.invoke(panel);
                } catch (ReflectiveOperationException | RuntimeException unavailable) {
                    Toast.makeText(v.getContext(), "TikTok chưa mở được trình chọn ảnh", Toast.LENGTH_SHORT).show();
                }
            });
            actions.addView(button, 0, new LinearLayout.LayoutParams(size, size));
        });
    }
}
