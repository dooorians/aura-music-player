package com.ikko.aura.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons

/**
 * The measures Home and Library share, in design px (1080 wide): the common header (search + avatar) is laid out once,
 * above the pager, so it stays still when the page changes; each page then starts its own row of tabs at [TABS_TOP].
 */
object PageHeader {
    const val SEARCH_TOP = 114f
    const val SEARCH_HEIGHT = 112f
    const val TABS_TOP = 262f
    const val TABS_HEIGHT = 88f
    const val TAB_TEXT = 42f
    const val TAB_LINE = 50f
    const val TAB_GAP = 40f
    const val MARGIN = 40f
    /** Shuffle / sort: a 112 px touch area around a 54 px glyph, centred on the tabs' line. */
    const val ACTION = 112f
    const val ACTION_GLYPH = 54f
    const val COUNT_TOP = TABS_TOP + TABS_HEIGHT + 16f
}

/**
 * The one header of Home and Library (the brief's §4), still while the pages slide under it: the page's name, very large
 * (84 px, 800, -0.03 em) at 40, 112, turning from "Accueil" into "Bibliothèque" with [progress] (0 Home, 1 Library); a
 * round search button (96, white at 16 %) at 832 and the profile picture (96) at 944. The name is white at 42 % added to
 * the background (its vibrancy: the mesh tints it), so it must sit in the same layer as the mesh, with nothing that
 * isolates it in between.
 */
@Composable
fun CommonHeader(
    profileUri: String?,
    onSearch: () -> Unit,
    onProfile: () -> Unit,
    ink: Color,
    modifier: Modifier = Modifier,
    /** How much of the whole header shows (it folds away with the library's scroll, and goes with a pushed page). */
    groupAlpha: () -> Float = { 1f },
    /** How far it is carried to the side (with the menu a page is pushed on). */
    shiftX: () -> Float = { 0f },
    /** False while it is hidden under a page of the library: it stays built (so it is there at once on the way back) but takes no touch. */
    enabled: Boolean = true,
    /** Where the profile picture is, for the trip that opens the settings from it (null: the picture opens them without one). */
    profileAnchor: HeroAnchor? = null,
    profileTripKey: String? = null,
) {
    val u = designUnit()
    // The header holds the buttons only: the title belongs to each page (see [PageTitle]), so it slides with its page when the pages slide
    // and goes up with its scroll, like every other element of the page.
    Box(modifier.fillMaxWidth().height(u * 236f)) {
        // The search and the profile, gathered in one capsule at the right of the page's margin.
        GlassButtonGroup(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = -(u * 40f), y = u * 112f)
                .heroRipple(baseAlpha = groupAlpha, shiftX = shiftX, withFirst = true),
        ) {
        GroupButton(onClick = onSearch, enabled = enabled) {
            Icon(CupertinoIcons.Search, "Rechercher", tint = ink, modifier = Modifier.size(u * 44f))
        }
        GroupDivider()
        GroupButton(
            onClick = onProfile,
            enabled = enabled,
            modifier = Modifier.then(if (profileAnchor != null && profileTripKey != null) Modifier.heroAnchor(profileTripKey, profileAnchor) else Modifier),
        ) {
            if (profileUri != null) {
                AlbumArt(
                    uri = android.net.Uri.parse(profileUri), contentDescription = "Profil et réglages",
                    modifier = Modifier.fillMaxSize(), shape = CircleShape, targetSizeDp = u * 96f,
                )
            } else {
                Icon(CupertinoIcons.PersonFilled, "Profil et réglages", tint = Color(0xFFC4C4CD), modifier = Modifier.size(u * 48f))
            }
        }
        }
    }
}

@Suppress("unused")
private fun Dp.keep() = this

/**
 * The logo of the app in a capsule of glass, in place of Home's title: the mascot of the icon that is on (see IconSwitcher), cut to its drawing, and the
 * name, in a capsule as high as the buttons' (96 design px) on the same line. It is the first line of the page as the title was: it slides with it and goes
 * up with its [scroll].
 */
