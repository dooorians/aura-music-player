package com.ikko.aura.ui.wispmenu.records

/**
 * One row of the menu. [iconPath] is the glyph as 24-unit SVG path data (filled), [iconSlot] an index into the host's own glyph drawer.
 * [onSelect] is what the row does when it is chosen.
 */
class GlassMenuItemRecord(
  val id: String = "",
  val title: String = "",
  val subtitle: String? = null,
  val icon: String? = null,
  val iconPath: String? = null,
  val iconSlot: Int? = null,
  /** The glyph as a filled shape in a 24-unit box (what the host draws its icons with). */
  val iconShape: android.graphics.Path? = null,
  val checked: Boolean? = null,
  val destructive: Boolean = false,
  val disabled: Boolean = false,
  val keepOpen: Boolean = false,
  val separator: Boolean = false,
  val heading: Boolean = false,
  val onSelect: () -> Unit = {},
)
