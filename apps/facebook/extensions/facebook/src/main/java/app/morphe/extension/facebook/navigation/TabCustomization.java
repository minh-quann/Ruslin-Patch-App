package app.morphe.extension.facebook.navigation;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;

/** Recover a settings tap only when Facebook leaves the same row under the finger. */
public final class TabCustomization {
    private static final String SCREEN = "com.facebook.navigation.tabbar.ui.tabcustomization.";
    private final Activity activity;
    private final View root;
    private final int slop;
    private float x, y;
    private long down;
    private int generation;
    private boolean tracking;

    private TabCustomization(Activity activity) {
        this.activity = activity;
        root = activity.getWindow().getDecorView();
        slop = ViewConfiguration.get(activity).getScaledTouchSlop();
    }

    static void watch(Activity activity) {
        String name = activity.getClass().getName();
        if (!name.equals("com.facebook.katana.immersiveactivity.ImmersiveActivity")
                && !name.equals("com.facebook.katana.activity.react.ImmersiveReactActivity")) return;
        Window window = activity.getWindow();
        Window.Callback original = window.getCallback();
        if (original == null || Proxy.isProxyClass(original.getClass())
                && Proxy.getInvocationHandler(original) instanceof Handler) return;
        window.setCallback((Window.Callback) Proxy.newProxyInstance(Window.Callback.class.getClassLoader(),
                new Class<?>[]{Window.Callback.class}, new Handler(new TabCustomization(activity), original)));
    }

    private static final class Handler implements java.lang.reflect.InvocationHandler {
        final TabCustomization observer;
        final Window.Callback original;
        Handler(TabCustomization observer, Window.Callback original) {
            this.observer = observer;
            this.original = original;
        }
        public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) throws Throwable {
            if (method.getName().equals("dispatchTouchEvent") && args[0] instanceof MotionEvent event) {
                try { observer.touch(event); } catch (RuntimeException ignored) { }
            }
            try { return method.invoke(original, args); }
            catch (InvocationTargetException error) { throw error.getCause(); }
        }
    }

    private void touch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            generation++;
            x = event.getRawX();
            y = event.getRawY();
            down = event.getDownTime();
            tracking = true;
            return;
        }
        if (!tracking) return;
        if (action == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1
                || Math.abs(event.getRawX() - x) > slop || Math.abs(event.getRawY() - y) > slop
                || event.getEventTime() - down >= ViewConfiguration.getLongPressTimeout()) {
            tracking = false;
            return;
        }
        if (action != MotionEvent.ACTION_UP) return;
        tracking = false;
        int token = generation;
        int row = find(root, new Rect());
        if (row == 0) return;
        root.postDelayed(() -> {
            if (token != generation || !root.hasWindowFocus() || activity.isFinishing() || activity.isDestroyed()) return;
            try {
                if (find(root, new Rect()) != row) return;
                if (row == 1) {
                    boolean vi = activity.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("vi");
                    new android.app.AlertDialog.Builder(activity)
                            .setTitle(vi ? "Thanh tab" : "Tab bar")
                            .setItems(vi ? new String[]{"Tùy chỉnh thanh tab", "Quản lý dấu chấm thông báo"}
                                    : new String[]{"Customize the tab bar", "Manage notification dots"},
                                    (dialog, index) -> open(index == 1)).show();
                } else open(false);
            } catch (RuntimeException ignored) { }
        }, 550);
    }

    private void open(boolean badges) {
        Intent intent = new Intent().setClassName(activity, SCREEN +
                (badges ? "TabBarBadgeSettingsActivity" : "TabCustomizationSettingsActivity"));
        if (!badges) intent.putExtra("tab_hiding_settings_source", "SETTINGS")
                .putExtra("extra_launch_uri", "fbinternal://tab_hiding_settings/");
        try { activity.startActivity(intent); }
        catch (android.content.ActivityNotFoundException | SecurityException ignored) { }
    }

    private int find(View view, Rect rect) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f ||
                !view.getGlobalVisibleRect(rect) || !rect.contains((int)x, (int)y)) return 0;
        CharSequence label = view.getContentDescription();
        if (label == null && view instanceof TextView text) label = text.getText();
        if (label != null) {
            String title = label.toString().trim();
            if (title.equalsIgnoreCase("Tùy chỉnh thanh tab") || title.equalsIgnoreCase("Customize the tab bar")
                    || title.equalsIgnoreCase("Customize your tab bar")) return 2;
            if (title.equalsIgnoreCase("Thanh tab") || title.equalsIgnoreCase("Tab bar")) return 1;
        }
        if (view instanceof ViewGroup group) {
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                int result = find(group.getChildAt(i), rect);
                if (result != 0) return result;
            }
        }
        return 0;
    }
}
