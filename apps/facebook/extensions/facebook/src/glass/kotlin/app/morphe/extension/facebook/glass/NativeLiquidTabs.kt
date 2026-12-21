/* Native component bridge. Original Kyant/Buwin effects and gesture bodies. */
package app.morphe.extension.facebook.glass

import android.content.Context
import app.buwin.glass.GlassTabBadge
import app.buwin.glass.NativeTabBadges
import app.buwin.glass.NativeTabSelection
import app.buwin.glass.RegularGlassAppearance
import app.buwin.glass.AdaptiveGlassBarInk
import app.buwin.glass.AdaptiveGlassIcon
import app.buwin.glass.RegularGlassTransition
import android.animation.ValueAnimator
import android.content.ContextWrapper
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.graphics.RenderNode
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.*
import androidx.savedstate.*
import kotlinx.coroutines.launch
import app.morphe.extension.facebook.glass.resources.GlassResourceTable
import app.morphe.extension.facebook.glass.buwin.components.LiquidBottomTab
import app.morphe.extension.facebook.glass.buwin.components.LiquidBottomTabs
import app.morphe.extension.facebook.navigation.NativeGlassViewport
import app.morphe.extension.facebook.navigation.NativeTabArtwork
import app.morphe.extension.facebook.navigation.NativeGlassBar
import app.morphe.extension.facebook.navigation.NativeGlassGeometry
import app.morphe.extension.facebook.navigation.NativeVideoSurface
import app.morphe.extension.facebook.settings.Settings
import app.morphe.extension.facebook.theme.DarkMode
import app.morphe.extension.facebook.navigation.NativeGlassTouchDispatcher
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.lang.ref.WeakReference
import java.util.WeakHashMap

internal object NativeLiquidTabs {
    private const val REELS_TAB_ID = 0x7f0a2291
    private fun nativeTabs(bar: ViewGroup): List<View> =
        (0 until bar.childCount).map { bar.getChildAt(it) }
            .filter { it !is MirrorView && it.visibility == View.VISIBLE }

    private val hosts = WeakHashMap<View, Host>()
    private val queued = WeakHashMap<View, Any>()
    private val fadeLevels = WeakHashMap<View, Float>()

    fun prepare(bar: View, chin: Int, capture: Boolean) {
        if (bar !is ViewGroup) return
        val current = nativeTabs(bar)
        hosts[bar]?.let {
            if (it.matches(current)) { it.sync(); return }
            release(bar)
        }
        if (current.isEmpty()) return
        if (queued.containsKey(bar)) return
        val token = Any()
        queued[bar] = token
        val mount = Runnable {
            if (queued[bar] !== token) return@Runnable
            queued.remove(bar)
            if (bar.isAttachedToWindow && NativeGlassBar.isGlass() && hosts[bar] == null) {
                val tabs = nativeTabs(bar)
                if (tabs.isEmpty()) return@Runnable
                var host: Host? = null
                try {
                    host = Host(bar, tabs)
                    host.mount()
                    hosts[bar] = host
                } catch (e: RuntimeException) {
                    host?.close()
                    android.util.Log.e("buwin: NativeGlass", "Could not attach liquid tabs", e)
                }
            }
        }
        // The scanner runs before drawing. Mount in that same frame once the
        // native row has bounds, rather than displaying its chrome for a frame.
        if (Looper.myLooper() == Looper.getMainLooper() && bar.isAttachedToWindow
            && bar.width > 0 && bar.height > 0) mount.run()
        else bar.post(mount)
    }

    fun layout(bar: View) { hosts[bar]?.layout() }
    fun scrollAway(offset: Int) { hosts.values.toList().forEach { it.scrollAway(offset) } }
    fun consumeTouch(bar: View, event: MotionEvent): Boolean = hosts[bar]?.ownedTouch(event, false) == true
    fun touch(bar: View, event: MotionEvent) { hosts[bar]?.touch(event) }

    fun fade(bar: View, percent: Int): Boolean {
        val alpha = percent.coerceIn(0, 100) / 100f
        fadeLevels[bar] = alpha
        val host = hosts[bar] ?: return false
        host.foregroundAlpha = alpha
        host.sync()
        return true
    }

    fun release(bar: View) {
        queued.remove(bar)
        fadeLevels.remove(bar)
        hosts.remove(bar)?.close()
    }

    private class ScopedResources(private val original: Resources) :
        Resources(original.assets, original.displayMetrics, original.configuration) {
        override fun getText(id: Int): CharSequence = GlassResourceTable.text(id) ?: original.getText(id)
        override fun getText(id: Int, def: CharSequence?): CharSequence = GlassResourceTable.text(id) ?: original.getText(id, def)
    }

    private class GlassContext(base: Context) : ContextWrapper(base) {
        private val scoped = ScopedResources(base.resources)
        override fun getResources(): Resources = scoped
    }

