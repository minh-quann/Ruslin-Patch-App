/* Copyright 2026 Ruslin contributors. Native Kyant Compose component bridge. */
package app.hushgram.extension.instagram.glass

import android.graphics.Canvas
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup

object NativeGlassRenderer {
    @JvmStatic fun draw(bar: View, canvas: Canvas?, chin: Int, captureVideo: Boolean) {
        if (Build.VERSION.SDK_INT >= 31) NativeLiquidTabs.prepare(bar, chin, captureVideo)
    }
    @JvmStatic fun attach(bar: View) {
        if (Build.VERSION.SDK_INT >= 31) NativeLiquidTabs.prepare(bar, 0, false)
    }
    @JvmStatic fun active(bar: View): Boolean = Build.VERSION.SDK_INT >= 31 && NativeLiquidTabs.active(bar)
    @JvmStatic fun shrink(bar: View, on: Boolean, now: Boolean): Boolean =
        Build.VERSION.SDK_INT >= 31 && NativeLiquidTabs.shrink(bar, on, now)
    @JvmStatic fun fade(bar: View, percent: Int): Boolean =
        Build.VERSION.SDK_INT >= 31 && NativeLiquidTabs.fade(bar, percent)
    @JvmStatic fun scrollAway(offset: Int) {
        if (Build.VERSION.SDK_INT >= 31) NativeLiquidTabs.scrollAway(offset)
    }
    @JvmStatic fun layout(bar: View) {
        if (Build.VERSION.SDK_INT >= 31) NativeLiquidTabs.layout(bar)
    }
    @JvmStatic fun consumeTouch(bar: View, event: MotionEvent): Boolean =
        Build.VERSION.SDK_INT >= 31 && NativeLiquidTabs.consumeTouch(bar, event)
    @JvmStatic fun touch(bar: View, event: MotionEvent) {
        if (Build.VERSION.SDK_INT >= 31) NativeLiquidTabs.touch(bar, event)
    }
    @JvmStatic fun release(bar: View) {
        if (Build.VERSION.SDK_INT >= 31) NativeLiquidTabs.release(bar)
    }
}
