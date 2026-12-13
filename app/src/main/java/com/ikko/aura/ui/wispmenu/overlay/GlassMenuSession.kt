package com.ikko.aura.ui.wispmenu.overlay

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.view.MotionEvent
import com.ikko.aura.ui.wispmenu.WispMenuAnchor
import com.ikko.aura.ui.wispmenu.content.GlassMenuContent
import com.ikko.aura.ui.wispmenu.content.GlassRow
import com.ikko.aura.ui.wispmenu.motion.GlassJelly
import com.ikko.aura.ui.wispmenu.motion.GlassMorphTuning
import com.ikko.aura.ui.wispmenu.motion.GlassMotion
import com.ikko.aura.ui.wispmenu.motion.GlassSpring
import com.ikko.aura.ui.wispmenu.motion.GlassSpringSpec
import com.ikko.aura.ui.wispmenu.render.GlassSurfaceState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal class GlassMenuSession(
  private val overlay: GlassMenuOverlay,
  val anchor: WispMenuAnchor,
  private val density: Float,
  private val supportsGlass: Boolean,
  through: RectF?,
  windowWidth: Int,
  windowHeight: Int,
  insets: Rect,
) {
  private val motion = GlassMotion()
  private val content = GlassMenuContent(overlay.context, density)
  private val target = RectF()
  private val source = RectF()
  private val throughRect = RectF()
  private val state = GlassSurfaceState()
  // Its rows draw each thing once and nothing over anything else (separators, titles, icons): its fade is applied to each drawing, with no
  // offscreen layer for the group (an alpha below one made the render thread draw the rows into a layer of the menu's size, at each frame of it).
  private var rowsNode: RenderNode? = if (supportsGlass) RenderNode("GlassMenu.rows").apply { setHasOverlappingRendering(false) } else null
  private var outgoingRowsNode: RenderNode? = if (supportsGlass) RenderNode("GlassMenu.outgoingRows").apply { setHasOverlappingRendering(false) } else null
  private var rowsDirty = true
  private var hasOutgoingRows = false
  private val pageTransition = GlassSpring(0.002f, 0.01f).apply { reset(1f) }
  private var pageDirection = 1f
  private val insetsTop: Float
  private val insetsBottom: Float
  private val shown = RectF()
  private val captureBounds = RectF()
  private var lockedFieldStep = 0f

  private val plateLeft = GlassSpring(.25f, 8f)
  private val plateWidth = GlassSpring(.25f, 8f)
  private val plateTop = GlassSpring(.25f, 8f)
  private val plateHeight = GlassSpring(.25f, 8f)
  private val plateAlpha = GlassSpring(.004f, .05f)
  private val jelly = GlassJelly()
  private val plateRect = RectF()
  private val plateNode: RenderNode? = if (supportsGlass) RenderNode("GlassMenu.plate") else null
  private var plateVisible = false
  private var activeRow: GlassRow? = null

  private var scroll = 0f
  private var maximumScroll = 0f
  private var touchStartX = 0f
  private var touchStartY = 0f
  private var touchStartScroll = 0f
  private var scrolling = false
  private var touchInside = false
  private var animating = true
  private var dismissOnUp = false
  private val availableWidth: Float
  private val maximumHeight: Float
  private val opensAbove: Boolean
  private val opensFromRight: Boolean

  var expanded = true
    private set

  /** How much of the real button shows: 1 while the glass is no larger than it, 0 once it is clearly larger (see [draw]). */
  var crossfade = 1f
    private set

  /** The glass the real button trades places with: its size as a scale of the button, and where its centre is from the button's. */
  var lobeScale = 1f
    private set
  var lobeDx = 0f
    private set
  var lobeDy = 0f
    private set
  private val union = RectF()
  private val rowsBlur = BlurCache()
  private val triggerBlur = BlurCache()
  private val plateKey = FloatArray(PlateKeySize)
  private var plateRecorded = false
  private var lastDraw = 0L
  private var firstCrossfade = true

  private fun smoothstep(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
  }

  val needsFrame: Boolean
    get() = animating || !pageTransition.isSettled || !plateAlpha.isSettled || !plateTop.isSettled || !plateHeight.isSettled ||
      !plateLeft.isSettled || !plateWidth.isSettled || !jelly.isSettled

  init {
    val margin = 16f * density
    availableWidth = windowWidth - margin * 2f
    content.dark = anchor.isDark()
    content.setItems(anchor.items, anchor.menuWidth, availableWidth, anchor.fontFamily)
    overlay.anchorRect(anchor, source)
    throughRect.set(through ?: source)

    val top = insets.top.toFloat()
    val bottom = windowHeight - insets.bottom.toFloat()
    insetsTop = top
    insetsBottom = bottom
    maximumHeight = bottom - top - margin
    val height = min(content.height, maximumHeight)
    maximumScroll = max(content.height - height, 0f)
    val width = content.width
    val alignment = anchor.alignment
    opensFromRight = alignment == "end" || alignment == "auto" && throughRect.centerX() > windowWidth / 2f
    val left = when {
      alignment == "center" -> throughRect.centerX() - width / 2f
      opensFromRight -> source.right - width
      else -> source.left
    }.coerceIn(margin, max(windowWidth - width - margin, margin))
    val roomBelow = bottom - source.top
    val roomAbove = source.bottom - top
    opensAbove = roomBelow < height && roomAbove > roomBelow
    val menuTop = (if (opensAbove) source.bottom - height else source.top)
      .coerceIn(top, max(bottom - height, top))
    target.set(left, menuTop, left + width, menuTop + height)
    updateCaptureBounds()

    motion.initialize(
      source, target, CornerRadius * density, density, throughRect, anchor.followsPress,
      GlassMorphTuning(anchor.triggerConfig.shrink, anchor.triggerConfig.absorb))
    motion.retarget(true)
    plateAlpha.reset(0f)
    plateLeft.reset(0f)
    plateWidth.reset(0f)
    plateTop.reset(0f)
    plateHeight.reset(0f)
  }

  fun refreshItems() {
    if (!expanded) return
    // Preserve the current rendered page in outgoingRowsNode (O(1) swap) so we can smoothly
    // slide & crossfade into the new submenu inside the morphing glass panel.
    if (rowsNode != null && outgoingRowsNode != null && !rowsDirty) {
      val prev = rowsNode
      rowsNode = outgoingRowsNode
      outgoingRowsNode = prev
      hasOutgoingRows = true
    } else {
      hasOutgoingRows = false
    }
    pageDirection = if (anchor.items.firstOrNull()?.icon == "chevron_left") 1f else -1f
    content.setItems(anchor.items, anchor.menuWidth, availableWidth, anchor.fontFamily)
    val height = min(content.height, maximumHeight)
    maximumScroll = max(content.height - height, 0f)
    scroll = 0f
    activeRow = null
    plateVisible = false
    plateAlpha.reset(0f)
    rowsDirty = true
    pageTransition.reset(0f)
    pageTransition.target(1f, PageSlideSpring)
    if (height != target.height() || content.width != target.width()) {
      val left = if (opensFromRight) target.right - content.width else target.left
      val rawTop = if (opensAbove) target.bottom - height else target.top
      val clampedTop = rawTop.coerceIn(insetsTop, max(insetsBottom - height, insetsTop))
      target.set(left, clampedTop, left + content.width, clampedTop + height)
      updateCaptureBounds()
      motion.updateTarget(target, CornerRadius * density)
      animating = true
    } else {
      // Tall scrollable menus where both pages fill maximumHeight still get an elastic glass breath.
      motion.nudgeSubmenu()
      animating = true
    }
    overlay.requestFrame()
    overlay.invalidate()
  }

  fun reopen() {
    expanded = true
    animating = true
    touchInside = false
    dismissOnUp = false
    scrolling = false
    activeRow = null
    plateVisible = false
    plateAlpha.reset(0f)
    overlay.anchorRect(anchor, source)
    motion.updateSource(source, if (throughRect.isEmpty) source else throughRect)
    motion.retarget(true)
  }

  fun close() {
    expanded = false
    animating = true
    plateVisible = false
    plateAlpha.target(0f, PlateFade)
    jelly.release()
    overlay.anchorRect(anchor, source)
    motion.updateSource(source, if (throughRect.isEmpty) source else throughRect)
    motion.retarget(false)
  }

  fun tick(seconds: Float): Boolean {
    val settled = if (animating) motion.advanceBy(seconds) else true
    if (settled) animating = false
    if (!pageTransition.isSettled) {
      pageTransition.advance(seconds)
      if (pageTransition.isSettled) hasOutgoingRows = false
    }
    plateLeft.advance(seconds)
    plateWidth.advance(seconds)
    plateTop.advance(seconds)
    plateHeight.advance(seconds)
    plateAlpha.advance(seconds)
    jelly.advance(seconds)
    return settled && !expanded
  }

  private fun updateCaptureBounds() {
    captureBounds.set(source)
    captureBounds.union(target)
    captureBounds.inset(-CaptureMargin * density, -CaptureMargin * density)
    lockedFieldStep = max(
      NeckSigma * density / FieldCellsPerSigma,
      max(captureBounds.width(), captureBounds.height()) / FieldCells,
    )
  }

  private fun liveBounds(out: RectF) {
    out.set(motion.frame.bounds)
    jelly.deformMenu(out, if (opensFromRight) -1f else 1f, if (opensAbove) -1f else 1f, density, anchor.config.jelly)
  }

  fun draw(canvas: Canvas, backdrop: RenderNode, limits: Rect) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    anchor.captureContent()
    val frame = motion.frame
    liveBounds(shown)
    state.incoming.set(shown)
    state.captureBounds.set(captureBounds)
    state.lockedFieldStep = lockedFieldStep
    state.radiusX = frame.radiusX
    state.radiusY = frame.radiusY
    state.hasSource = anchor.glass
    state.source.set(frame.sourceLobe)
    val swell = anchor.jelly.swell(anchor.height.toFloat(), density, anchor.triggerConfig.jelly) - 1f
    state.source.inset(-state.source.width() * swell / 2f, -state.source.height() * swell / 2f)
    state.sourceRadius = min(state.source.width(), state.source.height()) / 2f
    state.smoothing = frame.smoothing
    state.lensHeight = frame.lensHeight
    state.lensAmount = frame.lensAmount
    state.materialProgress = frame.contentProgress
    // The bead and the real button trade places by a crossfade (see GlassMenuState.buttonAlpha), but only where they are about the same size: the
    // glass is the button's alone while it is no larger than the button (1.1 times), and the bead's alone from 1.9 times, whatever the menu's
    // springs say. The bead is as visible as the button is not.
    state.shadowGain = 1f
    if (anchor.glass) {
      union.set(shown)
      union.union(frame.sourceLobe)
      val ratio = max(union.width(), union.height()) / max(max(anchor.width, anchor.height), 1)

      val target = 1f - smoothstep((ratio - 1.15f) / 0.5f)
      // At the pace of the eye, not of the springs (the glass crosses that range of sizes in a frame or two, and the handover was then a flash of
      // neither): it takes at least CrossfadeSeconds to go from one to the other.
      val now = System.nanoTime()
      val dt = if (lastDraw == 0L) 0f else ((now - lastDraw) / 1_000_000_000f).coerceIn(0f, 0.05f)
      lastDraw = now
      val step = dt / CrossfadeSeconds
      crossfade = if (firstCrossfade) target.also { firstCrossfade = false } else crossfade + (target - crossfade).coerceIn(-step, step)
    }
    if (anchor.glass) {
      val lobe = frame.sourceLobe
      lobeScale = (lobe.width() / max(anchor.width, 1)).coerceIn(0.2f, 1.3f)
      lobeDx = lobe.centerX() - source.centerX()
      lobeDy = lobe.centerY() - source.centerY()
    }
    state.surfaceOpacity = if (anchor.glass) 1f - crossfade else frame.contentProgress
    // The real button casts no shadow: the bead's goes faster than the bead itself as the button takes its place (a faint halo, wider than the button,
    // was left round it as the glass landed).
    if (anchor.glass) state.shadowGain = (1f - crossfade) * (1f - crossfade)
    state.dark = content.dark
    state.config = anchor.config
    state.trigger = anchor.triggerConfig
    applyLight(frame.contentProgress)
    val renderer = anchor.renderer(density)
    renderer.prepare(state)
    val frost = anchor.frost
    if (frost != null) renderer.drawFrost(canvas, frost, state, limits) else renderer.drawGlass(canvas, backdrop, state, limits)

    val rows = recordRows() ?: return
    val width = target.width()
    val height = target.height()
    val transitioningPage = !pageTransition.isSettled
    val pageT = pageTransition.value.coerceIn(0f, 1f)
    val slidePx = 18f * density
    val zoom = if (frost != null) 1f else frame.contentZoom
    rows.setPivotX(0f)
    rows.setPivotY(0f)
    if (transitioningPage) {
      // Keep 1:1 natural scale during submenu morph so rows never squash/stretch while the panel resizes.
      rows.setScaleX(1f)
      rows.setScaleY(1f)
      rows.setTranslationX(shown.left + pageDirection * slidePx * (1f - pageT))
      rows.setTranslationY(shown.top)
      val inAlpha = smoothstep(((pageT - 0.10f) / 0.90f).coerceIn(0f, 1f))
      rows.setAlpha(frame.rowsOpacity * inAlpha)
      rows.setRenderEffect(null)
    } else if (frost != null) {
      // Uniform scale inside the expanding frosted clip path: crisp undistorted rows even on tall scrollable menus.
      val uniformScale = (0.88f + 0.12f * frame.contentProgress).coerceIn(0.88f, 1f)
      rows.setScaleX(uniformScale)
      rows.setScaleY(uniformScale)
      rows.setTranslationX(shown.left + (shown.width() - width * uniformScale) * 0.5f)
      rows.setTranslationY(if (opensAbove) shown.bottom - height * uniformScale else shown.top)
      rows.setAlpha(frame.rowsOpacity)
      rows.setRenderEffect(null)
    } else {
      rows.setScaleX(shown.width() / width * zoom)
      rows.setScaleY(shown.height() / height * zoom)
      rows.setTranslationX(shown.left + shown.width() * .5f * (1f - zoom))
      rows.setTranslationY(shown.top + shown.height() * .5f * (1f - zoom))
      rows.setAlpha(frame.rowsOpacity)
      val morphBlur = anchor.config.morphBlur
      rows.setRenderEffect(rowsBlur.of(frame.contentBlur * morphBlur / max(min(rows.scaleX, rows.scaleY), MinimumRowsScale)))
    }
    val outRows = if (transitioningPage && hasOutgoingRows) outgoingRowsNode else null
    if (outRows != null) {
      val outAlpha = (1f - pageT) * (1f - pageT)
      outRows.setPivotX(0f)
      outRows.setPivotY(0f)
      outRows.setScaleX(1f)
      outRows.setScaleY(1f)
      outRows.setTranslationX(shown.left - pageDirection * slidePx * pageT)
      outRows.setTranslationY(shown.top)
      outRows.setAlpha(frame.rowsOpacity * outAlpha)
    }
    val morphBlur = if (frost != null) 0f else anchor.config.morphBlur

    val trigger = anchor.recordContent(goingBack = !expanded)
    val lobe = state.source
    val sourceZoom = frame.sourceZoom
    val triggerWidth = max(anchor.width, 1)
    val triggerHeight = max(anchor.height, 1)
    trigger.setPivotX(triggerWidth / 2f)
    trigger.setPivotY(triggerHeight / 2f)
    trigger.setScaleX(lobe.width() / triggerWidth * sourceZoom)
    trigger.setScaleY(lobe.height() / triggerHeight * sourceZoom)
    trigger.setTranslationX(lobe.centerX() - triggerWidth / 2f)
    trigger.setTranslationY(lobe.centerY() - triggerHeight / 2f)
    // The button's picture fills the bead early (the repository shows its glyphs; here it is the whole button, its glass included): the bead
    // takes the button's own tint while it travels back, instead of the brighter glass of the menu that the button then replaced at once.
    val share = buttonShare(frame.sourceOpacity)
    trigger.setAlpha(share)
    trigger.setRenderEffect(triggerBlur.of(frame.sourceBlur * (1f - share)))

    val plate = recordPlate()
    if (plate != null) {
      plate.setPivotX(0f)
      plate.setPivotY(0f)
      plate.setScaleX(rows.scaleX)
      plate.setScaleY(rows.scaleY)
      plate.setTranslationX(rows.translationX)
      plate.setTranslationY(rows.translationY)
      plate.setAlpha(frame.rowsOpacity)
    }
    // The glass's portal cuts the rows to its shape; the frosted panel has none, so the rows are cut to it here.
    val frostSave = if (frost != null) renderer.clipToFrost(canvas) else -1
    renderer.drawForeground(canvas, state, animating && frost == null, frame.portalBlur * morphBlur) { recording ->
      if (anchor.glass && frame.sourceOpacity > .001f) recording.drawRenderNode(trigger)
      if (frame.rowsOpacity > .001f) {
        if (plate != null) recording.drawRenderNode(plate)
        if (outRows != null && outRows.alpha > .001f) recording.drawRenderNode(outRows)
        recording.drawRenderNode(rows)
      }
    }
    if (frostSave >= 0) canvas.restoreToCount(frostSave)
    if (!anchor.glass && frame.sourceOpacity > .001f) canvas.drawRenderNode(trigger)
  }

  /** How much of the button's picture shows for a given opacity of the trigger: most of it from early on, smoothly. */
  private fun buttonShare(opacity: Float): Float {
    val t = (opacity * ButtonShareSpeed).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
  }

  /**
   * A blur, made again only when its radius changes: a node given a new effect object has its filter rebuilt by the render thread, and a menu at rest
   * (or a part of it that is not moving) asks for the same radius frame after frame.
   */
  private class BlurCache {
    private var radius = -1f
    private var effect: RenderEffect? = null

    fun of(value: Float): RenderEffect? {
      val r = if (value > .01f) value else 0f
      if (r != radius) {
        radius = r
        effect = if (r > 0f) RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL) else null
      }
      return effect
    }
  }

  private fun applyLight(progress: Float) {
    val shine = anchor.config.shine
    val glow = jelly.glowValue * shine * progress
    if (glow > anchor.jelly.glowValue * (1f - progress)) {
      state.pressX = jelly.lightPositionX
      state.pressY = jelly.lightPositionY
      state.pressRadius = MenuLightRadius * density
      state.poolGain = MenuPool * glow
      state.pressLift = MenuLift * glow
      state.rimLift = MenuRimLift * glow
    } else {
      anchor.applyLight(state, source, 1f - progress)
    }
  }

  private fun recordRows(): RenderNode? {
    val node = rowsNode ?: return null
    val width = target.width().toInt()
    val height = target.height().toInt()
    if (rowsDirty) {
      rowsDirty = false
      node.setPosition(0, 0, width, height)
      content.draw(node.beginRecording(width, height), scroll)
      node.endRecording()
    }
    return node
  }

  private fun recordPlate(): RenderNode? {
    val node = plateNode ?: return null
    if (plateAlpha.value <= .001f) return null
    val width = target.width().toInt()
    val height = target.height().toInt()
    val light = jelly.lightPositionX - target.left
    val config = anchor.config
    // Recorded again only when something it draws has changed (its springs, the scroll, the light, the menu's size): the same plate, frame after
    // frame, while the finger rests or the menu sits open.
    val key = plateKey
    val changed = !plateRecorded || key[0] != plateTop.value || key[1] != plateHeight.value || key[2] != plateAlpha.value ||
      key[3] != scroll || key[4] != light || key[5] != width.toFloat() || key[6] != height.toFloat() ||
      key[7] != config.highlightOpacity || key[8] != config.shine || key[9] != plateLeft.value || key[10] != plateWidth.value
    if (!changed) return node
    key[0] = plateTop.value; key[1] = plateHeight.value; key[2] = plateAlpha.value; key[3] = scroll; key[4] = light
    key[5] = width.toFloat(); key[6] = height.toFloat(); key[7] = config.highlightOpacity; key[8] = config.shine
    key[9] = plateLeft.value; key[10] = plateWidth.value
    plateRecorded = true
    node.setPosition(0, 0, width, height)
    val recording = node.beginRecording(width, height)
    updatePlateRect()
    content.drawPlate(recording, plateRect, plateAlpha.value, light, config.highlightOpacity, config.shine, isTile = activeRow?.isTile == true)
    node.endRecording()
    return node
  }

  private fun updatePlateRect() {
    val top = plateTop.value - scroll
    val left = plateLeft.value
    plateRect.set(left, top, left + plateWidth.value, top + plateHeight.value)
  }

  fun drawFallback(canvas: Canvas) {
    val frame = motion.frame
    liveBounds(shown)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = if (content.dark) Color.rgb(30, 30, 32) else Color.rgb(245, 245, 247)
      alpha = (255 * frame.contentProgress).toInt()
    }
    val radius = min(frame.radiusX, frame.radiusY)
    canvas.drawRoundRect(shown, radius, radius, paint)
    val save = canvas.saveLayerAlpha(shown, (255 * frame.contentProgress).toInt())
    canvas.clipRect(shown)
    canvas.translate(shown.left, shown.top)
    canvas.scale(shown.width() / target.width(), shown.height() / target.height())
    updatePlateRect()
    content.drawPlate(canvas, plateRect, plateAlpha.value, plateRect.centerX(), anchor.config.highlightOpacity, 0f)
    content.draw(canvas, scroll)
    canvas.restoreToCount(save)
  }

  fun onTouch(event: MotionEvent) {
    val x = event.x
    val y = event.y
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        touchInside = target.contains(x, y)
        dismissOnUp = !touchInside
        touchStartX = x
        touchStartY = y
        touchStartScroll = scroll
        scrolling = false
        if (touchInside) {
          jelly.down(x, y)
          highlight(rowFor(x, y), immediate = true)
        }
      }
      MotionEvent.ACTION_MOVE -> {
        if (!touchInside) return
        val dy = y - touchStartY
        if (maximumScroll > 0f && (scrolling || abs(dy) > 10f * density)) {
          if (!scrolling) {
            highlight(null, immediate = false)
            jelly.releaseDrag()
          }
          scrolling = true
          scroll = (touchStartScroll - dy).coerceIn(0f, maximumScroll)
          rowsDirty = true
          overlay.invalidate()
          return
        }
        jelly.move(x, y)
        highlight(rowFor(x, y), immediate = false)
      }
      MotionEvent.ACTION_UP -> {
        jelly.release()
        val row = content.rowAt(x - target.left, y - target.top + scroll)
        when {
          dismissOnUp -> overlay.requestClose()
          row != null && !scrolling -> select(row.index)
          else -> highlight(null, immediate = false)
        }
      }
      MotionEvent.ACTION_CANCEL -> {
        jelly.release()
        highlight(null, immediate = false)
      }
    }
  }

  private fun rowFor(x: Float, y: Float): GlassRow? =
    content.nearestRow(x - target.left, y - target.top + scroll, ScrubSlack * density)

  private fun highlight(row: GlassRow?, immediate: Boolean) {
    if (row === activeRow) return
    val hadRow = activeRow != null
    activeRow = row
    if (row == null) {
      plateVisible = false
      plateAlpha.target(0f, PlateFade)
    } else {
      if (!plateVisible && !hadRow) {
        plateLeft.reset(row.rect.left)
        plateWidth.reset(row.rect.width())
        plateTop.reset(row.rect.top)
        plateHeight.reset(row.rect.height())
      } else {
        plateLeft.target(row.rect.left, PlateSlide)
        plateWidth.target(row.rect.width(), PlateSlide)
        plateTop.target(row.rect.top, PlateSlide)
        plateHeight.target(row.rect.height(), PlateSlide)
        overlay.hapticTick()
      }
      plateVisible = true
      if (immediate) plateAlpha.reset(1f) else plateAlpha.target(1f, PlateFade)
    }
  }

  fun select(index: Int) {
    val row = content.rows.firstOrNull { it.index == index }?.takeIf { it.selectable } ?: return
    anchor.notifySelect(row.item, row.index)
    if (row.item.keepOpen) {
      highlight(null, immediate = false)
    } else {
      overlay.requestClose()
    }
  }

  fun rowIndexAt(x: Float, y: Float): Int = content.rowAt(x - target.left, y - target.top + scroll)?.index ?: -1

  fun accessibleRows(): List<GlassRow> = if (expanded) content.rows.filter { !it.isSeparator } else emptyList()

  fun screenRect(row: GlassRow?): Rect {
    val rect = row?.rect ?: return Rect(0, 0, 1, 1)
    return Rect(
      (target.left + rect.left).toInt(), (target.top + rect.top - scroll).toInt(),
      (target.left + rect.right).toInt(), (target.top + rect.bottom - scroll).toInt(),
    )
  }

  fun release() {
    rowsNode?.discardDisplayList()
    outgoingRowsNode?.discardDisplayList()
    plateNode?.discardDisplayList()
  }

  private companion object {
    const val CornerRadius = 34f
    const val ScrubSlack = 24f
    const val CaptureMargin = 48f
    const val MinimumRowsScale = .25f
    const val NeckSigma = 20f
    const val FieldCellsPerSigma = 4f
    const val FieldCells = 64f
    const val MenuLightRadius = 80f
    const val MenuLift = .018f
    const val MenuPool = .03f
    const val MenuRimLift = .12f
    const val CrossfadeSeconds = .07f
    const val ButtonShareSpeed = 2.6f
    const val PlateKeySize = 11
    val PlateSlide = GlassSpringSpec(.85f, .13f)
    val PlateFade = GlassSpringSpec(1f, .14f)
    val PageSlideSpring = GlassSpringSpec(.92f, .30f)
  }
}
