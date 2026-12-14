package com.ikko.aura.ui.screens.settings

import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ikko.aura.data.AlbumLayoutMode
import com.ikko.aura.data.ArtistLayoutMode
import com.ikko.aura.data.MAX_SMOOTH_SKIP_SECONDS
import com.ikko.aura.data.MIN_SMOOTH_SKIP_SECONDS
import com.ikko.aura.data.TrackLayoutMode
import com.ikko.aura.ui.components.HeroAnchor
import com.ikko.aura.ui.components.LIST_ROW_PRESS_ALPHA
import com.ikko.aura.ui.components.LIST_ROW_PRESS_RADIUS
import com.ikko.aura.ui.components.LocalAuraBackdrop
import com.ikko.aura.ui.components.LocalEctoPalette
import com.ikko.aura.ui.components.LocalHero
import com.ikko.aura.ui.components.LocalMeshBackdrop
import com.ikko.aura.ui.components.LocalWispBackdrop
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.heroAnchor
import com.ikko.aura.ui.components.heroRipple
import com.ikko.aura.ui.components.heroRise
import com.ikko.aura.ui.components.pressScale
import com.ikko.aura.ui.components.wispGlass
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import com.ikko.aura.ui.theme.rememberListInk
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

internal val SettingsDangerColor = Color(0xFFFF7A70)

/** The colour that something switched on or chosen takes: the cover's, in its middle tones. */
@Composable
internal fun settingsAccent(): Color = LocalEctoPalette.current.cols[3]

/** Shared page scaffold used across every Settings page and subpage so rhythm, header, glass and Hero rise stay 100% consistent. */
@Composable
internal fun SettingsPageScaffold(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val u = designUnit()
    val rise = remember { SettingsRise() }
    CompositionLocalProvider(LocalSettingsRise provides rise) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .settingsPageBody()
                .verticalScroll(rememberScrollState(), flingBehavior = com.ikko.aura.ui.components.rememberGlideFling()),
        ) {
            SettingsHeader(title = title, subtitle = subtitle, onBack = onBack)
            content()
            Spacer(Modifier.height(LocalPlayerPillHeight.current + u * 64f))
        }
    }
}

/**
 * Luminous light-frosted Aura Ink glass card matching Statistiques (`wispGlass` with soft white veil + `pillEdge` rim).
 * Applies `heroRipple` + `heroRise` to the entire group so cards enter in staggered order and ripple back cleanly on navigation.
 */
@Composable
internal fun SettingsGroup(
    title: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val u = designUnit()
    val pageKey = rememberSettingsPageKey()
    val riseCounter = LocalSettingsRise.current
    val order = remember { if (riseCounter == null) 0 else riseCounter.next++ }
    val ink = rememberListInk()
    val glassBackdrop = LocalMeshBackdrop.current ?: LocalWispBackdrop.current ?: LocalAuraBackdrop.current
    val shape = remember(u) { RoundedCornerShape(u * 38f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heroRise(order)
            .heroRipple(pageKey = pageKey)
            .padding(horizontal = u * 40f),
    ) {
        if (title != null) {
            Text(
                text = title,
                color = ink.title.copy(alpha = 0.92f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = designSp(38f),
                    lineHeight = designSp(46f),
                    letterSpacing = designSp(38f * -0.015f),
                ),
                modifier = Modifier.padding(start = u * 12f, top = u * 44f, bottom = u * 16f),
            )
        } else {
            Spacer(Modifier.height(u * 26f))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wispGlass(
                    shape = shape,
                    backdrop = glassBackdrop,
                    tint = Color.White,
                    tintAlpha = 0.085f,
                )
                .clip(shape),
            content = content,
        )
        if (footer != null) {
            Text(
                text = footer,
                color = ink.secondary,
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = designSp(29f),
                    lineHeight = designSp(38f),
                ),
                modifier = Modifier.padding(start = u * 16f, end = u * 16f, top = u * 14f),
            )
        }
    }
}

