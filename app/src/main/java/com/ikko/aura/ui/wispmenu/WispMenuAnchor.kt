package com.ikko.aura.ui.wispmenu

import android.content.Context
import android.graphics.RectF
import android.graphics.RenderNode
import android.os.Build
import com.ikko.aura.ui.wispmenu.motion.GlassJelly
import com.ikko.aura.ui.wispmenu.overlay.GlassMenuOverlay
import com.ikko.aura.ui.wispmenu.records.GlassMenuConfigRecord
import com.ikko.aura.ui.wispmenu.records.GlassMenuItemRecord
import com.ikko.aura.ui.wispmenu.records.GlassTriggerConfigRecord
import com.ikko.aura.ui.wispmenu.render.GlassRenderer
import com.ikko.aura.ui.wispmenu.render.GlassSurfaceState
import kotlin.math.min

/**
 * What the repository's `GlassMenuAndroidView` is to its menu, without being a view: the button a menu grows out of, as the menu needs to know it.
 * The button itself is drawn by Compose (see WispGlass.kt); this holds where it is (in the window, in pixels), the rows, the options, and what is
 * called when a row is chosen or the menu opens and closes.
 */
internal class WispMenuAnchor(private val context: Context) {
  val density = context.resources.displayMetrics.density
  val rect = RectF()
  val placement = RectF()
  var placementAlpha = -1f
  val jelly = GlassJelly()
  val surfaceState = GlassSurfaceState()
  var triggerConfig = GlassTriggerConfigRecord()
  var config = GlassMenuConfigRecord(tintOpacity = 0.06f)
  var overlay: GlassMenuOverlay? = null

  var items: List<GlassMenuItemRecord> = emptyList()
    set(value) {
      field = value
      overlay?.menuSession?.takeIf { it.anchor === this }?.refreshItems()
    }

  /** The menu's own width in dp, null: as wide as its rows need. */
  var menuWidth: Float? = null
  var fontFamily: String? = null
  var alignment = "auto"

  /** The trigger's glass is drawn by the menu while it is open (the lobe the menu grows from); at rest Compose draws it. */
  val glass = true
  val drawsGlass = false
  val isShown = true
  val width get() = rect.width().toInt()
  val height get() = rect.height().toInt()
  val followsPress get() = false

  var onSelect: (GlassMenuItemRecord, Int) -> Unit = { _, _ -> }
  var onOpenChange: (Boolean) -> Unit = {}
  var onFinished: () -> Unit = {}

  private var glassRenderer: Any? = null
  private var contentNode: Any? = null

  /** The repository's dark scheme (white rows, a face graded to keep them readable), with next to no tint: clear glass, which takes the colours behind it. */
  fun isDark(): Boolean = true

  fun effectiveAlpha(): Float = 1f

  fun cornerRadiusPx(bounds: RectF): Float = min(bounds.width(), bounds.height()) / 2f

  /** The glyph inside the glass of the trigger is not copied into it: the lobe is a bead of glass, as the button's glyph goes with the button. */
  fun recordContent(): RenderNode {
    val node = contentNode as? RenderNode ?: RenderNode("WispMenu.trigger").also { contentNode = it }
    node.setPosition(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
    node.beginRecording(width.coerceAtLeast(1), height.coerceAtLeast(1)).also { node.endRecording() }
    return node
  }

  fun renderer(pixelDensity: Float): GlassRenderer =
    glassRenderer as? GlassRenderer ?: GlassRenderer(pixelDensity, pixelDensity * FieldStep).also { glassRenderer = it }

  fun applyLight(state: GlassSurfaceState, origin: RectF, opacity: Float) {
    val glow = jelly.glowValue * opacity * triggerConfig.shine
    state.pressX = origin.left + jelly.lightPositionX
    state.pressY = origin.top + jelly.lightPositionY
    state.pressRadius = LightRadius * density
    state.poolGain = LightPool * glow
    state.pressLift = LightLift * glow
    state.rimLift = LightRimLift * glow
  }

  fun notifySelect(item: GlassMenuItemRecord, index: Int) = onSelect(item, index)

  fun notifyOpenChange(open: Boolean) = onOpenChange(open)

  fun onSessionFinished() = onFinished()

  fun release() {
    (glassRenderer as? GlassRenderer)?.release()
    glassRenderer = null
    (contentNode as? RenderNode)?.discardDisplayList()
    contentNode = null
  }

  companion object {
    val supportsGlass get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    private const val FieldStep = 4f
    private const val LightRadius = 38f
    private const val LightLift = .055f
    private const val LightPool = .07f
    private const val LightRimLift = .3f
  }
}
