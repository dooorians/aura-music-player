package com.ikko.aura.ui.screens.playlist

import com.ikko.aura.ui.components.heroPageOut
import com.ikko.aura.ui.components.pressScale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.sp
import com.ikko.aura.ui.components.coverArrival
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.background
import com.ikko.aura.ui.components.heroTarget
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.suppressEdgeBackRipple
import com.ikko.aura.ui.components.listTopBlur
import com.ikko.aura.ui.components.AuraMenu
import com.ikko.aura.ui.components.DesignMenu
import com.ikko.aura.ui.components.DesignMenuDivider
import com.ikko.aura.ui.components.DesignMenuRow
import androidx.compose.animation.core.VisibilityThreshold
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.components.rememberGlassMenuState
import com.ikko.aura.data.playlist.FAVORITES_PLAYLIST_ID
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import com.ikko.aura.ui.components.albumThemeFromBitmap
import com.ikko.aura.ui.screens.album.AlbumGround
import com.ikko.aura.ui.screens.album.StatusBarScrim
import com.ikko.aura.ui.screens.home.cardAmbienceOf
import com.ikko.aura.ui.screens.home.rememberMixArt
import com.ikko.aura.ui.theme.LocalPageTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import com.ikko.aura.ui.components.MediaContextHost
import com.ikko.aura.ui.screens.album.AlbumTrackRow
import com.ikko.aura.ui.screens.album.ART_SHAPE
import com.ikko.aura.ui.screens.album.ART_SIZE
import com.ikko.aura.ui.screens.album.CircleAction
import com.ikko.aura.ui.screens.album.HEADER_TOP_BELOW_STATUS
import com.ikko.aura.ui.screens.album.PAGE_PADDING
import com.ikko.aura.ui.screens.album.PlayAllButton
import com.ikko.aura.ui.screens.album.ShuffleButton
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.ikko.aura.ui.components.rememberPlayerAccent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.model.Track
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.GradientScreenScaffold
import com.ikko.aura.ui.theme.AuraColors
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.PlayerViewModel
import com.ikko.aura.data.playlist.UnavailableEntry
import com.ikko.aura.viewmodel.PlaylistDetailViewModel
import com.ikko.aura.ui.components.AuraButton
import com.ikko.aura.ui.components.ButtonTone
import androidx.compose.ui.unit.sp
import com.ikko.aura.ui.components.AuraIconButton

/**
 * A playlist, laid out as an album page is (the albums are the standard): the cover, the title and a line of details at the
 * top, the play / shuffle buttons and the menu under them, then numbered rows with their durations, the playing one marked.
 * Removing a title is the small trash mark at the end of its row; renaming and deleting are in the menu.
 */
