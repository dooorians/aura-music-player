package com.ikko.aura.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

private val LocalGroupJelly = compositionLocalOf<WispJelly?> { null }

/**
 * Buttons gathered in one capsule of glass (the glass of the buttons, in one piece): a hairline between them, and the swell and the light of a touch for
 * the capsule as a whole. Its members are [GroupButton]s and [GroupDivider]s.
 */
@Composable
fun GlassButtonGroup(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val jelly = rememberWispJelly()
    val u = designUnit()
    // The glass is 96 high (the search bar's height); the buttons' touch zones are 120 high, so they reach a little above and below it.
    Box(modifier) {
        Box(
            Modifier
                .matchParentSize()
                .padding(vertical = u * 12f)
                // Frosted as the search bar beside it is: what is behind it blurred wide and saturated under a light veil, no lens.
                .wispJellyDeform(jelly)
                .liquidGlass(CircleShape, dropShadow = false, edge = false, lensScale = 0f, frost = true),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalGroupJelly provides jelly) { content() }
        }
    }
}

/** A button of a [GlassButtonGroup]: 120 design px square (its touch zone; the glass around it is 96 high), no glass of its own (the capsule's), the touch of the capsule. */
@Composable
fun GroupButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val u = designUnit()
    val jelly = LocalGroupJelly.current
    Box(
        modifier = modifier
            .size(u * 120f, u * 120f)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { if (enabled) { onClick(); true } else false }
            }
            .then(if (jelly != null) Modifier.wispGlassTouch(jelly, enabled, onClick) else Modifier),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** The hairline between two buttons of a [GlassButtonGroup]. */
@Composable
fun GroupDivider() {
    val u = designUnit()
    Box(Modifier.width(u * 2f).height(u * 48f).background(Color.White.copy(alpha = 0.14f)))
}
