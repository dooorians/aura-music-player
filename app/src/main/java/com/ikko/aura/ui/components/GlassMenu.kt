package com.ikko.aura.ui.components

import android.content.Context
import android.content.ContextWrapper
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReusableComposeNode
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ikko.aura.ui.wispmenu.WispMenuAnchor
import com.ikko.aura.ui.wispmenu.overlay.GlassMenuOverlay
import com.ikko.aura.ui.wispmenu.records.GlassMenuItemRecord

/*
 * The menu of the app is the menu of rit3zh/expo-glass-custom-menu, ported as it is (see ui/wispmenu): the button turns into a bead of glass that
 * stretches into the menu, which a finger can scrub and choose from. This file is the bridge from the app's screens to it: a screen declares its
 * rows as it always did ([DesignMenu] and its rows, [GlassMenu] and its items), and a [GlassMenuState] opens and closes the menu from the button.
 */

private tailrec fun Context.activity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/**
 * One menu's state: where its button is, the rows its screen declared, and whether the menu is out. The menu itself is drawn by a layer over the whole
 * window (the repository's overlay); this only asks it to open and close.
 */
@Stable
class GlassMenuState internal constructor(private val context: Context, private val light: GlassLight) {
    /** The button's rectangle in the window, kept up to date by [glassMenuAnchor]. */
    var anchor: Rect by mutableStateOf(Rect.Zero)
        internal set

    /** True from the moment the menu opens until the glass has gone back into its button. */
    var visible: Boolean by mutableStateOf(false)
        private set

    /** The menu's target: open, or on its way to being closed. */
    var isOpen: Boolean by mutableStateOf(false)
        private set

    /** Where the menu says the real button is drawn, frame by frame: its opacity (1 at rest, 0 while the menu is out), and the size and place of the glass. */
    private var pose by mutableStateOf(ButtonPose.Rest)

    /**
     * The button and the bead trade places by a crossfade: as the glass leaves the button (or comes back to it) the real button fades out (or in)
     * while the bead fades in (or out). The button is the real one, at the tint it has at rest, not a picture of it; the bead is glass of the same
     * recipe, so what the eye meets at the handover is two near-equal discs blending, not one replacing the other.
     */
    val buttonAlpha: Float get() = if (visible) pose.opacity else 1f
    internal val buttonScale: Float get() = if (visible) pose.scale else 1f
    internal val buttonDx: Float get() = if (visible) pose.dx else 0f
    internal val buttonDy: Float get() = if (visible) pose.dy else 0f

    internal var items: List<GlassMenuItemRecord> = emptyList()
    internal var widthDp: Float? = null
    internal var alignStart: Boolean = false
    private var wisp: WispMenuAnchor? = null

    /** The rows, as the screen declares them now: given to the open menu only when they have changed (a new list would put the finger's highlight out). */
    internal fun declare(rows: List<GlassMenuItemRecord>, width: Float?, start: Boolean) {
        widthDp = width
        alignStart = start
        val same = rows.size == items.size && rows.indices.all { i ->
            val a = rows[i]
            val b = items[i]
            a.title == b.title && a.subtitle == b.subtitle && a.checked == b.checked && a.chevron == b.chevron && a.disabled == b.disabled &&
                a.destructive == b.destructive && a.separator == b.separator && a.heading == b.heading && a.icon == b.icon && a.iconShape === b.iconShape &&
                a.tiles?.size == b.tiles?.size &&
                (a.tiles == null || a.tiles.indices.all { k ->
                    val ta = a.tiles[k]; val tb = b.tiles!![k]
                    ta.id == tb.id && ta.label == tb.label && ta.icon == tb.icon && ta.selected == tb.selected && ta.keepOpen == tb.keepOpen
                })
        }
        items = rows
        if (!same) wisp?.takeIf { visible }?.items = rows
    }

    /**
     * Opens the menu out of [at] (a rectangle in the window) rather than out of a button: a long press. [glassTrigger] false: no bead of glass, the
     * menu grows out of the place and fades in, as the repository does for a trigger that is not glass.
     */
    fun openAt(at: Rect, glassTrigger: Boolean = false) {
        anchor = at
        triggerIsGlass = glassTrigger
        open()
    }

    private var triggerIsGlass = true
    private var openToken = 0

