/* Copyright 2026 Ruslin contributors. */
package app.morphe.extension.facebook.navigation;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import app.morphe.extension.facebook.glass.NativeGlassRenderer;
import app.morphe.extension.facebook.settings.Settings;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.HushfacebookPause;

public final class NativeGlassBar {
    private NativeGlassBar() { }
    public static boolean isGlass() {
        return Build.VERSION.SDK_INT >= 31 && Utils.settingsReady()
                && Settings.LIQUID_GLASS.get() && !HushfacebookPause.isPaused();
    }
    public static int heightSpec(View bar, int spec) {
        return isGlass() ? View.MeasureSpec.makeMeasureSpec(
                Math.round(80 * bar.getResources().getDisplayMetrics().density),
                View.MeasureSpec.getMode(spec)) : spec;
    }
    public static void touch(View bar, MotionEvent event) {
        if (isGlass()) NativeGlassRenderer.touch(bar, event);
    }
    public static boolean consumeTouch(View bar, MotionEvent event) {
        return isGlass() && NativeGlassRenderer.consumeTouch(bar, event);
    }
    public static void prepare(View bar) {
        if (bar == null) return;
        if (isGlass()) NativeGlassRenderer.attach(bar);
        else NativeGlassRenderer.release(bar);
    }
    public static void draw(View bar, Canvas canvas) {
        if (isGlass()) NativeGlassRenderer.draw(bar, canvas, 0, false);
    }
    public static void release(View bar) { NativeGlassRenderer.release(bar); }

    /** Reversible container chrome suppression. Never alter icon/badge Drawable fields or Paths. */
    public static final class SurfaceState {
        private final WeakReference<View> view;
        private Drawable background;
        private Drawable foreground;
        private final boolean clipChildren;
        private final boolean clipPadding;
        private final ArrayList<PaintState> paints = new ArrayList<>();
        private final ArrayList<ForegroundState> customForegrounds = new ArrayList<>();

        public SurfaceState(View container, boolean selectedLine) {
            view = new WeakReference<>(container);
            background = container.getBackground();
            foreground = container.getForeground();
            clipChildren = container instanceof ViewGroup && ((ViewGroup) container).getClipChildren();
            clipPadding = container instanceof ViewGroup && ((ViewGroup) container).getClipToPadding();
            // Facebook's LinearLayout base overrides setForeground but not getForeground.
            // Its private drawable is drawn in dispatchDraw, outside View's foreground API.
            // Inspect only classes defining that setter, never native tab glyph fields.
            for (Class<?> type = container.getClass(); type != null && type != View.class; type = type.getSuperclass()) {
                try { type.getDeclaredMethod("setForeground", Drawable.class); }
                catch (NoSuchMethodException ignored) { continue; }
                for (Field field : type.getDeclaredFields()) {
                    if (!Drawable.class.isAssignableFrom(field.getType())
                            || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                    try {
                        field.setAccessible(true);
                        customForegrounds.add(new ForegroundState(container, field));
                    } catch (RuntimeException ignored) { }
                }
            }
            // Only TabBarContainerLayout draws a selection line in Paint fields. Its
            // ancestors may own unrelated text, images or state; leave their fields alone.
            if (selectedLine) {
                Class<?> type = container.getClass();
                while (type != null && type != View.class) {
                    for (Field field : type.getDeclaredFields()) {
                        if (!Paint.class.isAssignableFrom(field.getType())
                                || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                        try {
                            field.setAccessible(true);
                            Paint paint = (Paint) field.get(container);
                            if (paint != null) paints.add(new PaintState(paint));
                        } catch (ReflectiveOperationException | RuntimeException ignored) { }
                    }
                    type = type.getSuperclass();
                }
            }
        }
        public void apply() {
            View container = view.get();
            if (container == null) return;
            if (container.getBackground() != null) background = container.getBackground();
            if (container.getForeground() != null) foreground = container.getForeground();
            container.setBackground(null);
            if (customForegrounds.isEmpty()) container.setForeground(null);
            for (ForegroundState state : customForegrounds) state.apply();
            if (container instanceof ViewGroup) {
                ((ViewGroup) container).setClipChildren(false);
                ((ViewGroup) container).setClipToPadding(false);
            }
            for (PaintState state : paints) state.apply();
        }
        public void restore() {
            View container = view.get();
            if (container == null) return;
            if (container.getBackground() == null) container.setBackground(background);
            if (customForegrounds.isEmpty() && container.getForeground() == null) container.setForeground(foreground);
            for (ForegroundState state : customForegrounds) state.restore();
            if (container instanceof ViewGroup) {
                ((ViewGroup) container).setClipChildren(clipChildren);
                ((ViewGroup) container).setClipToPadding(clipPadding);
            }
            for (PaintState state : paints) state.restore();
        }
    }
    private static final class ForegroundState {
        final WeakReference<View> view;
        final Field field;
        Drawable drawable;
        int alpha;
        ForegroundState(View view, Field field) { this.view = new WeakReference<>(view); this.field = field; }
        void apply() {
            try {
                View target = view.get();
                if (target == null) return;
                Drawable current = (Drawable) field.get(target);
                if (current != drawable) {
                    restore();
                    drawable = current;
                    alpha = current == null ? 0 : current.getAlpha();
                } else if (current != null && current.getAlpha() != 0) alpha = current.getAlpha();
                if (current != null) current.setAlpha(0);
            } catch (IllegalAccessException ignored) { }
        }
        void restore() { if (drawable != null && drawable.getAlpha() == 0) drawable.setAlpha(alpha); }
    }
    private static final class PaintState {
        final Paint paint;
        int alpha;
        PaintState(Paint paint) { this.paint = paint; alpha = paint.getAlpha(); }
        void apply() {
            if (paint.getAlpha() != 0) alpha = paint.getAlpha();
            paint.setAlpha(0);
        }
        void restore() { if (paint.getAlpha() == 0) paint.setAlpha(alpha); }
    }
}
