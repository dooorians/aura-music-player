package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import com.ikko.aura.ui.components.backdrop.Backdrop

/**
 * A picture of the background that the glass looks through: taken on its own, a quarter of the screen's size like the background itself, and not
 * again for a second, or for a tenth of a second while the colours change.
 *
 * The glass used to look through the background itself, recorded into a layer of its own at most once a second. But what the layer held was the
 * live background, not a copy of it: the background changes thirty times a second, and every layer that holds it, however indirectly, is made
 * again with it, which for a pane of glass is the blur and the lens, two or three passes of the GPU, thirty times a second. Taken apart from it, the
 * picture does not change between two pictures and nothing is made again.
 */
@Stable
class MeshSnapshot internal constructor(
    internal val graphicsLayer: GraphicsLayer,
    /**
     * The same picture with its colours already pushed up (saturation 1.8): what the frosted cards of the pages show (see [meshFrost]). Made with the
     * picture, so a card has nothing to compute: the glass ran its blur and its colour matrix for every card at every frame of a scroll, and the
     * background it looks through is a field of soft gradients, which the blur does not change.
     */
    internal val frostLayer: GraphicsLayer,
) : Backdrop {
    override val isCoordinatesDependent: Boolean = true

    /** Read while drawing by what shows the picture, so that it is drawn again when the picture is. */
    internal fun observeRecordings(): Int = tick

    /** Where the background is, in the window: set by the background, which fills the screen. */
    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)

    private var tick by mutableIntStateOf(0)
    private var recordings = 0

    /** When the last picture was taken. */
    internal var lastMs = 0L

    override val version: Int get() = recordings

    /** The picture was taken again: the glass that looks through it draws again. */
    internal fun recorded() {
        recordings++
        tick++
    }

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        @Suppress("UNUSED_VARIABLE")
        val observed = tick
        val coordinates = coordinates ?: return
        val layerCoordinates = layerCoordinates ?: return
        val offset = try {
            layerCoordinates.localPositionOf(coordinates)
        } catch (_: Exception) {
            coordinates.positionInWindow() - layerCoordinates.positionInWindow()
        }
        withTransform({
            translate(-offset.x, -offset.y)
            scale(MESH_DOWN.toFloat(), MESH_DOWN.toFloat(), pivot = Offset.Zero)
        }) {
            drawLayer(graphicsLayer)
        }
    }

    companion object {
        const val EVERY_MS = 1000L
        // About every frame while the colours change: the frosted cards show this picture over the background, and at a tenth of a second the
        // background's fade (which moves at every frame) came out as four steps on them. The picture is a quarter of the screen's side, a few
        // thousand pixels of shader: that is cheap, for the half second a change of colours lasts.
        const val COLOURS_MS = 16L

        /** Whether a picture is to be taken now: the first one at once, then once a second, and every tenth of a second while the colours change. */
        fun due(nowMs: Long, lastMs: Long, coloursChanged: Boolean): Boolean =
            lastMs == 0L || nowMs - lastMs >= (if (coloursChanged) COLOURS_MS else EVERY_MS)

        /** The size of the picture along one side: the screen's, over the background's reduction. */
        fun sizeOf(screenPx: Int): Int = (screenPx / MESH_DOWN).coerceAtLeast(1)
    }
}

@Composable
fun rememberMeshSnapshot(): MeshSnapshot {
    val layer = rememberGraphicsLayer()
    val frostLayer = rememberGraphicsLayer()
    return remember(layer, frostLayer) {
        layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        MeshSnapshot(layer, frostLayer)
    }
}
