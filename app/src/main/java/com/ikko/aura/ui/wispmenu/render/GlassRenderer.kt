package com.ikko.aura.ui.wispmenu.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RecordingCanvas
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import com.ikko.aura.ui.wispmenu.field.GlassFieldTexture
import com.ikko.aura.ui.wispmenu.field.GlassGaussianField
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class GlassRenderer(private val density: Float, private val minimumFieldStep: Float) {
  /** Where the light comes from, in radians off the top (see GlassLight): set before each draw. */
  var lightAngle = 0f
  private val material = RuntimeShader(GlassMaterialShader)
  private val shadow = RuntimeShader(GlassShadowShader)
  private val shadowPaint = Paint().apply { shader = shadow }
  private val shadowRect = RectF()
  private val shadowNode = RenderNode("GlassMenu.shadow")
  private val foregroundRect = Rect()
  private val warmPaint = Paint().apply { color = Color.WHITE }
  private val windowLimits = Rect()
  private val portal = RuntimeShader(GlassPortalShader)
  private val glassNode = RenderNode("GlassMenu.glass")
  private val foregroundNode = RenderNode("GlassMenu.foreground")
  private val field = GlassGaussianField(minimumFieldStep)
  private val texture = GlassFieldTexture()
  private val nodeRect = Rect()
  private val tightRect = Rect()
  private val shapeReach = RectF()
  private val glassClip = RectF()
  private val frostPath = android.graphics.Path()
  private val frostRect = RectF()
  private val frostPaint = Paint(Paint.FILTER_BITMAP_FLAG)
  private val frostFill = Paint(Paint.ANTI_ALIAS_FLAG)
  private val frostRim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
  private val union = RectF()
  private var warmed = false
  private var lastSmoothing = 0f
  private var cachedBlurRadius = Float.NaN
  private var cachedBlurEffect: RenderEffect? = null

  init {
    warmField()
  }

  private fun warmField() {
    val step = minimumFieldStep
    val unit = density
    Thread({
      val warm = GlassGaussianField(step)
      val menu = RectF(0f, 0f, 250f * unit, 335f * unit)
      val trigger = RectF(100f * unit, 0f, 250f * unit, 44f * unit)
      repeat(WarmRounds) { round ->
        warm.update(menu, 80f * unit, 80f * unit, trigger, 22f * unit, (2f + round % 18) * unit)
      }
    }, "GlassMenu.warm").apply {
      isDaemon = true
      priority = Thread.MIN_PRIORITY
      start()
    }
  }

  fun warmPipelines(canvas: Canvas): Boolean {
    if (warmed) return false
    warmed = true
    texture.preallocate()
    texture.bindPrepared(material)
    texture.bindPrepared(portal)
    texture.bindPrepared(shadow)
    material.setFloatUniform("surfaceOpacity", 0f)
    shadow.setFloatUniform("surfaceOpacity", 0f)
    canvas.drawRect(0f, 0f, WarmSize.toFloat(), WarmSize.toFloat(), shadowPaint)
    val clamp = RenderEffect.createBlurEffect(WarmSample, WarmSample, Shader.TileMode.CLAMP)
    val decal = RenderEffect.createBlurEffect(WarmSample, WarmSample, Shader.TileMode.DECAL)
    warm(canvas, RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(material, "content"), clamp))
    warm(canvas, RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(portal, "content"), decal))
    for (radius in WarmBlurRadii) {
      warm(canvas, RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
      warm(canvas, RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL))
    }
    return true
  }

  private fun warm(canvas: Canvas, effect: RenderEffect) {
    val node = RenderNode("GlassMenu.warm")
    node.setPosition(0, 0, WarmSize, WarmSize)
    node.setAlpha(WarmAlpha)
    node.setRenderEffect(effect)
    val recording = node.beginRecording(WarmSize, WarmSize)
    recording.drawRect(0f, 0f, WarmSize.toFloat(), WarmSize.toFloat(), warmPaint)
    node.endRecording()
    canvas.drawRenderNode(node)
  }

  fun prepare(state: GlassSurfaceState) {
    val active = field.update(
      state.incoming, state.radiusX, state.radiusY,
      if (state.hasSource) state.source else null, state.sourceRadius, state.smoothing, state.lockedFieldStep,
    )
    texture.update(if (active) field else null)
    bindField(material, state)
    bindField(portal, state)
    bindField(shadow, state)
  }

  private fun bindField(shader: RuntimeShader, state: GlassSurfaceState) {
    val a = state.incoming
    shader.setFloatUniform("center", a.centerX(), a.centerY())
    shader.setFloatUniform("halfSize", a.width() / 2f, a.height() / 2f)
    shader.setFloatUniform("cornerRadii", state.radiusX, state.radiusY)
    val b = if (state.hasSource) state.source else a
    shader.setFloatUniform("secondaryEnabled", if (state.hasSource) 1f else 0f)
    shader.setFloatUniform("secondaryCenter", b.centerX(), b.centerY())
    shader.setFloatUniform("secondaryHalfSize", b.width() / 2f, b.height() / 2f)
    shader.setFloatUniform("secondaryRadii", state.sourceRadius, state.sourceRadius)
    shader.setFloatUniform("smoothing", state.smoothing)
    texture.bind(shader)
  }

  fun drawGlass(canvas: Canvas, backdrop: RenderNode, state: GlassSurfaceState, limits: Rect) {
    union.set(state.incoming)
    if (state.hasSource) union.union(state.source)
    lastSmoothing = state.smoothing
    val t = state.materialProgress.coerceIn(0f, 1f)
    val config = state.config
    val trigger = state.trigger
    val clearing = min(t * 6f, 1f)
    val base = trigger.blur + (MorphBlur - trigger.blur) * clearing
    val blurRadius = max(base + (config.blur - base) * t * t * t, .01f) * density

    val shadowRadius = (4f + 20f * t) * density
    val shadowGuard = shadowRadius * 2f + 9f * density + state.smoothing
    shadowRect.set(union.left - shadowGuard, union.top - shadowGuard, union.right + shadowGuard, union.bottom + shadowGuard)
    shadow.setFloatUniform("shadowParams", shadowRadius, .04f + .56f * t, 8f * density, .3f)
    shadow.setFloatUniform("surfaceOpacity", state.surfaceOpacity * state.shadowGain)
    // Nothing to draw at no opacity (the button's turn, once the glass is back in it): not even the layer.
    if (state.surfaceOpacity * state.shadowGain > .001f) drawShadow(canvas)

    val guard = max(2f * density, max(config.blur, trigger.blur) * density * BlurReach) + 2f
    windowLimits.set(limits)
    clampedRect(nodeRect, state.captureBounds, guard, limits)
    if (!tighten(nodeRect, guard)) return
    if (nodeRect.isEmpty) return
    val width = nodeRect.width()
    val height = nodeRect.height()

    val control = if (state.dark) GlassRecipe.ControlDark else GlassRecipe.ControlLight
    val menu = if (state.dark) GlassRecipe.MenuDark else GlassRecipe.MenuLight
    fun mix(a: Float, b: Float) = a + (b - a) * t
    material.setFloatUniform("nodeOrigin", nodeRect.left.toFloat(), nodeRect.top.toFloat())
    material.setFloatUniform("sampleExtent", width.toFloat(), height.toFloat())
    material.setFloatUniform("density", density)
    val saturation = mix(control.saturation * trigger.saturation, menu.saturation * config.saturation)
    material.setFloatUniform("face", saturation, mix(control.black, menu.black),
      mix(control.white, menu.white), mix(control.rollOff, menu.rollOff))
    material.setFloatUniform("faceFill", 1f, 1f, 1f, mix(control.fillAlpha, menu.fillAlpha))
    val tintProgress = min(t * 3f, 1f)
    val menuTint = config.tintColor
    val triggerTint = trigger.tintColor
    fun channel(menuValue: Float?, triggerValue: Float?): Float {
      val from = triggerValue ?: menuValue ?: menu.tint
      val to = menuValue ?: menu.tint
      return from + (to - from) * tintProgress
    }
    val triggerAlpha = trigger.tintOpacity ?: control.tintAlpha
    val menuAlpha = config.tintOpacity ?: menu.tintAlpha
    material.setFloatUniform(
      "tint",
      channel(menuTint?.red(), triggerTint?.red()),
      channel(menuTint?.green(), triggerTint?.green()),
      channel(menuTint?.blue(), triggerTint?.blue()),
      triggerAlpha + (menuAlpha - triggerAlpha) * tintProgress,
    )
    val refraction = mix(trigger.refraction, config.refraction)
    val extent = min(union.width(), union.height()) / density
    val innerHeight = min(extent * .25f, 20f) * density
    val innerAmount = min(extent * .5f, 60f) * density
    val outerHeight = max(16f, extent * .2f) * density
    val outerAmount = max(16f, extent * .25f) * density
    val lensHeight = max(state.lensHeight, innerHeight)
    material.setFloatUniform("lensHeight", lensHeight)
    material.setFloatUniform("lensAmount", min(state.lensAmount, -innerAmount) * refraction)
    material.setFloatUniform("outerHeight", outerHeight)
    material.setFloatUniform("outerAmount", -outerAmount * refraction)
    // The thin stroke the repository draws just outside the edge is made of the blurred backdrop: over a page with grain or a photograph (not the flat
    // grey of its demo) it read as slivers and steps along the contour. Off (a threshold no normal reaches): the edge is the rim and its glow.
    material.setFloatUniform("keyThreshold", 1f)
    material.setFloatUniform("highlightAlpha", 1f)
    material.setFloatUniform("lightAngle", lightAngle)
    material.setFloatUniform("rimAlpha", ((if (state.dark) RimAlphaDark else RimAlphaLight) * mix(trigger.rim, config.rim)).coerceIn(0f, 1f))
    material.setFloatUniform("surfaceOpacity", state.surfaceOpacity)
    material.setFloatUniform("press", state.pressX, state.pressY, state.pressRadius, state.poolGain)
    material.setFloatUniform("pressLift", state.pressLift)
    material.setFloatUniform("rimLift", state.rimLift)

    val blur = if (blurRadius == cachedBlurRadius && cachedBlurEffect != null) {
      cachedBlurEffect!!
    } else {
      RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.CLAMP).also {
        cachedBlurRadius = blurRadius
        cachedBlurEffect = it
      }
    }
    glassNode.setRenderEffect(
      RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(material, "content"), blur),
    )
    glassNode.setPosition(nodeRect)
    val recording = glassNode.beginRecording(width, height)
    recording.translate(-nodeRect.left.toFloat(), -nodeRect.top.toFloat())
    recording.drawRenderNode(backdrop)
    glassNode.endRecording()
    // The node is made as large as the blur needs (its reach beyond the glass), but the shader's output is only wanted within the glass: cut to
    // it (grown by what the shape can reach), the shader is run for the glass and not for the margin the blur needed. The blur still reads
    // what it needs: the layer is made as large as the clipped area's blur input.
    val cut = glassClip
    cut.set(union)
    val grow = lastSmoothing * ShapeSmoothingReach + ShapeEdgeReach * density + 2f
    cut.inset(-grow, -grow)
    val save = canvas.save()
    canvas.clipRect(cut)
    canvas.drawRenderNode(glassNode)
    canvas.restoreToCount(save)
  }

  /**
   * The menu as a frosted panel (BitChord's): the shadow, then the still (see [FrostStill]) drawn through the panel's shape, a veil of the panel's own
   * colour over it, and a hairline rim. No shader, no blur, no backdrop: one picture and two fills.
   */
  fun drawFrost(canvas: Canvas, frost: android.graphics.Bitmap, state: GlassSurfaceState, limits: Rect) {
    windowLimits.set(limits)
    union.set(state.incoming)
    lastSmoothing = state.smoothing
    val t = state.materialProgress.coerceIn(0f, 1f)
    val shadowRadius = (4f + 20f * t) * density
    val shadowGuard = shadowRadius * 2f + 9f * density + state.smoothing
    shadowRect.set(union.left - shadowGuard, union.top - shadowGuard, union.right + shadowGuard, union.bottom + shadowGuard)
    shadow.setFloatUniform("shadowParams", shadowRadius, .04f + .56f * t, 8f * density, .3f)
    shadow.setFloatUniform("surfaceOpacity", state.surfaceOpacity)
    if (state.surfaceOpacity > .001f) drawShadow(canvas)

    val opacity = state.surfaceOpacity.coerceIn(0f, 1f)
    frostPath.reset()
    frostPath.addRoundRect(state.incoming, state.radiusX, state.radiusY, android.graphics.Path.Direction.CW)
    val save = canvas.save()
    canvas.clipPath(frostPath)
    frostPaint.alpha = (255f * opacity).roundToInt()
    frostRect.set(limits)
    canvas.drawBitmap(frost, null, frostRect, frostPaint)
    frostFill.color = Color.argb((255f * FrostStill.veil * opacity).roundToInt(), 0x1C, 0x1C, 0x1E)
    canvas.drawRoundRect(state.incoming, state.radiusX, state.radiusY, frostFill)
    canvas.restoreToCount(save)
    frostRim.strokeWidth = .5f * density
    frostRim.color = Color.argb((255f * .10f * opacity).roundToInt(), 255, 255, 255)
    canvas.drawRoundRect(state.incoming, state.radiusX, state.radiusY, frostRim)
  }

  /** Clips [canvas] to the frosted panel's shape as [drawFrost] last drew it, so what is drawn over it (its rows) never spills out of it; returns the count to restore. */
  fun clipToFrost(canvas: Canvas): Int {
    val save = canvas.save()
    canvas.clipPath(frostPath)
    return save
  }

  fun drawForeground(
    canvas: Canvas, state: GlassSurfaceState, warp: Boolean, portalBlur: Float,
    record: (RecordingCanvas) -> Unit,
  ) {
    clampedRect(foregroundRect, state.captureBounds, PortalReach * density + 2f, windowLimits)
    // Warped, the foreground is cut to the glass by the portal (nothing out of it is drawn), and the bend samples it from within the glass (the
    // displacement goes inward): it needs no more room than the glass has, with a margin for the edge.
    if (warp && !tighten(foregroundRect, WarpReach * density)) return
    if (foregroundRect.isEmpty) return
    foregroundNode.setPosition(foregroundRect)
    if (warp) {
      portal.setFloatUniform("nodeOrigin", foregroundRect.left.toFloat(), foregroundRect.top.toFloat())
      portal.setFloatUniform("height", state.lensHeight)
      portal.setFloatUniform("amount", state.lensAmount * state.config.refraction)
      val bend = RenderEffect.createRuntimeShaderEffect(portal, "content")
      foregroundNode.setRenderEffect(
        if (portalBlur > .01f) {
          RenderEffect.createChainEffect(bend, RenderEffect.createBlurEffect(portalBlur, portalBlur, Shader.TileMode.DECAL))
        } else bend,
      )
    } else {
      foregroundNode.setRenderEffect(null)
    }
    val recording = foregroundNode.beginRecording(foregroundRect.width(), foregroundRect.height())
    recording.translate(-foregroundRect.left.toFloat(), -foregroundRect.top.toFloat())
    record(recording)
    foregroundNode.endRecording()
    canvas.drawRenderNode(foregroundNode)
  }

  /**
   * Cuts [out] (a node made for the whole of the capture: the menu at its full size, and the button) down to the glass as it is now, with the same
   * [guard] round it. The shaders draw nothing out of the glass (its shape, grown by its smoothing and its edge), so a node the size of the glass
   * draws the same pixels as one the size of the menu: while the bead is small, the GPU no longer works through the whole menu's area for it, at
   * every frame. Never larger than [out]; snapped outwards to a grid of [Snap] pixels, so its size (and the layer behind it) changes seldom.
   * False when the glass is not in [out] at all (nothing to draw).
   */
  private fun tighten(out: Rect, guard: Float): Boolean {
    val reach = lastSmoothing * ShapeSmoothingReach + ShapeEdgeReach * density
    shapeReach.set(union)
    shapeReach.inset(-reach, -reach)
    clampedRect(tightRect, shapeReach, guard, windowLimits)
    tightRect.set(
      floorTo(tightRect.left), floorTo(tightRect.top), ceilTo(tightRect.right), ceilTo(tightRect.bottom),
    )
    return out.intersect(tightRect)
  }

  private fun floorTo(v: Int) = Math.floorDiv(v, Snap) * Snap
  private fun ceilTo(v: Int) = -Math.floorDiv(-v, Snap) * Snap

  /**
   * The shadow is a soft gradient (its edge is 10 to 60 px wide), and its shader reads the field at every pixel of a rectangle that is wider than
   * the menu by its guard on each side: it is worked out into a layer of half the size, and enlarged by the GPU's own filtering. The enlarged
   * gradient is the same to within a fraction of a level (it is smooth over several pixels); the shader runs for a quarter of the pixels.
   */
  private fun drawShadow(canvas: Canvas) {
    val factor = ShadowReduction
    val left = floor(shadowRect.left)
    val top = floor(shadowRect.top)
    val w = ceil(shadowRect.right - left).toInt()
    val h = ceil(shadowRect.bottom - top).toInt()
    val sw = (w + factor - 1) / factor
    val sh = (h + factor - 1) / factor
    val k = 1f / factor
    shadowNode.setPosition(0, 0, sw, sh)
    shadowNode.setUseCompositingLayer(true, null)
    val recording = shadowNode.beginRecording(sw, sh)
    recording.scale(k, k)
    recording.translate(-left, -top)
    recording.drawRect(left, top, left + sw * factor, top + sh * factor, shadowPaint)
    shadowNode.endRecording()
    shadowNode.setPivotX(0f)
    shadowNode.setPivotY(0f)
    shadowNode.setScaleX(factor.toFloat())
    shadowNode.setScaleY(factor.toFloat())
    shadowNode.setTranslationX(left)
    shadowNode.setTranslationY(top)
    canvas.drawRenderNode(shadowNode)
  }

  private fun clampedRect(out: Rect, bounds: RectF, guard: Float, limits: Rect) {
    out.set(
      max(floor(bounds.left - guard).toInt(), limits.left),
      max(floor(bounds.top - guard).toInt(), limits.top),
      min(ceil(bounds.right + guard).toInt(), limits.right),
      min(ceil(bounds.bottom + guard).toInt(), limits.bottom),
    )
  }

  fun release() {
    glassNode.discardDisplayList()
    shadowNode.discardDisplayList()
    foregroundNode.discardDisplayList()
  }

  private companion object {
    const val MorphBlur = 1.2f
    const val BlurReach = 2f
    const val PortalReach = 28f
    const val WarpReach = 6f
    // How far the glass's shape can reach past the rectangles it is made of: the smoothed field (a gaussian of the two shapes' distance, which
    // moves its edge by at most about 1.25 of its spread) and the antialiased edge, with room to spare.
    const val ShapeSmoothingReach = 1.5f
    const val ShapeEdgeReach = 4f
    const val Snap = 32

    const val ShadowReduction = 2
    const val WarmRounds = 40
    const val WarmSize = 32
    const val WarmAlpha = .004f
    const val WarmSample = 4f
    val WarmBlurRadii = floatArrayOf(
      1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f, 15f, 16f,
      20f, 24f, 28f, 32f, 36f, 40f, 48f, 56f, 64f,
    )
    const val RimAlphaDark = 1f
    const val RimAlphaLight = .55f
  }
}
