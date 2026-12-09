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
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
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
    /** The search bar: where its top is, how high it is, and how far in from its left edge its content (the mascot) starts. */
    const val BAR_TOP = 112f
    const val BAR_HEIGHT = 96f
    const val BAR_CONTENT_START = 26f
    /** Shuffle / sort: a 112 px touch area around a 54 px glyph, centred on the tabs' line. */
    const val ACTION = 112f
    const val ACTION_GLYPH = 54f
    const val COUNT_TOP = TABS_TOP + TABS_HEIGHT + 16f
}

/**
 * The one header of Home and Library: a large bar of glass (the buttons' glass), still while the pages slide under it. The mascot of the app is at its left,
 * a phrase [phrase] (an invitation to search) in the middle, and an orb at its right, the way to the profile and the settings. A touch on the bar opens
 * the search; a touch on the orb, the settings.
 */
@Composable
fun CommonHeader(
    phrase: String,
    /** The profile picture, at the bar's right (the orb of light stands in for it while there is none). */
    profileUri: String?,
    onSearch: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
    /** How much of the whole header shows (it goes with a pushed page). */
    groupAlpha: () -> Float = { 1f },
    /** How far it is carried to the side (with the menu a page is pushed on). */
    shiftX: () -> Float = { 0f },
    /** False while it is hidden under a page of the library: it stays built (so it is there at once on the way back) but takes no touch. */
    enabled: Boolean = true,
    /** Where the orb is, for the trip that opens the settings from it (null: the orb opens them without one). */
    profileAnchor: HeroAnchor? = null,
    profileTripKey: String? = null,
    /** Shared jelly physics for the search bar so its press rebound carries seamlessly into SearchScreen. */
    jelly: WispJelly = rememberWispJelly(),
) {
    val u = designUnit()
    val context = androidx.compose.ui.platform.LocalContext.current
    val mascot = androidx.compose.runtime.produceState<MascotPicture?>(null, context) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { loadMascot(context) }
    }
    Box(modifier.fillMaxWidth().height(u * 236f)) {
        Row(
            Modifier
                .offset(x = u * PageHeader.MARGIN, y = u * PageHeader.BAR_TOP)
                .fillMaxWidth()
                .padding(end = u * 80f)
                .heroRipple(baseAlpha = groupAlpha, shiftX = shiftX, withFirst = true)
                .height(u * PageHeader.BAR_HEIGHT)
                // The glass of the buttons (lens, rim, light), with the mini player's 16 dp corner.
                .wispGlass(androidx.compose.foundation.shape.RoundedCornerShape(androidx.compose.ui.unit.Dp(16f)), jelly, backdrop = LocalAuraBackdrop.current, resolutionScale = 0.65f)
                .padding(end = u * 8f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
          // The part that opens the search (the mascot and the phrase); the orb has its own touch.
          Row(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .semantics(mergeDescendants = true) {
                    contentDescription = "Rechercher"
                    role = Role.Button
                    onClick { if (enabled) { onSearch(); true } else false }
                }
                .wispGlassTouch(jelly, enabled, onSearch)
                .padding(start = u * PageHeader.BAR_CONTENT_START),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            val shown = mascot.value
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
            androidx.compose.foundation.layout.Spacer(Modifier.width(u * 22f))
            androidx.compose.material3.Text(
                text = phrase,
                color = Color.White.copy(alpha = 0.88f),
                style = androidx.compose.ui.text.TextStyle(
                    fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    fontSize = designSp(40f),
                    lineHeight = designSp(48f),
                    letterSpacing = designSp(40f * -0.02f),
                ),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
          }
            androidx.compose.foundation.layout.Spacer(Modifier.width(u * 16f))
            ProfileOrb(
                profileUri = profileUri,
                onClick = onProfile,
                enabled = enabled,
                modifier = Modifier.then(if (profileAnchor != null && profileTripKey != null) Modifier.heroAnchor(profileTripKey, profileAnchor) else Modifier),
            )
        }
    }
}

/** The profile picture at the bar's right (the grey avatar without one), the way to the settings. */
@Composable
private fun ProfileOrb(profileUri: String?, onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    val u = designUnit()
    Box(
        modifier
            .size(u * 80f)
            .semantics { contentDescription = "Profil et réglages"; role = Role.Button }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = onClick,
                    )
                } else Modifier,
            ),
    ) {
        if (profileUri != null) {
            AlbumArt(
                uri = android.net.Uri.parse(profileUri), contentDescription = null,
                modifier = Modifier.fillMaxSize(), shape = CircleShape, targetSizeDp = u * 80f,
            )
        } else {
            // No picture: the grey avatar.
            Icon(CupertinoIcons.PersonFilled, null, tint = Color(0xFFC4C4CD), modifier = Modifier.size(u * 44f).align(Alignment.Center))
        }
    }
}

/**
 * The phrase of the bar: it follows the moment of the day (morning, afternoon, evening, night), and some times it is one that follows what the listener has
 * just played, or a playful one. Chosen when the app opens ([pick] draws one at random among them).
 */
fun barPhrase(hour: Int, lastTitle: String?, random: kotlin.random.Random, firstName: String? = null): String {
    val name = firstName?.trim()?.takeIf { it.isNotEmpty() } ?: GREETING_NAME
    val moment = when (hour) {
        in 5..11 -> "Un petit son pour bien démarrer ?"
        in 12..17 -> "Besoin d’un coup de focus ?"
        in 18..22 -> "Bonsoir $name, on écoute quoi ?"
        else -> "Encore debout ? Une ambiance douce ?"
    }
    val pool = buildList {
        add(moment)
        add(moment)
        if (!lastTitle.isNullOrBlank()) add("Un autre titre comme $lastTitle ?")
        add("Dis-moi une ambiance, je trouve")
        add("Qu’est-ce qui te trotte en tête ?")
    }
    return pool[random.nextInt(pool.size)]
}

/** The phrase drawn for this run of the app, so it does not change while the pages are used. */
object BarPhrase {
    var text: String? = null
    var name: String? = null
}

/** The fallback name the bar greets in the evening when no profile first name is set. */
private const val GREETING_NAME = "Dorian"

@Suppress("unused")
private fun Dp.keep() = this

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
