/* Copyright 2026 Ruslin contributors. */
package app.morphe.extension.tiktok.glass

import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import com.kyant.backdrop.Backdrop

/** Observe native frames in the lens's draw scope as well as in its source recorder.
 * A nested native RenderNode/TextureLayer is outside Compose's layer dependency graph;
 * changing it alone can leave a consumer's offscreen RenderEffect cached indefinitely.
 */
internal class NativeFrameBackdrop(
    private val source: Backdrop,
    private val frameVersion: () -> Int
) : Backdrop {
    override val isCoordinatesDependent: Boolean get() = source.isCoordinatesDependent
    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        frameVersion()
        with(source) { drawBackdrop(density, coordinates, layerBlock) }
    }
}