@Composable
fun PlaylistScreen(
    playlistId: String,
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    playlistDetailViewModel: PlaylistDetailViewModel = hiltViewModel(),
) {
    val detail by playlistDetailViewModel.detail.collectAsStateWithLifecycle()
    val reco by playlistDetailViewModel.reco.collectAsStateWithLifecycle()
    val recoRefreshing by playlistDetailViewModel.refreshing.collectAsStateWithLifecycle()
    val menuState = rememberGlassMenuState()
    var renaming by remember { mutableStateOf(false) }
    val nowPlayingState = remember(playerViewModel) {
        playerViewModel.uiState.map { it.currentTrack?.id to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = playerViewModel.uiState.value.let { it.currentTrack?.id to it.isPlaying },
    )
    val nowPlayingProvider: () -> Pair<String?, Boolean> = remember(nowPlayingState) { { nowPlayingState.value } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val context = androidx.compose.ui.platform.LocalContext.current
    val customArtwork by playlistDetailViewModel.customArtwork.collectAsStateWithLifecycle()
    val photoPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        playlistDetailViewModel.setCustomArtwork(uri.toString())
    }
    val customBitmap by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, customArtwork) {
        val uriStr = customArtwork
        if (uriStr.isNullOrBlank()) {
            value = null
            return@produceState
        }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val uri = android.net.Uri.parse(uriStr)
                val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val longest = maxOf(info.size.width, info.size.height)
                    if (longest > 128) {
                        val scale = 128f / longest
                        decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                    }
                }
            }.getOrNull()
        }
    }
    val autoKey by playlistDetailViewModel.autoKey.collectAsStateWithLifecycle()
    val ambience = autoKey?.let { cardAmbienceOf(it) }
    val playlistIdLong = playlistId.toLongOrNull() ?: -1L
    val mixCoverResId = com.ikko.aura.ui.components.mixCoverForPlaylist(
        playlistIdLong,
        detail?.name.orEmpty(),
        autoKey,
    )
    val mixCoverState by androidx.compose.runtime.produceState(
        initialValue = mixCoverResId?.let { res ->
            val peeked = com.ikko.aura.ui.components.MixPageArtCache.peek(res)
            MixCoverLoad(resId = res, bitmap = peeked, settled = peeked != null)
        } ?: MixCoverLoad(resId = null, bitmap = null, settled = true),
        key1 = mixCoverResId,
    ) {
        val res = mixCoverResId
        if (res == null) {
            value = MixCoverLoad(resId = null, bitmap = null, settled = true)
            return@produceState
        }
        val cached = com.ikko.aura.ui.components.MixPageArtCache.peek(res)
        if (cached != null) {
            value = MixCoverLoad(resId = res, bitmap = cached, settled = true)
            return@produceState
        }
        value = MixCoverLoad(resId = res, bitmap = null, settled = false)
        val decoded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.ikko.aura.ui.components.MixPageArtCache.get(context, res)
        }
        value = MixCoverLoad(resId = res, bitmap = decoded, settled = true)
    }
    val mixCoverBitmap = if (mixCoverResId == null) {
        null
    } else if (mixCoverState.resId == mixCoverResId) {
        mixCoverState.bitmap
    } else {
        com.ikko.aura.ui.components.MixPageArtCache.peek(mixCoverResId)
    }
    val currentCustomBmp = customBitmap
    val mixCoverSettled = mixCoverResId == null || mixCoverBitmap != null ||
        (mixCoverState.resId == mixCoverResId && mixCoverState.settled)
    val awaitingMixCover = mixCoverResId != null && !mixCoverSettled && currentCustomBmp == null
    // Mix playlists take their art from their WebP cover; the others, from their poster or gradient.
    val artwork = if (mixCoverBitmap != null || awaitingMixCover) null else com.ikko.aura.ui.components.mixArtworkForPlaylist(
        playlistIdLong,
        detail?.name.orEmpty(),
        autoKey,
    )
    val poster by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, artwork?.poster) {
        val res = artwork?.poster ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            android.graphics.BitmapFactory.decodeResource(context.resources, res)
        }
    }
    val cardArt = if (awaitingMixCover) {
        null
    } else {
        mixCoverBitmap ?: poster ?: ambience?.let { rememberMixArt(it, detail?.tracks.orEmpty()) }
    }
    val artSeed = (ambience?.ordinal ?: 0) * 31 + 7
    val firstTrack = detail?.tracks?.firstOrNull()
    var theme by remember {
        mutableStateOf<com.ikko.aura.ui.components.AlbumTheme?>(
            if (awaitingMixCover) null else com.ikko.aura.ui.components.PictureThemes.peek(currentCustomBmp ?: cardArt),
        )
    }
    androidx.compose.runtime.LaunchedEffect(currentCustomBmp, cardArt, ambience, firstTrack?.albumId, firstTrack?.artworkUri, detail != null, mixCoverResId, awaitingMixCover) {
        if (awaitingMixCover) return@LaunchedEffect
        val made = when {
            currentCustomBmp != null -> com.ikko.aura.ui.components.PictureThemes.of(currentCustomBmp, seed = 42)
            cardArt != null && (mixCoverBitmap != null || ambience != null || artwork != null) ->
                com.ikko.aura.ui.components.PictureThemes.of(cardArt, seed = artSeed)
            firstTrack != null -> com.ikko.aura.ui.components.buildAlbumTheme(context, firstTrack)
            detail != null -> com.ikko.aura.ui.components.AlbumTheme.Neutral
            else -> null
        }
        if (made != null) theme = made
    }
    val pageTheme = LocalPageTheme.current
    val localPageThemeState = remember { mutableStateOf(theme) }
    androidx.compose.runtime.SideEffect {
        if (localPageThemeState.value != theme) localPageThemeState.value = theme
    }
    DisposableEffect(theme) {
        theme?.let { pageTheme.value = it }
        onDispose { if (pageTheme.value === theme) pageTheme.value = null }
    }
    val hero = com.ikko.aura.ui.components.LocalHero.current
    com.ikko.aura.PageBackHandler {
        if (hero.canClose) hero.startClosing()
        navController.popBackStack()
    }
    val listState = rememberLazyListState()
    val accent = rememberUpdatedState(theme?.accent ?: AuraColors.TextPrimary.copy(alpha = 0.9f))

    val pageInk = com.ikko.aura.ui.theme.rememberPageVibrantInk(localPageThemeState)
    androidx.compose.runtime.CompositionLocalProvider(LocalPageTheme provides localPageThemeState, com.ikko.aura.ui.theme.LocalVibrantInk provides pageInk) {
    MediaContextHost(navController = navController, playerViewModel = playerViewModel) { menu ->
        GradientScreenScaffold(applyStatusBarInset = false) {
            val current = detail
            if (current == null) {
                Box(modifier = Modifier.fillMaxSize())
                return@GradientScreenScaffold
            }
            val resolvedTheme = theme ?: com.ikko.aura.ui.components.AlbumTheme.Neutral
            val isFavorites = current.id == FAVORITES_PLAYLIST_ID
            val minutes = remember(current.tracks) { (current.tracks.sumOf { it.durationMs } / 60_000L).toInt() }
            val meta = remember(current.tracks) {
                val count = "${current.tracks.size} titre${if (current.tracks.size > 1) "s" else ""}"
                val length = if (minutes >= 60) "${minutes / 60} h ${"%02d".format(minutes % 60)}" else "$minutes min"
                if (current.tracks.isEmpty()) count else "$count · $length"
            }

            val groundArrival = com.ikko.aura.ui.components.rememberHeroGround()
            // Stage track rows 1 per frame during opening (matching AlbumScreen) so Frame 1 only builds the header + ActionBar.
            val rowsBuiltState = com.ikko.aura.ui.components.rememberRowsBuilt()
            // Keep ActionBar's glass buttons settled while the header scrolls off-screen (matching AlbumScreen).
            val parentGlassSettle = com.ikko.aura.ui.components.backdrop.LocalGlassSettle.current
            val headerGlassSettle = remember { com.ikko.aura.ui.components.backdrop.GlassSettle() }
            androidx.compose.runtime.LaunchedEffect(listState, parentGlassSettle) {
                androidx.compose.runtime.snapshotFlow {
                    (parentGlassSettle?.isFrozen == true) ||
                        (listState.firstVisibleItemIndex == 0 && listState.isScrollInProgress)
                }.collect { headerGlassSettle.heroFrozen = it }
            }
            Box(Modifier.fillMaxSize().suppressEdgeBackRipple()) {
            AlbumGround(ground = resolvedTheme.solid, listState = listState, arrival = groundArrival)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().heroRipple(pageKey = "playlist:$playlistId").heroPageOut(),
                contentPadding = PaddingValues(bottom = LocalPlayerPillHeight.current + 12.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
                flingBehavior = com.ikko.aura.ui.components.rememberGlideFling(),
            ) {
                val rowsBuilt = rowsBuiltState.value
                item(key = "header", contentType = "header") {
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.ikko.aura.ui.components.backdrop.LocalGlassSettle provides headerGlassSettle,
                    ) {
                    val u = com.ikko.aura.ui.components.designUnit()
                    // As an album's page: the cover on the left, the name / kind / count beside it, then one row of actions.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = u * 40f,
                                end = u * 40f,
                                top = statusTop + HEADER_TOP_BELOW_STATUS,
                                bottom = u * 24f,
                            ),
                    ) {
                        val heroKey = "playlist:$playlistId"
                        val heroNameStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily, fontWeight = FontWeight.ExtraBold,
                            fontSize = com.ikko.aura.ui.components.designSp(66f), lineHeight = com.ikko.aura.ui.components.designSp(76f),
                            letterSpacing = com.ikko.aura.ui.components.designSp(66f * -0.02f),
                        )
                        val heroKindStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily, fontWeight = FontWeight.Bold,
                            fontSize = com.ikko.aura.ui.components.designSp(40f), lineHeight = com.ikko.aura.ui.components.designSp(48f),
                        )
                        val kindText = if (isFavorites) "Tes favoris" else "Playlist"
                        val kindColor = com.ikko.aura.ui.theme.vibrantSubtitle(androidx.compose.ui.graphics.lerp(rememberPlayerAccent(), Color.White, 0.55f))
                        val nameInk = com.ikko.aura.ui.theme.vibrantTitle(Color.White)
                        val metaInk = com.ikko.aura.ui.theme.vibrantMeta(Color.White.copy(alpha = 0.78f))
                        Row(
                            modifier = Modifier.heroRise(0),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val coverModifier = Modifier
                                .heroTarget(heroKey, radiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.toPx() })
                                .size(u * 240f)
                            val shownArt = currentCustomBmp ?: cardArt
                            if (shownArt != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = remember(shownArt) { shownArt.asImageBitmap() },
                                    contentDescription = current.name,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = coverModifier.clip(AuraShapes.AlbumCover),
                                )
                            } else if (firstTrack != null) {
                                AlbumArt(
                                    uri = firstTrack.artworkUri,
                                    contentDescription = current.name,
                                    shape = AuraShapes.AlbumCover,
                                    modifier = coverModifier,
                                    targetSizeDp = u * 240f,
                                    cacheKey = firstTrack.albumId.toString(),
                                )
                            } else {
                                Box(coverModifier.clip(AuraShapes.AlbumCover).background(Color.White.copy(alpha = 0.10f)))
                            }
                            Spacer(Modifier.width(u * 40f))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(u * 6f)) {
                                // heroTarget reads c.size.width directly in layout; no mutableIntStateOf needed (avoids Frame-2 header recomposition).
                                Text(
                                    text = current.name.trim(),
                                    style = heroNameStyle.copy(color = nameInk),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .offset(x = (-1.5).dp)
                                        .heroTarget(
                                            heroKey,
                                        text = com.ikko.aura.ui.components.HeroText(current.name.trim(), androidx.compose.ui.geometry.Rect.Zero, heroNameStyle, nameInk, maxLines = 2),
                                    ),
                                )
                                Text(
                                    text = kindText,
                                    style = heroKindStyle.copy(color = kindColor),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.heroTarget(
                                        heroKey,
                                        isSub = true,
                                        text = com.ikko.aura.ui.components.HeroText(kindText, androidx.compose.ui.geometry.Rect.Zero, heroKindStyle, kindColor),
                                    ),
                                )
                                Text(
                                    text = meta,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = com.ikko.aura.ui.components.designSp(32f),
                                    lineHeight = com.ikko.aura.ui.components.designSp(40f),
                                    color = metaInk,
                                    maxLines = 1,
                                )
                            }
                        }
                        // A recommended playlist says when it was made, and can be made again now: the listener's
                        // answers and the profile are kept.
                        reco?.let { page ->
                            val updated = remember(page.updatedAtMs) {
                                if (page.updatedAtMs > 0) {
                                    "Mis à jour le " + java.time.Instant.ofEpochMilli(page.updatedAtMs)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .format(UPDATED_DATE_FORMAT)
                                } else "Pas encore mis à jour"
                            }
                            Row(
                                modifier = Modifier
                                    .padding(top = u * 24f)
                                    .heroRise(0),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(u * 20f),
                            ) {
                                Text(
                                    text = updated + when (page.status) { "unavailable" -> " · sources indisponibles, liste conservée"; else -> if (page.status.startsWith("kept")) " · pas assez de nouveautés, liste conservée" else "" },
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = com.ikko.aura.ui.components.designSp(30f),
                                    lineHeight = com.ikko.aura.ui.components.designSp(36f),
                                    color = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.weight(1f, fill = false),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (recoRefreshing) "Mise à jour…" else "Actualiser",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = com.ikko.aura.ui.components.designSp(30f),
                                    lineHeight = com.ikko.aura.ui.components.designSp(36f),
                                    color = Color.White,
                                    modifier = Modifier
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .clickable(enabled = !recoRefreshing) { playlistDetailViewModel.refresh() }
                                        .padding(horizontal = u * 6f, vertical = u * 6f),
                                )
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = renaming,
                            enter = androidx.compose.animation.expandVertically(
                                androidx.compose.animation.core.spring(dampingRatio = 0.88f, stiffness = 480f),
                            ) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)),
                            exit = androidx.compose.animation.shrinkVertically(
                                androidx.compose.animation.core.tween(180, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                            ) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
                        ) {
                            RenameField(
                                initialName = current.name,
                                onConfirm = { name -> playlistDetailViewModel.rename(name); renaming = false },
                                onCancel = { renaming = false },
                            )
                        }
                        Spacer(Modifier.height(u * 40f))
                        val hasTracks = current.tracks.isNotEmpty()
                        val isPlaylistFavorite by playlistDetailViewModel.isFavorite.collectAsStateWithLifecycle()
                        // Favoris is kept (no renaming or deleting it, so no menu), and a playlist with no song has nothing to play.
                        if (hasTracks || !isFavorites) com.ikko.aura.ui.components.ActionBar(
                            online = false,
                            onSource = {},
                            source = false,
                            playback = hasTracks,
                            favorite = if (isFavorites) null else isPlaylistFavorite,
                            onFavorite = playlistDetailViewModel::toggleFavorite,
                            onShuffle = { playerViewModel.playShuffled(current.tracks, context = autoKey) },
                            onPlay = { playerViewModel.playQueue(current.tracks, 0, context = autoKey) },
                            modifier = Modifier.heroRise(1),
                            add = if (isFavorites) null else ({
                                Box(Modifier.glassMenuAnchor(menuState)) {
                                    com.ikko.aura.ui.components.MoreButton(onClick = { menuState.open() })
                                    // The design's playlist menu (600 px wide, the page's colour at 24 %).
                                    DesignMenu(state = menuState, width = 240.dp, shade = 0.24f) {
                                        DesignMenuRow(
                                            label = if (isPlaylistFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                                            onClick = {
                                                menuState.close()
                                                playlistDetailViewModel.toggleFavorite()
                                            },
                                            icon = if (isPlaylistFavorite) CupertinoIcons.StarFilled else CupertinoIcons.Star,
                                        )
                                        DesignMenuDivider()
                                        val isPersonal = autoKey == null
                                        if (isPersonal) {
                                            DesignMenuRow(
                                                label = "Changer la photo",
                                                onClick = {
                                                    menuState.close()
                                                    photoPicker.launch(arrayOf("image/*"))
                                                },
                                                icon = CupertinoIcons.Album,
                                            )
                                            if (customArtwork != null) {
                                                DesignMenuRow(
                                                    label = "Supprimer la photo",
                                                    onClick = {
                                                        menuState.close()
                                                        playlistDetailViewModel.setCustomArtwork(null)
                                                    },
                                                    icon = CupertinoIcons.Delete,
                                                )
                                            }
                                            DesignMenuDivider()
                                        }
                                        DesignMenuRow("Renommer", { menuState.close(); renaming = true }, icon = CupertinoIcons.Pencil)
                                        DesignMenuDivider()
                                        DesignMenuRow(
                                            "Supprimer la playlist",
                                            {
                                                menuState.close()
                                                playlistDetailViewModel.delete()
                                                navController.popBackStack()
                                            },
                                            icon = CupertinoIcons.Delete,
                                            danger = true,
                                        )
                                    }
                                }
                            }),
                        )
                    }
                    }
                }
                if (current.tracks.isEmpty() && current.unavailable.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
                        Text(
                            text = if (isFavorites) "Touche le cœur dans le lecteur pour ajouter un titre ici"
                            else "Ajoute des titres à cette playlist depuis un album ou la bibliothèque",
                            style = MaterialTheme.typography.bodyLarge,
                            color = AuraColors.TextSecondary,
                            modifier = Modifier
                                .heroRise(2)
                                .padding(horizontal = com.ikko.aura.ui.components.designUnit() * 40f, vertical = 24.dp),
                        )
                    }
                }
                itemsIndexed(
                    if (rowsBuilt < current.tracks.size) current.tracks.subList(0, rowsBuilt) else current.tracks,
                    key = { _, track -> track.id },
                    contentType = { _, _ -> "track" },
                ) { index, track ->
                    Box(Modifier.heroRise(index, rows = true)) {
                    val isCurrent by remember(track.id) { androidx.compose.runtime.derivedStateOf { nowPlayingProvider().first == track.id } }
                    val isPlaying by remember(track.id) {
                        androidx.compose.runtime.derivedStateOf {
                            val np = nowPlayingProvider()
                            np.first == track.id && np.second
                        }
                    }
                    AlbumTrackRow(
                        number = index + 1,
                        track = track,
                        albumArtist = "",
                        isCurrent = isCurrent,
                        // Only the current row shows it: the others keep false, so play/pause does not recompose every row.
                        isPlaying = isPlaying,
                        accent = accent,
                        onClick = { playerViewModel.playQueue(current.tracks, index, context = autoKey) },
                        onLongClick = { menu.show(track) },
                        onQueueNext = { playerViewModel.playNext(listOf(track)) },
                        leading = {
                            val artSize = com.ikko.aura.ui.components.designUnit() * 130f
                            Box(Modifier.size(artSize).clip(com.ikko.aura.ui.theme.AuraShapes.AlbumCover)) {
                                AlbumArt(
                                    uri = track.artworkUri,
                                    contentDescription = null,
                                    shape = com.ikko.aura.ui.theme.AuraShapes.AlbumCover,
                                    modifier = Modifier.fillMaxSize(),
                                    targetSizeDp = artSize,
                                    cacheKey = track.albumId.toString(),
                                )
                                if (isCurrent) {
                                    com.ikko.aura.ui.components.PlayingCoverVeil(
                                        color = accent.value,
                                        isPlaying = isPlaying,
                                        width = 28.dp,
                                        height = 22.dp,
                                        barWidth = 3.0.dp,
                                    )
                                }
                            }
                        },
                        extraLine = reco?.reasons?.get(track.id),
                        trailing = {
                            if (reco != null) {
                                RecoRowMenu(
                                    track = track,
                                    onDislike = { playlistDetailViewModel.dislike(track) },
                                    onKnown = { playlistDetailViewModel.markKnown(track) },
                                    onHide = { playlistDetailViewModel.hide(track) },
                                    onBlock = { playlistDetailViewModel.blockArtist(track.artist) },
                                )
                            } else {
                            IconButton(onClick = { playlistDetailViewModel.removeTrack(track.id) }, modifier = Modifier.size(com.ikko.aura.ui.components.designUnit() * 88f)) {
                                Icon(CupertinoIcons.Delete, contentDescription = "Retirer de la playlist", tint = com.ikko.aura.ui.theme.vibrantSubtitle(Color.White.copy(alpha = 0.78f)), modifier = Modifier.size(com.ikko.aura.ui.components.designUnit() * 36f))
                            }
                            }
                        },
                    )
                    }
                }
                items(current.unavailable, key = { "gone-${it.id}" }, contentType = { "unavailable" }) { entry ->
                    Box(Modifier.heroRise(9)) {
                        UnavailableTrackRow(entry, onRemove = { playlistDetailViewModel.removeTrack(entry.id) })
                    }
                }
            }
            }
        }
    }
    }
}

