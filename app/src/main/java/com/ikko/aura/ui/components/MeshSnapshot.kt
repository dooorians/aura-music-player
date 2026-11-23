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
class MeshSnapshot internal constructor(internal val graphicsLayer: GraphicsLayer) : Backdrop {
    override val isCoordinatesDependent: Boolean = true

    /** Where the background is, in the window: set by the background, which fills the screen. */
    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)

    /** Where the drift was when the picture was last taken, in seconds of the background's clock. */
    internal var phase = 0f

    /** The colours the picture was last taken with. */
    internal var shownColours: List<androidx.compose.ui.graphics.Color>? = null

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
        // Every step of the drift (thirty a second): the bar and the mini player are drawn over a background that moves at that rate, and a picture taken
        // less often (once a second, four times, sixteen) showed as steps in what they look through, which looked like flicker. Taken after the
        // frame that moves the drift, it costs the screen a frame of its own and no more (inside that frame it added 5 ms to it).
        const val EVERY_MS = 30L
        // About twice a frame at 60 Hz while the colours change: the bar and the mini player show the fade as it goes.
        const val COLOURS_MS = 33L

        /** Whether a picture is to be taken now: the first one at once, then at every step of the drift, and every 33 ms while the colours change. */
        fun due(nowMs: Long, lastMs: Long, coloursChanged: Boolean): Boolean =
            lastMs == 0L || nowMs - lastMs >= (if (coloursChanged) COLOURS_MS else EVERY_MS)

        /** The size of the picture along one side: the screen's, over the background's reduction. */
        fun sizeOf(screenPx: Int): Int = (screenPx / MESH_DOWN).coerceAtLeast(1)
    }
}

@Composable
fun rememberMeshSnapshot(): MeshSnapshot {
    val layer = rememberGraphicsLayer()
    return remember(layer) {
        layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        MeshSnapshot(layer)
    }
}
