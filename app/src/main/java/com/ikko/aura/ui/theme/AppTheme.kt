package com.ikko.aura.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Whether the app should use the flat battery-saving surface instead of the live liquid-glass renderer.
 * Live glass is the default; callers can provide true for the explicit performance fallback.
 */
val LocalAuraBatterySaver = staticCompositionLocalOf { false }

/** AMOLED removes the global aurora, but album detail pages keep their cover-derived atmosphere. */
val LocalAmoledBackgroundEnabled = staticCompositionLocalOf { false }

/**
 * The theme the background is lit with when a page has colours of its own (the album page, which is
 * lit with its own record rather than the one playing). Null means the playing track's.
 */
val LocalPageTheme = staticCompositionLocalOf<androidx.compose.runtime.MutableState<com.ikko.aura.ui.components.AlbumTheme?>> {
    mutableStateOf(null)
}

/** Opens the search over whichever page is showing. Provided by the root layout. */
val LocalSearchOpener = staticCompositionLocalOf<() -> Unit> { {} }

/** Opens Wisp Deck, the playlist assistant, over whichever page is showing. Provided by the root layout. */
val LocalWispDeckOpener = staticCompositionLocalOf<() -> Unit> { {} }


/**
 * The dominant colors of whatever track is currently playing (or the default palette when
 * nothing is). Every screen's background derives from this — the app-wide visual identity
 * follows the now-playing artwork everywhere, not just on the Now Playing screen.
 */
val LocalNowPlayingMesh = staticCompositionLocalOf<androidx.compose.runtime.State<List<androidx.compose.ui.graphics.Color>>> { androidx.compose.runtime.mutableStateOf(AuraColors.DefaultMesh) }

/**
 * The theme of the cover of the track playing: what the accent of the mini player, of the tabs and of every page with no cover of its own is
 * made from, the same theme (and so the same colour) the player's own page is lit with.
 */
val LocalNowPlayingTheme = staticCompositionLocalOf<androidx.compose.runtime.State<com.ikko.aura.ui.components.AlbumTheme>> { androidx.compose.runtime.mutableStateOf(com.ikko.aura.ui.components.AlbumTheme.Neutral) }


/**
 * Height the floating player pill currently occupies at the bottom of the screen, or zero when
 * nothing is playing. The pill is an overlay drawn on top of whichever screen is showing, so
 * without reserving this much space every scrollable screen ends with its last row hidden
 * underneath it. Provided by MainLayout from the pill's measured height, and consumed by
 * [com.ikko.aura.ui.components.GradientScreenScaffold], which every screen wraps its content in.
 */
val LocalPlayerPillHeight = compositionLocalOf { 0.dp }

/**
 * Where the top of what covers a page's foot really is, from the page's foot: the floating mini player's own top (its height, over its gap and the
 * navigation bar's inset), the navigation bar alone when nothing plays, nothing when the player is docked (the page ends above it). [LocalPlayerPillHeight]
 * is the room a scrolling list leaves under its last row, with some air: this is the edge itself, for what must fill the page down to it.
 */
val LocalMiniPlayerTop = compositionLocalOf { 0.dp }

private val AuraDarkColorScheme = darkColorScheme(
    primary = AuraColors.AccentPink,
    secondary = AuraColors.AccentPurple,
    tertiary = AuraColors.AccentOrange,
    background = AuraColors.NonAmoledBlack,
    surface = AuraColors.NonAmoledBlack,
    surfaceVariant = AuraColors.SurfaceVariantDark,
    onBackground = AuraColors.TextPrimary,
    onSurface = AuraColors.TextPrimary,
    outline = AuraColors.OutlineDark,
)

@Composable
fun AuraTheme(
    content: @Composable () -> Unit,
) {
    val unit = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 1080f).dp
    CompositionLocalProvider(
        com.ikko.aura.ui.components.LocalDesignUnit provides unit,
        // Every list and row gives at its ends as on an iPhone (see GlideScroll).
        androidx.compose.foundation.LocalOverscrollFactory provides com.ikko.aura.ui.components.GlideEdges,
        // Where the light on every glass comes from: the top, or the sky's side as the phone tilts (see GlassLight).
        com.ikko.aura.ui.components.LocalGlassLight provides com.ikko.aura.ui.components.rememberGlassLight(),
    ) {
        MaterialTheme(
            colorScheme = AuraDarkColorScheme,
            typography = AuraTypography,
            shapes = AuraMaterialShapes,
            content = content,
        )
    }
}
