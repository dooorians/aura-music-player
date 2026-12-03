package com.ikko.aura.ui.screens.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.BuildConfig
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.source.remote.RemoteKind
import com.ikko.aura.source.remote.SourceConfigEntity
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA
import com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS
import com.ikko.aura.ui.components.LocalEctoPalette
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.ProfileAvatar
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.LastFmViewModel
import com.ikko.aura.viewmodel.ListenBrainzViewModel
import com.ikko.aura.viewmodel.RecoSettingsViewModel
import com.ikko.aura.viewmodel.SettingsViewModel
import com.ikko.aura.viewmodel.SourcesViewModel

/** Cleanly organized Settings subpages (each opens with the unified Hero settings trip). */
private enum class SettingsPage(val title: String) {
    APPEARANCE("Apparence"),
    LIBRARY("Bibliothèque"),
    PLAYBACK("Lecture"),
    SOURCES("Sources"),
    SCROBBLING("Scrobbling"),
    RECOMMENDATIONS("Recommandations"),
    WISP_DECK("Wisp Deck"),
    PROFILE("Profil"),
    ABOUT("À propos"),
}

@Composable
fun SettingsScreen(
    navController: NavHostController,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    SettingsHub(settingsViewModel, navController, onBack = { navController.popBackStack() })
}

@Composable
fun SettingsPageScreen(
    navController: NavHostController,
    pageName: String?,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val page = SettingsPage.entries.firstOrNull { it.name == pageName }
    if (page == null) {
        LaunchedEffect(Unit) { navController.popBackStack() }
        return
    }
    SettingsPageContent(page, settingsViewModel, navController, onBack = { navController.popBackStack() })
}

// ---------------------------------------------------------------------------------------------------------------------

private const val TITLE_LINE_U = 96f
private const val SUBTITLE_SIZE_U = 36f
private const val SUBTITLE_LINE_U = 44f
private const val SUBTITLE_GAP_U = 4f

@Composable
internal fun SettingsHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable RowScope.(blockHeightU: Float) -> Unit)? = null,
    onBack: () -> Unit,
) {
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val titleStyle = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = designSp(84f),
        lineHeight = designSp(TITLE_LINE_U),
        letterSpacing = designSp(84f * -0.03f),
    )
    val ink = rememberListInk()
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = u * 112f, start = u * 40f, end = u * 40f, bottom = u * 24f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f, fill = trailing != null)) {
                Text(
                    text = title,
                    color = ink.title,
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .heroRipple(pageKey = pageKey)
                        .settingsPageTitle(title, titleStyle, ink.title),
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        color = ink.secondary,
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = designSp(SUBTITLE_SIZE_U),
                        lineHeight = designSp(SUBTITLE_LINE_U),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(top = u * SUBTITLE_GAP_U)
                            .heroRipple(pageKey = pageKey)
                            .heroRise(0, rows = true),
                    )
                }
            }
            trailing?.invoke(this, TITLE_LINE_U + if (subtitle != null) SUBTITLE_GAP_U + SUBTITLE_LINE_U else 0f)
        }
        if (trailing != null) {
            Box(
                Modifier
                    .padding(start = u * 40f, end = u * 40f, top = u * 6f, bottom = u * 8f)
                    .fillMaxWidth()
                    .height(u * 1.5f)
                    .background(Color.White.copy(alpha = 0.16f)),
            )
        }
    }
}

