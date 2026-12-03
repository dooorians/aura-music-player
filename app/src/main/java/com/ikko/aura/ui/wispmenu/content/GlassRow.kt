package com.ikko.aura.ui.wispmenu.content

import android.graphics.RectF
import com.ikko.aura.ui.wispmenu.records.GlassMenuItemRecord
import com.ikko.aura.ui.wispmenu.records.GlassMenuTileRecord

internal class GlassRow(
  val item: GlassMenuItemRecord,
  val index: Int,
  val tile: GlassMenuTileRecord? = null,
) {
  val rect = RectF()
  var title: CharSequence = ""
  var subtitle: CharSequence? = null
  val isTile get() = tile != null
  val isSeparator get() = item.separator && tile == null
  val isHeading get() = item.heading && tile == null
  val selectable get() = tile != null || (!item.separator && !item.heading && !item.disabled)
}