@Composable
internal fun SettingsDivider() {
    val u = designUnit()
    Box(
        Modifier
            .padding(horizontal = u * 30f)
            .fillMaxWidth()
            .height(u * 1.5f)
            .background(Color.White.copy(alpha = 0.14f)),
    )
}

/**
 * Clean, concise native Settings row: luminous icon badge (optional), bold 40u title, crisp 1-line 30u subtitle,
 * tactile press depth with 16dp highlight, and optional Hero trip navigation.
 */
@Composable
internal fun SettingsRow(
    title: String,
    summary: String? = null,
    @Suppress("UNUSED_PARAMETER") detail: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    tripRoute: String? = null,
) {
    val u = designUnit()
    val accent = settingsAccent()
    val hero = LocalHero.current
    val tripKey = tripRoute?.let(::tripKeyOf)
    val rowAnchor = remember { HeroAnchor() }
    val rowInk = rememberListInk()
    val titleStyle = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = designSp(40f),
        lineHeight = designSp(48f),
    )
    val badgeColor = when {
        danger -> SettingsDangerColor
        iconTint != null -> iconTint
        else -> accent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (tripKey != null) Modifier.heroAnchor(tripKey, rowAnchor) else Modifier)
            .pressScale(
                pressedScale = 0.975f,
                enabled = onClick != null,
                highlightAlpha = LIST_ROW_PRESS_ALPHA,
                highlightRadius = LIST_ROW_PRESS_RADIUS,
                highlightOutset = (-4).dp,
                highlightInsetY = 2.dp,
            )
            .then(
                if (onClick != null) Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    if (tripKey == null) onClick()
                    else if (hero.begin(
                            key = tripKey,
                            uri = null,
                            cacheKey = null,
                            cover = rowAnchor,
                            radiusPx = 0f,
                            title = null,
                            sub = null,
                            drawCover = false,
                        )
                    ) onClick()
                } else Modifier,
            )
            .padding(horizontal = u * 30f, vertical = u * 26f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            val badgeShape = remember(u) { RoundedCornerShape(u * 22f) }
            Box(
                modifier = Modifier
                    .size(u * 76f)
                    .clip(badgeShape)
                    .background(badgeColor.copy(alpha = 0.24f))
                    .border(u * 1.2f, badgeColor.copy(alpha = 0.34f), badgeShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = lerp(badgeColor, Color.White, 0.55f),
                    modifier = Modifier.size(u * 40f),
                )
            }
            Spacer(Modifier.width(u * 24f))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (danger) SettingsDangerColor else rowInk.title,
                style = titleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!summary.isNullOrBlank()) {
                Spacer(Modifier.height(u * 2f))
                Text(
                    text = summary,
                    color = rowInk.secondary,
                    style = TextStyle(
                        fontFamily = AuraFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = designSp(30f),
                        lineHeight = designSp(38f),
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(u * 20f))
            trailing()
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    summary: String? = null,
    detail: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) = SettingsRow(
    title = title,
    summary = summary,
    detail = detail,
    icon = icon,
    iconTint = iconTint,
    onClick = { onCheckedChange(!checked) },
    trailing = { IosSwitch(checked, onCheckedChange) },
)

@Composable
internal fun ChevronTrailing(value: String? = null) {
    val u = designUnit()
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (value != null) {
            Text(
                text = value,
                color = Color.White.copy(alpha = 0.66f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(32f),
                    lineHeight = designSp(40f),
                    fontFeatureSettings = TABULAR_NUMBERS,
                ),
            )
            Spacer(Modifier.width(u * 10f))
        }
        Icon(CupertinoIcons.ChevronRight, null, tint = Color.White.copy(alpha = 0.46f), modifier = Modifier.size(u * 34f))
    }
}