@Composable
private fun SettingsHub(
    settingsViewModel: SettingsViewModel,
    navController: NavHostController,
    onBack: () -> Unit,
) {
    val uiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val amoled by settingsViewModel.amoledBackgroundEnabled.collectAsStateWithLifecycle()
    val glass by settingsViewModel.miniPlayerGlass.collectAsStateWithLifecycle()
    val firstName by settingsViewModel.profileFirstName.collectAsStateWithLifecycle()
    val profileUri by settingsViewModel.profileImageUri.collectAsStateWithLifecycle()
    val reco: RecoSettingsViewModel = hiltViewModel()
    val recoOn by reco.consent.collectAsStateWithLifecycle()
    val deckVm: WispDeckSettingsViewModel = hiltViewModel()
    val deckOn by deckVm.deck.enabled.collectAsStateWithLifecycle()
    val lastFmUser by hiltViewModel<LastFmViewModel>().lastFm.user.collectAsStateWithLifecycle()
    val lbUser by hiltViewModel<ListenBrainzViewModel>().listenBrainz.user.collectAsStateWithLifecycle()

    val palette = LocalEctoPalette.current
    val u = designUnit()
    val hero = LocalHero.current
    val ink = rememberListInk()

    fun openPage(page: SettingsPage) = navController.navigate(AuraDestination.SettingsPagePattern.route(page.name))
    fun routeOf(page: SettingsPage) = AuraDestination.SettingsPagePattern.route(page.name)

    val scrobbleSummary = buildList {
        if (lastFmUser != null) add("Last.fm")
        if (lbUser != null) add("ListenBrainz")
    }.joinToString(" · ").ifEmpty { "Non connecté" }

    SettingsPageScaffold(title = "Réglages", onBack = onBack) {
        // Profile hero card at the top of Settings
        SettingsGroup {
            val profileRoute = routeOf(SettingsPage.PROFILE)
            val tripKey = tripKeyOf(profileRoute)
            val anchor = remember { HeroAnchor() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heroAnchor(tripKey, anchor)
                    .pressScale(
                        pressedScale = 0.975f,
                        highlightAlpha = LIST_ROW_PRESS_ALPHA,
                        highlightRadius = LIST_ROW_PRESS_RADIUS,
                        highlightOutset = (-4).dp,
                        highlightInsetY = 2.dp,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (hero.begin(
                                key = tripKey,
                                uri = null,
                                cacheKey = null,
                                cover = anchor,
                                radiusPx = 0f,
                                title = null,
                                sub = null,
                                drawCover = false,
                            )
                        ) openPage(SettingsPage.PROFILE)
                    }
                    .padding(horizontal = u * 30f, vertical = u * 26f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(u * 26f),
            ) {
                ProfileAvatar(imageUri = profileUri, modifier = Modifier.size(u * 108f), contentDescription = "Profil")
                Column(Modifier.weight(1f)) {
                    Text(
                        text = firstName.ifBlank { "Ton profil" },
                        color = ink.title,
                        style = TextStyle(
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = designSp(42f),
                            lineHeight = designSp(50f),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Prénom et photo",
                        color = ink.secondary,
                        style = TextStyle(
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = designSp(30f),
                            lineHeight = designSp(38f),
                        ),
                        maxLines = 1,
                    )
                }
                ChevronTrailing()
            }
        }

        // Affichage
        SettingsGroup(title = "Affichage") {
            SettingsRow(
                title = SettingsPage.APPEARANCE.title,
                summary = buildString {
                    append(if (glass) "Mini-lecteur en verre" else "Mini-lecteur en barre")
                    if (amoled) append(" · AMOLED")
                },
                icon = CupertinoIcons.Album,
                iconTint = palette.cols[1],
                tripRoute = routeOf(SettingsPage.APPEARANCE),
                onClick = { openPage(SettingsPage.APPEARANCE) },
                trailing = { ChevronTrailing() },
            )
            SettingsDivider()
            SettingsRow(
                title = SettingsPage.LIBRARY.title,
                summary = "${uiState.albumLayoutMode.label} · ${uiState.trackLayoutMode.label.lowercase()}",
                icon = CupertinoIcons.Library,
                iconTint = palette.cols[3],
                tripRoute = routeOf(SettingsPage.LIBRARY),
                onClick = { openPage(SettingsPage.LIBRARY) },
                trailing = { ChevronTrailing() },
            )
        }

        // Audio & Sources
        SettingsGroup(title = "Audio & Sources") {
            SettingsRow(
                title = SettingsPage.PLAYBACK.title,
                summary = if (uiState.automixEnabled) "Automix activé" else "Égaliseur, fondu et paroles",
                icon = CupertinoIcons.Headphones,
                iconTint = palette.cols[5],
                tripRoute = routeOf(SettingsPage.PLAYBACK),
                onClick = { openPage(SettingsPage.PLAYBACK) },
                trailing = { ChevronTrailing() },
            )
            SettingsDivider()
            SettingsRow(
                title = SettingsPage.SOURCES.title,
                summary = if (uiState.ytmEnabled) "YouTube Music · serveurs & stockage" else "Serveurs & stockage",
                icon = CupertinoIcons.PlaylistMusic,
                iconTint = palette.cols[0],
                tripRoute = routeOf(SettingsPage.SOURCES),
                onClick = { openPage(SettingsPage.SOURCES) },
                trailing = { ChevronTrailing() },
            )
            SettingsDivider()
            SettingsRow(
                title = SettingsPage.SCROBBLING.title,
                summary = scrobbleSummary,
                icon = CupertinoIcons.Radio,
                iconTint = palette.cols[1],
                tripRoute = routeOf(SettingsPage.SCROBBLING),
                onClick = { openPage(SettingsPage.SCROBBLING) },
                trailing = { ChevronTrailing() },
            )
        }

        // Intelligence
        SettingsGroup(title = "Intelligence") {
            SettingsRow(
                title = SettingsPage.RECOMMENDATIONS.title,
                summary = if (recoOn) "Activées" else "Bibliothèque uniquement",
                icon = CupertinoIcons.AutoAwesome,
                iconTint = palette.cols[3],
                tripRoute = routeOf(SettingsPage.RECOMMENDATIONS),
                onClick = { openPage(SettingsPage.RECOMMENDATIONS) },
                trailing = { ChevronTrailing() },
            )
            SettingsDivider()
            SettingsRow(
                title = SettingsPage.WISP_DECK.title,
                summary = if (deckOn) "Activé" else "Désactivé",
                icon = CupertinoIcons.AutoAwesome,
                iconTint = palette.cols[5],
                tripRoute = routeOf(SettingsPage.WISP_DECK),
                onClick = { openPage(SettingsPage.WISP_DECK) },
                trailing = { ChevronTrailing() },
            )
        }

        // À propos
        SettingsGroup {
            SettingsRow(
                title = SettingsPage.ABOUT.title,
                icon = CupertinoIcons.Gear,
                iconTint = palette.cols[0],
                tripRoute = routeOf(SettingsPage.ABOUT),
                onClick = { openPage(SettingsPage.ABOUT) },
                trailing = { ChevronTrailing(value = BuildConfig.VERSION_NAME) },
            )
        }
    }
}

@Composable
private fun SettingsPageContent(
    page: SettingsPage,
    vm: SettingsViewModel,
    navController: NavHostController,
    onBack: () -> Unit,
) {
    SettingsPageScaffold(title = page.title, onBack = onBack) {
        when (page) {
            SettingsPage.APPEARANCE -> AppearancePage(vm)
            SettingsPage.LIBRARY -> LibraryPage(vm)
            SettingsPage.PLAYBACK -> PlaybackPage(vm, navController)
            SettingsPage.SOURCES -> SourcesPage(vm, navController)
            SettingsPage.SCROBBLING -> ScrobblingPage()
            SettingsPage.RECOMMENDATIONS -> RecommendationsPage(navController)
            SettingsPage.WISP_DECK -> WispDeckPage()
            SettingsPage.PROFILE -> ProfilePage(vm)
            SettingsPage.ABOUT -> AboutPage()
        }
    }
}

// --- Subpages (concise, visual, consistent) ---

@Composable
private fun AppearancePage(vm: SettingsViewModel) {
    val amoled by vm.amoledBackgroundEnabled.collectAsStateWithLifecycle()
    val glass by vm.miniPlayerGlass.collectAsStateWithLifecycle()
    val button by vm.pageSwitchButton.collectAsStateWithLifecycle()

    SettingsGroup(title = "Mini-lecteur") {
        MiniPlayerChooser(glass, vm::setMiniPlayerGlass)
    }
    SettingsGroup(title = "Navigation Accueil / Bibliothèque") {
        PageSwitchChooser(button, vm::setPageSwitchButton)
    }
    SettingsGroup(title = "Fond") {
        SettingsSwitchRow(
            title = "Fond noir AMOLED",
            summary = "Noir pur sans couleurs",
            checked = amoled,
            onCheckedChange = vm::setAmoledBackgroundEnabled,
        )
    }
    SettingsGroup(
        title = "Icône de l'application",
        footer = "Le changement peut prendre quelques secondes selon le lanceur.",
    ) {
        IconChooser()
    }
}

@Composable
private fun LibraryPage(vm: SettingsViewModel) {
    val ui by vm.uiState.collectAsStateWithLifecycle()
    SettingsGroup(title = "Albums") { AlbumLayoutChooser(ui.albumLayoutMode, vm::setAlbumLayoutMode) }
    SettingsGroup(title = "Titres") { TrackLayoutChooser(ui.trackLayoutMode, vm::setTrackLayoutMode) }
    SettingsGroup(title = "Artistes") { ArtistLayoutChooser(ui.artistLayoutMode, vm::setArtistLayoutMode) }
    SettingsGroup(title = "Playlists") { AlbumLayoutChooser(ui.playlistLayoutMode, vm::setPlaylistLayoutMode) }
    SettingsGroup(title = "Fichiers locaux") {
        SettingsRow(
            title = "Rescanner la bibliothèque",
            summary = if (ui.isScanning) "Scan en cours…" else "Détecter les nouveaux fichiers",
            icon = CupertinoIcons.Refresh,
            onClick = { if (!ui.isScanning) vm.rescanLibrary() },
            trailing = if (ui.isScanning) {
                { CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) }
            } else null,
        )
    }
}

@Composable
private fun PlaybackPage(vm: SettingsViewModel, navController: NavHostController) {
    val ui by vm.uiState.collectAsStateWithLifecycle()
    var showSleepPicker by remember { mutableStateOf(false) }

    if (showSleepPicker) {
        SleepTimerDialog(
            onPickMinutes = { vm.startSleepTimer(it); showSleepPicker = false },
            onDismiss = { showSleepPicker = false },
        )
    }

    SettingsGroup(title = "Transitions") {
        AutomixDiagram(ui.automixEnabled)
        SettingsDivider()
        SettingsSwitchRow(
            title = "Automix",
            summary = "Enchaîne les titres en rythme",
            checked = ui.automixEnabled,
            onCheckedChange = vm::setAutomixEnabled,
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = "Ignorer les silences",
            summary = "Saute les blancs en début et fin de piste",
            checked = ui.trimSilenceEnabled,
            onCheckedChange = vm::setTrimSilenceEnabled,
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = "Fondu au changement",
            summary = "Transition douce lors d'un saut de titre",
            checked = ui.smoothSkipEnabled,
            onCheckedChange = vm::setSmoothSkipEnabled,
        )
        if (ui.smoothSkipEnabled) {
            SettingsDivider()
            SmoothSkipDuration(ui.smoothSkipSeconds, vm::setSmoothSkipSeconds)
        }
    }

    SettingsGroup(title = "Son & Outils") {
        SettingsRow(
            title = "Égaliseur",
            summary = "10 bandes, AutoEq et R128",
            icon = CupertinoIcons.Sort,
            tripRoute = AuraDestination.Equalizer.route,
            onClick = { navController.navigate(AuraDestination.Equalizer.route) },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = "Minuteur de veille",
            summary = ui.sleepMinutesLeft?.let { "Pause dans $it min" } ?: "Arrêter la lecture après un délai",
            icon = CupertinoIcons.ClockFilled,
            onClick = { if (ui.sleepMinutesLeft != null) vm.cancelSleepTimer() else showSleepPicker = true },
            trailing = {
                if (ui.sleepMinutesLeft != null) {
                    Text(
                        text = "Annuler",
                        color = lerp(settingsAccent(), Color.White, 0.3f),
                        style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(32f)),
                    )
                } else {
                    ChevronTrailing()
                }
            },
        )
        SettingsDivider()
        SettingsSwitchRow(
            title = "Paroles en ligne",
            summary = "Synchronisées si aucun fichier .lrc local",
            checked = ui.onlineLyricsEnabled,
            onCheckedChange = vm::setOnlineLyricsEnabled,
        )
    }
}

