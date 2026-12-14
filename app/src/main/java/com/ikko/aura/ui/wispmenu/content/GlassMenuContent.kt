package com.ikko.aura.ui.wispmenu.content

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.PathParser
import com.ikko.aura.R
import com.ikko.aura.ui.wispmenu.records.GlassMenuItemRecord
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private object Metrics {
  const val MinimumWidth = 180f
  const val ContentInsetY = 10f
  const val PlateInsetX = 8f
  const val RowHeight = 44f
  const val SubtitleExtra = 18f
  const val TileStripHeight = 66f
  const val TileGap = 6f
  const val MaxTileWidth = 82f
  const val TileCorner = 18f
  const val TileIconSize = 20f
  const val TileLabelSize = 12f
  const val SeparatorBlock = 18f
  const val SeparatorInset = 24f
  const val HeadingHeight = 30f
  const val CheckCenter = 28f
  const val LeadingWithCheck = 44f
  const val IconCenterWithCheck = 55f
  const val TextAfterIconWithCheck = 80f
  const val LeadingPlain = 28f
  const val IconCenterPlain = 40f
  const val TextAfterIconPlain = 64f
  const val TrailingInset = 24f
  const val ChevronCenterInset = 24f
  const val ChevronExtraInset = 24f
  const val TitleSize = 17f
  const val SubtitleSize = 13.5f
  const val IconSize = 20f
}

