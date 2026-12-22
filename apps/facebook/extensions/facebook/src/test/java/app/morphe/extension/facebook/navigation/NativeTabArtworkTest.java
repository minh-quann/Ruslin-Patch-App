package app.morphe.extension.facebook.navigation;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.widget.FrameLayout;
import android.widget.ImageView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeTabArtworkTest {
    @Test public void menuHasThreeSeparateStrokesEvenWhenFacebookProvidesAnAvatar() {
        FrameLayout tab = new FrameLayout(RuntimeEnvironment.getApplication());
        tab.setId(0x7f0a033a);
        ImageView child = new ImageView(tab.getContext());
        child.setImageDrawable(new ColorDrawable(Color.WHITE));
        tab.addView(child);
        for (boolean selected : new boolean[]{false, true, false}) {
            tab.setSelected(selected);
            Bitmap icon = NativeTabArtwork.snapshot(NativeTabArtwork.drawable(child), 78);
            int runs = 0;
            boolean previous = false;
            for (int y = 0; y < icon.getHeight(); y++) {
                boolean filled = Color.alpha(icon.getPixel(icon.getWidth() / 2, y)) >= 128;
                if (filled && !previous) runs++;
                previous = filled;
            }
            assertEquals(3, runs);
        }
        tab.setId(0x7f0a16b3);
        assertSame(child.getDrawable(), NativeTabArtwork.drawable(child));
    }
}
