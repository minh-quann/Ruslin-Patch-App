/* Copyright 2026 Buwin contributors. */
package app.morphe.extension.facebook.navigation;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.ContextWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.Rect;
import android.view.Window;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.WeakHashMap;

/** Gives the Compose detector one uninterrupted stream before native pagers see it. */
public final class NativeGlassTouchDispatcher {
    public interface Receiver { boolean dispatch(MotionEvent event); }
    private static final WeakHashMap<Window, WeakReference<Bridge>> WINDOWS = new WeakHashMap<>();
    private static final WeakHashMap<View, WeakReference<Window>> ROOTS = new WeakHashMap<>();
    private NativeGlassTouchDispatcher() { }

    public static void register(Window window) {
        if (window != null) ROOTS.put(window.getDecorView().getRootView(), new WeakReference<>(window));
    }
    private static Window window(View view) {
        Window found = window(view.getContext());
        if (found != null) return found;
        WeakReference<Window> reference = ROOTS.get(view.getRootView());
        return reference == null ? null : reference.get();
    }

    /** The mirror owns the pointer stream, so Facebook never receives a native hold. */
    public static boolean customizeTab(View tab) {
        if (!tab.isAttachedToWindow() || !tab.isShown() || !tab.hasWindowFocus()) return false;
        if (tab.isLongClickable() && tab.performLongClick()) return true;
        // Some tabs lack a context menu. Use the same internal screen as Settings.
        Window host = window(tab);
        Activity owner = host == null ? null : activity(host.getContext());
        if (owner == null || owner.isFinishing() || owner.isDestroyed()) return false;
        Intent intent = new Intent().setClassName(owner,
                "com.facebook.navigation.tabbar.ui.tabcustomization.TabCustomizationSettingsActivity")
                .putExtra("tab_hiding_settings_source", "SETTINGS")
                .putExtra("extra_launch_uri", "fbinternal://tab_hiding_settings/");
        try {
            owner.startActivity(intent);
            return true;
        } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    public static void attach(View view, Receiver receiver) {
        Window window = window(view);
        if (window != null) attach(window, receiver);
    }
    public static void detach(View view, Receiver receiver) {
        Window window = window(view);
        WeakReference<Bridge> reference = window == null ? null : WINDOWS.get(window);
        Bridge bridge = reference == null ? null : reference.get();
        if (bridge != null) {
            bridge.receivers.removeIf(item -> item.get() == null || item.get() == receiver);
            bridge.uninstallIfIdle();
        }
    }
    static void attach(Window window, Receiver receiver) {
        WeakReference<Bridge> reference = WINDOWS.get(window);
        Bridge bridge = reference == null ? null : reference.get();
        if (bridge == null) {
            Window.Callback inner = window.getCallback();
            if (inner == null) return;
            bridge = new Bridge(window, inner);
            Bridge bound = bridge;
            bridge.callback = (Window.Callback) Proxy.newProxyInstance(Window.Callback.class.getClassLoader(),
                    new Class<?>[]{Window.Callback.class}, (proxy, method, args) -> {
                        if ("dispatchTouchEvent".equals(method.getName()) && args != null
                                && args.length == 1 && args[0] instanceof MotionEvent event
                                && bound.dispatch(event)) return true;
                        try { return method.invoke(inner, args); }
                        catch (InvocationTargetException error) { throw error.getCause(); }
                    });
            window.setCallback(bridge.callback);
            WINDOWS.put(window, new WeakReference<>(bridge));
        }
        for (WeakReference<Receiver> item : bridge.receivers) if (item.get() == receiver) return;
        bridge.receivers.add(new WeakReference<>(receiver));
    }

    /** A sheet/menu drawn above the tabs keeps the DOWN, even if the bar remains shown. */
    public static boolean covered(View view, int screenX, int screenY) {
        View branch = view;
        int[] budget = {256};
        Rect bounds = new Rect();
        while (branch.getParent() instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) branch.getParent();
            int own = parent.indexOfChild(branch);
            for (int i = parent.getChildCount() - 1; i >= 0; i--) {
                View sibling = parent.getChildAt(i);
                if (sibling == branch || sibling.getZ() < branch.getZ()
                        || (sibling.getZ() == branch.getZ() && i <= own)) continue;
                if (blocksTouch(sibling, screenX, screenY, bounds, budget)) return true;
            }
            branch = parent;
        }
        return false;
    }
    private static boolean blocksTouch(View view, int x, int y, Rect bounds, int[] budget) {
        if (--budget[0] < 0 || !view.isShown() || view.getAlpha() <= 0.01f
                || !view.getGlobalVisibleRect(bounds) || !bounds.contains(x, y)) return false;
        if (view.isClickable() || view.isLongClickable() || view.canScrollVertically(-1)
                || view.canScrollVertically(1) || view.canScrollHorizontally(-1)
                || view.canScrollHorizontally(1)) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                if (blocksTouch(group.getChildAt(i), x, y, bounds, budget)) return true;
            }
        }
        return false;
    }

    private static Window window(Context context) {
        Activity activity = activity(context);
        return activity == null ? null : activity.getWindow();
    }
    private static Activity activity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity activity) return activity;
            Context base = ((ContextWrapper) context).getBaseContext();
            if (base == context) break;
            context = base;
        }
        return context instanceof Activity activity ? activity : null;
    }
    private static final class Bridge {
        final WeakReference<Window> window;
        final Window.Callback original;
        Window.Callback callback;
        final ArrayList<WeakReference<Receiver>> receivers = new ArrayList<>();
        Bridge(Window window, Window.Callback original) {
            this.window = new WeakReference<>(window);
            this.original = original;
        }
        void uninstallIfIdle() {
            receivers.removeIf(item -> item.get() == null);
            Window target = window.get();
            if (!taken && receivers.isEmpty() && target != null && target.getCallback() == callback) {
                target.setCallback(original);
                WINDOWS.remove(target);
            }
        }
        WeakReference<Receiver> gesture = new WeakReference<>(null);
        boolean taken;
        boolean dispatch(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                taken = false;
                gesture.clear();
                for (int i = receivers.size() - 1; i >= 0; i--) {
                    Receiver receiver = receivers.get(i).get();
                    if (receiver == null) { receivers.remove(i); continue; }
                    if (receiver.dispatch(event)) {
                        taken = true;
                        gesture = new WeakReference<>(receiver);
                        return true;
                    }
                }
                return false;
            }
            if (!taken) return false;
            try {
                Receiver receiver = gesture.get();
                if (receiver != null) receiver.dispatch(event);
                return true;
            } finally {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    taken = false;
                    gesture.clear();
                    uninstallIfIdle();
                }
            }
        }
    }
}