/** Native pill switch with bouncy spring thumb and luminous frosted track. */
@Composable
internal fun IosSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val u = designUnit()
    val unitPx = with(LocalDensity.current) { u.toPx() }
    val accent = settingsAccent()
    val t by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
        label = "ios-switch",
    )
    val track = animateColorAsState(
        targetValue = if (checked) accent else Color.White.copy(alpha = 0.22f),
        animationSpec = tween(200),
        label = "ios-switch-track",
    )
    Box(
        Modifier
            .size(width = u * 112f, height = u * 68f)
            .clip(CircleShape)
            .drawBehind { drawRect(track.value) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset { IntOffset(((6f + 44f * t) * unitPx).roundToInt(), 0) }
                .size(u * 56f)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Unified Aura Ink Glass Popups, Inputs & Pill Buttons (replaces all raw Material 3 AlertDialogs & OutlinedTextFields)

/**
 * Unified frosted-glass modal dialog for all Settings popups (confirmations, credentials, Sleep Timer, Equalizer).
 * Animates in smoothly with spring scale+fade and matches Aura Ink's light-frosted glass language.
 */
@Composable
internal fun SettingsGlassDialog(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val u = designUnit()
    val shape = remember(u) { RoundedCornerShape(u * 42f) }
    val enter = remember { Animatable(0f) }
    val dialogScope = rememberCoroutineScope()
    var dismissing by remember { mutableStateOf(false) }
    fun animateDismiss() {
        if (dismissing) return
        dismissing = true
        dialogScope.launch {
            enter.animateTo(0f, tween(140, easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
            onDismiss()
        }
    }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 420f))
    }

    Dialog(
        onDismissRequest = ::animateDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.56f * enter.value.coerceIn(0f, 1f)))
                .imePadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = ::animateDismiss,
                )
                .padding(horizontal = u * 44f, vertical = u * 40f),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .graphicsLayer {
                        val p = enter.value
                        alpha = p.coerceIn(0f, 1f)
                        val s = 0.93f + 0.07f * p
                        scaleX = s
                        scaleY = s
                    }
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF2E303A).copy(alpha = 0.95f),
                                Color(0xFF23252E).copy(alpha = 0.96f),
                            ),
                        ),
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(horizontal = u * 34f, vertical = u * 32f),
                verticalArrangement = Arrangement.spacedBy(u * 22f),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(u * 6f)) {
                    Text(
                        text = title,
                        color = Color.White,
                        style = TextStyle(
                            fontFamily = AuraFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = designSp(44f),
                            lineHeight = designSp(52f),
                        ),
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = Color.White.copy(alpha = 0.72f),
                            style = TextStyle(
                                fontFamily = AuraFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = designSp(30f),
                                lineHeight = designSp(40f),
                            ),
                        )
                    }
                }

                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState(), flingBehavior = com.ikko.aura.ui.components.rememberGlideFling()),
                    verticalArrangement = Arrangement.spacedBy(u * 18f),
                    content = content,
                )

                if (actions != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = u * 6f),
                        horizontalArrangement = Arrangement.spacedBy(u * 18f),
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                }
            }
        }
    }
}

/** Unified confirmation dialog replacing all Material AlertDialogs in Settings. */
@Composable
internal fun SettingsConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    danger: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsGlassDialog(
        title = title,
        subtitle = message,
        onDismiss = onDismiss,
        actions = {
            SettingsPillButton(
                label = "Annuler",
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            SettingsPillButton(
                label = confirmLabel,
                primary = !danger,
                danger = danger,
                onClick = { onDismiss(); onConfirm() },
                modifier = Modifier.weight(1f),
            )
        },
    ) {}
}

