package app.morphe.extension.tiktok.comment;

import android.view.View;
import android.view.ViewTreeObserver;

/** Keep TikTok's own photo action and click listener in both 48.3.3 comment toolbars. */
public final class PhotoCommentButton implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnGlobalLayoutListener {
    private static final int PHOTO = 0x7f0a4062;
    private static final int PHOTO_SLOT = 0x7f0a39f3;
    private final View icon;
    private final View slot;

    private PhotoCommentButton(View icon, View slot) {
        this.icon = icon;
        this.slot = slot;
    }

    public static void attach(View root) {
        if (root == null) return;
        // The composer has a second, inactive copy of the icon outside the real slot.
        View slot = root.findViewById(PHOTO_SLOT);
        if (slot == null) return;
        View icon = slot.findViewById(PHOTO);
        if (icon == null || icon.getParent() != slot) return;
        PhotoCommentButton binding = new PhotoCommentButton(icon, slot);
        slot.addOnAttachStateChangeListener(binding);
        if (slot.isAttachedToWindow()) binding.onViewAttachedToWindow(slot);
    }

    @Override public void onViewAttachedToWindow(View view) {
        slot.getViewTreeObserver().addOnGlobalLayoutListener(this);
        slot.post(this::onGlobalLayout);
    }

    @Override public void onViewDetachedFromWindow(View view) {
        ViewTreeObserver observer = slot.getViewTreeObserver();
        if (observer.isAlive()) observer.removeOnGlobalLayoutListener(this);
    }

    @Override public void onGlobalLayout() {
        if (!slot.isAttachedToWindow() || !icon.isEnabled()
                || (!icon.hasOnClickListeners() && !slot.hasOnClickListeners())) return;
        // TikTok resets both flags after binding a post and after switching input modes.
        if (slot.getVisibility() != View.VISIBLE) slot.setVisibility(View.VISIBLE);
        if (icon.getVisibility() != View.VISIBLE) icon.setVisibility(View.VISIBLE);
    }
}
