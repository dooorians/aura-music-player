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
    // Compose state so DrawBackdropNode.draw() ALWAYS stays subscribed to backdrop.version even on frames
    // where recordLayer() is skipped (e.g. while frozen during player open/close transitions).
    private var recordings by mutableIntStateOf(0)

    /** When the last picture was taken. */
    internal var lastMs = 0L

    override val version: Int get() = recordings

    /** The picture was taken again (or surfaces shifted back on-screen): glass sampling it redraws. */
    internal fun recorded() {
        recordings++
        tick++
    }

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        @Suppress("UNUSED_VARIABLE")
        val observed = tick
        val coordinates = coordinates ?: return
        val layerCoordinates = layerCoordinates ?: return
        val rawOffset = try {
            layerCoordinates.localPositionOf(coordinates)
        } catch (_: Exception) {
            coordinates.positionInWindow() - layerCoordinates.positionInWindow()
        }
        // Clamp within the screen-sized mesh bounds so cards composed off-screen in PagedContainer (e.g. Home at
        // translationX = -width while returning to Library) never record empty transparent/black pixels.
        val layerSize = layerCoordinates.size
        val maxX = (layerSize.width.toFloat() - size.width).coerceAtLeast(0f)
        val maxY = (layerSize.height.toFloat() - size.height).coerceAtLeast(0f)
        val offsetX = if (layerSize.width > 0) rawOffset.x.coerceIn(0f, maxX) else rawOffset.x
        val offsetY = if (layerSize.height > 0) rawOffset.y.coerceIn(0f, maxY) else rawOffset.y
        withTransform({
            translate(-offsetX, -offsetY)
            scale(MESH_DOWN.toFloat(), MESH_DOWN.toFloat(), pivot = Offset.Zero)
        }) {
            drawLayer(graphicsLayer)
        }
    }

    companion object {
        // Once a second at most when nothing changes (see the flow in EctoMesh: the picture is taken when the colours change), and every tenth of a second
        // while they do.
        const val EVERY_MS = 1000L
        /** Minimum interval between colour-fade glass snapshots so glass tint tracks colour changes smoothly without stalling. */
        const val COLOURS_MS = 100L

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
    return remember(layer) {
        layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        MeshSnapshot(layer)
    }
}
