/* Copyright 2026 Ruslin contributors */
package app.morphe.extension.tiktok.glass

import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup

object NativeGlassRenderer {
    @JvmStatic fun prepare(bar: View, home: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) NativeLiquidTabs.prepare(bar, home)
    }
    @JvmStatic fun nativeChildCount(bar: ViewGroup, count: Int): Int =
        if (Build.VERSION.SDK_INT >= 33) NativeLiquidTabs.nativeChildCount(bar, count) else count
    @JvmStatic fun fade(bar: View, percent: Int): Boolean =
        Build.VERSION.SDK_INT >= 33 && NativeLiquidTabs.fade(bar, percent)
    @JvmStatic fun consumeTouch(bar: View, event: MotionEvent): Boolean =
        Build.VERSION.SDK_INT >= 33 && NativeLiquidTabs.consumeTouch(bar, event)
    @JvmStatic fun release(bar: View) {
        if (Build.VERSION.SDK_INT >= 33) NativeLiquidTabs.release(bar)
    }
}
