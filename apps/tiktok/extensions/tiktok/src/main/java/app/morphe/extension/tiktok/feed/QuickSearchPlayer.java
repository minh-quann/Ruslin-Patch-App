package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import app.morphe.extension.tiktok.blockauthor.FeedVisibility;
import java.lang.ref.WeakReference;

/** The quick-search detail player lives inside SplashActivity, above the hidden Home pager. */
public final class QuickSearchPlayer {
    private static final int DETAIL_HOST = 0x7f0a20dc;
    private static final int SEARCH_LAYER = 0x7f0a707b;
    private static final int SEEK_MASK = 0x7f0a73d5;
    private static WeakReference<View> player = new WeakReference<>(null);

    public static boolean isDetailPager(Object owner) {
        if (FeedVisibility.isDetailPager(owner)) return true;
        if (!(owner instanceof Activity)) return false;
        View content = ((Activity) owner).findViewById(android.R.id.content);
        if (content == null || content.getHeight() == 0 || content.getWidth() == 0) return false;
        View mask = player.get();
        if (mask == null || !mask.isShown() || mask.getRootView() != content.getRootView()) {
            View host = content.findViewById(DETAIL_HOST);
            if (host == null || !(host.getParent() instanceof View)
                    || ((View) host.getParent()).getId() != SEARCH_LAYER) return false;
            mask = host.findViewById(SEEK_MASK);
            if (mask == null || !mask.isShown()) return false;
            player = new WeakReference<>(mask);
        }
        // Exclude result previews, the partial sheet and offscreen pages kept for swiping back.
        Rect bounds = new Rect();
        return mask.getGlobalVisibleRect(bounds)
                && bounds.height() >= content.getHeight() * 0.9f
                && bounds.width() >= content.getWidth() * 0.9f;
    }
}