    private fun bindCallbacks(anchorView: WispMenuAnchor, token: Int) {
        anchorView.onSourcePose = { opacity, scale, dx, dy ->
            if (token == openToken) pose = ButtonPose(opacity, scale, dx, dy)
        }
        anchorView.onFirstFrame = {
            if (token == openToken) visible = true
        }
        anchorView.onSelect = { item, _ -> item.onSelect() }
        anchorView.onOpenChange = { open ->
            if (token == openToken) isOpen = open
        }
        anchorView.onFinished = {
            if (token == openToken) resetVisualState(anchorView)
        }
    }

    private fun resetVisualState(anchorView: WispMenuAnchor? = wisp) {
        visible = false
        isOpen = false
        pose = ButtonPose.Rest
        anchorView?.frost = null
    }

    fun open() {
        if (isOpen || items.isEmpty() || anchor == Rect.Zero) return
        val root = context.activity()?.window?.decorView as? ViewGroup ?: return
        val a = wisp ?: WispMenuAnchor(context).also { wisp = it }
        a.light = light
        a.rect.set(anchor.left, anchor.top, anchor.right, anchor.bottom)
        a.menuWidth = widthDp
        a.alignment = if (alignStart) "start" else "auto"
        a.items = items

        // If the same menu is still actively closing (before linger), reverse-open it in place
        // instead of capturing a FrostStill over the collapsing panel.
        val existingOverlay = a.overlay
        val reopeningClosing = visible &&
            existingOverlay != null &&
            existingOverlay.isAttachedToWindow &&
            !existingOverlay.isFinishing &&
            existingOverlay.menuSession?.let { it.anchor === a && !it.expanded } == true

        val token = ++openToken
        bindCallbacks(a, token)
        if (reopeningClosing) {
            isOpen = true
            existingOverlay.open(a, null)
            return
        }

        visible = false
        a.resetCapture()
        val frosted = com.ikko.aura.ui.wispmenu.render.FrostStill.enabled
        a.frost = null
        a.glass = triggerIsGlass && !frosted
        pose = ButtonPose.Rest
        val overlay = GlassMenuOverlay.obtain(root)
        a.overlay = overlay
        overlay.register(a)
        isOpen = true
        if (frosted) {
            // The still of the window is taken, and blurred, before the panel grows over it (BitChord waits for its own the same way).
            val window = context.activity()?.window
            if (window == null) {
                overlay.open(a, null)
            } else {
                com.ikko.aura.ui.wispmenu.render.FrostStill.capture(window, context.resources.displayMetrics.density) { still ->
                    if (token != openToken) return@capture
                    val currentRoot = context.activity()?.window?.decorView as? ViewGroup
                    if (currentRoot == null || !currentRoot.isAttachedToWindow) {
                        if (token == openToken) resetVisualState(a)
                        return@capture
                    }
                    val activeOverlay = GlassMenuOverlay.obtain(currentRoot)
                    a.overlay = activeOverlay
                    activeOverlay.register(a)
                    a.frost = still
                    activeOverlay.open(a, null)
                }
            }
        } else {
            overlay.open(a, null)
        }
    }

    /** The button moved (a page scrolled, a layout changed): the menu opens from, and goes back into, where it is now. */
    internal fun anchorMoved() {
        wisp?.rect?.set(anchor.left, anchor.top, anchor.right, anchor.bottom)
    }

    fun close() {
        if (!isOpen && !visible) return
        val a = wisp
        val overlay = a?.overlay
        val active = overlay?.menuSession
        if (overlay != null && active?.anchor === a && active.expanded) {
            overlay.requestClose()
        } else {
            openToken++
            resetVisualState(a)
            if (overlay != null) overlay.unregister(a)
        }
    }

    internal fun dispose() {
        val a = wisp ?: return
        openToken++
        val overlay = a.overlay
        if (overlay?.menuSession?.anchor === a) {
            overlay.unregister(a)
        }
        resetVisualState(a)
        a.release()
    }
}

@Composable
fun rememberGlassMenuState(): GlassMenuState {
    val context = LocalContext.current
    val light = LocalGlassLight.current
    return remember(context, light) { GlassMenuState(context, light) }
}

