package app.morphe.extension.facebook.navigation;

import android.app.Activity;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.Window;
import app.morphe.extension.shared.Utils;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {30, 35, 37}, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeGlassTouchDispatcherTest {
    private ActivityController<Activity> controller;
    private Window window;
    private int nativeEvents;
    @Before public void setup() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        controller = Robolectric.buildActivity(Activity.class).setup();
        window = controller.get().getWindow();
        window.setCallback((Window.Callback) Proxy.newProxyInstance(Window.Callback.class.getClassLoader(),
                new Class<?>[]{Window.Callback.class}, (proxy, method, args) -> {
                    if (method.getName().equals("dispatchTouchEvent")) nativeEvents++;
                    return method.getReturnType() == boolean.class ? true : null;
                }));
    }
    @After public void close() { controller.close(); }
    private void send(int action, float x) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, 20, 0);
        try { assertTrue(window.getCallback().dispatchTouchEvent(event)); }
        finally { event.recycle(); }
    }
    static final class Target implements NativeGlassTouchDispatcher.Receiver {
        final ArrayList<Integer> events = new ArrayList<>();
        boolean shown = true;
        @Override public boolean dispatch(MotionEvent event) {
            if (!shown) return false;
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && event.getX() > 100) return false;
            events.add(event.getActionMasked());
            return true;
        }
    }
    @Test public void holdsWholeDragBeforeNativePagerIncludingMovesOutsidePill() {
        Target target = new Target();
        NativeGlassTouchDispatcher.attach(window, target);
        send(MotionEvent.ACTION_DOWN, 20);
        send(MotionEvent.ACTION_MOVE, 300);
        send(MotionEvent.ACTION_MOVE, 10);
        send(MotionEvent.ACTION_UP, 10);
        assertEquals(java.util.List.of(0, 2, 2, 1), target.events);
        assertEquals(0, nativeEvents);
    }
    @Test public void gesturesStartingOutsidePillRemainNative() {
        Target target = new Target();
        NativeGlassTouchDispatcher.attach(window, target);
        send(MotionEvent.ACTION_DOWN, 300);
        send(MotionEvent.ACTION_MOVE, 20);
        send(MotionEvent.ACTION_UP, 20);
        assertEquals(3, nativeEvents);
        assertTrue(target.events.isEmpty());
    }
    @Test public void lateHostRebindCannotStealHeldGesture() {
        Target original = new Target(), replacement = new Target();
        NativeGlassTouchDispatcher.attach(window, original);
        send(MotionEvent.ACTION_DOWN, 20);
        NativeGlassTouchDispatcher.attach(window, replacement);
        send(MotionEvent.ACTION_MOVE, 70);
        send(MotionEvent.ACTION_UP, 70);
        assertEquals(java.util.List.of(0, 2, 1), original.events);
        assertTrue(replacement.events.isEmpty());
        send(MotionEvent.ACTION_DOWN, 20);
        send(MotionEvent.ACTION_UP, 20);
        assertEquals(java.util.List.of(0, 1), replacement.events);
        assertEquals(0, nativeEvents);
    }
    @Test public void hiddenHostFinishesStreamWithoutLeakingOrBlockingNextGesture() {
        Target target = new Target();
        NativeGlassTouchDispatcher.attach(window, target);
        send(MotionEvent.ACTION_DOWN, 20);
        target.shown = false;
        send(MotionEvent.ACTION_MOVE, 30);
        send(MotionEvent.ACTION_CANCEL, 30);
        assertEquals(0, nativeEvents);
        send(MotionEvent.ACTION_DOWN, 30);
        send(MotionEvent.ACTION_UP, 30);
        assertEquals(2, nativeEvents);
    }
    @Test public void duplicateAttachDoesNotWrapWindowAgain() {
        Target target = new Target();
        NativeGlassTouchDispatcher.attach(window, target);
        Window.Callback once = window.getCallback();
        NativeGlassTouchDispatcher.attach(window, target);
        assertSame(once, window.getCallback());
        send(MotionEvent.ACTION_DOWN, 20);
        send(MotionEvent.ACTION_UP, 20);
        assertEquals(2, target.events.size());
    }
    @Test public void finishingGestureDoesNotUnregisterReceiver() {
        Target target = new Target();
        NativeGlassTouchDispatcher.attach(window, target);
        for (int i = 0; i < 3; i++) {
            send(MotionEvent.ACTION_DOWN, 20);
            send(MotionEvent.ACTION_UP, 20);
        }
        assertEquals(6, target.events.size());
        assertEquals(0, nativeEvents);
    }
    @Test public void detachRestoresCallbackAfterHeldGestureEnds() {
        Target target = new Target();
        Window.Callback original = window.getCallback();
        NativeGlassTouchDispatcher.attach(window, target);
        send(MotionEvent.ACTION_DOWN, 20);
        NativeGlassTouchDispatcher.detach(new android.view.View(controller.get()), target);
        assertNotSame(original, window.getCallback());
        send(MotionEvent.ACTION_MOVE, 300);
        send(MotionEvent.ACTION_UP, 300);
        assertSame(original, window.getCallback());
        assertEquals(0, nativeEvents);
        send(MotionEvent.ACTION_DOWN, 20);
        send(MotionEvent.ACTION_UP, 20);
        assertEquals(2, nativeEvents);
    }
    @Test public void idleDetachRestoresCallbackWithoutStackingWrappers() {
        Target target = new Target();
        Window.Callback original = window.getCallback();
        for (int i = 0; i < 3; i++) {
            NativeGlassTouchDispatcher.attach(window, target);
            NativeGlassTouchDispatcher.detach(new android.view.View(controller.get()), target);
            assertSame(original, window.getCallback());
        }
    }
    @Test public void sheetAboveBarKeepsItsTouchesAndHiddenSheetDoesNotBlock() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(controller.get());
        android.view.View bar = new android.view.View(controller.get());
        android.view.View sheet = new android.view.View(controller.get());
        sheet.setClickable(true);
        root.addView(bar, new android.widget.FrameLayout.LayoutParams(200, 200));
        root.addView(sheet, new android.widget.FrameLayout.LayoutParams(200, 200));
        controller.get().setContentView(root);
        controller.visible();
        root.measure(android.view.View.MeasureSpec.makeMeasureSpec(200, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(200, android.view.View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 200, 200);
        int[] location = new int[2];
        bar.getLocationOnScreen(location);
        assertTrue(NativeGlassTouchDispatcher.covered(bar, location[0] + 20, location[1] + 20));
        sheet.setVisibility(android.view.View.GONE);
        assertFalse(NativeGlassTouchDispatcher.covered(bar, location[0] + 20, location[1] + 20));
        sheet.setVisibility(android.view.View.VISIBLE);
        bar.setElevation(10);
        assertFalse(NativeGlassTouchDispatcher.covered(bar, location[0] + 20, location[1] + 20));
    }
    @Test public void applicationContextTabsResolveRegisteredWindowAndBlockNativeLongPress() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(controller.get());
        android.view.View tab = new android.view.View(RuntimeEnvironment.getApplication());
        root.addView(tab);
        controller.get().setContentView(root);
        NativeGlassTouchDispatcher.register(window);
        Target target = new Target();
        NativeGlassTouchDispatcher.attach(tab, target);
        send(MotionEvent.ACTION_DOWN, 20);
        send(MotionEvent.ACTION_MOVE, 25);
        send(MotionEvent.ACTION_UP, 25);
        assertEquals(0, nativeEvents);
        assertEquals(java.util.List.of(0, 2, 1), target.events);
        NativeGlassTouchDispatcher.detach(tab, target);
    }

    @Test public void holdUsesFacebookListenerBeforeOpeningSettings() {
        Activity activity = controller.get();
        android.view.View tab = new android.view.View(activity);
        activity.setContentView(tab);
        controller.windowFocusChanged(true);
        int[] calls = {0};
        tab.setOnLongClickListener(view -> { calls[0]++; return true; });
        assertTrue(NativeGlassTouchDispatcher.customizeTab(tab));
        assertEquals(1, calls[0]);
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }

    @Test public void holdWithoutMenuRoutesToFacebookCustomization() {
        Activity activity = controller.get();
        android.view.View tab = new android.view.View(activity);
        assertFalse(NativeGlassTouchDispatcher.customizeTab(tab));
        activity.setContentView(tab);
        controller.windowFocusChanged(true);
        tab.setOnLongClickListener(view -> false);
        assertTrue(NativeGlassTouchDispatcher.customizeTab(tab));
        android.content.Intent intent = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals("com.facebook.navigation.tabbar.ui.tabcustomization.TabCustomizationSettingsActivity",
                intent.getComponent().getClassName());
        assertEquals("SETTINGS", intent.getStringExtra("tab_hiding_settings_source"));
        assertEquals("fbinternal://tab_hiding_settings/", intent.getStringExtra("extra_launch_uri"));
    }
}
