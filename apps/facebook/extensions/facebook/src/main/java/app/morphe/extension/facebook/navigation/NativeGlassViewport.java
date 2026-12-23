/* Copyright 2026 Ruslin contributors. */
package app.morphe.extension.facebook.navigation;

import android.view.View;
import android.view.ViewGroup;
import android.view.SurfaceView;
import android.view.TextureView;
import android.graphics.Rect;
import android.widget.AbsListView;
import android.widget.ScrollView;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;

/** Move the native pager's opaque bottom reserve into scrollable content padding. */
public final class NativeGlassViewport {
    private WeakReference<ViewGroup> pager = new WeakReference<>(null);
    private int nativeBottom;
    private final ArrayList<ScrollState> scrolls = new ArrayList<>();
    private final ArrayList<OverlayState> overlays = new ArrayList<>();
    private final ArrayList<PageState> videoPages = new ArrayList<>();
    private boolean reported;
    private final NativeReelsViewport reels = new NativeReelsViewport();

    private static boolean inherits(View view, String name) {
        for (Class<?> type = view.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().equals(name)) return true;
        }
        return false;
    }
    private static ViewGroup findPager(ViewGroup parent, View excluded, int width) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(parent);
        int budget = 160;
        while (!queue.isEmpty() && budget-- > 0) {
            View view = queue.removeFirst();
            if (view == excluded || view.getVisibility() != View.VISIBLE) continue;
            if (view instanceof ViewGroup && view.getWidth() >= width * 9 / 10
                    && inherits(view, "androidx.viewpager.widget.ViewPager")) return (ViewGroup) view;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
        }
        return null;
    }
    // Profile posts can look like a full-screen video, even on accounts without a Reels tab.
    private static boolean isReelsSelected(View bar) {
        if (!(bar instanceof ViewGroup tabs)) return false;
        for (int i = 0; i < tabs.getChildCount(); i++) {
            View tab = tabs.getChildAt(i);
            if (tab.getVisibility() == View.VISIBLE && tab.isSelected()) {
                return tab.getId() == 0x7f0a2291; // NativeLiquidTabs.REELS_TAB_ID
            }
        }
        return false;
    }

    public void update(View bar) {
        ViewGroup source = pager.get();
        if (source == null || !source.isAttachedToWindow()) {
            View branch = bar;
            while (branch.getParent() instanceof ViewGroup) {
                ViewGroup parent = (ViewGroup) branch.getParent();
                if (parent.getHeight() > bar.getHeight() * 3) {
                    source = findPager(parent, branch, bar.getWidth());
                    if (source != null) break;
                }
                branch = parent;
            }
            if (source == null) return;
            pager = new WeakReference<>(source);
            nativeBottom = source.getPaddingBottom();
        }
        if (!reported) {
            reported = true;
            android.util.Log.d("buwin: NativeGlass", "Native pager bottom reserve=" + source.getPaddingBottom());
        }
        int bottom = source.getPaddingBottom();
        if (bottom != 0) nativeBottom = bottom;
        ViewGroup reelsList = isReelsSelected(bar) ? reels.resolveList(source) : null;
        if (reelsList != null) {
            if (!reels.active) {
                for (OverlayState state : overlays) state.restore(); overlays.clear();
                for (PageState state : videoPages) state.restore(); videoPages.clear();
                for (ScrollState state : scrolls) state.restore(); scrolls.clear();
            }
            reels.update(source, reelsList, bar, nativeBottom);
            return;
        }
        reels.restore();
        if (bottom != 0) {
            nativeBottom = bottom;
            source.setPadding(source.getPaddingLeft(), source.getPaddingTop(), source.getPaddingRight(), 0);
        }
        // Keep the last row reachable while letting the list draw under the capsule.
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(source);
        int budget = 200;
        while (!queue.isEmpty() && budget-- > 0) {
            View view = queue.removeFirst();
            if (view.getVisibility() != View.VISIBLE) continue;
            if (view instanceof AbsListView || view instanceof ScrollView
                    || inherits(view, "androidx.recyclerview.widget.RecyclerView")) {
                ScrollState state = null;
                for (ScrollState item : scrolls) if (item.view.get() == view) { state = item; break; }
                if (state == null) { state = new ScrollState((ViewGroup) view); scrolls.add(state); }
                state.apply(bar.getHeight());
            } else if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
        }
        updateVideoOverlays(source, bar);
        for (PageState state : videoPages) state.apply(bar.getHeight());
    }
    /** Reels mounts its action rail and caption outside the scrolling-content padding. */
    private void updateVideoOverlays(ViewGroup source, View bar) {
        for (OverlayState state : overlays) state.seen = false;
        int[] barLocation = new int[2];
        bar.getLocationOnScreen(barLocation);
        int safeBottom = barLocation[1] - Math.round(8 * bar.getResources().getDisplayMetrics().density);
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(source);
        int budget = 400;
        Rect visible = new Rect();
        while (!queue.isEmpty() && budget-- > 0) {
            View view = queue.removeFirst();
            if (!(view instanceof ViewGroup) || view.getVisibility() != View.VISIBLE
                    || !view.getGlobalVisibleRect(visible)) continue;
            ViewGroup group = (ViewGroup) view;
            if (group.getWidth() >= source.getWidth() * .9f
                    && group.getHeight() >= source.getHeight() * .8f) {
                boolean video = false;
                for (int i = 0; i < group.getChildCount(); i++) {
                    if (hasVideo(group.getChildAt(i), 3)) { video = true; break; }
                }
                if (video) for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    // The full-width lower overlay contains a tall, narrow right action rail.
                    // Leave the video, full-screen gestures and top controls in their native positions.
                    if (child.getVisibility() != View.VISIBLE || !(child instanceof ViewGroup)
                            || child.getWidth() < group.getWidth() * .9f
                            || child.getTop() < group.getHeight() / 3
                            || child.getBottom() < group.getHeight() * .9f
                            || hasVideo(child, 3) || !hasActionRail((ViewGroup) child, 2)) continue;
                    OverlayState state = null;
                    for (OverlayState item : overlays) if (item.view.get() == child) { state = item; break; }
                    if (state == null) { state = new OverlayState(child); overlays.add(state); }
                    state.apply(safeBottom);
                    extendVideoPage(group, source, bar.getHeight());
                }
            }
            for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
        }
        for (int i = overlays.size() - 1; i >= 0; i--) {
            OverlayState state = overlays.get(i);
            if (!state.seen) { state.restore(); overlays.remove(i); }
        }
    }
    private void extendVideoPage(View video, ViewGroup source, int reserve) {
        View child = video;
        while (child.getParent() instanceof ViewGroup && child.getParent() != source) {
            ViewGroup parent = (ViewGroup) child.getParent();
            // The tab's content frame can retain its own bottom margin even after the
            // outer ViewPager padding is cleared. This exposes the window's gray fill.
            int gap = parent.getHeight() - child.getBottom();
            if (parent.getParent() == source && child.getTop() == 0
                    && child.getWidth() >= source.getWidth() * .9f
                    && Math.abs(gap - reserve) <= 2 * child.getResources().getDisplayMetrics().density) {
                for (PageState state : videoPages) if (state.view.get() == child) return;
                PageState state = new PageState(child);
                videoPages.add(state);
                state.apply(reserve);
                return;
            }
            child = parent;
        }
    }
    private static boolean hasVideo(View view, int depth) {
        if (view.getVisibility() != View.VISIBLE) return false;
        if (view instanceof SurfaceView || view instanceof TextureView) return true;
        if (depth > 0 && view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (hasVideo(group.getChildAt(i), depth - 1)) return true;
        }
        return false;
    }
    private static boolean hasActionRail(ViewGroup group, int depth) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child.getWidth() > 0 && child.getWidth() <= group.getWidth() * .25f
                    && child.getRight() >= group.getWidth() * .9f
                    && child.getHeight() >= group.getHeight() * .5f) return true;
            if (depth > 0 && child instanceof ViewGroup && child.getWidth() >= group.getWidth() * .9f
                    && hasActionRail((ViewGroup) child, depth - 1)) return true;
        }
        return false;
    }
    public void restore() {
        reels.restore();
        for (PageState state : videoPages) state.restore();
        videoPages.clear();
        for (OverlayState state : overlays) state.restore();
        overlays.clear();
        for (ScrollState state : scrolls) state.restore();
        scrolls.clear();
        ViewGroup source = pager.get();
        if (source != null && source.getPaddingBottom() == 0) {
            source.setPadding(source.getPaddingLeft(), source.getPaddingTop(), source.getPaddingRight(), nativeBottom);
        }
        pager.clear();
    }
    private static final class PageState {
        final WeakReference<View> view;
        int nativeHeight, appliedHeight, nativeMargin, appliedMargin;
        final WeakReference<View> parent;
        int nativePadding, appliedPadding;
        PageState(View target) {
            view = new WeakReference<>(target);
            View container = (View) target.getParent();
            parent = new WeakReference<>(container);
            nativePadding = appliedPadding = container.getPaddingBottom();
            ViewGroup.LayoutParams params = target.getLayoutParams();
            nativeHeight = appliedHeight = params.height;
            nativeMargin = appliedMargin = params instanceof ViewGroup.MarginLayoutParams
                    ? ((ViewGroup.MarginLayoutParams) params).bottomMargin : 0;
        }
        void apply(int reserve) {
            View target = view.get();
            if (target == null) return;
            ViewGroup.LayoutParams params = target.getLayoutParams();
            boolean changed = false;
            View container = parent.get();
            if (container != null && target.getParent() == container) {
                if (container.getPaddingBottom() != appliedPadding) nativePadding = container.getPaddingBottom();
                appliedPadding = Math.abs(nativePadding - reserve) <= 2 * target.getResources().getDisplayMetrics().density
                        ? 0 : nativePadding;
                if (container.getPaddingBottom() != appliedPadding) container.setPadding(container.getPaddingLeft(),
                        container.getPaddingTop(), container.getPaddingRight(), appliedPadding);
            }
            if (params instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                if (margins.bottomMargin != appliedMargin) nativeMargin = margins.bottomMargin;
                appliedMargin = Math.abs(nativeMargin - reserve) <= 2 * target.getResources().getDisplayMetrics().density
                        ? 0 : nativeMargin;
                if (margins.bottomMargin != appliedMargin) { margins.bottomMargin = appliedMargin; changed = true; }
            }
            if (params.height != appliedHeight) nativeHeight = params.height;
            appliedHeight = nativeHeight > 0 && container != null && target.getParent() == container
                    ? container.getHeight() - target.getTop() - appliedMargin - appliedPadding : nativeHeight;
            if (params.height != appliedHeight) { params.height = appliedHeight; changed = true; }
            if (changed) target.setLayoutParams(params);
        }
        void restore() {
            View target = view.get();
            if (target == null) return;
            View container = parent.get();
            if (container != null && container.getPaddingBottom() == appliedPadding)
                container.setPadding(container.getPaddingLeft(), container.getPaddingTop(), container.getPaddingRight(), nativePadding);
            ViewGroup.LayoutParams params = target.getLayoutParams();
            if (params.height == appliedHeight) params.height = nativeHeight;
            if (params instanceof ViewGroup.MarginLayoutParams
                    && ((ViewGroup.MarginLayoutParams) params).bottomMargin == appliedMargin)
                ((ViewGroup.MarginLayoutParams) params).bottomMargin = nativeMargin;
            target.setLayoutParams(params);
        }
    }
    private static final class OverlayState {
        final WeakReference<View> view;
        float nativeTranslation, applied;
        boolean seen;
        OverlayState(View target) {
            view = new WeakReference<>(target);
            nativeTranslation = applied = target.getTranslationY();
        }
        void apply(int safeBottom) {
            View target = view.get();
            if (target == null) return;
            seen = true;
            if (target.getTranslationY() != applied) nativeTranslation = target.getTranslationY();
            int[] location = new int[2];
            target.getLocationOnScreen(location);
            float nativeBottom = location[1] + target.getHeight() - target.getTranslationY() + nativeTranslation;
            applied = nativeTranslation - Math.max(0, nativeBottom - safeBottom);
            if (target.getTranslationY() != applied) target.setTranslationY(applied);
        }
        void restore() {
            View target = view.get();
            if (target != null && target.getTranslationY() == applied) target.setTranslationY(nativeTranslation);
        }
    }
    private static final class ScrollState {
        final WeakReference<ViewGroup> view;
        final boolean clip;
        int nativePadding;
        int applied;
        ScrollState(ViewGroup view) {
            this.view = new WeakReference<>(view);
            clip = view.getClipToPadding();
            applied = nativePadding = view.getPaddingBottom();
        }
        void apply(int reserve) {
            ViewGroup target = view.get();
            if (target == null) return;
            if (target.getPaddingBottom() != applied) nativePadding = target.getPaddingBottom();
            applied = nativePadding + reserve;
            if (target.getPaddingBottom() != applied) target.setPadding(target.getPaddingLeft(),
                    target.getPaddingTop(), target.getPaddingRight(), applied);
            target.setClipToPadding(false);
        }
        void restore() {
            ViewGroup target = view.get();
            if (target == null) return;
            if (target.getPaddingBottom() == applied) target.setPadding(target.getPaddingLeft(),
                    target.getPaddingTop(), target.getPaddingRight(), nativePadding);
            target.setClipToPadding(clip);
        }
    }
}