/** Tactile frosted glass pill button used across Settings dialogs, Wisp Deck and Equalizer. */
@Composable
internal fun SettingsPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val u = designUnit()
    val accent = settingsAccent()
    val fill = when {
        !enabled -> Color.White.copy(alpha = 0.08f)
        danger -> SettingsDangerColor.copy(alpha = 0.24f)
        primary -> accent.copy(alpha = 0.34f)
        else -> Color.White.copy(alpha = 0.13f)
    }
    val stroke = when {
        !enabled -> Color.White.copy(alpha = 0.08f)
        danger -> SettingsDangerColor.copy(alpha = 0.45f)
        primary -> lerp(accent, Color.White, 0.35f).copy(alpha = 0.55f)
        else -> Color.White.copy(alpha = 0.20f)
    }
    val textColor = when {
        !enabled -> Color.White.copy(alpha = 0.36f)
        danger -> lerp(SettingsDangerColor, Color.White, 0.25f)
        primary -> Color.White
        else -> Color.White.copy(alpha = 0.90f)
    }

    Row(
        modifier = modifier
            .height(u * 92f)
            .pressScale(pressedScale = 0.95f, enabled = enabled)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, stroke, CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = u * 28f),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = textColor, modifier = Modifier.size(u * 36f))
            Spacer(Modifier.width(u * 12f))
        }
        Text(
            text = label,
            color = textColor,
            style = TextStyle(
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = designSp(33f),
                lineHeight = designSp(40f),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Native Aura Ink frosted text input field replacing Material OutlinedTextField across Settings and Equalizer. */
@Composable
internal fun SettingsGlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String? = null,
    placeholder: String = "",
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    isPassword: Boolean = false,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val u = designUnit()
    val accent = settingsAccent()
    var focused by remember { mutableStateOf(false) }
    val shape = remember(u) { RoundedCornerShape(u * 24f) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) lerp(accent, Color.White, 0.35f).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.16f),
        animationSpec = tween(160),
        label = "settings-field-border",
    )
    val textStyle = TextStyle(
        fontFamily = AuraFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = designSp(34f),
        lineHeight = designSp(44f),
        color = if (enabled) Color.White else Color.White.copy(alpha = 0.45f),
    )

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(u * 8f)) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                color = Color.White.copy(alpha = 0.72f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = designSp(29f),
                    lineHeight = designSp(36f),
                ),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = textStyle,
            cursorBrush = SolidColor(lerp(accent, Color.White, 0.25f)),
            keyboardOptions = keyboardOptions,
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (singleLine) Modifier else Modifier.heightIn(min = 140.dp, max = 240.dp))
                .onFocusChanged { focused = it.isFocused }
                .clip(shape)
                .background(Color.White.copy(alpha = 0.10f))
                .border(1.dp, borderColor, shape)
                .padding(horizontal = u * 26f, vertical = u * 22f),
            decorationBox = { inner ->
                Box(contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            style = textStyle.copy(color = Color.White.copy(alpha = 0.38f)),
                            maxLines = if (singleLine) 1 else 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Choices drawn instead of named

/** One visual choice: a small drawing, its name under it; the chosen one has a luminous accent ring. */
@Composable
internal fun PreviewOption(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    ratio: Float = SCREEN_RATIO,
    draw: DrawScope.() -> Unit,
) {
    val u = designUnit()
    val accent = settingsAccent()
    val ring = animateColorAsState(
        targetValue = if (selected) lerp(accent, Color.White, 0.25f) else Color.White.copy(alpha = 0.14f),
        animationSpec = tween(180, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)),
        label = "preview-ring",
    )
    val fill = animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.08f),
        animationSpec = tween(180),
        label = "preview-fill",
    )
    val shape = remember(u) { RoundedCornerShape(u * 28f) }
    val cornerRadiusDp = u * 28f
    Column(
        modifier
            .pressScale()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(shape)
                .drawBehind { drawRect(fill.value) }
                .drawWithContent {
                    drawContent()
                    val strokePx = (if (selected) u * 4.5f else u * 1.5f).toPx()
                    val half = strokePx / 2f
                    val cr = cornerRadiusDp.toPx()
                    drawRoundRect(
                        color = ring.value,
                        topLeft = Offset(half, half),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = CornerRadius(cr, cr),
                        style = Stroke(width = strokePx),
                    )
                }
                .padding(u * 18f),
        ) { Canvas(Modifier.fillMaxSize()) { draw() } }
        Text(
            text = label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.68f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(32f), lineHeight = designSp(40f)),
            modifier = Modifier.padding(top = u * 14f),
        )
    }
}