internal class GlassMenuContent(
  private val context: Context,
  private val density: Float,
) {
  private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
  private val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
  private val tileLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
  private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }
  private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val iconMatrix = Matrix()
  private val iconPath = Path()
  private var reservesCheck = false

  var rows: List<GlassRow> = emptyList()
    private set
  var width = 0f
    private set
  var height = 0f
    private set
  var dark = true

  fun setItems(items: List<GlassMenuItemRecord>, requestedWidth: Float?, maximumWidth: Float, fontFamily: String?) {
    val faces = resolveTypefaces(context, fontFamily)
    val fontScale = min(context.resources.configuration.fontScale, 1.35f)
    titlePaint.typeface = faces.title
    subtitlePaint.typeface = faces.subtitle
    tileLabelPaint.typeface = faces.tile
    titlePaint.textSize = Metrics.TitleSize * density * fontScale * FontFit
    subtitlePaint.textSize = Metrics.SubtitleSize * density * fontScale * FontFit
    tileLabelPaint.textSize = Metrics.TileLabelSize * density * fontScale * FontFit
    titlePaint.letterSpacing = TitleTracking
    subtitlePaint.letterSpacing = 0f
    tileLabelPaint.letterSpacing = -.01f
    tileLabelPaint.textAlign = Paint.Align.CENTER
    reservesCheck = items.any { it.checked != null }

    val built = ArrayList<GlassRow>(items.size + 3)
    var rowIndex = 0
    var widest = Metrics.MinimumWidth * density
    for (item in items) {
      val tiles = item.tiles
      if (!tiles.isNullOrEmpty()) {
        val neededTilesW = tiles.size * 76f * density +
          (tiles.size - 1).coerceAtLeast(0) * Metrics.TileGap * density +
          Metrics.PlateInsetX * 2f * density
        widest = max(widest, neededTilesW)
        for (tile in tiles) {
          val synthetic = GlassMenuItemRecord(
            id = tile.id,
            title = tile.label,
            icon = tile.icon,
            keepOpen = tile.keepOpen,
            onSelect = tile.onSelect,
          )
          built.add(GlassRow(synthetic, rowIndex++, tile = tile))
        }
      } else {
        val row = GlassRow(item, rowIndex++)
        built.add(row)
        if (!row.isSeparator) {
          val text = max(
            titlePaint.measureText(item.title),
            item.subtitle?.let { subtitlePaint.measureText(it) } ?: 0f,
          )
          val rightPad = (Metrics.TrailingInset + if (item.chevron) Metrics.ChevronExtraInset else 0f) * density
          val needed = leading(item) * density + text + rightPad
          widest = max(widest, needed)
        }
      }
    }
    width = min(requestedWidth?.times(density) ?: ceil(widest), maximumWidth)

    var y = Metrics.ContentInsetY * density
    val rowScale = max(fontScale, 1f)
    var i = 0
    while (i < built.size) {
      val row = built[i]
      if (row.isTile) {
        var end = i + 1
        while (end < built.size && built[end].isTile) end++
        val count = end - i
        val insetX = Metrics.PlateInsetX * density
        val gap = Metrics.TileGap * density
        val tileH = Metrics.TileStripHeight * rowScale * density
        val maxTileW = Metrics.MaxTileWidth * density
        val tileW = min((width - insetX * 2f - gap * (count - 1)) / count, maxTileW)
        val totalTilesW = count * tileW + gap * (count - 1)
        val startX = (width - totalTilesW) * 0.5f
        for (k in 0 until count) {
          val tileRow = built[i + k]
          val left = startX + k * (tileW + gap)
          tileRow.rect.set(left, y, left + tileW, y + tileH)
          tileRow.title = TextUtils.ellipsize(tileRow.tile!!.label, tileLabelPaint, tileW - 10f * density, TextUtils.TruncateAt.END)
        }
        y += tileH
        i = end
        continue
      }

      val rowHeight = when {
        row.isSeparator -> Metrics.SeparatorBlock
        row.isHeading -> Metrics.HeadingHeight * rowScale
        row.item.subtitle != null -> (Metrics.RowHeight + Metrics.SubtitleExtra) * rowScale
        else -> Metrics.RowHeight * rowScale
      } * density
      row.rect.set(Metrics.PlateInsetX * density, y, width - Metrics.PlateInsetX * density, y + rowHeight)
      y += rowHeight
      if (!row.isSeparator) {
        val rightPad = (Metrics.TrailingInset + if (row.item.chevron) Metrics.ChevronExtraInset else 0f) * density
        val available = (width - leading(row.item) * density - rightPad).coerceAtLeast(24f * density)
        row.title = TextUtils.ellipsize(row.item.title, titlePaint, available, TextUtils.TruncateAt.END)
        row.subtitle = row.item.subtitle?.let { TextUtils.ellipsize(it, subtitlePaint, available, TextUtils.TruncateAt.END) }
      }
      i++
    }
    height = y + Metrics.ContentInsetY * density
    rows = built
  }

  private fun leading(item: GlassMenuItemRecord): Float = when {
    item.heading -> if (reservesCheck) Metrics.LeadingWithCheck else Metrics.LeadingPlain
    reservesCheck -> if (hasIcon(item)) Metrics.TextAfterIconWithCheck else Metrics.LeadingWithCheck
    else -> if (hasIcon(item)) Metrics.TextAfterIconPlain else Metrics.LeadingPlain
  }

  private fun hasIcon(item: GlassMenuItemRecord) = item.icon != null || item.iconPath != null || item.iconShape != null

  private data class MenuTypefaces(val title: Typeface, val subtitle: Typeface, val tile: Typeface)

  private fun resolveTypefaces(ctx: Context, @Suppress("UNUSED_PARAMETER") family: String?): MenuTypefaces {
    cachedTypefaces?.let { return it }
    fun buildWeight(weight: Int, fallbackStyle: Int): Typeface = runCatching {
      val font = android.graphics.fonts.Font.Builder(ctx.resources, R.font.plus_jakarta_sans)
        .setFontVariationSettings("'wght' $weight")
        .build()
      val fontFamily = android.graphics.fonts.FontFamily.Builder(font).build()
      Typeface.CustomFallbackBuilder(fontFamily).build()
    }.getOrNull() ?: runCatching {
      val base = ResourcesCompat.getFont(ctx, R.font.plus_jakarta_sans) ?: Typeface.DEFAULT
      Typeface.create(base, weight, false)
    }.getOrNull() ?: Typeface.create(Typeface.DEFAULT, fallbackStyle)

    return MenuTypefaces(
      title = buildWeight(700, Typeface.BOLD),
      subtitle = buildWeight(500, Typeface.NORMAL),
      tile = buildWeight(700, Typeface.BOLD),
    ).also { cachedTypefaces = it }
  }

  fun rowAt(x: Float, y: Float): GlassRow? =
    rows.firstOrNull { row ->
      row.selectable && y >= row.rect.top && y < row.rect.bottom &&
        if (row.isTile) (x >= row.rect.left && x < row.rect.right) else (x >= 0f && x <= width)
    }

  fun nearestRow(x: Float, y: Float, slack: Float): GlassRow? {
    if (x < -slack || x > width + slack || y < -slack || y > height + slack) return null
    var best: GlassRow? = null
    var distance = Float.MAX_VALUE
    for (row in rows) {
      if (!row.selectable) continue
      val dy = when {
        y < row.rect.top -> row.rect.top - y
        y > row.rect.bottom -> y - row.rect.bottom
        else -> 0f
      }
      val dx = if (!row.isTile) 0f else when {
        x < row.rect.left -> row.rect.left - x
        x > row.rect.right -> x - row.rect.right
        else -> 0f
      }
      val gap = hypot(dx, dy)
      if (gap < distance) {
        distance = gap
        best = row
      }
    }
    return best
  }

  fun drawPlate(canvas: Canvas, plate: RectF, alpha: Float, lightX: Float, strength: Float, shine: Float, isTile: Boolean = false) {
    if (alpha <= .001f) return
    val base = if (dark) PlateDark else PlateLight
    val edge = (base * alpha * strength).coerceIn(0f, 1f)
    val center = ((base + (if (dark) PlateShine else 0f) * shine) * alpha * strength).coerceIn(0f, 1f)
    val tone = if (dark) 235 else 60
    fun shade(opacity: Float) = Color.argb((opacity * 255f).toInt(), tone, tone, if (dark) 245 else 67)
    val radius = if (isTile) min(Metrics.TileCorner * density, min(plate.width(), plate.height()) / 2f) else plate.height() / 2f
    fillPaint.color = Color.BLACK
    fillPaint.shader = RadialGradient(
      lightX.coerceIn(plate.left, plate.right), plate.centerY(), max(plate.width(), plate.height()) * .62f,
      shade(center), shade(edge), Shader.TileMode.CLAMP,
    )
    canvas.drawRoundRect(plate, radius, radius, fillPaint)
    fillPaint.shader = null
  }

  fun draw(canvas: Canvas, scroll: Float) {
    val foreground = if (dark) Color.argb(245, 255, 255, 255) else Color.argb(235, 0, 0, 0)
    val muted = if (dark) Color.argb(153, 235, 235, 245) else Color.argb(153, 60, 60, 67)
    val destructive = if (dark) Color.rgb(255, 82, 84) else Color.rgb(220, 30, 48)
    canvas.save()
    canvas.translate(0f, -scroll)
    for (row in rows) {
      if (row.isSeparator) {
        fillPaint.color = if (dark) Color.argb(24, 255, 255, 255) else Color.argb(26, 0, 0, 0)
        val y = row.rect.centerY()
        val half = density / 2f
        canvas.drawRect(Metrics.SeparatorInset * density, y - half, width - Metrics.SeparatorInset * density, y + half, fillPaint)
        continue
      }
      if (row.isTile) {
        val tile = row.tile!!
        val r = min(Metrics.TileCorner * density, min(row.rect.width(), row.rect.height()) / 2f)
        if (tile.selected) {
          fillPaint.color = if (dark) Color.argb(46, 255, 255, 255) else Color.argb(28, 0, 0, 0)
          canvas.drawRoundRect(row.rect, r, r, fillPaint)
        }
        val tileColor = if (tile.selected) foreground else withAlpha(foreground, 0.88f)
        val cx = row.rect.centerX()
        val iconY = row.rect.top + row.rect.height() * 0.37f
        drawIcon(canvas, tile.icon, null, cx, iconY, Metrics.TileIconSize, tileColor, 1.7f)
        tileLabelPaint.color = tileColor
        val labelY = row.rect.bottom - 12f * density
        canvas.drawText(row.title, 0, row.title.length, cx, labelY, tileLabelPaint)
        continue
      }
      val alpha = if (row.item.disabled) .38f else 1f
      val base = if (row.item.destructive) destructive else foreground
      val color = withAlpha(base, alpha)
      val left = leading(row.item) * density
      if (row.isHeading) {
        subtitlePaint.color = muted
        val baseline = row.rect.bottom - 8f * density
        canvas.drawText(row.title, 0, row.title.length, left, baseline, subtitlePaint)
        continue
      }
      val centerY = row.rect.centerY()
      if (row.item.checked == true) {
        drawIcon(canvas, "check", null, Metrics.CheckCenter * density, centerY, 13.5f, color, 1.9f)
      }
      if (hasIcon(row.item)) {
        val center = (if (reservesCheck) Metrics.IconCenterWithCheck else Metrics.IconCenterPlain) * density
        drawIcon(canvas, row.item.icon, row.item.iconPath, center, centerY, Metrics.IconSize, color, 1.65f, row.item.iconShape)
      }
      if (row.item.chevron) {
        val chevronX = width - Metrics.ChevronCenterInset * density
        drawIcon(canvas, "chevron_right", null, chevronX, centerY, 15.5f, withAlpha(foreground, 0.72f * alpha), 1.95f)
      }
      titlePaint.color = color
      val metrics = titlePaint.fontMetrics
      val subtitle = row.subtitle
      if (subtitle == null) {
        val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(row.title, 0, row.title.length, left, baseline, titlePaint)
      } else {
        canvas.drawText(row.title, 0, row.title.length, left, centerY - 2f * density, titlePaint)
        subtitlePaint.color = withAlpha(muted, alpha)
        canvas.drawText(subtitle, 0, subtitle.length, left, centerY + 17f * density, subtitlePaint)
      }
    }
    canvas.restore()
  }

  private fun withAlpha(color: Int, alpha: Float): Int =
    Color.argb((Color.alpha(color) * alpha).toInt(), Color.red(color), Color.green(color), Color.blue(color))

  private fun drawIcon(
    canvas: Canvas, name: String?, customPath: String?, centerX: Float, centerY: Float,
    size: Float, color: Int, weight: Float, shapePath: Path? = null,
  ) {
    val pixels = size * density
    val scale = pixels / 24f
    iconMatrix.setScale(scale, scale)
    iconMatrix.postTranslate(centerX - pixels / 2f, centerY - pixels / 2f)
    iconPath.reset()
    if (shapePath != null) {
      shapePath.transform(iconMatrix, iconPath)
      fillPaint.color = color
      canvas.drawPath(iconPath, fillPaint)
      return
    }
    if (customPath != null) {
      val parsed = runCatching { PathParser.createPathFromPathData(customPath) }.getOrNull() ?: return
      parsed.transform(iconMatrix, iconPath)
      fillPaint.color = color
      canvas.drawPath(iconPath, fillPaint)
      return
    }
    val shape = GlassIcons.path(name ?: return) ?: return
    shape.transform(iconMatrix, iconPath)
    strokePaint.color = color
    strokePaint.strokeWidth = weight * density
    canvas.drawPath(iconPath, strokePaint)
  }

  private companion object {
    @Volatile
    private var cachedTypefaces: MenuTypefaces? = null
    const val FontFit = .978f
    const val TitleTracking = -.012f
    const val PlateDark = .155f
    const val PlateShine = .03f
    const val PlateLight = .09f
  }
}
