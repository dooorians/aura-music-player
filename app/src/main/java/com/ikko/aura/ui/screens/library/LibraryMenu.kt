package com.ikko.aura.ui.screens.library

import com.ikko.aura.ui.components.wispGlassButton
import com.ikko.aura.ui.components.wispGlass
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.ikko.aura.ui.screens.home.underHeaderBlur
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ikko.aura.data.model.Album
import com.ikko.aura.navigation.route
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.HeroState
import com.ikko.aura.ui.components.HeroText
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.PageHeader
import com.ikko.aura.ui.components.ProvideTabEntry
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.glassShadow
import com.ikko.aura.ui.components.glassSurface
import com.ikko.aura.ui.components.GlassMenuState
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import androidx.compose.runtime.compositionLocalOf
import com.ikko.aura.ui.components.tabStagger
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.LibraryFilter
import com.ikko.aura.viewmodel.LibrarySort

/**
 * The Library's words: the title in white and what goes with it in the ground's own colour, lightened (see [com.ikko.aura.ui.theme.ListInk]).
 * They follow the background, which follows the cover of the track playing: read where they are used.
 */
internal val LibInk: Color @Composable get() = com.ikko.aura.ui.theme.rememberListInk().title
internal val LibMuted: Color @Composable get() = com.ikko.aura.ui.theme.rememberListInk().secondary

@Composable
private fun ts(sizePx: Float, linePx: Float, weight: FontWeight, spacingEm: Float = 0f): TextStyle =
    TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = weight,
        fontSize = designSp(sizePx),
        lineHeight = designSp(linePx),
        letterSpacing = if (spacingEm == 0f) androidx.compose.ui.unit.TextUnit.Unspecified else designSp(sizePx * spacingEm),
    )

/** The key of the trip from a row of the menu to its page (the family of the settings' pages). */
internal fun libraryTripKey(filter: LibraryFilter): String = when (filter) {
    // The two pages that are screens of their own (see LibraryPageScreen) are reached by their route, which is what their trip is named after.
    LibraryFilter.RECENT -> com.ikko.aura.navigation.settingsTripKey("librarypage/recent")
    LibraryFilter.GENRES -> com.ikko.aura.navigation.settingsTripKey("librarypage/genres")
    else -> com.ikko.aura.navigation.settingsTripKey("library/${filter.name}")
}

/** The trip key of the library's page that is up, for what is on it: its header and its rows rest while that trip does. */
internal val LocalLibraryPageKey = compositionLocalOf<String?> { null }

/** The size of the menu's labels, as a share of the design's: 1 for the design's own, 0.87f for the variant with labels about 13 % smaller. */
private const val LIBRARY_LABEL_SCALE = 1f

/**
 * The words are lifted by this (design px): the font's line box sets its capitals under its middle, which left more room over the first row's words
 * than under the last row's, and set the words under their glyphs.
 */
private const val LIBRARY_TEXT_LIFT = 2.5f

/** The menus the library can show. All are kept, to go from one to another by [LIBRARY_STYLE] alone. */
internal enum class LibraryStyle {
    /**
     * Morceaux, Albums, Artistes, Playlists and Genres as rows of [LIBRARY_ROW_HEIGHT], then the albums added last under them; the page scrolls.
     */
    LIST,

    /**
     * Six rows ("Ajoutés récemment" one of them, a page of its own) on one screen, sharing what is between the search bar's foot and the mini player's
     * top (see LocalMiniPlayerTop); it does not scroll, unless the rows were to be under [LIBRARY_ROW_MIN].
     */
    ONE_SCREEN,

    /** Tiles of glass, two by two (see [LibraryTilesRoot]). */
    TILES,

    /** Folders, two by two, with their covers standing in them behind a front of frosted glass (see [LibraryFoldersRoot]). */
    FOLDERS,
}

/** The one in use. */
internal val LIBRARY_STYLE = LibraryStyle.FOLDERS

/** Of [LibraryRoot]'s two forms, the rows' (see [LibraryStyle]). */
private val LIBRARY_ONE_SCREEN get() = LIBRARY_STYLE == LibraryStyle.ONE_SCREEN

/** A row of the menu, in design px. */
private const val LIBRARY_ROW_HEIGHT = 148f