    private class Owner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val controller = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry
        init {
            controller.performAttach()
            controller.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }
        fun close() { registry.currentState = Lifecycle.State.DESTROYED }
    }

    /** Native tab actions/accessibility stay intact; Compose owns gestures in its capsule. */
    private class MirrorView(context: Context) : AbstractComposeView(context) {
        private var contentBlock by mutableStateOf<(@Composable () -> Unit)?>(null)
        @Composable override fun Content() { contentBlock?.invoke() }
        fun setContent(block: @Composable () -> Unit) { contentBlock = block }
        var mirror = false
        override fun dispatchTouchEvent(event: MotionEvent): Boolean =
            if (mirror) super.dispatchTouchEvent(event) else false
    }

    private class Host(bar: ViewGroup, private val tabs: List<View>) :
        ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener, NativeGlassTouchDispatcher.Receiver {
        private val barRef = WeakReference(bar)
        private val original = tabs.map { it.alpha to it.importantForAccessibility }
        private val surfaces = mutableListOf<NativeGlassBar.SurfaceState>()
        private val surfaceViews = java.util.WeakHashMap<View, Boolean>()
        private val viewportState = NativeGlassViewport()
        private val dividers = java.util.WeakHashMap<View, Float>()
        private val originalHeight = bar.layoutParams?.height
        private val reservedHeight = (80 * bar.resources.displayMetrics.density).toInt()
        private val touchVisible = Rect()
        private val owner = Owner()
        private val compose = MirrorView(GlassContext(bar.context))
        private val scope = CoroutineScope(AndroidUiDispatcher.Main + SupervisorJob())
        private val recomposer = Recomposer(scope.coroutineContext)
        private var selected by mutableIntStateOf(0)
        private val nativeSelection = NativeTabSelection(0)
        var foregroundAlpha by mutableFloatStateOf(fadeLevels[bar] ?: 1f)
        private var compactProgress by mutableFloatStateOf(0f)
        private var sceneWidth by mutableIntStateOf(0)
        private var compactTarget = false
        private var previousScrollOffset = 0
        private var compactAnimator: ValueAnimator? = null
        private var shifts by mutableStateOf<List<Offset>>(emptyList())
        private var icons by mutableStateOf<List<Bitmap>>(emptyList())
        private data class Artwork(val drawable: android.graphics.drawable.Drawable?, val state: Int, val width: Int, val height: Int)
        private val artwork = arrayOfNulls<Artwork>(tabs.size)
        private val backdropNode = RenderNode("BuwinLiquidTabsBackdrop")
        private var backdropVersion by mutableIntStateOf(0)
        private val nativeBadges = tabs.map { NativeTabBadges(it) }
        private var badges by mutableStateOf<List<String>>(emptyList())
        private var darkPage by mutableStateOf(DarkMode.on())
        private val regularAppearance = RegularGlassAppearance(darkPage)
        private var lastIconScanAt = Long.MIN_VALUE
        private var lastArtworkSelection = -1
        private var iconAccent by mutableStateOf<Int?>(null)
        private var backdropDirty = true
        private var themeDirty = true
        private var videoProbeDirty = true
        private var videoGeneration = 0
        private var videoCopyPending = false
        private var lastVideoCopyAt = 0L
        private var videoCopyFailures = 0
        private var videoProducer = WeakReference<Surface>(null)
        private var holdBackdropUntilVideoReady = false
        private var videoSource = WeakReference<View>(null)
        private var videoFrame: Bitmap? = null
        private val videoFrameBounds = Rect()
        private val videoVisible = Rect()
        private val videoCrop = Rect()
        private val videoAt = IntArray(2)
        private val rootAt = IntArray(2)
        private val videoHandler = Handler(Looper.getMainLooper())
        private val themeCanvas = Canvas()
        private var frameScheduled = false
        private var scheduled = false
        private var lastWakeup = SystemClock.uptimeMillis()
        private val viewport = Rect()
        private val barAt = IntArray(2)
        private var closed = false
        private var ownsTouch = false
        private val handler = Handler(Looper.getMainLooper())

        private val scrollListener = ViewTreeObserver.OnScrollChangedListener {
            videoProbeDirty = true
            wake()
        }
        private val layoutListener = ViewTreeObserver.OnGlobalLayoutListener {
            themeDirty = true
            videoProbeDirty = true
            wake()
        }

        private val captureFrame = Runnable {
            scheduled = false
            frameScheduled = false
            val root = barRef.get() ?: return@Runnable
            if (closed || !root.isAttachedToWindow || !root.isShown || root.windowVisibility != View.VISIBLE) return@Runnable
            // Reels preloads adjacent players whose buffers are not the visible page.
            // Never sample those surfaces, even while two pages overlap during a swipe.
            if (isReels()) {
                if (videoCopyPending || videoFrame != null || videoSource.get() != null) {
                    videoGeneration++
                    videoCopyPending = false
                    videoSource.clear()
                    videoProducer.clear()
                    videoFrame = null
                    videoFrameBounds.setEmpty()
                    videoCopyFailures = 0
                    lastVideoCopyAt = 0L
                }
                holdBackdropUntilVideoReady = false
                videoProbeDirty = true
                backdropDirty = true
                if (backdropNode.hasDisplayList()) backdropNode.discardDisplayList()
                return@Runnable
            }
            val source = updateVideoSource(root)
            if (source is SurfaceView) requestVideoFrame(root, source)
            else if (source is TextureView) backdropDirty = true
            if (backdropDirty) recordBackdrop(root)
            if (SystemClock.uptimeMillis() - lastWakeup < 350L || source != null) {
                if (SystemClock.uptimeMillis() - lastWakeup < 350L) backdropDirty = true
                schedule()
            }
        }

        private fun schedule() {
            if (scheduled || closed) return
            scheduled = true
            // Exposed video must advance on display pulses. A fixed 180ms
            // sampler makes the moving image inside the lens visibly stutter.
            // Only back off after repeated source failures; PixelCopy itself
            // remains asynchronous with at most one request in flight.
            val delay = if (videoSource.get() is SurfaceView && videoCopyFailures >= 3) 500L else 0L
            if (delay > 0L) {
                frameScheduled = false
                handler.postDelayed(captureFrame, delay)
            } else {
                frameScheduled = true
                compose.postOnAnimation(captureFrame)
            }
        }

        fun matches(current: List<View>): Boolean = tabs == current

        private fun wake() {
            if (closed) return
            backdropDirty = true
            lastWakeup = SystemClock.uptimeMillis()
            if (barRef.get() == null) return
            if (!frameScheduled) {
                handler.removeCallbacks(captureFrame)
                scheduled = true
                frameScheduled = true
                compose.postOnAnimation(captureFrame)
            }
        }

        fun mount() {
            val bar = barRef.get() ?: return
            compose.id = View.generateViewId()
            compose.clipChildren = false
            compose.clipToPadding = false
            compose.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            compose.setViewTreeLifecycleOwner(owner)
            compose.setViewTreeSavedStateRegistryOwner(owner)
            compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            compose.setParentCompositionContext(recomposer)
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            compose.setContent {
                val backdrop = rememberLayerBackdrop(onDraw = {
                    @Suppress("UNUSED_VARIABLE") val version = backdropVersion
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        if (isReels()) {
                            native.drawColor(android.graphics.Color.BLACK)
                        } else if (backdropNode.hasDisplayList() && native.isHardwareAccelerated) {
                            native.drawRenderNode(backdropNode)
                        }
                    }
                })


                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().layerBackdrop(backdrop))
                    RegularGlassTransition(regularAppearance)
                    val barInk = AdaptiveGlassBarInk(backdrop,
                        Modifier.matchParentSize().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                        fallback = regularAppearance.ink)

                    val tabContent: @Composable RowScope.(Boolean) -> Unit = { active ->
                        tabs.forEachIndexed { index, tab ->
                            LiquidBottomTab(
                                onClick = {
                                    selectTab(index)
                                },
                                modifier = Modifier.graphicsLayer {
                                    val shift = shifts.getOrNull(index) ?: Offset.Zero
                                    translationX = shift.x
                                    translationY = shift.y
                                }
                            ) {
                                Box(Modifier.size((36f * (1f - 0.18f * compactProgress)).dp), contentAlignment = Alignment.Center) {
                                    icons.getOrNull(index)?.let { bitmap ->
                                        AdaptiveGlassIcon(
                                            bitmap, barInk,
                                            Modifier.size((26f * (1f - 0.16f * compactProgress)).dp)
                                                .graphicsLayer { alpha = if (active) 1f else 0.82f },
                                            accent = if (active) Color(iconAccent ?: if (darkPage) 0xFF4599FF.toInt() else 0xFF1877F2.toInt()) else null
                                        )
                                    }
                                    GlassTabBadge(badges.getOrNull(index).orEmpty(), Modifier.align(Alignment.TopEnd))
                                }
                            }
                        }
                    }

                    // Match the hit region: 56dp capsule, 8dp above and 16dp below.
                    LiquidBottomTabs(
                        selectedTabIndex = { selected },
                        onTabSelected = { index ->
                            selectTab(index)
                        },
                        backdrop = backdrop,
                        tabsCount = tabs.size,
                        blurRadiusDp = 1.2f,
                        barHeightDp = NativeGlassGeometry.height(1f, compactProgress),
                        tintActiveContent = false,
                        surfaceColor = { regularAppearance.surface },
                        isDark = regularAppearance.targetDark,
                        activeTabColor = if (darkPage) "#FFFFFF" else "#1877F2",
                        activeContent = { tabContent(true) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .graphicsLayer { alpha = foregroundAlpha }
                            // Resize the layout rather than scaling a rendered
                            // picture: backdrop coordinates remain screen-aligned.
                            .padding(horizontal = (NativeGlassGeometry.inset(sceneWidth,
                                compose.resources.displayMetrics.density, compactProgress)
                                / compose.resources.displayMetrics.density).dp)
                            .padding(top = 8.dp, bottom = 16.dp)
                    ) {
                        tabContent(false)
                    }
                }
            }

            collectNativeChrome(bar)
            bar.addOnAttachStateChangeListener(this)
            bar.layoutParams?.let { params ->
                params.height = reservedHeight
                bar.layoutParams = params
            }
            // A decoration must not become a native tab. Facebook's row can cast
            // or measure every child as a tab; its own overlay avoids changing that list.
            // Measure before attaching so Compose never receives zero-width constraints.
            layout()
            bar.overlay.add(compose)
            tabs.forEach { it.alpha = 0f }
            suppressBarAndParents(bar)
            bar.viewTreeObserver.addOnPreDrawListener(this)
            layout()
            sync()
            NativeGlassTouchDispatcher.attach(bar, this)
            bar.viewTreeObserver.addOnScrollChangedListener(scrollListener)
            bar.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
            wake()
        }

        private fun collectNativeChrome(bar: View) {
            var container: View = bar
            while (true) {
                if (surfaceViews.put(container, true) == null)
                    surfaces += NativeGlassBar.SurfaceState(container, container === bar)
                val parent = container.parent as? View ?: break
                if (parent.id == android.R.id.content || parent.height <= 0
                    || parent.height * 3 > bar.rootView.height) break
                // A full-size decorative sibling is Facebook's native tab-strip fill.
                // It is separate from TabBarContainerLayout and otherwise remains gray.
                if (parent is ViewGroup) for (i in 0 until parent.childCount) {
                    val sibling = parent.getChildAt(i)
                    if (sibling !== container && !sibling.isClickable && !sibling.isLongClickable
                        && sibling.width >= bar.width * 9 / 10) {
                        if (sibling.height >= bar.height / 2
                            || sibling.height > 0 && sibling.height <= 2 * bar.resources.displayMetrics.density) {
                            // Native fills can draw their own chrome/children, outside background APIs.
                            // These siblings are decorative; hide the entire fill, not just its Drawable.
                            if (!dividers.containsKey(sibling)) dividers[sibling] = sibling.alpha
                        }
                    }
                }
                container = parent
            }
        }

        private fun suppressBarAndParents(bar: View?) {
            if (bar != null) {
                // Reels can add/reparent the footer after the glass host was mounted.
                collectNativeChrome(bar)
                surfaces.forEach { it.apply() }
                dividers.keys.forEach { view ->
                    if (view.alpha != 0f) { dividers[view] = view.alpha; view.alpha = 0f }
                }
            }
        }

        fun layout() {
            val bar = barRef.get() ?: return
            // Facebook reapplies its native 56dp row height when changing tabs.
            // Restore the whole 80dp host before Compose receives constraints:
            // the capsule needs 56dp plus its 8dp/16dp floating margins.
            bar.layoutParams?.let { params ->
                if (params.height != reservedHeight) {
                    params.height = reservedHeight
                    bar.layoutParams = params
                }
            }
            // requestLayout from LayoutParams is asynchronous. Facebook can have
            // already measured/laid out 56dp for this frame; letting Compose see
            // it leaves just 32dp after floating margins, then expands next frame.
            // Repair measured AND laid-out bounds now, keeping the bottom anchor.
            val nativeWidth = bar.width.coerceAtLeast(1)
            if (bar.measuredHeight != reservedHeight || bar.height != reservedHeight) {
                val bottom = bar.bottom
                val left = bar.left
                bar.measure(
                    View.MeasureSpec.makeMeasureSpec(nativeWidth, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(reservedHeight, View.MeasureSpec.EXACTLY)
                )
                bar.layout(left, bottom - reservedHeight, left + nativeWidth, bottom)
            }
            suppressBarAndParents(bar)
            viewportState.update(bar)
            val width = bar.width.coerceAtLeast(1)
            if (sceneWidth != width) sceneWidth = width
            val height = bar.height.coerceAtLeast(1)
            if (compose.measuredWidth != width || compose.measuredHeight != height) {
                compose.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
                )
                backdropDirty = true
            }
            if (compose.left != 0 || compose.top != 0 || compose.right != width || compose.bottom != height) {
                compose.layout(0, 0, width, height)
                wake()
            }
        }

        private fun selectTab(index: Int) {
            if (index !in tabs.indices) return
            val nativeIndex = tabs.indexOfFirst { it.isSelected }
            selected = nativeSelection.request(index, nativeIndex, SystemClock.uptimeMillis())
            // Submit once; the pre-draw scanner may still see the old native tab.
            wake()
            tabs[index].performClick()
        }

        fun sync() {
            regularAppearance.followAppTheme(DarkMode.on())
            iconAccent = app.morphe.extension.facebook.theme.AccentColor.glassIconAccent(regularAppearance.targetDark)
            tabs.forEach { if (it.alpha != 0f) it.alpha = 0f }
            if (tabs.indices.any { shifts.getOrNull(it) != Offset(tabs[it].translationX, tabs[it].translationY) }) {
                shifts = tabs.map { Offset(it.translationX, it.translationY) }
            }
            val index = tabs.indexOfFirst { it.isSelected }
            val acknowledged = nativeSelection.observe(index, SystemClock.uptimeMillis())
            if (selected != acknowledged) {
                selected = acknowledged
                themeDirty = true
                wake()
            }
            if (isReels() || !Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.get()) compact(false)
            nativeBadges.forEach { it.refresh() }
            val nextBadges = nativeBadges.map { it.badgeText() }
            if (badges != nextBadges) badges = nextBadges
            val iconNow = SystemClock.uptimeMillis()
            val needsArtwork = lastArtworkSelection != index || lastIconScanAt == Long.MIN_VALUE || iconNow-lastIconScanAt >= 160L
            if ((!ownsTouch || icons.isEmpty()) && needsArtwork && tabs.all { it.width > 0 && it.height > 0 }) {
                lastIconScanAt = iconNow
                lastArtworkSelection = index
                var changed: MutableList<Bitmap>? = null
                tabs.forEachIndexed { i, tab ->
                    val imageView = icon(tab)
                    val view = imageView ?: tab
                    val drawable = NativeTabArtwork.drawable(view)
                    val state = 31 * (drawable?.state?.contentHashCode() ?: view.drawableState.contentHashCode()) + if (tab.isSelected) 1 else 0
                    val width = view.width
                    val height = view.height
                    val previous = artwork[i]
                    if (previous == null || previous.drawable !== drawable || previous.state != state
                        || previous.width != width || previous.height != height) {
                        val bitmap = if (drawable != null) NativeTabArtwork.snapshot(drawable,
                            (26 * view.resources.displayMetrics.density).toInt())
                        else renderIcon(view, imageView == null)
                        val image = trimIcon(bitmap)
                        val next = changed ?: icons.toMutableList().also { changed = it }
                        if (i < next.size) next[i] = image else next.add(image)
                        artwork[i] = Artwork(drawable, state, width, height)
                    }
                }
                changed?.let { icons = it; wake() }
            }
        }

        override fun onPreDraw(): Boolean {
            val bar = barRef.get() ?: return true
            if (!NativeGlassBar.isGlass()) { release(bar); return true }
            if (!matches(nativeTabs(bar))) { prepare(bar, 0, false); return true }
            layout()
            sync()
            if (!isReels() && NativeGlassBackdrop.needsRefresh(bar.rootView, excludedContainer(bar))) wake()
            if (themeDirty || darkPage != DarkMode.on()) {
                darkPage = DarkMode.on()
                themeDirty = false
                wake()
            }
            return true
        }

        override fun onViewAttachedToWindow(view: View) = Unit
        override fun onViewDetachedFromWindow(view: View) { release(view) }

        override fun dispatch(event: MotionEvent): Boolean = ownedTouch(event, true)

        fun scrollAway(offset: Int) {
            val enabled = Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.get()
            if (!enabled || offset == 0) compact(false)
            else if (offset != previousScrollOffset) compact(offset > previousScrollOffset)
            previousScrollOffset = offset
        }

        // Use the actual tab ID so reordering or hiding a tab cannot change the rule.
        private fun isReels() = tabs.getOrNull(selected)?.id == REELS_TAB_ID

        private fun compact(requested: Boolean) {
            val value = requested && !isReels()
            if (compactTarget == value) return
            compactTarget = value
            compactAnimator?.cancel()
            compactAnimator = ValueAnimator.ofFloat(compactProgress, if (value) 1f else 0f).apply {
                duration = 200L
                interpolator = android.view.animation.DecelerateInterpolator()
                addUpdateListener {
                    compactProgress = it.animatedValue as Float
                    wake()
                }
                start()
            }
        }

        fun ownedTouch(event: MotionEvent, fromWindow: Boolean): Boolean {
            val bar = barRef.get() ?: return false
            if (closed || !NativeGlassBar.isGlass() || !bar.isShown || !bar.hasWindowFocus()
                || !compose.isAttachedToWindow) {
                cancelTouch()
                return false
            }
            if (!ownsTouch && event.actionMasked != MotionEvent.ACTION_DOWN) return false
            val copied = MotionEvent.obtain(event)
            try {
                if (fromWindow) {
                    bar.getLocationInWindow(barAt)
                    copied.offsetLocation(-barAt[0].toFloat(), -barAt[1].toFloat())
                } else copied.offsetLocation(-compose.left.toFloat(), -compose.top.toFloat())
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val density = bar.resources.displayMetrics.density
                    val bounds = NativeGlassGeometry.bounds(compose.width, compose.height, density, compactProgress)
                    val left = bounds.left
                    val right = bounds.right
                    val bottom = bounds.bottom
                    val top = bounds.top
                    val radius = bounds.height() / 2f
                    val cx = copied.x.coerceIn(left + radius, maxOf(left + radius, right - radius))
                    val cy = (top + bottom) / 2f
                    ownsTouch = right > left && copied.x >= left && copied.x < right
                        && copied.y >= top && copied.y < bottom
                        && (copied.x - cx) * (copied.x - cx) + (copied.y - cy) * (copied.y - cy) <= radius * radius
                        && bar.getGlobalVisibleRect(touchVisible)
                        && touchVisible.contains(event.rawX.toInt(), event.rawY.toInt())
                        && (!fromWindow || !NativeGlassTouchDispatcher.covered(bar, event.rawX.toInt(), event.rawY.toInt()))
                }
                if (!ownsTouch) return false
                regularAppearance.setTouching(true, SystemClock.uptimeMillis())
                wake()
                bar.parent?.requestDisallowInterceptTouchEvent(true)
                compose.mirror = true
                try { compose.dispatchTouchEvent(copied) }
                finally { compose.mirror = false }
                if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    ownsTouch = false
                    regularAppearance.setTouching(false, SystemClock.uptimeMillis())
                    bar.parent?.requestDisallowInterceptTouchEvent(false)
                }
                return true
            } finally { copied.recycle() }
        }

        fun touch(event: MotionEvent) { ownedTouch(event, false) }

        private fun cancelTouch() {
            if (!ownsTouch) return
            regularAppearance.setTouching(false, SystemClock.uptimeMillis())
            val now = SystemClock.uptimeMillis()
            val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
            compose.mirror = true
            try { compose.dispatchTouchEvent(cancel) }
            finally {
                compose.mirror = false
                cancel.recycle()
                ownsTouch = false
                barRef.get()?.parent?.requestDisallowInterceptTouchEvent(false)
            }
        }

        private fun excludedContainer(bar: View): View {
            var excluded: View = bar
            var parent = bar.parent
            val screenHeight = bar.resources.displayMetrics.heightPixels
            while (parent is View) {
                if (parent.id == android.R.id.content || parent.height <= 0 || parent.height * 3 > screenHeight) break
                excluded = parent
                parent = parent.parent
            }
            return excluded
        }

        private fun recordBackdrop(bar: ViewGroup) {
            if (compose.width <= 0 || compose.height <= 0) return
            if (holdBackdropUntilVideoReady && backdropNode.hasDisplayList()) {
                backdropDirty = false
                return
            }
            bar.getLocationInWindow(barAt)
            viewport.set(barAt[0], barAt[1], barAt[0] + compose.width, barAt[1] + compose.height)
            backdropNode.setPosition(0, 0, compose.width, compose.height)
            val canvas = backdropNode.beginRecording(compose.width, compose.height)
            val fallback = if (DarkMode.on()) 0xFF18191A.toInt() else android.graphics.Color.WHITE
            val excludedBar = excludedContainer(bar)
            try {
                NativeGlassBackdrop.draw(
                    bar.rootView, excludedBar, canvas, viewport,
                    videoSource.get(), videoFrame, fallback,
                    if (videoFrame != null) videoFrameBounds else null
                )
            } catch (error: RuntimeException) {
                android.util.Log.w("buwin: NativeGlass", "Could not record backdrop", error)
            } finally {
                backdropNode.endRecording()
            }
            backdropDirty = false
            backdropVersion++
        }

        /** Find a native video layer whose visible pixels actually sit behind the glass. */
        private fun updateVideoSource(bar: ViewGroup): View? {
            bar.getLocationInWindow(barAt)
            viewport.set(barAt[0], barAt[1], barAt[0] + compose.width, barAt[1] + compose.height)
            val current = videoSource.get()
            if (!videoProbeDirty && current != null && current.isShown
                && current.getGlobalVisibleRect(videoVisible)) {
                val root = bar.rootView
                root.getLocationInWindow(rootAt)
                videoVisible.offset(rootAt[0], rootAt[1])
                if (videoVisible.intersect(viewport)) return current
            }
            videoProbeDirty = false
            val excluded = excludedContainer(bar)
            val queue = java.util.ArrayDeque<View>()
            queue.add(bar.rootView)
            var best: View? = null
            var bestArea = 0L
            var visited = 0
            val root = bar.rootView
            root.getLocationInWindow(rootAt)
            while (queue.isNotEmpty() && visited++ < 1600) {
                val view = queue.removeFirst()
                if (view === excluded || view === compose || !view.isShown || view.alpha <= 0.01f) continue
                if (view is SurfaceView || view is TextureView && view.isAvailable) {
                    if (view.getGlobalVisibleRect(videoVisible)) {
                        videoVisible.offset(rootAt[0], rootAt[1])
                        videoCrop.set(videoVisible)
                        if (videoCrop.intersect(viewport)) {
                            val area = videoCrop.width().toLong() * videoCrop.height()
                            if (area > bestArea) { best = view; bestArea = area }
                        }
                    }
                } else if (view is ViewGroup) {
                    for (i in 0 until view.childCount) queue.add(view.getChildAt(i))
                }
            }
            if (best !== current) {
                videoGeneration++
                videoCopyPending = false
                videoCopyFailures = 0
                lastVideoCopyAt = 0L
                videoFrame = null
                videoProducer.clear()
                videoFrameBounds.setEmpty()
                videoSource = WeakReference(best)
                holdBackdropUntilVideoReady = best is SurfaceView && current != null
                    && backdropNode.hasDisplayList()
                backdropDirty = true
            }
            return best
        }

        /** Sample the native producer. Separate decoder buffers use a bounded thumbnail. */
        private fun requestVideoFrame(bar: ViewGroup, source: SurfaceView) {
            if (source.width <= 0 || source.height <= 0) return
            val producer = NativeVideoSurface.producer(source)
            if (!producer.isValid) return
            if (videoProducer.get() !== producer) {
                videoGeneration++
                videoCopyPending = false
                videoCopyFailures = 0
                lastVideoCopyAt = 0L
                videoFrame = null
                videoProducer = WeakReference(producer)
            }
            if (videoCopyPending) return
            val now = SystemClock.uptimeMillis()
            if (videoCopyFailures >= 3 && now - lastVideoCopyAt < 500L) return
            source.getLocationInWindow(videoAt)
            val root = bar.rootView
            root.getLocationInWindow(rootAt)
            if (!source.getGlobalVisibleRect(videoVisible)) return
            videoVisible.offset(rootAt[0], rootAt[1])
            videoCrop.set(videoVisible)
            if (!videoCrop.intersect(viewport)) return
            val local = Rect(videoCrop)
            local.offset(-videoAt[0], -videoAt[1])
            if (local.isEmpty) return
            val separateProducer = producer !== source.holder.surface
            // The holder's surfaceFrame describes the empty BLAST surface, not
            // Facebook's decoder buffer (observed: 1320x2347 vs 720x1280).
            // PixelCopy scales the real producer into a bounded sample when its
            // buffer dimensions are unavailable; never crop it using holder pixels.
            val sourceRect = if (separateProducer) null else surfaceRegion(
                local, source.width, source.height, source.holder.surfaceFrame) ?: return
            val scale = minOf(1f, 384f / source.width, 768f / source.height)
            val width = if (separateProducer) (source.width * scale).toInt().coerceAtLeast(1) else videoCrop.width()
            val height = if (separateProducer) (source.height * scale).toInt().coerceAtLeast(1) else videoCrop.height()
            val frameBounds = if (separateProducer) Rect(0, 0, source.width, source.height) else Rect(local)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val ticket = videoGeneration
            videoCopyPending = true
            lastVideoCopyAt = now
            try {
                val finished = PixelCopy.OnPixelCopyFinishedListener { result ->
                    if (ticket != videoGeneration || closed || videoSource.get() !== source
                        || videoProducer.get() !== producer) {
                        bitmap.recycle()
                    } else if (result == PixelCopy.SUCCESS) {
                        videoCopyPending = false
                        val firstFrame = videoFrame == null
                        // The RenderNode keeps its own reference to recorded pixels; don't
                        // recycle a frame while RenderThread may still be using it.
                        videoFrame = bitmap
                        videoFrameBounds.set(frameBounds)
                        if (firstFrame || videoCopyFailures > 0) {
                            android.util.Log.i("buwin: NativeGlass", "Video producer copy ready; separate=$separateProducer sample=${width}x$height")
                        }
                        videoCopyFailures = 0
                        holdBackdropUntilVideoReady = false
                        backdropDirty = true
                        // Present on the next display pulse, including when an
                        // earlier failed copy had scheduled an idle retry timer.
                        wake()
                    } else {
                        videoCopyPending = false
                        bitmap.recycle()
                        videoCopyFailures++
                        if (videoCopyFailures == 1 || videoCopyFailures == 3) {
                            android.util.Log.w("buwin: NativeGlass", "Video surface copy failed: $result")
                        }
                    }
                }
                if (sourceRect == null) PixelCopy.request(producer, bitmap, finished, videoHandler)
                else PixelCopy.request(producer, sourceRect, bitmap, finished, videoHandler)
            } catch (error: IllegalArgumentException) {
                videoCopyPending = false
                bitmap.recycle()
                videoCopyFailures++
                android.util.Log.w("buwin: NativeGlass", "Video surface copy unavailable", error)
            }
        }

        private fun surfaceRegion(region: Rect, viewWidth: Int, viewHeight: Int, buffer: Rect): Rect? {
            if (viewWidth <= 0 || viewHeight <= 0 || buffer.isEmpty || region.isEmpty) return null
            val clipped = Rect(region)
            if (!clipped.intersect(0, 0, viewWidth, viewHeight)) return null
            return Rect(
                buffer.left + (clipped.left.toLong() * buffer.width() / viewWidth).toInt(),
                buffer.top + (clipped.top.toLong() * buffer.height() / viewHeight).toInt(),
                buffer.left + ((clipped.right.toLong() * buffer.width() + viewWidth - 1) / viewWidth).toInt(),
                buffer.top + ((clipped.bottom.toLong() * buffer.height() + viewHeight - 1) / viewHeight).toInt()
            )
        }

        fun close() {
            if (closed) return
            cancelTouch()
            closed = true
            compactAnimator?.cancel()
            compactAnimator = null
            videoGeneration++
            videoCopyPending = false
            videoSource.clear()
            videoProducer.clear()
            videoFrame = null
            videoHandler.removeCallbacksAndMessages(null)
            handler.removeCallbacks(captureFrame)
            compose.removeCallbacks(captureFrame)
            ownsTouch = false
            val bar = barRef.get()
            if (bar != null) {
                NativeGlassTouchDispatcher.detach(bar, this)
                if (bar.viewTreeObserver.isAlive) {
                    bar.viewTreeObserver.removeOnPreDrawListener(this)
                    bar.viewTreeObserver.removeOnScrollChangedListener(scrollListener)
                    bar.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
                }
                bar.removeOnAttachStateChangeListener(this)
                viewportState.restore()
                dividers.forEach { (view, alpha) -> view.alpha = alpha }
                surfaces.asReversed().forEach { it.restore() }
                bar.layoutParams?.let { params ->
                    if (params.height == reservedHeight && originalHeight != null) {
                        params.height = originalHeight
                        bar.layoutParams = params
                    }
                }
                tabs.forEachIndexed { i, tab ->
                    tab.alpha = original[i].first
                    tab.importantForAccessibility = original[i].second
                }
                compose.disposeComposition()
                bar.overlay.remove(compose)
            }
            owner.close()
            scope.cancel()
            backdropNode.discardDisplayList()
            icons = emptyList()
        }

        private fun renderIcon(view: View, customTab: Boolean): Bitmap {
            // Some Facebook builds use a custom-drawn tab instead of ImageView.
            // Snapshot its native artwork while omitting text labels/badges.
            val text = mutableListOf<Pair<View, Float>>()
            fun hideLabels(child: View) {
                if (child is android.widget.TextView) {
                    text += child to child.alpha
                    child.alpha = 0f
                } else if (child is ViewGroup) for (i in 0 until child.childCount) hideLabels(child.getChildAt(i))
            }
            if (customTab) hideLabels(view)
            return try {
                Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            } finally { text.forEach { (child, alpha) -> child.alpha = alpha } }
        }

        private fun trimIcon(bitmap: Bitmap): Bitmap {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            var left = bitmap.width
            var top = bitmap.height
            var right = -1
            var bottom = -1
            for (y in 0 until bitmap.height) {
                for (x in 0 until bitmap.width) {
                    if ((pixels[y * bitmap.width + x] ushr 24) > 16) {
                        left = minOf(left, x)
                        top = minOf(top, y)
                        right = maxOf(right, x)
                        bottom = maxOf(bottom, y)
                    }
                }
            }
            return if (right >= left && bottom >= top) {
                Bitmap.createBitmap(bitmap, left, top, right - left + 1, bottom - top + 1)
            } else bitmap
        }

        private fun icon(view: View): android.widget.ImageView? {
            if (view.visibility != View.VISIBLE || nativeBadges.any { it.isBadge(view) }) return null
            if (view is android.widget.ImageView && view.width > 0 && view.height > 0 && view.drawable != null) return view
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    icon(view.getChildAt(i))?.let { return it }
                }
            }
            return null
        }
    }
}
