package com.ikko.aura.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.AuraShapes
import com.ikko.aura.ui.theme.CupertinoIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val CreateCardShape = RoundedCornerShape(28.dp)
private val CreateFieldShape = RoundedCornerShape(16.dp)
private val CreateGlassFill = Color.White.copy(alpha = 0.10f)
private val CreateGlassBorder = Color.White.copy(alpha = 0.16f)
private val CreateIosEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Compact Wisp-styled "Nouvelle playlist" modal:
 * - Uses the app's live [EctoMesh] Aurora palette under a frosted glass veil + hairline rim.
 * - Horizontal cover-picker + 16 dp glass name input layout so the entire modal stays comfortably
 *   visible above the soft keyboard even on compact ~1080×1240 screens.
 */
@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, artworkUri: String?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val ectoPalette = LocalEctoPalette.current

    var name by remember { mutableStateOf("") }
    var selectedArtworkUri by remember { mutableStateOf<String?>(null) }
    var artworkBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val focusRequester = remember { FocusRequester() }

    val scrimP = remember { Animatable(0f) }
    val cardP = remember { Animatable(0f) }
    var dismissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        coroutineScope {
            launch { scrimP.animateTo(1f, tween(200, easing = FastOutSlowInEasing)) }
            launch { cardP.animateTo(1f, tween(300, easing = CreateIosEasing)) }
        }
        delay(80L)
        runCatching { focusRequester.requestFocus() }
    }

    fun dismissWithMotion(after: () -> Unit = onDismiss) {
        if (dismissing) return
        dismissing = true
        scope.launch {
            coroutineScope {
                launch { cardP.animateTo(0f, tween(200, easing = CreateIosEasing)) }
                launch { scrimP.animateTo(0f, tween(180, easing = FastOutSlowInEasing)) }
            }
            after()
        }
    }

    fun submit() {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        haptics.perform(Haptic.Confirm)
        dismissWithMotion { onCreate(trimmed, selectedArtworkUri) }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val savedUri = withContext(Dispatchers.IO) {
                runCatching {
                    val coversDir = File(context.filesDir, "playlist_covers").apply { mkdirs() }
                    val targetFile = File(coversDir, "custom_${System.currentTimeMillis()}.jpg")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        targetFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    val bmp = runCatching {
                        val src = android.graphics.ImageDecoder.createSource(targetFile)
                        android.graphics.ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                            decoder.isMutableRequired = true
                        }
                    }.getOrNull()
                    Pair(Uri.fromFile(targetFile).toString(), bmp)
                }.getOrNull()
            }
            if (savedUri != null) {
                selectedArtworkUri = savedUri.first
                artworkBitmap = savedUri.second
            }
        }
    }

    Dialog(
        onDismissRequest = { dismissWithMotion() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = scrimP.value }
                .background(Color.Black.copy(alpha = 0.58f))
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { dismissWithMotion() },
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .graphicsLayer {
                        val p = cardP.value
                        alpha = p.coerceIn(0f, 1f)
                        val s = 0.94f + 0.06f * p
                        scaleX = s
                        scaleY = s
                        translationY = (1f - p) * 28.dp.toPx()
                    }
                    .clip(CreateCardShape)
                    .border(1.dp, CreateGlassBorder, CreateCardShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                // Wisp's live Aurora mesh under a calm dark glass veil (matches AddToPlaylistDialog & app chrome).
                EctoMesh(ectoPalette, Modifier.matchParentSize(), drifting = false)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.36f))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    // Compact header: Glass Close | Title | Glass Confirm
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .pressScale(pressedScale = 0.90f, highlightAlpha = 0.14f, highlightRadius = 19.dp)
                                .clip(CircleShape)
                                .background(CreateGlassFill)
                                .border(1.dp, CreateGlassBorder, CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        haptics.perform(Haptic.Tap)
                                        dismissWithMotion()
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                CupertinoIcons.Close,
                                contentDescription = "Fermer",
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        Text(
                            text = "Nouvelle playlist",
                            color = Color.White,
                            style = TextStyle(
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            ),
                            maxLines = 1,
                        )

                        val canConfirm = name.isNotBlank()
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .pressScale(pressedScale = 0.90f, highlightAlpha = 0.14f, highlightRadius = 19.dp)
                                .clip(CircleShape)
                                .background(if (canConfirm) Color.White.copy(alpha = 0.92f) else CreateGlassFill)
                                .border(
                                    1.dp,
                                    if (canConfirm) Color.White.copy(alpha = 0.30f) else CreateGlassBorder,
                                    CircleShape,
                                )
                                .clickable(
                                    enabled = canConfirm,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = ::submit,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                CupertinoIcons.Check,
                                contentDescription = "Créer",
                                tint = if (canConfirm) Color(0xFF141418) else Color.White.copy(alpha = 0.34f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Compact horizontal Cover + Name input row (fits comfortably above the keyboard on 1080×1240).
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .pressScale(pressedScale = 0.93f, highlightAlpha = 0.14f, highlightRadius = 10.dp)
                                .clip(AuraShapes.AlbumCover)
                                .background(CreateGlassFill)
                                .border(1.dp, CreateGlassBorder, AuraShapes.AlbumCover)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {
                                        haptics.perform(Haptic.Tap)
                                        photoPicker.launch(arrayOf("image/*"))
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            val bmp = artworkBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = remember(bmp) { bmp.asImageBitmap() },
                                    contentDescription = "Pochette de la playlist",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.62f))
                                        .border(0.75.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        CupertinoIcons.Photo,
                                        contentDescription = "Changer la photo",
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            } else {
                                Icon(
                                    CupertinoIcons.Photo,
                                    contentDescription = "Choisir une photo",
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(CreateFieldShape)
                                    .background(CreateGlassFill)
                                    .border(1.dp, CreateGlassBorder, CreateFieldShape)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (name.isEmpty()) {
                                        Text(
                                            text = "Nom de la playlist",
                                            color = Color.White.copy(alpha = 0.44f),
                                            style = TextStyle(
                                                fontFamily = AuraFontFamily,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 15.sp,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = name,
                                        onValueChange = { name = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester),
                                        textStyle = TextStyle(
                                            fontFamily = AuraFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp,
                                            color = Color.White,
                                        ),
                                        cursorBrush = SolidColor(Color.White),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Sentences,
                                            imeAction = ImeAction.Done,
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = { submit() },
                                        ),
                                    )
                                }
                                if (name.isNotEmpty()) {
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.16f))
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { name = "" },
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
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Touche la pochette pour ajouter une image",
                                color = Color.White.copy(alpha = 0.48f),
                                style = TextStyle(
                                    fontFamily = AuraFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