@Composable
private fun ScrobblingPage() {
    val lastFm = hiltViewModel<LastFmViewModel>().lastFm
    val lastFmUser by lastFm.user.collectAsStateWithLifecycle()
    val lastFmPending by lastFm.pending.collectAsStateWithLifecycle()
    val lastFmOn by lastFm.enabled.collectAsStateWithLifecycle()
    var showLastFm by remember { mutableStateOf(false) }

    val listenBrainz = hiltViewModel<ListenBrainzViewModel>().listenBrainz
    val listenBrainzUser by listenBrainz.user.collectAsStateWithLifecycle()
    val listenBrainzPending by listenBrainz.pending.collectAsStateWithLifecycle()
    val listenBrainzOn by listenBrainz.enabled.collectAsStateWithLifecycle()
    var showListenBrainz by remember { mutableStateOf(false) }

    SettingsGroup(title = "Last.fm") {
        if (lastFmUser == null) {
            SettingsRow(
                title = "Connecter Last.fm",
                summary = "Envoyer tes écoutes automatiquement",
                icon = CupertinoIcons.Radio,
                onClick = { showLastFm = true },
                trailing = { ChevronTrailing() },
            )
        } else {
            SettingsRow(
                title = lastFmUser.orEmpty(),
                summary = when {
                    !lastFmOn -> "En pause"
                    lastFmPending > 0 -> "$lastFmPending écoute${if (lastFmPending > 1) "s" else ""} en attente"
                    else -> "Scrobbling actif"
                },
                icon = CupertinoIcons.Radio,
                onClick = { lastFm.setEnabled(!lastFmOn) },
                trailing = { IosSwitch(lastFmOn, lastFm::setEnabled) },
            )
            SettingsDivider()
            SettingsRow(
                title = "Déconnecter Last.fm",
                icon = CupertinoIcons.Delete,
                danger = true,
                onClick = { lastFm.logout() },
            )
        }
    }

    SettingsGroup(
        title = "ListenBrainz",
        footer = "Chaque écoute dépassant la moitié du titre (ou 4 min) est synchronisée automatiquement.",
    ) {
        if (listenBrainzUser == null) {
            SettingsRow(
                title = "Connecter ListenBrainz",
                summary = "Ouvert et gratuit, par jeton personnel",
                icon = CupertinoIcons.Radio,
                onClick = { showListenBrainz = true },
                trailing = { ChevronTrailing() },
            )
        } else {
            SettingsRow(
                title = listenBrainzUser.orEmpty(),
                summary = when {
                    !listenBrainzOn -> "En pause"
                    listenBrainzPending > 0 -> "$listenBrainzPending écoute${if (listenBrainzPending > 1) "s" else ""} en attente"
                    else -> "Scrobbling actif"
                },
                icon = CupertinoIcons.Radio,
                onClick = { listenBrainz.setEnabled(!listenBrainzOn) },
                trailing = { IosSwitch(listenBrainzOn, listenBrainz::setEnabled) },
            )
            SettingsDivider()
            SettingsRow(
                title = "Déconnecter ListenBrainz",
                icon = CupertinoIcons.Delete,
                danger = true,
                onClick = { listenBrainz.logout() },
            )
        }
    }

    if (showLastFm) LastFmDialog(lastFm) { showLastFm = false }
    if (showListenBrainz) ListenBrainzDialog(listenBrainz) { showListenBrainz = false }
}

