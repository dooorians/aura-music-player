package com.ikko.aura.ui.playlist.ai

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ikko.aura.ai.playlist.AiStage
import com.ikko.aura.ai.playlist.IntentOrigin
import com.ikko.aura.ai.playlist.Relaxation
import com.ikko.aura.data.model.Track
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.AlbumTheme
import com.ikko.aura.ui.components.EctoMesh
import com.ikko.aura.ui.components.EctoPalette
import com.ikko.aura.ui.components.TrackListItem
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.viewmodel.PlayerViewModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/*
 * Wisp Deck, the playlist assistant, as the design draws it (1080 px wide, in design units, see designUnit): a sheet that comes up from 104 units under
 * the top, rounded 56 at the top, over the page that draws back (the page is scaled and darkened by MainLayout, see its deck pull). The sheet's ground is the
 * app's own (the mesh of the pages, in the page's colours); its controls are the glass of the other pages' round buttons (black at 55 %).
 *
 * Nothing animates by recomposing: the panel's travel is read in graphicsLayer, and the indicator draws solid shapes only.
 */

private val GlassDark = Color(0x8C08090E)

/** The field's focus, for the main button (empty, it leads to the field); set while the field is on show. */
private var deckFieldFocus: androidx.compose.ui.focus.FocusRequester? = null
private val EaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Fast enough that a flick means "close" wherever the sheet was let go, in px/s. */
private const val FLICK = 800f

/** What the suggestions are: a name, how it is read, and its drawing. Each composes at once. */
private class Suggestion(val title: String, val line: String, val icon: Glyph)

private enum class Glyph(val path: String) {
    Target("M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 1 0 0-17z M12 8.2a3.8 3.8 0 1 0 0 7.6 3.8 3.8 0 1 0 0-7.6z"),
    Moon("M20 14.5A8.5 8.5 0 0 1 9.5 4a8.5 8.5 0 1 0 10.5 10.5z"),
    Bolt("M13 3L5 13.5h6L10 21l8-10.5h-6L13 3z"),
    Sun("M12 8a4 4 0 1 0 0 8 4 4 0 1 0 0-8z M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6L7 7M17 17l1.4 1.4M5.6 18.4L7 17M17 7l1.4-1.4"),
}

private val SUGGESTIONS = listOf(
    Suggestion("Session Focus", "Instrumental, tempo bas", Glyph.Target),
    Suggestion("Night Drive", "Synthwave, 100–120 BPM", Glyph.Moon),
    Suggestion("Workout 135+ BPM", "Énergique, rythme soutenu", Glyph.Bolt),
    Suggestion("Matin doux", "Acoustique, réveil en douceur", Glyph.Sun),
)

/** A drawing of the design's (24 grid, a 2 px stroke), made once per glyph. */
private val GLYPHS = HashMap<Glyph, ImageVector>()