@Composable
internal fun PreviewRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val u = designUnit()
    Row(
        modifier.fillMaxWidth().padding(horizontal = u * 28f, vertical = u * 26f),
        horizontalArrangement = Arrangement.spacedBy(u * 22f),
        content = content,
    )
}

@Composable
internal fun AlbumLayoutChooser(selected: AlbumLayoutMode, onSelect: (AlbumLayoutMode) -> Unit) {
    PreviewRow {
        PreviewOption(selected == AlbumLayoutMode.GRID_2, "2 colonnes", { onSelect(AlbumLayoutMode.GRID_2) }, Modifier.weight(1f)) { inScreen { drawCoverGrid(2) } }
        PreviewOption(selected == AlbumLayoutMode.GRID_3, "3 colonnes", { onSelect(AlbumLayoutMode.GRID_3) }, Modifier.weight(1f)) { inScreen { drawCoverGrid(3) } }
        PreviewOption(selected == AlbumLayoutMode.LIST, "Liste", { onSelect(AlbumLayoutMode.LIST) }, Modifier.weight(1f)) { inScreen { drawRows(columns = 1, rows = 4) } }
    }
}

@Composable
internal fun TrackLayoutChooser(selected: TrackLayoutMode, onSelect: (TrackLayoutMode) -> Unit) {
    PreviewRow {
        PreviewOption(selected == TrackLayoutMode.LIST, "Liste", { onSelect(TrackLayoutMode.LIST) }, Modifier.weight(1f)) { inScreen { drawRows(columns = 1, rows = 4) } }
        PreviewOption(selected == TrackLayoutMode.GRID_2, "2 colonnes", { onSelect(TrackLayoutMode.GRID_2) }, Modifier.weight(1f)) { inScreen { drawRows(columns = 2, rows = 4) } }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
internal fun ArtistLayoutChooser(selected: ArtistLayoutMode, onSelect: (ArtistLayoutMode) -> Unit) {
    PreviewRow {
        PreviewOption(selected == ArtistLayoutMode.GRID_2, "2 colonnes", { onSelect(ArtistLayoutMode.GRID_2) }, Modifier.weight(1f)) { inScreen { drawCoverGrid(2) } }
        PreviewOption(selected == ArtistLayoutMode.GRID_3, "3 colonnes", { onSelect(ArtistLayoutMode.GRID_3) }, Modifier.weight(1f)) { inScreen { drawCoverGrid(3) } }
        PreviewOption(selected == ArtistLayoutMode.LIST, "Liste", { onSelect(ArtistLayoutMode.LIST) }, Modifier.weight(1f)) { inScreen { drawRows(columns = 1, rows = 4) } }
    }
}

@Composable
internal fun MiniPlayerChooser(glass: Boolean, onSelect: (Boolean) -> Unit) {
    PreviewRow {
        PreviewOption(!glass, "Barre", { onSelect(false) }, Modifier.weight(1f), ratio = SCREEN_RATIO) { drawPhone(); drawDockedBar() }
        PreviewOption(glass, "Verre", { onSelect(true) }, Modifier.weight(1f), ratio = SCREEN_RATIO) { drawPhone(); drawGlassPill() }
    }
}

@Composable
internal fun PageSwitchChooser(button: Boolean, onSelect: (Boolean) -> Unit) {
    PreviewRow {
        PreviewOption(!button, "Balayage", { onSelect(false) }, Modifier.weight(1f), ratio = SCREEN_RATIO) { drawPhone(); drawSwipeHint(); drawDockedBar() }
        PreviewOption(button, "Bouton", { onSelect(true) }, Modifier.weight(1f), ratio = SCREEN_RATIO) { drawPhone(); drawDockedBar(width = 0.66f); drawSwitchButton() }
    }
}

// --- the drawings ---

private val Ink = Color.White
private const val SCREEN_RATIO = 1080f / 1240f

private fun DrawScope.inScreen(content: DrawScope.() -> Unit) {
    drawPhone(rows = false)
    val pad = size.width * 0.09f
    val top = size.height * 0.2f
    inset(pad, top, pad, pad * 0.8f) { content() }
}

private fun DrawScope.drawCoverGrid(columns: Int) {
    val gap = size.width * if (columns == 2) 0.08f else 0.07f
    val cell = (size.width - gap * (columns - 1)) / columns
    val bar = cell * 0.1f
    val rowH = cell + bar * 2.6f + gap
    var y = 0f
    var r = 0
    while (y < size.height && r < 4) {
        for (c in 0 until columns) {
            val x = c * (cell + gap)
            if (y + cell > size.height) break
            drawRoundRect(Ink.copy(alpha = 0.34f), Offset(x, y), Size(cell, cell), CornerRadius(cell * 0.16f))
            if (y + cell + bar * 2.6f <= size.height) {
                drawRoundRect(Ink.copy(alpha = 0.46f), Offset(x, y + cell + bar * 0.7f), Size(cell * 0.82f, bar), CornerRadius(bar / 2))
                drawRoundRect(Ink.copy(alpha = 0.26f), Offset(x, y + cell + bar * 2.0f), Size(cell * 0.54f, bar), CornerRadius(bar / 2))
            }
        }
        y += rowH
        r++
    }
}

private fun DrawScope.drawRows(columns: Int, rows: Int) {
    val gap = size.width * 0.06f
    val colW = (size.width - gap * (columns - 1)) / columns
    val rowH = size.height / rows
    val cover = minOf(rowH * 0.78f, colW * 0.4f)
    for (c in 0 until columns) {
        val x0 = c * (colW + gap)
        for (r in 0 until rows) {
            val y0 = r * rowH + (rowH - cover) / 2f
            drawRoundRect(Ink.copy(alpha = 0.34f), Offset(x0, y0), Size(cover, cover), CornerRadius(cover * 0.18f))
            val tx = x0 + cover + colW * 0.07f
            val tw = colW - cover - colW * 0.07f
            val bar = cover * 0.2f
            drawRoundRect(Ink.copy(alpha = 0.46f), Offset(tx, y0 + cover * 0.18f), Size(tw * 0.9f, bar), CornerRadius(bar / 2))
            drawRoundRect(Ink.copy(alpha = 0.26f), Offset(tx, y0 + cover * 0.58f), Size(tw * 0.55f, bar), CornerRadius(bar / 2))
        }
    }
}

private fun DrawScope.drawPhone(rows: Boolean = true) {
    val r = size.width * 0.07f
    drawRoundRect(Ink.copy(alpha = 0.08f), cornerRadius = CornerRadius(r))
    drawRoundRect(Ink.copy(alpha = 0.34f), cornerRadius = CornerRadius(r), style = Stroke(width = size.width * 0.02f))
    val pad = size.width * 0.09f
    val bar = size.width * 0.04f
    drawRoundRect(Ink.copy(alpha = 0.45f), Offset(pad, size.height * 0.07f), Size(size.width * 0.34f, bar * 1.5f), CornerRadius(bar))
    if (rows) for (i in 0 until 3) {
        val y = size.height * (0.22f + i * 0.17f)
        drawRoundRect(Ink.copy(alpha = 0.18f), Offset(pad, y), Size(size.width - pad * 2, size.height * 0.12f), CornerRadius(bar))
    }
}

private fun DrawScope.drawDockedBar(width: Float = 1f) {
    val h = size.height * 0.13f
    val w = size.width * width
    val top = size.height - h
    val screen = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(size.width * 0.07f))) }
    clipPath(screen) { drawRect(Ink.copy(alpha = 0.34f), Offset(0f, top), Size(w, h)) }
    val cover = h * 0.58f
    drawRoundRect(Ink.copy(alpha = 0.45f), Offset(size.width * 0.07f, top + (h - cover) / 2f), Size(cover, cover), CornerRadius(cover * 0.2f))
    val bar = cover * 0.2f
    drawRoundRect(Ink.copy(alpha = 0.6f), Offset(size.width * 0.07f + cover * 1.4f, top + h * 0.32f), Size(w * 0.3f, bar), CornerRadius(bar / 2))
    drawRoundRect(Ink.copy(alpha = 0.35f), Offset(size.width * 0.07f + cover * 1.4f, top + h * 0.56f), Size(w * 0.2f, bar), CornerRadius(bar / 2))
}

