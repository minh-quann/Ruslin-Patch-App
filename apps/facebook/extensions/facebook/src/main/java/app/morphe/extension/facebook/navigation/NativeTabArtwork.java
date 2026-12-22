/* Copyright 2026 Ruslin contributors. */
package app.morphe.extension.facebook.navigation;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Facebook tabs are custom Views, not ImageViews (584: X.2Bp owns its glyph). */
public final class NativeTabArtwork {
    private NativeTabArtwork() { }

    // Facebook 591 uses a profile thumbnail for the unselected bookmarks tab.
    // The glass layer tints the alpha mask, so that thumbnail becomes a solid disc.
    private static final int MENU_TAB = 0x7f0a033a;
    private static Drawable menu;

    private static Drawable menuIcon(View view) {
        int size = Math.max(1, Math.round(26 * view.getResources().getDisplayMetrics().density));
        if (menu != null && menu.getIntrinsicWidth() == size) return menu;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.scale(size / 26f, size / 26f);
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int y = 5; y <= 21; y += 8) {
            canvas.drawRoundRect(0.5f, y - 1.2f, 25.5f, y + 1.2f, 1.2f, 1.2f, ink);
        }
        menu = new BitmapDrawable(view.getResources(), bitmap);
        return menu;
    }

    public static Drawable drawable(View view) {
        for (View node = view; node != null; ) {
            if (node.getId() == MENU_TAB) return menuIcon(node);
            android.view.ViewParent parent = node.getParent();
            node = parent instanceof View ? (View) parent : null;
        }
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