/** The room between the last row and the "Ajoutés récemment" under the list, over the row's own (design px). */
private const val RECENT_GAP = 12f

/** The one-screen menu: under this height a row (design px), the rows are too many to share the screen: they take [LIBRARY_ROW_HEIGHT] and scroll. */
private const val LIBRARY_ROW_MIN = 112f

/**
 * The library's menu as rows: its entries, each with its count and a chevron, and (see [LibraryStyle]) "Ajoutés récemment" - the albums that arrived
 * last, in three columns - under them. No card round it: the words are translucent over the mesh. The rows' content starts and ends as far in as the
 * search bar's does (the glyphs under the mascot, the chevrons as far from the other edge), while each row is touched on the page's whole width between
 * its margins. The pages open from their row ([onOpen] gives the row's bounds in the window); Genres (and "Ajoutés récemment" as a row) are screens of
 * their own (see LibraryPageScreen). An album goes to its page the way every album does, by the hero's trip.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryRoot(
    counts: List<Pair<LibraryFilter, Int>>,
    favoriteAlbums: List<Album>,
    favoritePlaylists: List<com.ikko.aura.data.playlist.PlaylistSummary>,
    customArtworks: Map<Long, String>,
    tracksById: Map<String, com.ikko.aura.data.model.Track>,
    navController: androidx.navigation.NavHostController,
    onAlbumLongPress: (Album) -> Unit,
    onOpen: (LibraryFilter, Rect) -> Unit,
    rowBounds: MutableMap<LibraryFilter, Rect>,
    /** Where each row is, for the trip a page starts from it: what is on the menu steps back and clears from the touched row. */
    rowAnchors: MutableMap<LibraryFilter, HeroAnchor>,
    /** Used only when the rows are too many for the screen (see below). */
    scrollState: androidx.compose.foundation.ScrollState = androidx.compose.foundation.rememberScrollState(),
) {
    val u = designUnit()
    val hero = LocalHero.current
    val tileDensity = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    // As a row, "Ajoutés récemment" is in the one-screen menu only: in the other its albums are under the rows.
    val rows = if (LIBRARY_ONE_SCREEN) counts else counts.filter { it.first != LibraryFilter.RECENT }
    val barFoot = u * (PageHeader.BAR_TOP + PageHeader.BAR_HEIGHT)
    val playerTop = com.ikko.aura.ui.theme.LocalMiniPlayerTop.current
    val shared = LIBRARY_ONE_SCREEN && (maxHeight - barFoot - playerTop) / rows.size.coerceAtLeast(1) >= u * LIBRARY_ROW_MIN
    val frame = if (LIBRARY_ONE_SCREEN) {
        // The room left out is outside the scroll, so that a list that scrolls is cut at the bar and at the player, and never passes under them.
        Modifier
            .fillMaxSize()
            .padding(top = barFoot, bottom = playerTop)
            .then(if (shared) Modifier else Modifier.verticalScroll(scrollState, flingBehavior = com.ikko.aura.ui.components.rememberGlideFling()))
    } else {
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState, flingBehavior = com.ikko.aura.ui.components.rememberGlideFling())
            .padding(top = u * 212f, bottom = com.ikko.aura.ui.theme.LocalPlayerPillHeight.current + u * 24f)
    }
    Column(frame) {
        val panel = RoundedCornerShape(u * 40f)
        Column(
            Modifier
                .padding(horizontal = u * PageHeader.MARGIN)
                .fillMaxWidth()
                .then(if (shared) Modifier.weight(1f) else Modifier)
                .clip(panel),
        ) {
            rows.forEachIndexed { i, (filter, count) ->
                val bounds = remember { arrayOf(Rect.Zero) }
                val rowAnchor = remember(filter) { rowAnchors.getOrPut(filter) { HeroAnchor() } }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .then(if (shared) Modifier.weight(1f) else Modifier.height(u * LIBRARY_ROW_HEIGHT))
                        // Each row steps back and clears from the touched one (the nearer first), and comes back from it.
                        .pressScale(
                            pressedScale = 0.965f,
                            highlightAlpha = com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA,
                            highlightRadius = com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS,
                            highlightOutset = (-4).dp,
                            highlightInsetY = 3.dp,
                        )
                        .heroRipple()
                        .heroAnchor(libraryTripKey(filter), rowAnchor)
                        .onGloballyPositioned { bounds[0] = it.boundsInRoot(); rowBounds[filter] = bounds[0] }
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) { onOpen(filter, bounds[0]) },
                ) {
                    Row(
                        // In from the page's margin as far as the search bar's content is, on both sides.
                        Modifier.fillMaxSize().padding(horizontal = u * PageHeader.BAR_CONTENT_START),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(u * 32f),
                    ) {
                        // The row's icon, in a 58 box on that inset, translucent like the words.
                        // Each glyph has its own empty margin in its drawing: it is moved left by that much (measured on the
                        // device) so that the glyph itself starts on the page's margin, as the title does.
                        Box(Modifier.size(u * 58f).offset(x = -u * filterIconInset(filter)), contentAlignment = Alignment.Center) {
                            Icon(
                                filterIcon(filter), null,
                                tint = com.ikko.aura.ui.theme.rememberListInk().secondary, modifier = Modifier.size(u * 50f),
                            )
                        }
                        // Translucent, as the page's title: white at its own alpha, added to the mesh (its vibrancy).
                        Text(
                            filterLabel(filter), color = com.ikko.aura.ui.theme.rememberListInk().title,
                            style = ts(54f * LIBRARY_LABEL_SCALE, 62f * LIBRARY_LABEL_SCALE, FontWeight.Bold),
                            maxLines = 1, modifier = Modifier.weight(1f).offset(y = -u * LIBRARY_TEXT_LIFT),
                        )
                        Text(
                            java.text.NumberFormat.getIntegerInstance(java.util.Locale.FRANCE).format(count),
                            color = com.ikko.aura.ui.theme.rememberListInk().secondary,
                            style = ts(38f, 46f, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"),
                            maxLines = 1, modifier = Modifier.offset(y = -u * LIBRARY_TEXT_LIFT),
                        )
                        // The chevron's own margin to the right is taken off the same way: its tip ends on the page's right margin.
                        Box(Modifier.width(u * 34f).offset(x = u * 9f), contentAlignment = Alignment.Center) {
                            Icon(
                                CupertinoIcons.ChevronRight, null,
                                tint = com.ikko.aura.ui.theme.rememberListInk().meta, modifier = Modifier.size(u * 46f),
                            )
                        }
                    }
                }
            }
        }

        if (!LIBRARY_ONE_SCREEN && (favoriteAlbums.isNotEmpty() || favoritePlaylists.isNotEmpty())) {
            LibraryFavoritesSection(
                favoriteAlbums = favoriteAlbums,
                favoritePlaylists = favoritePlaylists,
                customArtworks = customArtworks,
                tracksById = tracksById,
                navController = navController,
                onAlbumLongPress = onAlbumLongPress,
                topGap = u * RECENT_GAP,
                inset = u * 40f,
            )
        }
    }
    }
}

