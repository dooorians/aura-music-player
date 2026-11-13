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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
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
class GlassMenuState internal constructor(private val context: Context) {
    /** The button's rectangle in the window, kept up to date by [glassMenuAnchor]. */
    var anchor: Rect by mutableStateOf(Rect.Zero)
        internal set

    /** True from the moment the menu opens until the glass has gone back into its button. */
    var visible: Boolean by mutableStateOf(false)
        private set

    /** The menu's target: open, or on its way to being closed. */
    var isOpen: Boolean by mutableStateOf(false)
        private set

    /**
     * The button is hidden for as long as the menu is out: the bead of glass carries its picture (taken as the menu opens) and, going back into it,
     * is the same picture as the button, which takes its place again then.
     */
    val buttonAlpha: Float get() = if (visible) 0f else 1f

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
            a.title == b.title && a.subtitle == b.subtitle && a.checked == b.checked && a.disabled == b.disabled &&
                a.destructive == b.destructive && a.separator == b.separator && a.heading == b.heading && a.iconShape === b.iconShape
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

    private var restShot: android.graphics.Bitmap? = null
    private var restShotAt = 0L

    /**
     * The finger has just touched the button: the frame on screen still shows it at rest (the press is drawn from the next one), so it is
     * photographed now, for the way back.
     */
    internal fun touched() {
        if (isOpen || visible || anchor == Rect.Zero) return
        val window = context.activity()?.window ?: return
        val w = anchor.width.toInt()
        val h = anchor.height.toInt()
        if (w <= 0 || h <= 0) return
        val shot = runCatching { android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888) }.getOrNull() ?: return
        val area = android.graphics.Rect(anchor.left.toInt(), anchor.top.toInt(), anchor.left.toInt() + w, anchor.top.toInt() + h)
        val at = android.os.SystemClock.uptimeMillis()
        android.view.PixelCopy.request(window, area, shot, { result ->
            if (result == android.view.PixelCopy.SUCCESS) {
                restShot = shot
                restShotAt = at
            }
        }, android.os.Handler(android.os.Looper.getMainLooper()))
    }

    private companion object {
        /** A photograph at rest older than this is not the button any more (the page may have changed). */
        const val RestShotFreshMs = 3_000L
    }

    fun open() {
        if (isOpen || visible || items.isEmpty() || anchor == Rect.Zero) return
        val root = context.activity()?.window?.decorView as? ViewGroup ?: return
        val a = wisp ?: WispMenuAnchor(context).also { wisp = it }
        a.rect.set(anchor.left, anchor.top, anchor.right, anchor.bottom)
        a.resetCapture()
        a.glass = triggerIsGlass
        a.onFirstFrame = { visible = true }
        a.menuWidth = widthDp
        a.alignment = if (alignStart) "start" else "auto"
        a.items = items
        a.onSelect = { item, _ -> item.onSelect() }
        a.onOpenChange = { isOpen = it }
        a.onFinished = {
            visible = false
            isOpen = false
        }
        val overlay = GlassMenuOverlay.obtain(root)
        a.overlay = overlay
        overlay.register(a)
        isOpen = true
        // The button is photographed as it is (a frame or two), so the glass can carry it as its own content while the menu is out.
        val window = context.activity()?.window
        val w = a.rect.width().toInt()
        val h = a.rect.height().toInt()
        val shot = if (window != null && w > 0 && h > 0) {
            runCatching { android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888) }.getOrNull()
        } else null
        a.picture = null
        if (window == null || shot == null || !a.glass) {
            overlay.open(a, null)
            return
        }
        val area = android.graphics.Rect(a.rect.left.toInt(), a.rect.top.toInt(), a.rect.left.toInt() + w, a.rect.top.toInt() + h)
        // The button is photographed as it is now, lit by the press: the bead it becomes as the menu opens. The way back carries the photograph taken
        // as the finger touched it, at rest (see touched): the button the bead then gives way to has let the press go by then.
        a.restPicture = restShot?.takeIf { android.os.SystemClock.uptimeMillis() - restShotAt < RestShotFreshMs }
        android.view.PixelCopy.request(window, area, shot, { result ->
            if (!isOpen) return@request
            if (result == android.view.PixelCopy.SUCCESS) a.picture = shot
            overlay.open(a, null)
        }, android.os.Handler(android.os.Looper.getMainLooper()))
    }

    /** The button moved (a page scrolled, a layout changed): the menu opens from, and goes back into, where it is now. */
    internal fun anchorMoved() {
        wisp?.rect?.set(anchor.left, anchor.top, anchor.right, anchor.bottom)
    }

    fun close() {
        if (!isOpen) return
        wisp?.overlay?.requestClose()
    }
}

@Composable
fun rememberGlassMenuState(): GlassMenuState {
    val context = LocalContext.current
    return remember(context) { GlassMenuState(context) }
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
    .graphicsLayer { alpha = state.buttonAlpha }
    // A finger landing on the button (seen before the button itself takes it): the button is photographed at rest, for the way back.
    .pointerInput(state) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (event.changes.any { it.changedToDownIgnoreConsumed() }) state.touched()
            }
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
    DisposableEffect(composition) { onDispose { composition.dispose() } }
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