@Composable
private fun SourcesPage(vm: SettingsViewModel, navController: NavHostController) {
    val ui by vm.uiState.collectAsStateWithLifecycle()
    val songs by vm.downloadedSongs.collectAsStateWithLifecycle()
    val bytes by vm.downloadedBytes.collectAsStateWithLifecycle()
    val cacheBytes by vm.streamCacheBytes.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshStreamCacheSize() }
    var confirmDownloads by remember { mutableStateOf(false) }
    var confirmCache by remember { mutableStateOf(false) }

    val sourcesViewModel: SourcesViewModel = hiltViewModel()
    val configs by sourcesViewModel.configs.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SourceConfigEntity?>(null) }
    var adding by remember { mutableStateOf(false) }

    SettingsGroup(title = "Streaming") {
        SettingsSwitchRow(
            title = "YouTube Music",
            summary = "Audio en flux, sans compte",
            checked = ui.ytmEnabled,
            onCheckedChange = vm::setYtmEnabled,
        )
    }

    SettingsGroup(title = "Serveurs personnels") {
        configs.forEach { config ->
            SettingsRow(
                title = config.name,
                summary = "${RemoteKind.valueOf(config.kind).label} · ${config.baseUrl.removePrefix("http://").removePrefix("https://")}",
                onClick = { editing = config },
                trailing = { IosSwitch(config.enabled) { sourcesViewModel.setEnabled(config.id, it) } },
            )
            SettingsDivider()
        }
        SettingsRow(
            title = "Priorité des sources",
            summary = "Ordre d'affichage dans la recherche",
            icon = CupertinoIcons.Sort,
            tripRoute = AuraDestination.SourceOrder.route,
            onClick = { navController.navigate(AuraDestination.SourceOrder.route) },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = "Ajouter un serveur",
            summary = "Navidrome, Subsonic…",
            icon = CupertinoIcons.Add,
            onClick = { adding = true },
            trailing = { ChevronTrailing() },
        )
    }

    SettingsGroup(title = "Stockage") {
        SettingsRow(
            title = "Supprimer les téléchargements",
            summary = if (songs == 0) "Aucun titre téléchargé"
            else "$songs titre${if (songs > 1) "s" else ""} · ${bytes / (1024 * 1024)} Mo",
            danger = true,
            icon = CupertinoIcons.Delete,
            onClick = { if (songs > 0) confirmDownloads = true },
        )
        SettingsDivider()
        SettingsRow(
            title = "Vider le cache des flux",
            summary = "${cacheBytes / (1024 * 1024)} Mo en cache",
            danger = true,
            icon = CupertinoIcons.Delete,
            onClick = { confirmCache = true },
        )
    }

    if (adding) {
        SourceDialog(
            initial = null,
            onDismiss = { adding = false },
            onTest = sourcesViewModel::test,
            onSave = { kind, name, url, user, password -> sourcesViewModel.add(kind, name, url, user, password); adding = false },
            onDelete = null,
        )
    }
    editing?.let { config ->
        SourceDialog(
            initial = config,
            onDismiss = { editing = null },
            onTest = sourcesViewModel::test,
            onSave = { _, name, url, user, password -> sourcesViewModel.update(config.id, name, url, user, password); editing = null },
            onDelete = { sourcesViewModel.remove(config.id); editing = null },
        )
    }
    if (confirmDownloads) {
        SettingsConfirmDialog(
            title = "Supprimer les téléchargements ?",
            message = "Les fichiers hors-ligne seront effacés. Les titres restent accessibles en flux.",
            confirmLabel = "Supprimer",
            danger = true,
            onConfirm = vm::deleteAllDownloads,
            onDismiss = { confirmDownloads = false },
        )
    }
    if (confirmCache) {
        SettingsConfirmDialog(
            title = "Vider le cache des flux ?",
            message = "Les morceaux mis en cache seront rechargés à la prochaine écoute.",
            confirmLabel = "Vider",
            danger = true,
            onConfirm = vm::clearStreamCache,
            onDismiss = { confirmCache = false },
        )
    }
}