/** How far, in design px, each icon's drawing sits in from the left edge of its box. */
internal fun filterIconInset(filter: LibraryFilter): Float = when (filter) {
    LibraryFilter.TRACKS -> 15f
    LibraryFilter.ALBUMS -> 9f
    LibraryFilter.ARTISTS -> 10f
    LibraryFilter.PLAYLISTS -> 6f
    LibraryFilter.RECENT -> 8f
    LibraryFilter.GENRES -> 6f
}

@Composable
internal fun filterIcon(filter: LibraryFilter): androidx.compose.ui.graphics.vector.ImageVector = when (filter) {
    LibraryFilter.TRACKS -> CupertinoIcons.MusicNote
    LibraryFilter.ALBUMS -> CupertinoIcons.AlbumFilled
    LibraryFilter.ARTISTS -> CupertinoIcons.PersonFilled
    LibraryFilter.PLAYLISTS -> CupertinoIcons.PlaylistMusic
    LibraryFilter.RECENT -> CupertinoIcons.ClockFilled
    LibraryFilter.GENRES -> CupertinoIcons.Headphones
}

internal fun filterLabel(filter: LibraryFilter): String = when (filter) {
    LibraryFilter.TRACKS -> "Morceaux"
    LibraryFilter.ALBUMS -> "Albums"
    LibraryFilter.ARTISTS -> "Artistes"
    LibraryFilter.PLAYLISTS -> "Playlists"
    LibraryFilter.RECENT -> "Ajoutés récemment"
    LibraryFilter.GENRES -> "Genres"
}

