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

  /** The frost still under the panel (see FrostStill): when there is one, the menu is a frosted panel and not a lens of glass. */
  var frost: android.graphics.Bitmap? = null

  /** The trigger's glass is drawn by the menu while it is open (the lobe the menu grows from); at rest Compose draws it. */
  var glass = true
  val drawsGlass = false
  val isShown = true
  val width get() = rect.width().toInt()
  val height get() = rect.height().toInt()
  val followsPress get() = false

  var onSelect: (GlassMenuItemRecord, Int) -> Unit = { _, _ -> }
  var onOpenChange: (Boolean) -> Unit = {}
  var onFinished: () -> Unit = {}
  /** Called when the menu has drawn its first frame: the button can go, the bead is on it. */
  var onFirstFrame: () -> Unit = {}

  /**
   * Called at every frame with where the real button should be drawn: how much of it shows, and the size and place of the glass it trades places with
   * (as a scale of the button, and the move of its centre, in pixels). The button follows the bead, so the two are always the same disc.
   */
  var onSourcePose: (opacity: Float, scale: Float, dx: Float, dy: Float) -> Unit = { _, _, _, _ -> }

  /** The app's light: the menu's highlight comes from where it is at each draw. */
  var light: com.ikko.aura.ui.components.GlassLight? = null

  private var glassRenderer: Any? = null
  private var contentNode: Any? = null

  /** The repository's dark scheme (white rows, a face graded to keep them readable), with next to no tint: clear glass, which takes the colours behind it. */
  fun isDark(): Boolean = true

  fun effectiveAlpha(): Float = 1f

  fun cornerRadiusPx(bounds: RectF): Float = min(bounds.width(), bounds.height()) / 2f

  private var captured = false
  private val cut = android.graphics.Path()
  private val shotRect = RectF()
  private var recordedW = -1
  private var recordedH = -1
  private var recordedShot: android.graphics.Bitmap? = null

  /** The button as the window showed it when the menu opened (its glass and its glyph), a picture that stays as it was: see [captureContent]. */
  var picture: android.graphics.Bitmap? = null

  /** The button at rest (taken as the finger touched it, before the press lit it): what the bead carries back into it. */
  var restPicture: android.graphics.Bitmap? = null

  /**
   * Puts the picture of the button into the trigger's content, once, when the menu first draws: this is what the repository calls the content of the
   * trigger, which shrinks into the bead as the menu opens and fills it again as the menu goes back. The button itself is hidden for as long as the menu
   * is out (so the glass never looks through it), and at the end the bead and the button are the same picture.
   */
  fun captureContent() {
    if (captured) return
    captured = true
    onFirstFrame()
  }

  fun resetCapture() {
    captured = false
  }

  /** The trigger's content, recorded afresh at each call as the repository does (a node kept from one frame to the next was found without its list). */
  fun recordContent(@Suppress("UNUSED_PARAMETER") goingBack: Boolean = false): RenderNode {
    val w = width.coerceAtLeast(1)
    val h = height.coerceAtLeast(1)
    val known = contentNode as? RenderNode
    val node = known ?: RenderNode("WispMenu.trigger").also { contentNode = it }
    // The button at rest both ways: the bead leaving it and the bead going back into it have the button's own tint, not the press's.
    val shot = restPicture ?: picture
    // The same picture at the same size is the same recording: it is not made again at every frame.
    if (known != null && w == recordedW && h == recordedH && shot === recordedShot && node.hasDisplayList()) return node
    recordedW = w
    recordedH = h
    recordedShot = shot
    node.setPosition(0, 0, w, h)
    val recording = node.beginRecording(w, h)
    if (shot != null) {
      val radius = min(w, h) / 2f
      cut.reset()
      cut.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), radius, radius, android.graphics.Path.Direction.CW)
      recording.clipPath(cut)
      shotRect.set(0f, 0f, w.toFloat(), h.toFloat())
      recording.drawBitmap(shot, null, shotRect, null)
    }
    node.endRecording()
    return node
  }

  fun renderer(pixelDensity: Float): GlassRenderer =
    (glassRenderer as? GlassRenderer ?: GlassRenderer(pixelDensity, pixelDensity * FieldStep).also { glassRenderer = it })
      .also { it.lightAngle = light?.angle ?: 0f }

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
    recordedW = -1
    recordedH = -1
    recordedShot = null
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
