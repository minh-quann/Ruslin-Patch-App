package app.morphe.extension.tiktok.speed;

import android.view.MotionEvent;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class EdgeHoldMenuTest {
    @After public void reset() { EdgeHoldMenu.release(); }

    @Test public void ordinaryLongPressKeepsMenu() {
        EdgeHoldMenu.onAction(MotionEvent.ACTION_DOWN);
        assertFalse(EdgeHoldMenu.suppressMenu());
    }

    @Test public void bothMenuCallbacksStayBlockedWhileSpeedingUp() {
        EdgeHoldMenu.start();
        assertTrue(EdgeHoldMenu.suppressMenu());
        EdgeHoldMenu.onAction(MotionEvent.ACTION_MOVE);
        assertTrue(EdgeHoldMenu.suppressMenu());
        EdgeHoldMenu.release();
        assertFalse(EdgeHoldMenu.suppressMenu());
    }

    @Test public void noStaleHoldAfterLiftCancelOrNewTouch() {
        for (int action : new int[]{MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_DOWN}) {
            EdgeHoldMenu.start();
            EdgeHoldMenu.onAction(action);
            assertFalse(EdgeHoldMenu.suppressMenu());
        }
    }
}
