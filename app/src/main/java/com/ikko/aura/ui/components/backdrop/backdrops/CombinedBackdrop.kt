/*
 * Vendored from Kyant0/backdrop v2.0.0 (io.github.kyant0:backdrop)
 * https://github.com/Kyant0/backdrop — Copyright 2025 Kyant0, Apache License 2.0
 *
 * Vendored so the library ships as source with this app (binary AARs compiled
 * against older Compose broke at runtime) and to add a backdrop resolution
 * scale for cheaper effect rendering. KMP expect/actual declarations were
 * merged into this single Android source set. Package renamed accordingly.
 */
package com.ikko.aura.ui.components.backdrop.backdrops

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import com.ikko.aura.ui.components.backdrop.Backdrop
import com.ikko.aura.ui.components.backdrop.BackdropRecording

@Composable
fun rememberCombinedBackdrop(
    backdrop1: Backdrop,
    backdrop2: Backdrop
): Backdrop {
    return remember(backdrop1, backdrop2) {
        Combined2Backdrops(backdrop1, backdrop2)
    }
}

@Composable
fun rememberCombinedBackdrop(
    backdrop1: Backdrop,
    backdrop2: Backdrop,
    backdrop3: Backdrop
): Backdrop {
    return remember(backdrop1, backdrop2, backdrop3) {
        Combined3Backdrops(backdrop1, backdrop2, backdrop3)
    }
}

@Composable
fun rememberCombinedBackdrop(vararg backdrops: Backdrop): Backdrop {
    return remember(*backdrops) {
        CombinedBackdrops(*backdrops)
    }
}

@Immutable
internal class Combined2Backdrops(
    val backdrop1: Backdrop,
    val backdrop2: Backdrop
) : Backdrop {

    override val isCoordinatesDependent: Boolean =
        backdrop1.isCoordinatesDependent || backdrop2.isCoordinatesDependent

    override val version: Int get() = BackdropRecording.combine(backdrop1.version, backdrop2.version)

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        with(backdrop1) { drawBackdrop(density, coordinates, layerBlock) }
        with(backdrop2) { drawBackdrop(density, coordinates, layerBlock) }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Combined2Backdrops) return false
        return backdrop1 == other.backdrop1 && backdrop2 == other.backdrop2
    }

    override fun hashCode(): Int {
        var result = backdrop1.hashCode()
        result = 31 * result + backdrop2.hashCode()
        return result
    }
}

@Immutable
internal class Combined3Backdrops(
    val backdrop1: Backdrop,
    val backdrop2: Backdrop,
    val backdrop3: Backdrop
) : Backdrop {

    override val isCoordinatesDependent: Boolean =
        backdrop1.isCoordinatesDependent ||
                backdrop2.isCoordinatesDependent ||
                backdrop3.isCoordinatesDependent

    override val version: Int get() = BackdropRecording.combine(backdrop1.version, backdrop2.version, backdrop3.version)

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        with(backdrop1) { drawBackdrop(density, coordinates, layerBlock) }
        with(backdrop2) { drawBackdrop(density, coordinates, layerBlock) }
        with(backdrop3) { drawBackdrop(density, coordinates, layerBlock) }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Combined3Backdrops) return false
        return backdrop1 == other.backdrop1 &&
                backdrop2 == other.backdrop2 &&
                backdrop3 == other.backdrop3
    }

    override fun hashCode(): Int {
        var result = backdrop1.hashCode()
        result = 31 * result + backdrop2.hashCode()
        result = 31 * result + backdrop3.hashCode()
        return result
    }
}

@Immutable
internal class CombinedBackdrops(
    vararg val backdrops: Backdrop
) : Backdrop {

    override val isCoordinatesDependent: Boolean =
        backdrops.any { it.isCoordinatesDependent }

    override val version: Int get() = BackdropRecording.combine(*IntArray(backdrops.size) { backdrops[it].version })

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        backdrops.forEach { backdrop ->
            with(backdrop) { drawBackdrop(density, coordinates, layerBlock) }
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CombinedBackdrops) return false
        return backdrops.contentEquals(other.backdrops)
    }

    override fun hashCode(): Int = backdrops.contentHashCode()
}