/** A round glass button of the pages' headers (96 across by default). */
@Composable
internal fun GlassCircle(
    size: Dp,
    description: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        modifier
            .size(size)
            .wispGlassButton(CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * The header of a page opened from the menu: title at 40, 112 with designSp(84f) (same position and size as Accueil and Bibliothèque),
 * and on the right the compact search button, along with page-specific action buttons (shuffle + sort for tracks/albums/artists, + for playlists).
 * No profile avatar, no back button.
 */
@Composable
internal fun LibraryPageHeader(
    filter: LibraryFilter,
    count: Int,
    sort: LibrarySort,
    sortMenu: GlassMenuState,
    profile: (@Composable () -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    /** What is typed in the page's search bar, and its changes: the page filters its own list by it. */
    query: String,
    onQueryChange: (String) -> Unit,
    onProfile: (() -> Unit)? = null,
    onShuffle: () -> Unit,
    onCreate: () -> Unit,
    /** The playlist assistant, offered beside "+" on the playlists page. */
    onAi: (() -> Unit)? = null,
    /** How much of the header shows, read while drawing (its spring then moves the layer and recomposes nothing). */
    visibleProgress: () -> Float = { 1f },
    /** Whether the page's list is away from its top: a touch on the search bar then brings it back there instead of opening the keyboard. */
    listScrolled: () -> Boolean = { false },
    onScrollToTop: () -> Unit = {},
    /** How much of the page shows (its own fade as it opens or closes without a trip): the buttons, drawn apart from it, follow. */
    pageAlpha: () -> Float = { 1f },
) {
    val u = designUnit()
    val libraryHero = LocalHero.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(u * 236f)
            .graphicsLayer {
                val clamped = visibleProgress().coerceIn(0f, 1f)
                alpha = clamped
                translationY = -u.toPx() * 50f * (1f - clamped)
            }
            .heroRipple(pageKey = LocalLibraryPageKey.current, fast = true)
            // The page's own header is gone by the time the common one comes back: it leaves in the first half of the page's own leaving,
            // so the two titles are never on screen together.
            .graphicsLayer {
                if (libraryHero.phase == com.ikko.aura.ui.components.HeroPhase.Closing && libraryHero.returnRunning && !libraryHero.fromPlayer &&
                    libraryHero.key?.startsWith("settings:library/") == true
                ) {
                    alpha *= 1f - (libraryHero.contentOut.value * 2.4f).coerceIn(0f, 1f)
                }
            },
    ) {
        // Where the title was, the page's own search bar now is; it and the buttons are drawn by the root (see LocalButtonsSlot).
    }
    // The page's buttons, gathered in one capsule at the right of the page's margin. They are composed here (they need the page's state and its menu) but
    // drawn by the app's root, above the page's recorded layer, so that their glass looks through the page as the mini player's does. They keep the
    // header's own movements: it goes with the scroll, the trips, and the page's own fade. The search bar is with them: it leaves as the list goes
    // down and comes back as soon as it goes up, as the buttons do.
    val slot = com.ikko.aura.LocalButtonsSlot.current
    val pageKey = LocalLibraryPageKey.current
    val queryState = androidx.compose.runtime.rememberUpdatedState(query)
    val onQueryChangeState = androidx.compose.runtime.rememberUpdatedState(onQueryChange)
    val listScrolledState = androidx.compose.runtime.rememberUpdatedState(listScrolled)
    val onScrollToTopState = androidx.compose.runtime.rememberUpdatedState(onScrollToTop)
    val onShuffleState = androidx.compose.runtime.rememberUpdatedState(onShuffle)
    val onCreateState = androidx.compose.runtime.rememberUpdatedState(onCreate)
    val onAiState = androidx.compose.runtime.rememberUpdatedState(onAi)
    val visibleProgressState = androidx.compose.runtime.rememberUpdatedState(visibleProgress)
    val pageAlphaState = androidx.compose.runtime.rememberUpdatedState(pageAlpha)
    val buttons: @Composable () -> Unit = remember(filter, sortMenu, libraryHero, pageKey, u) {
        {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(u * 236f)
                    .graphicsLayer {
                        val clamped = visibleProgressState.value().coerceIn(0f, 1f)
                        alpha = clamped * pageAlphaState.value().coerceIn(0f, 1f)
                        translationY = -u.toPx() * 50f * (1f - clamped)
                    }
                    .graphicsLayer {
                        if (libraryHero.phase == com.ikko.aura.ui.components.HeroPhase.Closing && libraryHero.returnRunning && !libraryHero.fromPlayer &&
                            libraryHero.key?.startsWith("settings:library/") == true
                        ) {
                            alpha *= 1f - (libraryHero.contentOut.value * 2.4f).coerceIn(0f, 1f)
                        }
                    },
            ) {
            // While heroFrozen is active on page open (plus 2 frames after it thaws so pillBackdrop finishes
            // recording the settled new page), sample the clean Aurora meshBackdrop: at scroll=0 nothing sits
            // behind the top bar except Aurora, so switching to liveBackdrop 2 frames later is bit-for-bit
            // identical (zero colour jump, zero 1-frame stale-backdrop flash, 100% identical performance).
            val meshBackdrop = com.ikko.aura.ui.components.LocalMeshBackdrop.current
            val liveBackdrop = com.ikko.aura.ui.components.LocalAuraBackdrop.current
            val glassSettle = com.ikko.aura.ui.components.backdrop.LocalGlassSettle.current
            val heroFrozen = glassSettle?.heroFrozen == true
            var useLiveBackdrop by remember { androidx.compose.runtime.mutableStateOf(!heroFrozen) }
            androidx.compose.runtime.LaunchedEffect(heroFrozen) {
                if (heroFrozen) {
                    useLiveBackdrop = false
                } else {
                    androidx.compose.runtime.withFrameNanos { }
                    androidx.compose.runtime.withFrameNanos { }
                    useLiveBackdrop = true
                }
            }
            val headerBackdrop = if (!useLiveBackdrop && meshBackdrop != null) meshBackdrop else liveBackdrop
            androidx.compose.runtime.CompositionLocalProvider(
                com.ikko.aura.ui.components.LocalAuraBackdrop provides headerBackdrop,
            ) {
            // The search bar at the left, on the buttons' line (their glass is 96 high in a 120 touch row: the bar's 96 sits on it), and the
            // capsule at the right of the margin, where it always was.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = u * 40f)
                    .offset(y = u * 100f)
                    .height(u * 120f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            LibraryPageSearchBar(
                query = queryState.value,
                onQueryChange = { onQueryChangeState.value(it) },
                placeholder = searchPlaceholder(filter),
                listScrolled = { listScrolledState.value() },
                onScrollToTop = { onScrollToTopState.value() },
                // It stays where it is as the list scrolls, as the buttons beside it do.
                modifier = Modifier
                    .weight(1f)
                    .height(u * PageHeader.BAR_HEIGHT)
                    .heroRipple(pageKey = pageKey)
                    .heroRise(4),
            )
            Spacer(Modifier.width(u * 20f))
            com.ikko.aura.ui.components.GlassButtonGroup(
                Modifier
                    .heroRipple(pageKey = pageKey)
                    .heroRise(5),
            ) {
                val aiAction = onAiState.value
                if (filter == LibraryFilter.PLAYLISTS && aiAction != null) {
                    // The playlist assistant: a playlist composed from a sentence, on the device.
                    com.ikko.aura.ui.components.GroupButton(onClick = aiAction) {
                        Icon(CupertinoIcons.AutoAwesome, contentDescription = "Composer une playlist avec l'IA", tint = Color.White, modifier = Modifier.size(u * 48f))
                    }
                }

                if (filter == LibraryFilter.PLAYLISTS) {
                    // New playlist button (+)
                    com.ikko.aura.ui.components.GroupButton(onClick = { onCreateState.value() }) {
                        Icon(CupertinoIcons.Add, contentDescription = "Nouvelle playlist", tint = Color.White, modifier = Modifier.size(u * 50f))
                    }
                    // Options button (3 dots, anchor for sort/layout/filter menu)
                    com.ikko.aura.ui.components.GroupButton(onClick = sortMenu::open, modifier = Modifier.glassMenuAnchor(sortMenu)) {
                        Icon(CupertinoIcons.MoreVertical, contentDescription = "Options", tint = Color.White, modifier = Modifier.size(u * 46f))
                    }
                } else {
                    // Shuffle button
                    com.ikko.aura.ui.components.GroupButton(onClick = { onShuffleState.value() }) {
                        Icon(CupertinoIcons.Shuffle, contentDescription = "Lecture aléatoire", tint = Color.White, modifier = Modifier.size(u * 48f))
                    }

                    // Options button (3 dots, anchor for sort/layout/filter menu)
                    com.ikko.aura.ui.components.GroupButton(onClick = sortMenu::open, modifier = Modifier.glassMenuAnchor(sortMenu)) {
                        Icon(CupertinoIcons.MoreVertical, contentDescription = "Options", tint = Color.White, modifier = Modifier.size(u * 46f))
                    }
                }
            }
            }
            }
            }
        }
    }
    androidx.compose.runtime.SideEffect {
        if (slot != null && slot.value !== buttons) {
            slot.value = buttons
        }
    }
    androidx.compose.runtime.DisposableEffect(slot) { onDispose { slot?.value = null } }
}

/** The page comes in whole, with the screen that carries it: its parts do not take turns. */
@Composable
internal fun LibraryPageArrival(content: @Composable () -> Unit) {
    content()
}

/** What the page's search bar says before anything is typed: it searches that page's own items only. */
internal fun searchPlaceholder(filter: LibraryFilter): String = when (filter) {
    LibraryFilter.TRACKS -> "Rechercher dans tes morceaux"
    LibraryFilter.ALBUMS -> "Rechercher dans tes albums"
    LibraryFilter.ARTISTS -> "Rechercher dans tes artistes"
    LibraryFilter.PLAYLISTS -> "Rechercher une playlist"
    LibraryFilter.RECENT, LibraryFilter.GENRES -> "Rechercher"
}

/**
 * A library page's search bar, where its title was: the glass of Home's bar (its 16 dp corners, its height), a magnifier where Home has the
 * mascot, and a field. What is typed filters the page's own list as it is typed; a cross empties it. Back, while the keyboard is up, only
 * puts it away.
 */
@Composable
internal fun LibraryPageSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    /** Whether the page's list is away from its top: a search is started from the top of the list. */
    listScrolled: () -> Boolean = { false },
    onScrollToTop: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.activity.compose.BackHandler(enabled = focused) { focusManager.clearFocus() }
    val textStyle = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = designSp(40f),
        lineHeight = designSp(48f),
        letterSpacing = designSp(40f * -0.02f),
        color = Color.White.copy(alpha = 0.88f),
    )
    val jelly = com.ikko.aura.ui.components.rememberWispJelly()
    val listScrolledState = androidx.compose.runtime.rememberUpdatedState(listScrolled)
    val onScrollToTopState = androidx.compose.runtime.rememberUpdatedState(onScrollToTop)
    val lastScrollTopAt = remember { longArrayOf(0L) }
    fun triggerScrollToTopIfNeeded() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastScrollTopAt[0] > 250L && listScrolledState.value()) {
            lastScrollTopAt[0] = now
            onScrollToTopState.value()
        }
    }
    Row(
        modifier
            .wispGlass(
                RoundedCornerShape(16.dp),
                jelly = jelly,
                backdrop = com.ikko.aura.ui.components.LocalAuraBackdrop.current,
                resolutionScale = 0.70f,
            )
            // Observe touches in Initial pass (non-consuming) so the glass bar gets full elastic WispJelly
            // swell, stretch, and glow even when tapping directly into BasicTextField or the clear button,
            // AND always triggers scroll-to-top on every tap even when BasicTextField already holds focus.
            .pointerInput(jelly) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                    )
                    jelly.down(down.position)
                    while (true) {
                        val event = awaitPointerEvent(pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            jelly.release()
                            return@awaitEachGesture
                        }
                        if (change.changedToUpIgnoreConsumed()) {
                            jelly.release()
                            val p = change.position
                            if (p.x in 0f..size.width.toFloat() && p.y in 0f..size.height.toFloat()) {
                                triggerScrollToTopIfNeeded()
                            }
                            return@awaitEachGesture
                        }
                        jelly.move(change.position)
                    }
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                triggerScrollToTopIfNeeded()
                focusRequester.requestFocus()
            }
            .padding(start = u * PageHeader.BAR_CONTENT_START, end = u * 8f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CupertinoIcons.Search, contentDescription = null, tint = Color.White, modifier = Modifier.size(u * 48f))
        Spacer(Modifier.width(u * 22f))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(placeholder, style = textStyle.copy(color = Color.White.copy(alpha = 0.5f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            androidx.compose.foundation.text.BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = textStyle,
                cursorBrush = androidx.compose.ui.graphics.SolidColor(com.ikko.aura.ui.components.rememberPlayerAccent()),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged {
                        // Touched while the list is further down: the list goes back to its top as the keyboard comes, so the search is read from it.
                        if (it.isFocused && !focused) triggerScrollToTopIfNeeded()
                        focused = it.isFocused
                    }
                    .semantics { contentDescription = placeholder },
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier
                    .size(u * 80f)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onQueryChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(CupertinoIcons.Close, contentDescription = "Effacer", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(u * 36f))
            }
        }
    }
}