private fun glyphVector(glyph: Glyph): ImageVector = GLYPHS.getOrPut(glyph) {
    ImageVector.Builder(glyph.name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(glyph.path).toNodes(),
        fill = null, stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()
}

/** What the assistant's controls do; one object, made once, so the panel's parameters stay stable. */
internal class DeckActions(
    val onPrompt: (String) -> Unit,
    val onSubmit: () -> Unit,
    val onSuggestion: (String) -> Unit,
    val onCancel: () -> Unit,
    val onPlayFrom: (Int) -> Unit,
    val onSave: () -> Unit,
    val onToggleRecommended: () -> Unit,
    val onClose: () -> Unit,
)

/** What the player records as the queue's origin (see PlayerViewModel.playQueue). */
private const val LISTENING_CONTEXT = "ai-playlist"

/**
 * The sheet, laid over the whole screen by MainLayout. [pull] is how far up it is (0..1, MainLayout's deck pull, which also scales the page behind),
 * [drag] how far it has been dragged down (as a fraction of its height: the page behind follows).
 */
@Composable
fun WispDeckOverlay(
    pull: () -> Float,
    openness: () -> Float,
    drag: MutableFloatState,
    palette: EctoPalette,
    theme: AlbumTheme,
    playerViewModel: PlayerViewModel,
    onClose: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    viewModel: AiPlaylistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val u = designUnit()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val unitPx = with(LocalDensity.current) { u.toPx() }
    val currentOnClose by rememberUpdatedState(onClose)
    val currentOnOpenPlaylist by rememberUpdatedState(onOpenPlaylist)

    // Opened afresh each time: what was asked or composed the last time is not what the listener comes for.
    LaunchedEffect(Unit) { viewModel.reset() }

    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) { clock.animateTo(900f, tween(900, easing = LinearEasing)) }
    fun t(delay: Float, dur: Float, ease: Easing = LinearEasing) = ease.transform(((clock.value - delay) / dur).coerceIn(0f, 1f))
    fun Modifier.rise(index: Int) = graphicsLayer {
        val p = t(180f + index * 45f, 320f, EaseOut)
        alpha = p
        translationY = 16f * unitPx * (1f - p)
    }

    var dragPx by remember { mutableFloatStateOf(0f) }
    var panelHeightPx by remember { mutableFloatStateOf(1f) }

    // The colours of the page it is over: the pale accent for the button and the caret, the accent itself for the tiles.
    val accent = theme.accentSoft
    val onAccent = remember(theme) { lerp(theme.solid, Color.Black, 0.45f) }
    val tiles = remember(theme) {
        val base = theme.accent
        listOf(
            Brush.linearGradient(listOf(lerp(base, Color.White, 0.14f), lerp(base, Color.Black, 0.18f))),
            Brush.linearGradient(listOf(lerp(base, Color.White, 0.30f), lerp(base, Color.Black, 0.06f))),
            Brush.linearGradient(listOf(lerp(base, Color.Black, 0.06f), lerp(base, Color.Black, 0.36f))),
        )
    }

    Box(Modifier.fillMaxSize()) {
        // What lies behind darkens as the sheet comes up (the page drawn back is darkened by MainLayout, this is what is around it); a tap on it closes.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = openness() * 0.5f }
                .background(Color.Black)
                .pointerInput(Unit) { detectTapGestures { focus.clearFocus(); currentOnClose() } },
        )
        Box(Modifier.fillMaxSize().padding(top = u * 104f), contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { panelHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                    .graphicsLayer { translationY = size.height * (1f - pull()) + dragPx }
                    .clip(RoundedCornerShape(topStart = u * 56f, topEnd = u * 56f))
                    .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
                    .semantics { paneTitle = "Wisp Deck" },
            ) {
                // The ground of the app, in the page's colours, for the sheet.
                EctoMesh(palette, Modifier.fillMaxSize(), drifting = false)
                Column(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                        .padding(start = u * 40f, end = u * 40f, top = u * 22f, bottom = u * 40f),
                ) {
                    DeckContent(
                        state = state,
                        accent = accent,
                        onAccent = onAccent,
                        tiles = tiles,
                        handleModifier = Modifier.draggable(
                            state = rememberDraggableState { d ->
                                dragPx = (dragPx + d).coerceAtLeast(0f)
                                drag.floatValue = (dragPx / panelHeightPx).coerceIn(0f, 1f)
                            },
                            orientation = Orientation.Vertical,
                            onDragStopped = { v ->
                                if (v > FLICK || dragPx > panelHeightPx * 0.3f) {
                                    focus.clearFocus()
                                    viewModel.cancel()
                                    currentOnClose()
                                } else {
                                    scope.launch {
                                        animate(dragPx, 0f, animationSpec = spring(1f, Spring.StiffnessMediumLow)) { x, _ ->
                                            dragPx = x
                                            drag.floatValue = (x / panelHeightPx).coerceIn(0f, 1f)
                                        }
                                    }
                                }
                            },
                        ),
                        rise = { index -> Modifier.rise(index) },
                        actions = remember(viewModel, playerViewModel) {
                            DeckActions(
                                onPrompt = viewModel::onPromptChange,
                                onSubmit = { focus.clearFocus(); viewModel.compose() },
                                onSuggestion = { request -> focus.clearFocus(); viewModel.compose(request) },
                                onCancel = viewModel::cancel,
                                onPlayFrom = { index ->
                                    playerViewModel.playQueue(viewModel.state.value.tracks, index, context = LISTENING_CONTEXT)
                                    viewModel.cancel()
                                    currentOnClose()
                                },
                                onSave = {
                                    val saved = viewModel.state.value.savedPlaylistId
                                    if (saved != null) currentOnOpenPlaylist(saved) else viewModel.save()
                                },
                                onToggleRecommended = viewModel::toggleRecommended,
                                onClose = { focus.clearFocus(); viewModel.cancel(); currentOnClose() },
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.DeckContent(
    state: AiPlaylistUiState,
    accent: Color,
    onAccent: Color,
    tiles: List<Brush>,
    actions: DeckActions,
    handleModifier: Modifier,
    rise: (Int) -> Modifier,
) {
    val u = designUnit()
    // Handle and title: dragging them moves the sheet, and far enough (or fast enough) closes it.
    Column(handleModifier) {
        Box(Modifier.fillMaxWidth().padding(bottom = u * 26f), contentAlignment = Alignment.Center) {
            Box(Modifier.width(u * 96f).height(u * 10f).clip(CircleShape).background(Color.White.copy(alpha = 0.32f)))
        }
        Row(Modifier.fillMaxWidth().height(u * 96f).then(rise(0)), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Wisp Deck", color = Color.White.copy(alpha = 0.55f), fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold,
                fontSize = designSp(76f), lineHeight = designSp(88f), letterSpacing = designSp(76f * -0.02f), modifier = Modifier.weight(1f), maxLines = 1,
            )
            Box(
                Modifier.size(u * 88f).clip(CircleShape).background(GlassDark).clickable(onClick = actions.onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(CupertinoIcons.Close, "Fermer", tint = Color.White, modifier = Modifier.size(u * 38f))
            }
        }
    }
    val ready = state.phase == AiPhase.Ready
    Spacer(Modifier.height(u * if (ready) 20f else 28f))
    // The playlist is what the listener came for: once it is there the field, the heading and the switch give their room to the songs.
    if (!ready) {
        val fieldFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        PromptField(state.prompt, actions.onPrompt, actions.onSubmit, accent, fieldFocus, Modifier.then(rise(1)))
        Spacer(Modifier.height(u * 28f))
        // The heading of what is below (its name changes with the phase), and the switch beside it: the recommendations may propose songs the library does not have.
        Row(Modifier.fillMaxWidth().height(u * 56f).then(rise(2)), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (state.phase) {
                    AiPhase.Idle -> "Suggestions"
                    AiPhase.Thinking -> "Composition"
                    else -> "Résultat"
                },
                color = Color.White.copy(alpha = 0.6f), fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold,
                fontSize = designSp(36f), lineHeight = designSp(44f), modifier = Modifier.weight(1f), maxLines = 1,
            )
            DeckChip("Avec des recommandations", selected = state.includeRecommended, accent = accent, onClick = actions.onToggleRecommended)
        }
        Spacer(Modifier.height(u * 14f))
        deckFieldFocus = fieldFocus
    }
    Column(Modifier.weight(1f, fill = true).then(rise(3))) {
        when (state.phase) {
            AiPhase.Idle -> Suggestions(tiles, actions.onSuggestion)
            AiPhase.Thinking -> ThinkingCard(state.stage, accent)
            AiPhase.NoMatch -> NoteCard("Rien dans ta bibliothèque ne répond à « ${state.request} ». Essaie une autre ambiance.", state.tags)
            AiPhase.LibraryEmpty -> NoteCard("Ta bibliothèque est vide : ajoute de la musique, puis reviens ici.", emptyList())
            AiPhase.Ready -> ResultCard(state, actions.onPlayFrom)
        }
    }
    Spacer(Modifier.height(u * 20f))
    Column(Modifier.then(rise(4)), verticalArrangement = Arrangement.spacedBy(u * 20f)) {
        when (state.phase) {
            AiPhase.Ready -> {
                DeckButton("Lancer la lecture", CupertinoIcons.Play, filled = true, accent = accent, onAccent = onAccent) { actions.onPlayFrom(0) }
                val saved = state.savedPlaylistId != null
                DeckButton(
                    if (saved) "Ouvrir la playlist" else "Enregistrer en playlist", if (saved) CupertinoIcons.Check else CupertinoIcons.PlaylistAdd,
                    filled = false, accent = accent, onAccent = onAccent, dim = state.saving, action = actions.onSave,
                )
            }
            AiPhase.Thinking -> DeckButton("Annuler", CupertinoIcons.Close, filled = false, accent = accent, onAccent = onAccent, action = actions.onCancel)
            else -> DeckButton(
                "Composer la playlist", CupertinoIcons.AutoAwesome, filled = true, accent = accent, onAccent = onAccent,
                // Empty, the button leads to the field, where the words go.
                action = { if (state.prompt.isNotBlank()) actions.onSubmit() else deckFieldFocus?.requestFocus() },
            )
        }
    }
}

/** The field: a pill of glass, the assistant's spark in the accent where the magnifier is. */
@Composable
private fun PromptField(
    value: String, onValue: (String) -> Unit, onSubmit: () -> Unit, accent: Color,
    focusRequester: androidx.compose.ui.focus.FocusRequester, modifier: Modifier = Modifier,
) {
    val u = designUnit()
    val style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(40f), lineHeight = designSp(48f), color = Color.White)
    Row(
        modifier.fillMaxWidth().height(u * 96f).clip(CircleShape).background(GlassDark).padding(horizontal = u * 36f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 24f),
    ) {
        Icon(CupertinoIcons.AutoAwesome, null, tint = accent, modifier = Modifier.size(u * 48f))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text("Décris une ambiance, un tempo…", style = style.copy(color = Color.White.copy(alpha = 0.5f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onValue,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                textStyle = style,
                singleLine = true,
                cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
            )
        }
    }
}

/** A switch among the controls: glass at rest, lit in the accent when it is on. */
@Composable
private fun DeckChip(text: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val u = designUnit()
    Box(
        Modifier
            .height(u * 56f)
            .clip(CircleShape)
            .background(if (selected) accent.copy(alpha = 0.24f) else GlassDark)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = u * 26f),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (selected) accent else Color.White.copy(alpha = 0.8f), fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(28f), lineHeight = designSp(34f), maxLines = 1)
    }
}

/** The full-width pill at the foot: the accent for the main action, glass for the other. */
@Composable
private fun DeckButton(
    label: String,
    icon: ImageVector,
    filled: Boolean,
    accent: Color,
    onAccent: Color,
    dim: Boolean = false,
    action: () -> Unit,
) {
    val u = designUnit()
    val ink = if (filled) onAccent else Color.White
    Row(
        Modifier
            .fillMaxWidth()
            .height(u * 96f)
            .graphicsLayer { alpha = if (dim) 0.5f else 1f }
            .clip(CircleShape)
            .background(if (filled) accent else GlassDark)
            .clickable(onClick = action),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(u * 44f))
        Spacer(Modifier.width(u * 18f))
        Text(label, color = ink, fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(40f), lineHeight = designSp(48f), maxLines = 1)
    }
}

/** "Suggestions": four rows in a dark card, each a tile with its drawing, its name, how it is read, and a chevron. A tap composes at once. */
@Composable
private fun Suggestions(tiles: List<Brush>, onPick: (String) -> Unit) {
    val u = designUnit()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(u * 48f)).background(Color.Black.copy(alpha = 0.30f))) {
        SUGGESTIONS.forEachIndexed { index, s ->
            Box {
                if (index > 0) {
                    Box(Modifier.padding(start = u * 28f).fillMaxWidth().height(u * 1.5f).background(Color.White.copy(alpha = 0.10f)))
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(u * 136f)
                        .clickable { onPick("${s.title}, ${s.line.replaceFirstChar { it.lowercase() }}") }
                        .padding(start = u * 28f, end = u * 36f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(u * 28f),
                ) {
                    Box(Modifier.size(u * 84f).clip(RoundedCornerShape(u * 24f)).background(tiles[index % tiles.size]), contentAlignment = Alignment.Center) {
                        Icon(glyphVector(s.icon), null, tint = Color.White, modifier = Modifier.size(u * 44f))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(s.title, color = Color.White, fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(42f), lineHeight = designSp(52f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.line, color = Color.White.copy(alpha = 0.58f), fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(32f), lineHeight = designSp(42f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(CupertinoIcons.ChevronRight, null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(u * 28f))
                }
            }
        }
    }
}

/**
 * The inference indicator: a bead of the accent sweeping a faint track, and the step in words. Drawn, not composed: the transition's value is read in
 * drawBehind only, so a frame of it is one draw of two rounded rectangles.
 */
@Composable
private fun ThinkingCard(stage: AiStage, accent: Color) {
    val u = designUnit()
    val transition = rememberInfiniteTransition(label = "deck-thinking")
    val sweep = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing)), label = "deck-sweep")
    val track = Color.White.copy(alpha = 0.10f)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(u * 48f)).background(Color.Black.copy(alpha = 0.30f)).padding(u * 36f)) {
        AnimatedContent(
            targetState = stage,
            transitionSpec = { fadeIn(tween(180, delayMillis = 80)) togetherWith fadeOut(tween(90)) },
            label = "deck-stage",
        ) { s ->
            Text(
                when (s) {
                    AiStage.READING -> "Lecture de ta demande…"
                    AiStage.SELECTING -> "Choix et enchaînement des titres…"
                },
                color = Color.White, fontFamily = AuraFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = designSp(42f), lineHeight = designSp(52f),
            )
        }
        Spacer(Modifier.height(u * 26f))
        Box(
            Modifier
                .fillMaxWidth()
                .height(u * 10f)
                .drawBehind {
                    val r = CornerRadius(size.height / 2f)
                    drawRoundRect(track, cornerRadius = r)
                    val bead = size.width * 0.28f
                    val x = (size.width + bead) * sweep.value - bead
                    val left = x.coerceAtLeast(0f)
                    val right = (x + bead).coerceAtMost(size.width)
                    if (right > left) drawRoundRect(accent, topLeft = Offset(left, 0f), size = Size(right - left, size.height), cornerRadius = r)
                },
        )
        Spacer(Modifier.height(u * 22f))
        Text(
            "Calculé sur ton téléphone, sans interrompre la musique.", color = Color.White.copy(alpha = 0.58f),
            fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(32f), lineHeight = designSp(42f),
        )
    }
}

@Composable
private fun NoteCard(text: String, tags: List<String>) {
    val u = designUnit()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(u * 48f)).background(Color.Black.copy(alpha = 0.30f)).padding(u * 36f)) {
        if (tags.isNotEmpty()) {
            Tags(tags)
            Spacer(Modifier.height(u * 22f))
        }
        Text(text, color = Color.White.copy(alpha = 0.7f), fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(36f), lineHeight = designSp(46f))
    }
}

