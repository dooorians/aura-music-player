package com.ikko.aura.ui.wispmenu.records

/** One tile inside a horizontal quick-action / layout strip at the top of a [GlassMenu]. */
data class GlassMenuTileRecord(
  val id: String,
  val label: String,
  val icon: String,
  val selected: Boolean = false,
  val keepOpen: Boolean = false,
  val onSelect: () -> Unit = {},
)

/**
 * One row of the menu. [iconPath] is the glyph as 24-unit SVG path data (filled), [iconSlot] an index into the host's own glyph drawer.
 * When [tiles] is non-null, this record renders as a horizontal row of equal-width icon+label tiles (e.g. Liste / Grille 2×2 / Grille 3×3).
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
  val chevron: Boolean = false,
  val destructive: Boolean = false,
  val disabled: Boolean = false,
  val keepOpen: Boolean = false,
  val separator: Boolean = false,
  val heading: Boolean = false,
  val tiles: List<GlassMenuTileRecord>? = null,
  val onSelect: () -> Unit = {},
)
