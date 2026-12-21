/* Copyright 2026 Ruslin contributors */
package app.morphe.extension.tiktok.feed;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;
import java.util.Map;
import app.morphe.extension.shared.ResourceIdCache;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.tiktok.glass.NativeGlassRenderer;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.navigation.BottomTabLabels;
import app.morphe.extension.tiktok.settings.SettingsStatus;

public final class NativeGlassBar {
    private static final int HEIGHT_DP = 76;
    private static final WeakHashMap<View, Drawable> NATIVE_BACKGROUNDS = new WeakHashMap<>();

    private static final Map<View, Float> DIVIDER_ALPHA = new WeakHashMap<>();
    private static final ResourceIdCache FOOTER_IDS = new ResourceIdCache();
    private static final Map<View, Footer> FOOTERS = new WeakHashMap<>();
    private static final Map<View, Integer> FOOTER_PASSES = new WeakHashMap<>();
    private static final Map<View, Boolean> OTHER_TABS = new WeakHashMap<>();
    private static final Map<View, WeakReference<View>> FRIEND_LISTS = new WeakHashMap<>();
    private static final Map<View, Integer> FRIEND_GAPS = new WeakHashMap<>();
    private static final Map<View, Integer> SHOP_GAPS = new WeakHashMap<>();
    private static final Map<View, Integer> INBOX_GAPS = new WeakHashMap<>();
    private static final Map<View, Integer> SHOP_HEIGHTS = new WeakHashMap<>();
    private static final class Footer {
        int height;
        final float alpha;
        Footer(View view) { height = view.getLayoutParams().height; alpha = view.getAlpha(); }
    }
    private NativeGlassBar() {}

    public static boolean isGlass() {
        return Build.VERSION.SDK_INT >= 33 && SettingsStatus.videoOverlaysEnabled
                && !HushfeedPause.isPaused() && Settings.LIQUID_GLASS_BOTTOM_BAR.get();
    }

    static int heightSpec(View bar, int spec) {
        if (!isGlass()) {
            restoreBackground(bar);
            return spec;
        }
        clearBackground(bar);
        return View.MeasureSpec.makeMeasureSpec(reservedHeight(bar), View.MeasureSpec.EXACTLY);
    }

    static int reservedHeight(View bar) {
        return Math.round(HEIGHT_DP * bar.getResources().getDisplayMetrics().density);
    }

    static void draw(View bar, Canvas canvas) {
        if (isGlass()) {
            clearBackground(bar);
            boolean home = isHome(bar);
            if (home) {
                int save = canvas.save();
                canvas.clipRect(0, 0, bar.getWidth(), bar.getHeight());
                canvas.drawColor(Color.BLACK);
                canvas.restoreToCount(save);
            }
            NativeGlassRenderer.prepare(bar, home);
        } else {
            release(bar);
        }
    }

    static boolean isHome(View bar) {
        View home = homeTab(bar);
        return home != null && home.isSelected();
    }

    private static View homeTab(View bar) {
        if (!(bar instanceof ViewGroup)) return null;
        ViewGroup tabs = (ViewGroup) bar;
        // The labels patch is optional. Prefer the Home tab ID on the verified 48.3.3 layout.
        int homeId = FOOTER_IDS.resolve(bar.getResources(), bar.getContext().getPackageName(), "48.3.3:q7a", false);
        View home = homeId == 0 ? null : tabs.findViewById(homeId);
        if (home != null && home.getParent() == bar) return home;
        for (int index = 0; index < tabs.getChildCount(); index++) {
            View tab = tabs.getChildAt(index);
            if ("HOME".equals(BottomTabLabels.keyFor(tab))) return tab;
        }
        return tabs.getChildCount() == 0 ? null : tabs.getChildAt(0);
    }

    /** Clear the actual native footer slots on other tabs, not the Home background. */
    public static boolean prepareFrame(View bar) {
        if (!(bar.getParent() instanceof View)) return true;
        View parent = (View) bar.getParent();
        if (NativeBottomBar.tabs(parent) != bar || !bar.isShown()) return true;
        boolean changed = clearPageFooters(parent);
        int dividerId = FOOTER_IDS.resolve(parent.getResources(), parent.getContext().getPackageName(),
                "48.3.3:eed", false);
        View divider = dividerId == 0 ? null : parent.findViewById(dividerId);
        if (divider != null && divider.getParent() == parent) {
            if (isGlass() && !isHome(bar)) {
                if (divider.getAlpha() != 0f) {
                    DIVIDER_ALPHA.put(divider, divider.getAlpha());
                    divider.setAlpha(0f);
                }
            } else {
                Float original = DIVIDER_ALPHA.remove(divider);
                if (original != null && divider.getAlpha() == 0f) divider.setAlpha(original);
            }
        }
        return !changed;
    }

