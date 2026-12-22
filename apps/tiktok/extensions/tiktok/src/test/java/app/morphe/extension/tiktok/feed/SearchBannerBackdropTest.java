package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.FrameLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public class SearchBannerBackdropTest {
    @Test public void onlyVisibleSearchRowsGetTheOpaqueBackdrop() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout banner = new FrameLayout(activity);
            banner.setId(0x7f0a3c9f);
            FrameLayout row = new FrameLayout(activity);
            row.setId(0x7f0a1a12);
            banner.addView(row);
            activity.setContentView(banner);
            BurnInGuard.control(banner);
            assertNull(row.getBackground());

            FrameLayout search = new FrameLayout(activity);
            search.setId(0x7f0a2bfd);
            row.addView(search);
            View text = new View(activity);
            text.setId(0x7f0a72a8);
            search.addView(text);
            search.setVisibility(View.GONE);
            BurnInGuard.control(banner);
            assertNull(row.getBackground());

            search.setVisibility(View.VISIBLE);
            BurnInGuard.control(banner);
            var background = (ColorDrawable) row.getBackground();
            assertEquals(0xff242424, background.getColor());
            BurnInGuard.control(banner);
            assertSame(background, row.getBackground());
            assertNull(banner.getBackground());
        }
    }
}