private fun DrawScope.drawGlassPill() {
    val h = size.height * 0.11f
    val w = size.width * 0.8f
    val x = (size.width - w) / 2f
    val y = size.height - h - size.height * 0.04f
    drawRoundRect(Ink.copy(alpha = 0.26f), Offset(x, y), Size(w, h), CornerRadius(h / 2))
    drawRoundRect(Ink.copy(alpha = 0.58f), Offset(x, y), Size(w, h), CornerRadius(h / 2), style = Stroke(width = size.width * 0.018f))
    val cover = h * 0.66f
    drawRoundRect(Ink.copy(alpha = 0.55f), Offset(x + h * 0.2f, y + (h - cover) / 2f), Size(cover, cover), CornerRadius(cover * 0.5f))
    val bar = cover * 0.22f
    drawRoundRect(Ink.copy(alpha = 0.64f), Offset(x + h * 0.2f + cover * 1.3f, y + h * 0.3f), Size(w * 0.3f, bar), CornerRadius(bar / 2))
    drawRoundRect(Ink.copy(alpha = 0.38f), Offset(x + h * 0.2f + cover * 1.3f, y + h * 0.56f), Size(w * 0.2f, bar), CornerRadius(bar / 2))
}

private fun DrawScope.drawSwipeHint() {
    val y = size.height * 0.62f
    val x0 = size.width * 0.2f
    val x1 = size.width * 0.8f
    val head = size.width * 0.06f
    val s = Stroke(width = size.width * 0.03f, cap = StrokeCap.Round)
    drawLine(Ink.copy(alpha = 0.74f), Offset(x0, y), Offset(x1, y), strokeWidth = s.width, cap = s.cap)
    drawLine(Ink.copy(alpha = 0.74f), Offset(x0, y), Offset(x0 + head, y - head), strokeWidth = s.width, cap = s.cap)
    drawLine(Ink.copy(alpha = 0.74f), Offset(x0, y), Offset(x0 + head, y + head), strokeWidth = s.width, cap = s.cap)
    drawLine(Ink.copy(alpha = 0.74f), Offset(x1, y), Offset(x1 - head, y - head), strokeWidth = s.width, cap = s.cap)
    drawLine(Ink.copy(alpha = 0.74f), Offset(x1, y), Offset(x1 - head, y + head), strokeWidth = s.width, cap = s.cap)
}

