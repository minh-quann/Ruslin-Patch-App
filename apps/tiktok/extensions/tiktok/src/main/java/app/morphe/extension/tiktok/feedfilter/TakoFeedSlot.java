package app.morphe.extension.tiktok.feedfilter;

import android.view.View;

/** The detail pager can restore the right rail without calling TakoAssem's visibility setter. */
public final class TakoFeedSlot {
    private static final int TAKO_LAYOUT = 0x7f0a8798;
    private static final int TAKO_SLOT = 0x7f0a1a3e;

    public static void bind(View root) {
        if (root == null) return;
        View layout = root.findViewById(TAKO_LAYOUT);
        if (layout == null) return;
        View target = layout;
        if (layout.getParent() instanceof View) {
            View parent = (View) layout.getParent();
            if (parent.getId() == TAKO_SLOT) target = parent;
        }
        target.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> hide(view));
        hide(target);
    }

    private static void hide(View view) {
        if (view.getVisibility() != View.GONE) view.setVisibility(View.GONE);
        if (view.isClickable()) view.setClickable(false);
    }
}
