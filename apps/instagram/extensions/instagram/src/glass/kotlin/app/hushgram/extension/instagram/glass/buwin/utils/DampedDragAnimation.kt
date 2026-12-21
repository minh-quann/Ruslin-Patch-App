/* Kyant0 component customized in Ruslin; source hash in third-party/kyant0-backdrop/buwin.sha256.json. */
package app.hushgram.extension.instagram.glass.buwin.utils

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import app.hushgram.extension.instagram.glass.buwin.utils.inspectDragGestures
import app.buwin.glass.GlassFingerVelocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val onDragStarted: DampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: DampedDragAnimation.() -> Unit,
    val onDrag: DampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
) {

    private val valueAnimationSpec =
        spring(1f, 1000f, visibilityThreshold)
    private val velocityAnimationSpec =
        spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec =
        spring(1f, 1000f, 0.001f)
    private val scaleXAnimationSpec =
        spring(0.6f, 250f, 0.001f)
    private val scaleYAnimationSpec =
        spring(0.7f, 250f, 0.001f)

    private val valueAnimation =
        Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation =
        Animatable(0f, 5f)
    private val pressProgressAnimation =
        Animatable(0f, 0.001f)
    private val scaleXAnimation =
        Animatable(initialScale, 0.001f)
    private val scaleYAnimation =
        Animatable(initialScale, 0.001f)

    private val mutatorMutex = MutatorMutex()

    private val velocityTracker = VelocityTracker()
    private var releaseJob: Job? = null
    private var pointerIdleJob: Job? = null
    private var fingerVelocity: GlassFingerVelocity? = null
    private var lastFingerValue = 0f

    /** Position may travel from any tab; this travel is never sampled as finger speed. */
    fun beginPointer(value: Float, uptimeMillis: Long) {
        fingerVelocity = GlassFingerVelocity(value, uptimeMillis, valueRange.endInclusive - valueRange.start)
        lastFingerValue = value
        press()
        settlePointerVelocity()
        movePointerPosition(value)
    }

    fun movePointer(value: Float, uptimeMillis: Long) {
        val tracker = fingerVelocity ?: return
        if (value == lastFingerValue) return
        lastFingerValue = value
        val velocity = tracker.sample(value, uptimeMillis)
        movePointerPosition(value)
        pointerIdleJob?.cancel()
        animationScope.launch {
            velocityAnimation.animateTo(velocity, velocityAnimationSpec)
        }
        // MotionEvents stop when the finger stops. Do not leave drag stretch
        // frozen on screen throughout a stationary hold.
        pointerIdleJob = animationScope.launch {
            delay(80L)
            launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
        }
    }

    fun endPointer(value: Float) {
        fingerVelocity = null
        movePointerPosition(value)
        settlePointerVelocity()
        release()
    }

    private fun movePointerPosition(value: Float) {
        // Let Animatable retarget itself: cancelling its job first discards
        // lastFrameTimeNanos and can restart at t=0 on every MOVE.
        animationScope.launch {
            valueAnimation.animateTo(value.coerceIn(valueRange), valueAnimationSpec)
        }
    }

    private fun settlePointerVelocity() {
        pointerIdleJob?.cancel()
        animationScope.launch {
            velocityAnimation.animateTo(0f, velocityAnimationSpec)
        }
    }

    val value: Float get() = valueAnimation.value
    val progress: Float get() = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start)
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragStopped()
                release()
            }
        ) { change, dragAmount ->
            onDrag(size, dragAmount)
        }
    }

    fun press() {
        releaseJob?.cancel()
        velocityTracker.resetTracking()
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    fun release() {
        if (fingerVelocity != null) return
        releaseJob?.cancel()
        releaseJob = animationScope.launch {
            awaitFrame()
            if (value != targetValue) {
                val threshold = maxOf(0.001f, (valueRange.endInclusive - valueRange.start) * 0.025f)
                snapshotFlow { valueAnimation.value }
                    .filter { abs(it - valueAnimation.targetValue) < threshold }
                    .first()
            }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
        }
    }

    fun updateValue(value: Float) {
        val targetValue = value.coerceIn(valueRange)
        animationScope.launch {
            launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) { updateVelocity() } }
        }
    }

    fun animateToValue(value: Float) {
        if (fingerVelocity != null) return
        animationScope.launch {
            mutatorMutex.mutate {
                press()
                val targetValue = value.coerceIn(valueRange)
                launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) }
                if (velocity != 0f) {
                    launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                }
                release()
            }
        }
    }

    private fun updateVelocity() {
        velocityTracker.addPosition(
            System.currentTimeMillis(),
            Offset(value, 0f)
        )
        val targetVelocity = velocityTracker.calculateVelocity().x / (valueRange.endInclusive - valueRange.start)
        animationScope.launch { velocityAnimation.animateTo(targetVelocity, velocityAnimationSpec) }
    }
}