private fun DrawScope.drawSwitchButton() {
    val h = size.height * 0.13f
    val d = h * 0.9f
    val cx = size.width * 0.66f + (size.width * 0.34f) / 2f
    val cy = size.height - h / 2f
    drawCircle(Ink.copy(alpha = 0.34f), d / 2f, Offset(cx, cy))
    drawCircle(Ink.copy(alpha = 0.64f), d / 2f, Offset(cx, cy), style = Stroke(width = size.width * 0.015f))
    val g = d * 0.2f
    val roof = Path().apply {
        moveTo(cx - g * 1.3f, cy - g * 0.1f); lineTo(cx, cy - g * 1.4f); lineTo(cx + g * 1.3f, cy - g * 0.1f)
    }
    drawPath(roof, Ink.copy(alpha = 0.88f), style = Stroke(width = size.width * 0.02f, cap = StrokeCap.Round))
    drawRect(Ink.copy(alpha = 0.88f), Offset(cx - g * 0.8f, cy - g * 0.1f), Size(g * 1.6f, g * 1.2f))
}

@Composable
internal fun AutomixDiagram(enabled: Boolean) {
    val u = designUnit()
    val accent = settingsAccent()
    val t by animateFloatAsState(if (enabled) 1f else 0f, tween(420), label = "automix-diagram")
    Column(Modifier.fillMaxWidth().padding(horizontal = u * 28f, vertical = u * 24f)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2.6f)
                .clip(remember(u) { RoundedCornerShape(u * 26f) })
                .background(Color.White.copy(alpha = 0.09f))
                .padding(u * 22f),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val laneH = h * 0.36f
                val overlapStart = w * lerpF(0.55f, 0.42f, t)
                val overlapEnd = w * lerpF(0.75f, 0.78f, t)
                val barW = w * 0.012f
                val step = w * 0.026f
                var x = 0f
                var i = 0
                while (x < w) {
                    val env = 0.45f + 0.4f * abs(sin(i * 0.9f)) * 0.8f
                    val aFade = 1f - ((x - overlapStart) / (overlapEnd - overlapStart)).coerceIn(0f, 1f)
                    val bFade = ((x - overlapStart) / (overlapEnd - overlapStart)).coerceIn(0f, 1f)
                    if (x < overlapEnd) {
                        val bh = laneH * env * aFade.coerceAtLeast(0.06f)
                        drawRoundRect(Ink.copy(alpha = 0.58f * (0.35f + 0.65f * aFade)), Offset(x, laneH - bh), Size(barW, bh), CornerRadius(barW / 2))
                    }
                    if (x > overlapStart) {
                        val bh = laneH * env * bFade.coerceAtLeast(0.06f)
                        drawRoundRect(accent.copy(alpha = 0.92f * (0.35f + 0.65f * bFade)), Offset(x, h - bh), Size(barW, bh), CornerRadius(barW / 2))
                    }
                    x += step
                    i++
                }
                drawRoundRect(Ink.copy(alpha = 0.12f), Offset(overlapStart, 0f), Size(overlapEnd - overlapStart, h), CornerRadius(w * 0.02f))
                val beat = w * 0.06f
                var bx = overlapStart
                while (bx <= overlapEnd) {
                    drawLine(Ink.copy(alpha = 0.82f), Offset(bx, laneH * 1.02f), Offset(bx, laneH * 1.22f), strokeWidth = w * 0.006f)
                    val bx2 = bx + beat * 0.5f * (1f - t)
                    drawLine(accent, Offset(bx2, h - laneH * 1.22f), Offset(bx2, h - laneH * 1.02f), strokeWidth = w * 0.006f)
                    if (t > 0.5f) drawLine(Ink.copy(alpha = 0.45f * t), Offset(bx, laneH * 1.22f), Offset(bx2, h - laneH * 1.22f), strokeWidth = w * 0.003f)
                    bx += beat
                }
            }
        }
    }
}