@Composable
private fun RecommendationsPage(navController: NavHostController) {
    val vm: RecoSettingsViewModel = hiltViewModel()
    val consent by vm.consent.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    val seeds by vm.seeds.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        vm.exportHistory(uri) { count ->
            android.widget.Toast.makeText(
                context,
                if (count == null) "Échec de l'export" else "$count écoutes exportées",
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }

    SettingsGroup(title = "Personnalisation") {
        SettingsSwitchRow(
            title = "Recommandations en ligne",
            summary = if (consent) "Utilise tes sources actives" else "Bibliothèque locale uniquement",
            checked = consent,
            onCheckedChange = vm::setConsent,
        )
        if (consent) {
            SettingsDivider()
            SettingsRow(
                title = "Actualiser les mixes",
                summary = if (refreshing) "Mise à jour en cours…" else "Recalculer les playlists maintenant",
                icon = CupertinoIcons.Refresh,
                onClick = { if (!refreshing) vm.refresh() },
                trailing = if (refreshing) {
                    { CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp) }
                } else null,
            )
        }
    }

    SettingsGroup(title = "Tes goûts") {
        SettingsRow(
            title = "Choisir mes artistes",
            summary = "Affiner tes recommandations",
            icon = CupertinoIcons.Person,
            tripRoute = AuraDestination.TastePicker.route,
            onClick = { navController.navigate(AuraDestination.TastePicker.route) },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = "Artistes aimés",
            summary = if (seeds.isEmpty()) "Aucun" else "${seeds.size} artiste${if (seeds.size > 1) "s" else ""}",
            tripRoute = AuraDestination.LikedArtists.route,
            onClick = { navController.navigate(AuraDestination.LikedArtists.route) },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = "Artistes bloqués",
            summary = if (blocked.isEmpty()) "Aucun" else "${blocked.size} exclu${if (blocked.size > 1) "s" else ""}",
            tripRoute = AuraDestination.BlockedArtists.route,
            onClick = { navController.navigate(AuraDestination.BlockedArtists.route) },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = "Ton profil musical",
            summary = "Ce que l'app a appris",
            tripRoute = AuraDestination.TasteProfile.route,
            onClick = { navController.navigate(AuraDestination.TasteProfile.route) },
            trailing = { ChevronTrailing() },
        )
    }

    SettingsGroup(title = "Données") {
        SettingsRow(
            title = "Exporter l'historique",
            summary = "Fichier JSON local",
            onClick = { exportLauncher.launch("aura-historique.json") },
            trailing = { ChevronTrailing() },
        )
        SettingsDivider()
        SettingsRow(
            title = "Réinitialiser le profil",
            summary = "Efface écoutes et « je n'aime pas »",
            danger = true,
            icon = CupertinoIcons.Delete,
            onClick = { confirmReset = true },
        )
    }

    if (confirmReset) {
        SettingsConfirmDialog(
            title = "Réinitialiser le profil ?",
            message = "Tes écoutes, « je n'aime pas » et propositions seront effacés. Ta bibliothèque, tes playlists et artistes bloqués restent intacts.",
            confirmLabel = "Réinitialiser",
            danger = true,
            onConfirm = vm::reset,
            onDismiss = { confirmReset = false },
        )
    }
}