/**
 * Marks the button a menu grows out of: it tells the menu where the button is, and it lets the button empty while the menu is out, since the glass
 * is then what was the button.
 */
fun Modifier.glassMenuAnchor(state: GlassMenuState): Modifier = this
    .onGloballyPositioned {
        val bounds = it.boundsInWindow()
        if (bounds != state.anchor) {
            state.anchor = bounds
            state.anchorMoved()
        }
    }
    // The real button is what the bead trades places with: it follows it (its size and its place) while it fades, so the two are one disc.
    .graphicsLayer {
        alpha = state.buttonAlpha
        scaleX = state.buttonScale
        scaleY = state.buttonScale
        translationX = state.buttonDx
        translationY = state.buttonDy
    }

/** Where the real button is drawn while a menu is out (see [GlassMenuState.buttonAlpha]). */
@Immutable
internal data class ButtonPose(val opacity: Float, val scale: Float, val dx: Float, val dy: Float) {
    companion object {
        val Rest = ButtonPose(1f, 1f, 0f, 0f)
    }
}

// ---- the rows a screen declares ----

/** A row's place in the tree the rows are composed into (not a layout: the menu is drawn by the window's overlay). */
internal class MenuRowNode(var record: GlassMenuItemRecord? = null) {
    val children = ArrayList<MenuRowNode>()
}

private class MenuRowsApplier(root: MenuRowNode, private val ended: () -> Unit) : AbstractApplier<MenuRowNode>(root) {
    override fun insertTopDown(index: Int, instance: MenuRowNode) { current.children.add(index, instance) }
    override fun insertBottomUp(index: Int, instance: MenuRowNode) {}
    override fun remove(index: Int, count: Int) { repeat(count) { current.children.removeAt(index) } }
    override fun move(from: Int, to: Int, count: Int) {
        val moved = (0 until count).map { current.children.removeAt(from) }
        current.children.addAll(if (to > from) to - count else to, moved)
    }
    override fun onClear() { root.children.clear() }
    override fun onEndChanges() { ended() }
}

/** A row of the menu. Only in [WispMenuRows]' own composition. */
@Composable
internal fun MenuRowMarker(record: GlassMenuItemRecord) {
    ReusableComposeNode<MenuRowNode, MenuRowsApplier>(
        factory = { MenuRowNode() },
        update = { set(record) { this.record = it } },
    )
}

/** The glyph of a row, as the filled shape the menu draws. */
@Composable
internal fun rememberRowShape(icon: ImageVector?): android.graphics.Path? = remember(icon) { icon?.toFilledPath() }

/**
 * Takes the rows declared by [content] and gives them to [state]. It has no layout and draws nothing: the rows are composed into a tree of their own
 * (a screen's state read inside them recomposes them alone), and the menu is the window's overlay.
 */
@Composable
internal fun WispMenuRows(state: GlassMenuState, width: Dp?, alignStart: Boolean, content: @Composable () -> Unit) {
    val parent = rememberCompositionContext()
    val widthDp = width?.value
    val root = remember { MenuRowNode() }
    val latest = rememberUpdatedState(Triple(state, widthDp, alignStart))
    val composition = remember(parent) {
        Composition(MenuRowsApplier(root) {
            val (s, w, start) = latest.value
            s.declare(root.children.mapNotNull { it.record }, w, start)
        }, parent)
    }
    composition.setContent(content)
    DisposableEffect(composition, state) {
        onDispose {
            state.dispose()
            composition.dispose()
        }
    }
}

/**
 * The menu. [content] holds the rows ([GlassMenuItem]): it takes no room, the menu is drawn over the window when [state] opens it, [width] wide
 * (at least the repository's 250 dp), its right edge on its button's.
 */
@Composable
fun GlassMenu(
    state: GlassMenuState,
    modifier: Modifier = Modifier,
    width: Dp = 240.dp,
    @Suppress("UNUSED_PARAMETER") cornerRadius: Dp = 22.dp,
    content: @Composable () -> Unit,
) {
    WispMenuRows(state, width, alignStart = false, content = content)
}

/** A row of a [GlassMenu]. The one marked [selected] carries a check. */
@Composable
fun GlassMenuItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MenuRowMarker(remember(label, selected, onClick) { GlassMenuItemRecord(id = label, title = label, checked = selected, onSelect = onClick) })
}