/** What was understood, as quiet pills: information, not buttons. */
@Composable
private fun Tags(tags: List<String>) {
    val u = designUnit()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(u * 14f)) {
        tags.forEach { tag ->
            Box(Modifier.height(u * 60f).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = u * 26f), contentAlignment = Alignment.Center) {
                Text(tag, color = Color.White.copy(alpha = 0.7f), fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(28f), lineHeight = designSp(34f), maxLines = 1)
            }
        }
    }
}

/** The playlist proposed: a compact header (cover, length, how it was made, what was understood) and the songs, which take all the room left. */
@Composable
private fun ColumnScope.ResultCard(state: AiPlaylistUiState, onPlayFrom: (Int) -> Unit) {
    val u = designUnit()
    Column(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(u * 48f)).background(Color.Black.copy(alpha = 0.30f))) {
        Row(Modifier.padding(start = u * 28f, end = u * 28f, top = u * 24f, bottom = u * 12f), verticalAlignment = Alignment.CenterVertically) {
            CoverMosaic(state.tracks, u * 120f)
            Spacer(Modifier.width(u * 26f))
            Column(Modifier.weight(1f)) {
                Text(
                    IntentSummary.count(state.tracks.size, state.totalDurationMs), color = Color.White, fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.ExtraBold, fontSize = designSp(40f), lineHeight = designSp(48f), maxLines = 1,
                )
                val origin = if (state.origin == IntentOrigin.MODEL) "Composée par le modèle local" else "Composée mot à mot"
                val relaxed = when (state.relaxation) {
                    Relaxation.NONE -> null
                    Relaxation.WIDER_TEMPO -> "tempo élargi"
                    Relaxation.ANY_GENRE -> "genres élargis"
                    Relaxation.ANY_TEMPO -> "tempo libre"
                }
                Text(
                    listOfNotNull(state.request.takeIf { it.isNotBlank() }, origin, relaxed).joinToString(" · "), color = Color.White.copy(alpha = 0.58f), fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.SemiBold, fontSize = designSp(28f), lineHeight = designSp(36f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = u * 20f), contentPadding = PaddingValues(bottom = u * 16f)) {
            itemsIndexed(state.tracks, key = { _, t -> t.id }) { index, track ->
                TrackListItem(track = track, onClick = { onPlayFrom(index) }, compact = true)
            }
        }
    }
}

/** Four covers of the playlist's first albums, two by two, as a playlist's cover is made. */
@Composable
private fun CoverMosaic(tracks: List<Track>, side: Dp) {
    val u = designUnit()
    val albums = remember(tracks) { tracks.distinctBy { it.albumId }.take(4) }
    val cell = side / 2
    val shape = RoundedCornerShape(u * 24f)
    Box(Modifier.size(side).clip(shape).background(Color.White.copy(alpha = 0.06f))) {
        if (albums.size < 4) {
            albums.firstOrNull()?.let { t ->
                AlbumArt(uri = t.artworkUri, contentDescription = t.album, modifier = Modifier.size(side), shape = shape, targetSizeDp = side, cacheKey = t.albumId.toString())
            }
        } else {
            Column {
                for (row in 0..1) Row {
                    for (col in 0..1) {
                        val t = albums[row * 2 + col]
                        AlbumArt(uri = t.artworkUri, contentDescription = t.album, modifier = Modifier.size(cell), shape = RoundedCornerShape(0.dp), targetSizeDp = cell, cacheKey = t.albumId.toString())
                    }
                }
            }
        }
    }
}