private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

@Composable
internal fun SmoothSkipDuration(seconds: Int, onChange: (Int) -> Unit) {
    val u = designUnit()
    val accent = settingsAccent()
    var shown by remember(seconds) { mutableFloatStateOf(seconds.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = u * 30f, vertical = u * 22f)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Durée du fondu",
                color = Color.White,
                modifier = Modifier.weight(1f),
                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(40f), lineHeight = designSp(48f)),
            )
            Text(
                text = "${shown.toInt()} s",
                color = Color.White.copy(alpha = 0.72f),
                style = TextStyle(
                    fontFamily = AuraFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = designSp(34f),
                    fontFeatureSettings = TABULAR_NUMBERS,
                ),
            )
        }
        Slider(
            value = shown,
            onValueChange = { shown = it },
            onValueChangeFinished = { onChange(shown.toInt()) },
            valueRange = MIN_SMOOTH_SKIP_SECONDS.toFloat()..MAX_SMOOTH_SKIP_SECONDS.toFloat(),
            steps = MAX_SMOOTH_SKIP_SECONDS - MIN_SMOOTH_SKIP_SECONDS - 1,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = lerp(accent, Color.White, 0.25f),
                inactiveTrackColor = Color.White.copy(alpha = 0.20f),
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )
    }
}