@Composable
private fun RenameField(initialName: String, onConfirm: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember(initialName) { mutableStateOf(initialName) }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val haptics = com.ikko.aura.ui.components.rememberHaptics()
    val canConfirm = text.trim().isNotEmpty()
    val fieldShape = RoundedCornerShape(16.dp)
    val glassFill = Color.White.copy(alpha = 0.12f)
    val glassBorder = Color.White.copy(alpha = 0.18f)

    androidx.compose.runtime.LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .clip(fieldShape)
                .background(glassFill)
                .border(1.dp, glassBorder, fieldShape)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) {
                    Text(
                        text = "Nom de la playlist",
                        style = androidx.compose.ui.text.TextStyle(
                            fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                        ),
                        color = Color.White.copy(alpha = 0.46f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = com.ikko.aura.ui.theme.AuraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Color.White,
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onDone = {
                            if (canConfirm) {
                                haptics.perform(com.ikko.aura.ui.components.Haptic.Confirm)
                                onConfirm(text.trim())
                            }
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
            if (text.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = { text = "" },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        CupertinoIcons.Close,
                        contentDescription = "Effacer",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }

        // Confirm circular glass button
        Box(
            modifier = Modifier
                .size(46.dp)
                .pressScale(pressedScale = 0.90f, highlightAlpha = 0.14f, highlightRadius = 23.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (canConfirm) Color.White.copy(alpha = 0.92f) else glassFill)
                .border(1.dp, if (canConfirm) Color.White.copy(alpha = 0.30f) else glassBorder, androidx.compose.foundation.shape.CircleShape)
                .clickable(
                    enabled = canConfirm,
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        haptics.perform(com.ikko.aura.ui.components.Haptic.Confirm)
                        onConfirm(text.trim())
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CupertinoIcons.Check,
                contentDescription = "Valider",
                tint = if (canConfirm) Color(0xFF141418) else Color.White.copy(alpha = 0.36f),
                modifier = Modifier.size(19.dp),
            )
        }

        // Cancel circular glass button
        Box(
            modifier = Modifier
                .size(46.dp)
                .pressScale(pressedScale = 0.90f, highlightAlpha = 0.14f, highlightRadius = 23.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(glassFill)
                .border(1.dp, glassBorder, androidx.compose.foundation.shape.CircleShape)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        haptics.perform(com.ikko.aura.ui.components.Haptic.Tap)
                        onCancel()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                CupertinoIcons.Close,
                contentDescription = "Annuler",
                tint = Color.White.copy(alpha = 0.90f),
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** A title whose file is not there right now: kept in the playlist, greyed, and it comes back with the file. */
@Composable
private fun UnavailableTrackRow(entry: UnavailableEntry, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_PADDING, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(62.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleLarge,
                color = AuraColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Indisponible · ${entry.artist}",
                style = MaterialTheme.typography.bodyLarge,
                color = AuraColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(CupertinoIcons.Delete, contentDescription = "Retirer de la playlist", tint = AuraColors.TextTertiary)
        }
    }
}

/**
 * The listener's answers about a recommended song, in the app's own menu: "Je n'aime pas" (this song is not proposed
 * again; its artist is nudged down in this playlist only), "Déjà connu" (not a rejection), "Masquer" and blocking the
 * artist (every playlist, collaborations included).
 */
@Composable
private fun RecoRowMenu(
    track: Track,
    onDislike: () -> Unit,
    onKnown: () -> Unit,
    onHide: () -> Unit,
    onBlock: () -> Unit,
) {
    val state = rememberGlassMenuState()
    androidx.compose.foundation.layout.Box(Modifier.glassMenuAnchor(state)) {
        IconButton(onClick = { state.open() }, modifier = Modifier.size(com.ikko.aura.ui.components.designUnit() * 88f)) {
            Icon(
                CupertinoIcons.MoreVertical, contentDescription = "Plus d'options",
                tint = com.ikko.aura.ui.theme.vibrantSubtitle(Color.White.copy(alpha = 0.78f)), modifier = Modifier.size(com.ikko.aura.ui.components.designUnit() * 40f),
            )
        }
        DesignMenu(state = state, width = 260.dp, shade = 0.24f) {
            DesignMenuRow("Je n'aime pas", { state.close(); onDislike() }, icon = CupertinoIcons.Close)
            DesignMenuRow("Déjà connu", { state.close(); onKnown() }, icon = CupertinoIcons.Check)
            DesignMenuRow("Masquer ce titre", { state.close(); onHide() }, icon = CupertinoIcons.Delete)
            DesignMenuDivider()
            DesignMenuRow("Bloquer ${track.artist.take(24)}", { state.close(); onBlock() }, icon = CupertinoIcons.Person, danger = true)
        }
    }
}

/** Async mix cover decode state keyed by resource id so cold cache misses wait cleanly without flashing a fallback cover/theme. */
@androidx.compose.runtime.Immutable
private data class MixCoverLoad(
    val resId: Int?,
    val bitmap: android.graphics.Bitmap?,
    val settled: Boolean,
)

/** "d MMMM" in French, for the line saying when a recommended playlist was made; built once, not per recomposition. */
private val UPDATED_DATE_FORMAT: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.FRENCH)
