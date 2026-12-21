package app.hushmessenger.extension.glass

import app.hushmessenger.extension.MessengerGlass

/** Messenger has floating tabs only. TikTok's viewport modes are intentionally separate. */
internal object GlassOptions {
    object LIQUID_GLASS_COLLAPSE_ON_SCROLL { fun get() = false }
}
internal object MessengerTheme {
    @JvmStatic @JvmOverloads fun on(context: android.content.Context? = MessengerGlass.context()): Boolean {
        return context?.let { app.buwin.glass.HostGlassTheme.isDark(it) } ?: false
    }
}