private sealed interface LibraryFavoriteTile {
    data class AlbumTile(val album: Album) : LibraryFavoriteTile
    data class PlaylistTile(val playlist: com.ikko.aura.data.playlist.PlaylistSummary) : LibraryFavoriteTile
}

/**
 * "Favoris": the user's favourite albums and favourite playlists, three by three, under its title;
 * tapping an album or playlist opens its page via the hero trip. Under the folders / list rows.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryFavoritesSection(
    favoriteAlbums: List<Album>,
    favoritePlaylists: List<com.ikko.aura.data.playlist.PlaylistSummary>,
    customArtworks: Map<Long, String>,
    tracksById: Map<String, com.ikko.aura.data.model.Track>,
    navController: androidx.navigation.NavHostController,
    onAlbumLongPress: (Album) -> Unit,
    topGap: Dp,
    inset: Dp,
) {
    val u = designUnit()
    val hero = LocalHero.current
    val tileDensity = androidx.compose.ui.platform.LocalDensity.current
    val items = remember(favoriteAlbums, favoritePlaylists) {
        buildList(favoriteAlbums.size + favoritePlaylists.size) {
            favoriteAlbums.forEach { add(LibraryFavoriteTile.AlbumTile(it)) }
            favoritePlaylists.forEach { add(LibraryFavoriteTile.PlaylistTile(it)) }
        }
    }
    if (items.isEmpty()) return
    Column {
        Text(
            "Favoris", color = com.ikko.aura.ui.theme.rememberListInk().title,
            // The size of Home's headings ("Mixes pour toi"), and their room: 54 over, 24 under.
            style = ts(46f, 54f, FontWeight.ExtraBold, spacingEm = -.02f),
            maxLines = 1,
            // Goes with the rest of the page when an album or playlist is opened from below it (and comes back with it).
            modifier = Modifier.heroRipple(fast = true).padding(start = inset, top = topGap, bottom = u * 24f),
        )
        val coverShape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover
        // The tiles' inks, and the very ones the words that fly to the page start from.
        val listInk = com.ikko.aura.ui.theme.rememberListInk()
        val titleStyle = ts(34f, 42f, FontWeight.ExtraBold)
        val artistStyle = ts(30f, 38f, FontWeight.SemiBold)
        items.chunked(3).forEachIndexed { row, trio ->
            if (row > 0) Spacer(Modifier.height(u * 32f))
            Row(Modifier.padding(horizontal = inset), horizontalArrangement = Arrangement.spacedBy(u * 26f)) {
                trio.forEach { entry ->
                    when (entry) {
                        is LibraryFavoriteTile.AlbumTile -> {
                            val album = entry.album
                            val heroKey = "album:${album.id}"
                            val coverAnchor = remember(heroKey) { HeroAnchor() }
                            val titleAnchor = remember(heroKey) { HeroAnchor() }
                            val subAnchor = remember(heroKey) { HeroAnchor() }
                            Column(Modifier.weight(1f).pressScale().heroRipple(heroKey), verticalArrangement = Arrangement.spacedBy(u * 12f)) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .heroAnchor(heroKey, coverAnchor)
                                        .clip(coverShape)
                                        .combinedClickable(
                                            onClick = {
                                                if (hero.begin(
                                                        key = heroKey,
                                                        uri = album.artworkUri,
                                                        cacheKey = album.id.toString(),
                                                        cover = coverAnchor,
                                                        radiusPx = with(tileDensity) { 8.dp.toPx() },
                                                        title = titleAnchor to HeroText(album.title, Rect.Zero, titleStyle, listInk.title),
                                                        sub = subAnchor to HeroText(album.artist, Rect.Zero, artistStyle, listInk.secondary),
                                                        sizeDp = u * 316f,
                                                        visibleFromY = with(tileDensity) { (u * 236f).toPx() },
                                                    )
                                                ) navController.navigate(album.route())
                                            },
                                            onLongClick = { onAlbumLongPress(album) },
                                        ),
                                ) {
                                    AlbumArt(
                                        uri = album.artworkUri, contentDescription = album.title, shape = coverShape,
                                        modifier = Modifier.fillMaxSize(), targetSizeDp = u * 316f, cacheKey = album.id.toString(),
                                    )
                                }
                                Column {
                                    Text(
                                        album.title, color = listInk.title, style = titleStyle, maxLines = 1,
                                        softWrap = false, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
                                    )
                                    Text(
                                        album.artist, color = listInk.secondary, style = artistStyle, maxLines = 1,
                                        softWrap = false, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.heroAnchor(heroKey, subAnchor, HeroState.ROLE_SUB),
                                    )
                                }
                            }
                        }
                        is LibraryFavoriteTile.PlaylistTile -> {
                            val playlist = entry.playlist
                            val heroKey = "playlist:${playlist.id}"
                            val coverAnchor = remember(heroKey) { HeroAnchor() }
                            val titleAnchor = remember(heroKey) { HeroAnchor() }
                            val subAnchor = remember(heroKey) { HeroAnchor() }
                            val countText = "${playlist.trackCount} titre${if (playlist.trackCount > 1) "s" else ""}"
                            Column(
                                Modifier
                                    .weight(1f)
                                    .pressScale()
                                    .heroRipple(heroKey)
                                    .clickable(
                                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        if (hero.begin(
                                                key = heroKey,
                                                uri = null,
                                                cacheKey = null,
                                                cover = coverAnchor,
                                                radiusPx = with(tileDensity) { 8.dp.toPx() },
                                                title = titleAnchor to HeroText(playlist.name, Rect.Zero, titleStyle, listInk.title),
                                                sub = subAnchor to HeroText(countText, Rect.Zero, artistStyle, listInk.secondary),
                                                drawCover = false,
                                                visibleFromY = with(tileDensity) { (u * 236f).toPx() },
                                            )
                                        ) navController.navigate(com.ikko.aura.navigation.AuraDestination.PlaylistPattern.route(playlist.id.toString()))
                                    },
                                verticalArrangement = Arrangement.spacedBy(u * 12f),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .heroAnchor(heroKey, coverAnchor)
                                        .clip(coverShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    com.ikko.aura.ui.components.PlaylistSquareCover(
                                        playlist = playlist,
                                        tracksById = tracksById,
                                        customArtworkUri = customArtworks[playlist.id],
                                        playing = false,
                                    )
                                }
                                Column {
                                    Text(
                                        playlist.name, color = listInk.title, style = titleStyle, maxLines = 1,
                                        softWrap = false, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.heroAnchor(heroKey, titleAnchor, HeroState.ROLE_TITLE),
                                    )
                                    Text(
                                        countText, color = listInk.secondary, style = artistStyle, maxLines = 1,
                                        softWrap = false, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.heroAnchor(heroKey, subAnchor, HeroState.ROLE_SUB),
                                    )
                                }
                            }
                        }
                    }
                }
                repeat(3 - trio.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
