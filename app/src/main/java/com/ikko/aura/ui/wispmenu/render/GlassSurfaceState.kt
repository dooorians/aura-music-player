package com.ikko.aura.ui.wispmenu.render

import android.graphics.RectF
import com.ikko.aura.ui.wispmenu.records.GlassMenuConfigRecord
import com.ikko.aura.ui.wispmenu.records.GlassTriggerConfigRecord

internal class GlassSurfaceState {
  val incoming = RectF()
  val captureBounds = RectF()
  var lockedFieldStep = 0f
  var radiusX = 0f
  var radiusY = 0f
  val source = RectF()
  var hasSource = false
  var sourceRadius = 0f
  var smoothing = 0f
  var lensHeight = 0f
  var lensAmount = 0f
  var materialProgress = 0f
  var surfaceOpacity = 1f

  /** How much of its shadow the glass casts: none once it is no larger than the button (which casts none), so no halo is left around it. */
  var shadowGain = 1f
  var dark = true
  var pressX = 0f
  var pressY = 0f
  var pressRadius = 1f
  var poolGain = 0f
  var pressLift = 0f
  var rimLift = 0f
  var config = GlassMenuConfigRecord()
  var trigger = GlassTriggerConfigRecord()
}