@Composable
private fun ProfilePage(vm: SettingsViewModel) {
    val u = designUnit()
    val context = LocalContext.current
    val imageUri by vm.profileImageUri.collectAsStateWithLifecycle()
    val firstName by vm.profileFirstName.collectAsStateWithLifecycle()
    var edited by remember(firstName) { mutableStateOf(firstName) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        vm.setProfileImageUri(uri.toString())
    }

    SettingsGroup(title = "Identité") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScale(
                    pressedScale = 0.975f,
                    highlightAlpha = LIST_ROW_PRESS_ALPHA,
                    highlightRadius = LIST_ROW_PRESS_RADIUS,
                    highlightOutset = (-4).dp,
                    highlightInsetY = 2.dp,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { picker.launch(arrayOf("image/*")) }
                .padding(horizontal = u * 30f, vertical = u * 26f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(u * 26f),
        ) {
            ProfileAvatar(imageUri = imageUri, modifier = Modifier.size(u * 124f), contentDescription = "Photo de profil")
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Photo de profil",
                    color = Color.White,
                    style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(40f), lineHeight = designSp(48f)),
                )
                Text(
                    text = if (imageUri == null) "Ajouter une photo" else "Toucher pour modifier",
                    color = Color.White.copy(alpha = 0.66f),
                    style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Medium, fontSize = designSp(30f), lineHeight = designSp(38f)),
                )
            }
            ChevronTrailing()
        }
        SettingsDivider()
        SettingsGlassTextField(
            value = edited,
            onValueChange = { edited = it; vm.setProfileFirstName(it) },
            label = "Prénom",
            placeholder = "Ton prénom",
            modifier = Modifier.padding(horizontal = u * 30f, vertical = u * 24f),
        )
    }
}