    static boolean clearPageFooters(View mask) {
        View bar = NativeBottomBar.tabs(mask);
        if (!(mask instanceof ViewGroup) || !(bar instanceof ViewGroup) || bar.getParent() != mask) return false;
        View home = homeTab(bar);
        boolean selectedOther = false;
        int selectedIndex = -1;
        if (home != null && !home.isSelected()) {
            ViewGroup tabs = (ViewGroup) bar;
            for (int i = 0; i < tabs.getChildCount(); i++) if (tabs.getChildAt(i).isSelected()) { selectedOther = true; selectedIndex = i; }
        }
        boolean clear = false;
        if (isGlass()) {
            if (home != null && home.isSelected()) OTHER_TABS.put(mask, false);
            else if (selectedOther) OTHER_TABS.put(mask, true);
            // Selection can be briefly empty during a native tab transaction. Keep the
            // last confirmed mode; only an explicit Home selection restores its slots.
            clear = Boolean.TRUE.equals(OTHER_TABS.get(mask));
        } else OTHER_TABS.remove(mask);
        boolean changed = clearFriendsGap(mask, clear);
        changed |= clearShopGap(mask, clear);
        changed |= clearInboxGap(mask, clear);
        if (!clear) {
            FOOTER_PASSES.remove(mask);
            for (View view : new java.util.ArrayList<>(FOOTERS.keySet())) {
                boolean belongs = false;
                for (android.view.ViewParent p = view.getParent(); p instanceof View; p = p.getParent())
                    if (p == mask) { belongs = true; break; }
                if (!belongs) continue;
                Footer before = FOOTERS.remove(view);
                ViewGroup.LayoutParams params = view.getLayoutParams();
                if (params != null && params.height == 0) {
                    params.height = before.height; view.setLayoutParams(params); changed = true;
                }
                if (view.getAlpha() == 0f) view.setAlpha(before.alpha);
            }
            return changed;
        }
        // Children can write layout params after the mask's onMeasure, then clear the
        // parent's layout-request flag before pre-draw. Recheck owned slots even when
        // the discovery cache is still valid.
        for (View view : new java.util.ArrayList<>(FOOTERS.keySet())) {
            boolean belongs = false;
            for (android.view.ViewParent parent = view.getParent(); parent instanceof View; parent = parent.getParent())
                if (parent == mask) { belongs = true; break; }
            if (!belongs) continue;
            Footer before = FOOTERS.get(view);
            ViewGroup.LayoutParams params = view.getLayoutParams();
            if (params != null && params.height != 0) {
                if (params.height > 0) before.height = params.height;
                params.height = 0; view.setLayoutParams(params); changed = true;
            }
            if (view.getAlpha() != 0f) view.setAlpha(0f);
        }
        Integer pass = FOOTER_PASSES.get(mask);
        if (pass != null && pass == selectedIndex && !mask.isLayoutRequested()) return changed;
        FOOTER_PASSES.put(mask, selectedIndex);
        int wrapper = FOOTER_IDS.resolve(mask.getResources(), mask.getContext().getPackageName(), "48.3.3:y9p", false);
        int slot = FOOTER_IDS.resolve(mask.getResources(), mask.getContext().getPackageName(), "47.7.3:ch4", false);
        if (wrapper == 0 && slot == 0) return changed;
        // Footer slots sit near page roots. Do not walk every feed cell or list item.
        java.util.ArrayDeque<View> queue = new java.util.ArrayDeque<>(); queue.add(mask);
        for (int depth = 0; depth < 8 && !queue.isEmpty(); depth++) {
            int count = queue.size();
            while (count-- > 0) {
                View view = queue.removeFirst();
                if (view == bar) continue;
                if ((wrapper != 0 && view.getId() == wrapper) || (slot != 0 && view.getId() == slot)) {
                    ViewGroup.LayoutParams params = view.getLayoutParams();
                    if (params == null) continue;
                    Footer before = FOOTERS.get(view);
                    if (before == null && params.height <= 0) continue;
                    if (before == null) { before = new Footer(view); FOOTERS.put(view, before); }
                    else if (params.height > 0) before.height = params.height;
                    if (view.getAlpha() != 0f) view.setAlpha(0f);
                    if (params.height != 0) { params.height = 0; view.setLayoutParams(params); changed = true; }
                } else if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                }
            }
        }
        return changed;
    }

    /** Friends' recommendation list has its own 58dp bottom margin, independently of
     * wr4. Let its native background/content continue behind the capsule; retain its
     * existing scroll padding so the final follow button can still scroll clear of it.
     */
    private static boolean clearFriendsGap(View mask, boolean clear) {
        if (!clear && FRIEND_GAPS.isEmpty()) return false;
        View list = FRIEND_LISTS.containsKey(mask) ? FRIEND_LISTS.get(mask).get() : null;
        if (list == null || list.getRootView() != mask.getRootView() || list.getParent() == null) {
            int id = FOOTER_IDS.resolve(mask.getResources(), mask.getContext().getPackageName(), "48.3.3:j4s", false);
            list = id == 0 ? null : mask.findViewById(id);
            if (list != null) FRIEND_LISTS.put(mask, new WeakReference<>(list));
        }
        if (list == null || !(list.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return false;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) list.getLayoutParams();
        Integer previous = FRIEND_GAPS.get(list);
        if (clear && params.height == ViewGroup.LayoutParams.MATCH_PARENT) {
            if (params.bottomMargin > 0) FRIEND_GAPS.put(list, params.bottomMargin);
            if (params.bottomMargin == 0) return false;
            params.bottomMargin = 0; list.setLayoutParams(params); return true;
        }
        if (previous == null) return false;
        FRIEND_GAPS.remove(list);
        if (params.bottomMargin != 0) return false;
        params.bottomMargin = previous; list.setLayoutParams(params); return true;
    }

    /** Mall reserves the native tab height on oln, independently of the hybrid list.
     * Its height varies with native tab configuration (49dp on the observed device),
     * so do not infer it from a fixed dp value or remove margins on product ancestors.
     */
    /** Inbox's weighted list expands when its separate native footer collapses. */
    private static boolean clearInboxGap(View mask, boolean clear) {
        String packageName = mask.getContext().getPackageName();
        int inbox = FOOTER_IDS.resolve(mask.getResources(), packageName, "48.3.3:moe", false);
        int column = FOOTER_IDS.resolve(mask.getResources(), packageName, "48.3.3:kk5", false);
        int footer = FOOTER_IDS.resolve(mask.getResources(), packageName, "48.3.3:e99", false);
        View frame = inbox == 0 ? null : mask.findViewById(inbox);
        View spacer = footer == 0 ? null : mask.findViewById(footer);
        if (frame == null || spacer == null || !(frame.getParent() instanceof View)
                || spacer.getParent() != frame.getParent() || ((View) frame.getParent()).getId() != column) {
            return false;
        }
        ViewGroup.LayoutParams params = spacer.getLayoutParams();
        if (params == null) return false;
        if (clear && frame.isShown()) {
            if (params.height <= 0) return false;
            INBOX_GAPS.put(spacer, params.height);
            params.height = 0;
        } else {
            Integer original = INBOX_GAPS.remove(spacer);
            if (original == null || params.height != 0) return false;
            params.height = original;
        }
        spacer.setLayoutParams(params);
        return true;
    }

    private static boolean clearShopGap(View mask, boolean clear) {
        boolean changed = false;
        for (View view : new java.util.ArrayList<>(SHOP_GAPS.keySet())) {
            if (view.getRootView() != mask.getRootView()) continue;
            ViewGroup.LayoutParams lp = view.getLayoutParams();
            if (!(lp instanceof ViewGroup.MarginLayoutParams)) continue;
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams)lp;
            if (!clear) {
                int previous = SHOP_GAPS.remove(view);
                if (params.bottomMargin == 0) {
                    params.bottomMargin = previous; view.setLayoutParams(params); changed = true;
                }
            } else if (params.bottomMargin > 0) {
                SHOP_GAPS.put(view, params.bottomMargin);
                params.bottomMargin = 0; view.setLayoutParams(params); changed = true;
            }
        }
        int id = FOOTER_IDS.resolve(mask.getResources(), mask.getContext().getPackageName(), "48.3.3:q5g", false);
        View page = id == 0 ? null : mask.findViewById(id);
        if (page == null || !(page.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return changed;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) page.getLayoutParams();
        if (!clear) {
            Integer height = SHOP_HEIGHTS.remove(page);
            if (height == null || params.height != ViewGroup.LayoutParams.MATCH_PARENT) return changed;
            params.height = height;
            page.setLayoutParams(params);
            return true;
        }
        View bar = NativeBottomBar.tabs(mask);
        if (bar == null) return changed;
        boolean update = false;
        if (params.bottomMargin > 0 && params.bottomMargin <= bar.getMeasuredHeight()) {
            SHOP_GAPS.put(page, params.bottomMargin);
            params.bottomMargin = 0;
            update = true;
        }
        // Some Shop layouts reserve the tab height by writing an exact page height.
        if (page.getParent() instanceof View && params.height > 0) {
            View container = (View) page.getParent();
            int gap = container.getHeight() - page.getTop() - params.height;
            if (gap > 0 && gap <= bar.getMeasuredHeight()) {
                SHOP_HEIGHTS.put(page, params.height);
                params.height = ViewGroup.LayoutParams.MATCH_PARENT;
                update = true;
            }
        }
        if (update) page.setLayoutParams(params);
        return changed || update;
    }

    public static boolean consumeTouch(View bar, MotionEvent event) {
        return isGlass() && NativeGlassRenderer.consumeTouch(bar, event);
    }

    public static int nativeChildCount(ViewGroup bar, int count) {
        return NativeGlassRenderer.nativeChildCount(bar, count);
    }

    static boolean fade(View bar, int percent) {
        return isGlass() && NativeGlassRenderer.fade(bar, percent);
    }

    private static void clearBackground(View bar) {
        Drawable background = bar.getBackground();
        if (background == null) return;
        NATIVE_BACKGROUNDS.put(bar, background);
        bar.setBackground(null);
    }

    private static void restoreBackground(View bar) {
        Drawable background = NATIVE_BACKGROUNDS.remove(bar);
        if (background != null && bar.getBackground() == null) bar.setBackground(background);
    }

    public static void release(View bar) {
        restoreBackground(bar);
        NativeGlassRenderer.release(bar);
    }
}
