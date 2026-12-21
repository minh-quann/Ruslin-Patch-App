/* Copyright 2026 Ruslin contributors. */
package app.hushgram.extension.instagram.navigation;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Native Instagram tab artwork, including the full-color profile image. */
public final class NativeTabArtwork {
    private NativeTabArtwork() { }

    /** Identify by resource name, so hiding or reordering tabs never tints a different slot. */
    public static boolean isProfileTab(View view) {
        if (view == null || view.getId() == View.NO_ID) return false;
        try {
            String name = view.getResources().getResourceEntryName(view.getId());
            return "profile_tab".equals(name) || "profile_tab_layout".equals(name)
                    || "profile_tab_icon_view".equals(name);
        } catch (android.content.res.Resources.NotFoundException missing) { return false; }
    }

    /** Prefer the profile photo itself over its dropdown, notification dot or badge. */
    public static View profileImage(View tab) {
        if (!isProfileTab(tab)) return null;
        int id = tab.getResources().getIdentifier("profile_tab_icon_view", "id", tab.getContext().getPackageName());
        return id == 0 ? null : tab.findViewById(id);
    }

    /** Reuse a stable frame, but notice asynchronous updates inside the same native Drawable. */
    public static Bitmap reuseUnchanged(Bitmap previous, Bitmap fresh) {
        if (previous != null && !previous.isRecycled() && previous != fresh
                && previous.getWidth() == fresh.getWidth() && previous.getHeight() == fresh.getHeight()
                && previous.sameAs(fresh)) {
            fresh.recycle();
            return previous;
        }
        return fresh;
    }

    public static Drawable drawable(View view) {
        if (view instanceof ImageView) return ((ImageView) view).getDrawable();
        Drawable fallback = null;
        for (Class<?> type = view.getClass(); type != null && type != View.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!Drawable.class.isAssignableFrom(field.getType()) || Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    Drawable candidate = (Drawable) field.get(view);
                    if (candidate == null || candidate == view.getBackground() || candidate == view.getForeground()) continue;
                    if (candidate.getCallback() == view) return candidate;
                    if (fallback == null && candidate.getIntrinsicWidth() > 0 && candidate.getIntrinsicHeight() > 0) fallback = candidate;
                } catch (ReflectiveOperationException | RuntimeException ignored) { }
            }
        }
        return fallback;
    }

    public static Bitmap snapshot(Drawable drawable, int fallbackSize) {
        int width = drawable.getIntrinsicWidth();
        int height = drawable.getIntrinsicHeight();
        if (width <= 0) width = Math.max(1, fallbackSize);
        if (height <= 0) height = Math.max(1, fallbackSize);
        // Glyphs are small. An unexpected drawable must never allocate a full-screen bitmap.
        width = Math.min(width, 256);
        height = Math.min(height, 256);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Rect bounds = drawable.copyBounds();
        try {
            drawable.setBounds(0, 0, width, height);
            drawable.draw(new Canvas(bitmap));
        } finally { drawable.setBounds(bounds); }
        return bitmap;
    }
}
