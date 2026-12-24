package app.morphe.extension.tiktok.speed;

import android.view.MotionEvent;

/** The native speed gesture starts before the feed's independent long-press timers. */
public final class EdgeHoldMenu {
    private static boolean active;

    private EdgeHoldMenu() {}

    public static void start() { active = true; }
    public static void release() { active = false; }
    public static boolean suppressMenu() { return active; }

    // A detached player can miss release. Never carry its hold into another touch.
    public static void touch(MotionEvent event) {
        if (event == null) return;
        onAction(event.getActionMasked());
    }

    static void onAction(int action) {
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_UP) release();
    }
}