@Composable
fun HomeMascot(scroll: () -> Float) {
    val u = designUnit()
    val context = androidx.compose.ui.platform.LocalContext.current
    val picture = androidx.compose.runtime.produceState<MascotPicture?>(null, context) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { loadMascot(context) }
    }
    Row(
        Modifier
            .offset(x = u * 40f, y = u * 112f)
            .semantics { contentDescription = "Wisp"; heading() }
            .heroRipple(withFirst = true, shiftY = { -scroll().coerceAtLeast(0f) })
            .height(u * 96f)
            .wispGlass(CircleShape)
            .padding(start = u * 24f, end = u * 32f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shown = picture.value
        androidx.compose.foundation.Canvas(Modifier.size(u * 60f)) {
            if (shown != null) {
                drawImage(
                    image = shown.image,
                    srcOffset = shown.offset,
                    srcSize = shown.size,
                    dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                )
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.width(u * 16f))
        androidx.compose.material3.Text(
            text = "Wisp",
            color = Color.White,
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                fontSize = designSp(44f),
                lineHeight = designSp(52f),
                letterSpacing = designSp(44f * -0.02f),
            ),
            maxLines = 1,
        )
    }
}

private class MascotPicture(
    val image: androidx.compose.ui.graphics.ImageBitmap,
    val offset: androidx.compose.ui.unit.IntOffset,
    val size: androidx.compose.ui.unit.IntSize,
)

/** The foreground of the icon that is on (the mascot on nothing), and the square that holds its drawing. */
private fun loadMascot(context: android.content.Context): MascotPicture? = runCatching {
    val alias = com.ikko.aura.ui.icons.IconSwitcher.current(context).alias.removePrefix("Wisp")
    val name = alias.replace(Regex("([a-z])([A-Z])"), "$1_$2").lowercase()
    val id = context.resources.getIdentifier("ic_wisp_${name}_foreground", "mipmap", context.packageName)
    val bitmap = android.graphics.BitmapFactory.decodeResource(context.resources, id) ?: return null
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    var left = w; var top = h; var right = -1; var bottom = -1
    for (y in 0 until h) for (x in 0 until w) {
        if ((pixels[y * w + x] ushr 24) > 24) {
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            if (y > bottom) bottom = y
        }
    }
    if (right < left) return null
    val side = maxOf(right - left + 1, bottom - top + 1)
    val cx = (left + right) / 2
    val cy = (top + bottom) / 2
    val x0 = (cx - side / 2).coerceIn(0, w - side)
    val y0 = (cy - side / 2).coerceIn(0, h - side)
    MascotPicture(bitmap.asImageBitmap(), androidx.compose.ui.unit.IntOffset(x0, y0), androidx.compose.ui.unit.IntSize(side, side))
}.getOrNull()

/**
 * The title of a page ("Accueil", "Bibliothèque"): the page's own first line, at 40, 112 in 84 sp, as the library pages' titles are. It is part of the
 * page: it slides with it when the pages slide, and goes up with its [scroll] (0 at the page's top) until it is gone, as everything of the page does.
 */
@Composable
fun PageTitle(text: String, scroll: () -> Float) {
    val u = designUnit()
    androidx.compose.material3.Text(
        text = text,
        color = Color.White.copy(alpha = 0.42f),
        style = androidx.compose.ui.text.TextStyle(
            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
            fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
            fontSize = designSp(84f),
            lineHeight = designSp(96f),
            letterSpacing = designSp(84f * -0.03f),
        ),
        maxLines = 1,
        modifier = Modifier
            .offset(x = u * 40f, y = u * 112f)
            .heroRipple(withFirst = true, shiftY = { -scroll().coerceAtLeast(0f) })
            // Drawn once into a picture of its own, which is then what moves with the page: text drawn straight into a layer that slides by
            // fractions of a pixel puts each letter on a whole pixel by itself, and the letters tremble one against another.
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen },
    )
}