@Composable
private fun AboutPage() {
    SettingsGroup(title = "Wisp") {
        SettingsRow(title = "Version", trailing = { InfoValue(BuildConfig.VERSION_NAME) })
        SettingsDivider()
        SettingsRow(title = "Appareil", trailing = { InfoValue("iKKO MindOne Pro") })
    }
    if (BuildConfig.IS_QA) {
        val u = designUnit()
        Text(
            text = BuildConfig.QA_INFO,
            color = Color.White.copy(alpha = 0.58f),
            textAlign = TextAlign.Center,
            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(28f), lineHeight = designSp(36f)),
            modifier = Modifier.fillMaxWidth().padding(horizontal = u * 40f, vertical = u * 30f),
        )
    }
}

@Composable
private fun InfoValue(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.66f),
        style = TextStyle(
            fontFamily = AuraFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = designSp(32f),
            lineHeight = designSp(40f),
            fontFeatureSettings = TABULAR_NUMBERS,
        ),
    )
}

@Composable
private fun SleepTimerDialog(
    onPickMinutes: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val u = designUnit()
    SettingsGlassDialog(
        title = "Minuteur de veille",
        subtitle = "Met la lecture en pause à la fin du délai.",
        onDismiss = onDismiss,
        actions = {
            SettingsPillButton(label = "Fermer", onClick = onDismiss, modifier = Modifier.weight(1f))
        },
    ) {
        val presets = listOf(15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "1 heure", 90 to "1 h 30")
        Column(verticalArrangement = Arrangement.spacedBy(u * 8f)) {
            presets.forEach { (minutes, label) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScale(
                            pressedScale = 0.975f,
                            highlightAlpha = LIST_ROW_PRESS_ALPHA,
                            highlightRadius = LIST_ROW_PRESS_RADIUS,
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onPickMinutes(minutes) }
                        .padding(horizontal = u * 16f, vertical = u * 20f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = label,
                        color = Color.White,
                        style = TextStyle(
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = designSp(36f),
                            lineHeight = designSp(44f),
                        ),
                    )
                    Icon(CupertinoIcons.ClockFilled, null, tint = Color.White.copy(alpha = 0.48f), modifier = Modifier.size(u * 36f))
                }
            }
        }
    }
}
