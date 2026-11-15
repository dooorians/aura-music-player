package com.ikko.aura.ui.wispmenu.overlay

import android.app.Activity
import android.graphics.Canvas
import android.os.Build
import android.view.View
import android.view.ViewGroup
import com.ikko.aura.ui.wispmenu.render.GlassRenderer

/**
 * Compiles what a menu's first opening would otherwise compile in the middle of its own animation: the glass's shaders, the shadow's, the
 * blurs of the sizes the animation passes through. The repository warms them when its resting button is first drawn (see
 * [GlassRenderer.warmPipelines]); here the button is drawn by the app, so nothing did, and the first menu of a run paid for all of it, in
 * its first frames (a frame of 80 to 125 ms, measured). It is drawn once, a moment after the first frame, in a corner of the window, with an
 * opacity too low to show: the GPU's programs are kept for the whole process, whoever draws them.
 */
internal object GlassMenuWarmup {
  private const val FieldStep = 4f
  private const val Size = 64
  private var started = false

  fun start(activity: Activity) {
    if (started || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    started = true
    val root = activity.window.decorView as? ViewGroup ?: return
    val density = activity.resources.displayMetrics.density
    val renderer = GlassRenderer(density, density * FieldStep)
    val view = object : View(activity) {
      private var done = false

      override fun onDraw(canvas: Canvas) {
        if (done || !canvas.isHardwareAccelerated) return
        done = true
        renderer.warmPipelines(canvas)
        // Taken away once drawn: the frame after this one.
        post {
          (parent as? ViewGroup)?.removeView(this)
          renderer.release()
        }
      }
    }
    view.isClickable = false
    view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    root.addView(view, ViewGroup.LayoutParams(Size, Size))
  }
}
