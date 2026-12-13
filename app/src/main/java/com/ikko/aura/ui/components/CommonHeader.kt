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
    const val TAB_GAP = 40f
    const val MARGIN = 40f
    /** The search bar: where its top is, how high it is, and how far in from its left edge its content (the magnifier) starts. */
    const val BAR_TOP = 112f
    const val BAR_HEIGHT = 96f
    const val BAR_CONTENT_START = 26f
    /** Gap between the search bar and the circular glass profile button beside it. */
    const val PROFILE_GAP = 20f
}

/**
 * The one header of Home and Library: a glass search bar (with a bold magnifier and invitation [phrase]) paired with
 * a separate circular Liquid Glass profile orb at its right, still while the pages slide under them.
 */
@Composable
fun CommonHeader(
    phrase: String,
    /** The profile picture, inside the glass orb at the bar's right (a grey avatar stands in while there is none). */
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
    /** Search overlay open progress (0..1) so the profile orb smoothly recedes as the search bar expands into its slot. */
    searchProgress: () -> Float = { 0f },
) {
    val u = designUnit()
    Box(modifier.fillMaxWidth().height(u * 236f)) {
        Row(
            Modifier
                .offset(x = u * PageHeader.MARGIN, y = u * PageHeader.BAR_TOP)
                .fillMaxWidth()
                .padding(end = u * 80f)
                .heroRipple(baseAlpha = groupAlpha, shiftX = shiftX, withFirst = true)
                .height(u * PageHeader.BAR_HEIGHT),
            horizontalArrangement = Arrangement.spacedBy(u * PageHeader.PROFILE_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Glass search bar: keeps the 16 dp corner radius, chunky magnifier on the left, phrase in the middle.
            // Hidden while SearchOverlay's SearchField is taking over (p > 0) so there is only ever ONE search bar
            // drawn during open/close — eliminating any double-glass seam as SearchField expands or contracts.
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .graphicsLayer {
                        alpha = if (searchProgress() > 0.001f) 0f else 1f
                    }
                    .wispGlass(
                        androidx.compose.foundation.shape.RoundedCornerShape(androidx.compose.ui.unit.Dp(16f)),
                        jelly,
                        backdrop = LocalAuraBackdrop.current,
                        resolutionScale = 0.65f,
                    )
                    .semantics(mergeDescendants = true) {
                        contentDescription = "Rechercher"
                        role = Role.Button
                        onClick { if (enabled) { onSearch(); true } else false }
                    }
                    .wispGlassTouch(jelly, enabled, onSearch)
                    .padding(start = u * PageHeader.BAR_CONTENT_START, end = u * 24f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(u * 52f), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(com.ikko.aura.R.drawable.ic_search_bar),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.58f),
                        modifier = Modifier.size(u * 44f),
                    )
                }
                androidx.compose.foundation.layout.Spacer(Modifier.width(u * 20f))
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
            ProfileOrb(
                profileUri = profileUri,
                onClick = onProfile,
                enabled = enabled,
                searchProgress = searchProgress,
                modifier = Modifier.then(if (profileAnchor != null && profileTripKey != null) Modifier.heroAnchor(profileTripKey, profileAnchor) else Modifier),
            )
        }
    }
}

/** The profile picture framed inside a circular Liquid Glass orb beside the search bar, the way to the settings. */
@Composable
private fun ProfileOrb(
    profileUri: String?,
    onClick: () -> Unit,
    enabled: Boolean,
    searchProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val profileJelly = rememberWispJelly()
    Box(
        modifier
            .size(u * PageHeader.BAR_HEIGHT)
            .graphicsLayer {
                val p = searchProgress().coerceIn(0f, 1f)
                if (p > 0.001f) {
                    val reveal = (1f - p / 0.65f).coerceIn(0f, 1f)
                    val s = 0.86f + 0.14f * reveal
                    scaleX = s
                    scaleY = s
                    translationX = (1f - reveal) * (u * 14f).toPx()
                    alpha = reveal
                }
            }
            .wispGlass(CircleShape, profileJelly, backdrop = LocalAuraBackdrop.current, resolutionScale = 0.75f)
            .semantics { contentDescription = "Profil et réglages"; role = Role.Button }
            .wispGlassTouch(profileJelly, enabled, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(u * 9f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            if (profileUri != null) {
                AlbumArt(
                    uri = android.net.Uri.parse(profileUri),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    targetSizeDp = u * 80f,
                )
            } else {
                Icon(CupertinoIcons.PersonFilled, null, tint = Color(0xFFC4C4CD), modifier = Modifier.size(u * 42f))
            }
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
