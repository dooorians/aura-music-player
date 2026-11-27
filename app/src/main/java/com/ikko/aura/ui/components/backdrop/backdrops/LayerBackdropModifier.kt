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

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import com.ikko.aura.ui.components.backdrop.LocalGlassSettle
import com.ikko.aura.ui.components.backdrop.internal.recordLayer

fun Modifier.layerBackdrop(
    backdrop: LayerBackdrop,
    enabled: Boolean = true,
    enabledProvider: (() -> Boolean)? = null,
): Modifier = this then LayerBackdropElement(backdrop, enabled, enabledProvider)

private class LayerBackdropElement(
    val backdrop: LayerBackdrop,
    val enabled: Boolean,
    val enabledProvider: (() -> Boolean)?,
) : ModifierNodeElement<LayerBackdropNode>() {

    override fun create(): LayerBackdropNode {
        return LayerBackdropNode(backdrop, enabled, enabledProvider)
    }

    override fun update(node: LayerBackdropNode) {
        var changed = false
        if (node.backdrop != backdrop) {
            node.backdrop.layerCoordinates = null
            node.backdrop = backdrop
            node.resetCoordinatesCache()
            changed = true
        }
        val enabledParamChanged = node.enabled != enabled
        if (enabledParamChanged) {
            node.enabled = enabled
        }
        val providerChanged = node.enabledProvider !== enabledProvider
        if (providerChanged) {
            node.enabledProvider = enabledProvider
        }
        if (enabledParamChanged || providerChanged) {
            val nowEnabled = enabled && (enabledProvider == null || Snapshot.withoutReadObservation { enabledProvider.invoke() })
            if (node.lastEvaluatedEnabled != nowEnabled) {
                node.lastEvaluatedEnabled = nowEnabled
                changed = true
            }
        }
        if (changed) {
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layerBackdrop"
        properties["backdrop"] = backdrop
        properties["enabled"] = enabled
        properties["enabledProvider"] = enabledProvider
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LayerBackdropElement) return false

        if (backdrop != other.backdrop || enabled != other.enabled || enabledProvider !== other.enabledProvider) return false

        return true
    }

    override fun hashCode(): Int {
        var result = backdrop.hashCode()
        result = 31 * result + enabled.hashCode()
        result = 31 * result + (enabledProvider?.hashCode() ?: 0)
        return result
    }
}

private class LayerBackdropNode(
    var backdrop: LayerBackdrop,
    var enabled: Boolean,
    var enabledProvider: (() -> Boolean)?,
) : DrawModifierNode, GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode, Modifier.Node() {

    private var lastPositionInWindow = Offset.Unspecified
    private var lastSize = IntSize.Zero
    private var wasRecording = false
    internal var lastEvaluatedEnabled: Boolean? = null

    override fun ContentDrawScope.draw() {
        val isEnabled = enabled && (enabledProvider == null || enabledProvider!!.invoke())
        lastEvaluatedEnabled = isEnabled
        if (!isEnabled) {
            wasRecording = false
            drawContent()
            return
        }
        // Vendored change: record once and composite, rather than upstream's
        // draw-then-record.
        //
        // Upstream draws the content to the screen and then draws all of it a
        // second time into the layer, which puts the entire app through the draw
        // pass twice on every frame the glass is switched on — and this node
        // wraps the whole page, so "the entire app" is what that is. Recording
        // first and then blitting the finished layer to the screen produces the
        // same pixels off one pass.
        //
        // The layer is the node's own size, so this does clip anything a child
        // paints outside its bounds. Nothing here does — the pages are lists
        // inside a full-screen container — but a child that grew a shadow past
        // the edge would lose it, which upstream would not.
        // A degenerate size would record an empty layer, and unlike upstream there
        // is no direct draw left to fall back on — the page would simply vanish.
        if (size.width < 1f || size.height < 1f) {
            drawContent()
            return
        }
        recordLayer(this@LayerBackdropNode, backdrop.graphicsLayer) { backdrop.onDraw(this@draw) }
        drawLayer(backdrop.graphicsLayer)
        backdrop.changed()
        if (!wasRecording) {
            wasRecording = true
            backdrop.invalidateTick++
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            if (currentValueOf(LocalGlassSettle)?.frozen == true && backdrop.layerCoordinates != null) {
                return
            }
            val position = coordinates.positionInWindow()
            if (position != lastPositionInWindow || coordinates.size != lastSize) {
                lastPositionInWindow = position
                lastSize = coordinates.size
                backdrop.layerCoordinates = coordinates
                backdrop.changed()
            }
        }
    }

    override fun onDetach() {
        backdrop.layerCoordinates = null
        backdrop.changed()
        lastEvaluatedEnabled = null
        resetCoordinatesCache()
    }

    fun resetCoordinatesCache() {
        lastPositionInWindow = Offset.Unspecified
        lastSize = IntSize.Zero
    }
}
