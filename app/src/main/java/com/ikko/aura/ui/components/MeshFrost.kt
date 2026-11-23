package com.ikko.aura.ui.components

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.dp

/**
 * A surface frosted by the page's background alone, as cheap as a frost can be: the background's picture, already saturated (see
 * [MeshSnapshot.frostLayer]), drawn at this surface's place through its shape, under the charcoal veil of the menus and a hairline rim. No blur, no
 * colour matrix, no layer of its own: one textured rectangle. For what sits on the background and has nothing of the page under it (the pages' cards);
 * what has the page behind it (the mini player, the search bar) looks through [frostedGlass].
 *
 * Clip the surface to its shape before this (`Modifier.clip(shape)`): the picture is drawn as a rectangle.
 */
fun Modifier.meshFrost(shape: CornerBasedShape, snapshot: MeshSnapshot): Modifier = this then MeshFrostElement(shape, snapshot)

private class MeshFrostElement(val shape: CornerBasedShape, val snapshot: MeshSnapshot) : ModifierNodeElement<MeshFrostNode>() {
    override fun create() = MeshFrostNode(shape, snapshot)

    override fun update(node: MeshFrostNode) {
        node.shape = shape
        node.snapshot = snapshot
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "meshFrost"
    }

    override fun equals(other: Any?): Boolean = other is MeshFrostElement && other.shape == shape && other.snapshot === snapshot
    override fun hashCode(): Int = 31 * shape.hashCode() + System.identityHashCode(snapshot)
}

private class MeshFrostNode(var shape: CornerBasedShape, var snapshot: MeshSnapshot) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var coordinates: LayoutCoordinates? = null
    private var lastPosition = Offset.Unspecified

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        this.coordinates = coordinates
        // Drawn again only when it has moved (a scroll): the picture is the same at the same place.
        val position = coordinates.positionInWindow()
        if (position != lastPosition) {
            lastPosition = position
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        // Read here, so that a new picture of the background draws this again.
        snapshot.observeRecordings()
        val own = coordinates
        val ground = snapshot.layerCoordinates
        if (own != null && ground != null && own.isAttached && ground.isAttached) {
            val offset = try {
                ground.localPositionOf(own)
            } catch (_: Exception) {
                own.positionInWindow() - ground.positionInWindow()
            }
            translate(-offset.x, -offset.y) {
                scale(MESH_DOWN.toFloat(), MESH_DOWN.toFloat(), pivot = Offset.Zero) {
                    drawLayer(snapshot.frostLayer)
                }
            }
        }
        drawRect(FROST_VEIL.copy(alpha = com.ikko.aura.ui.wispmenu.render.FrostStill.veil))
        val outline = shape.createOutline(size, layoutDirection, this)
        drawOutline(outline, Color.White.copy(alpha = 0.10f), style = Stroke(width = 1.dp.toPx()))
        drawContent()
    }
}

/** The menus' charcoal (see [frostedGlass]). */
private val FROST_VEIL = Color(0xFF1C1C1E)
