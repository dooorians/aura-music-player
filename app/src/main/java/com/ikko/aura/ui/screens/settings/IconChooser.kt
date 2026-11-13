package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.icons.AppIcon
import com.ikko.aura.ui.icons.IconSwitcher
import com.ikko.aura.ui.theme.AuraFontFamily

/** The icon of the app, chosen among the sixteen: round previews four by four, the one that is on ringed in white. */
@Composable
internal fun IconChooser() {
    val context = LocalContext.current
    val u = designUnit()
    var selected by remember { mutableStateOf(IconSwitcher.current(context)) }
    val label = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(24f), lineHeight = designSp(28f))
    Column(Modifier.fillMaxWidth().padding(horizontal = u * 28f, vertical = u * 24f), verticalArrangement = Arrangement.spacedBy(u * 24f)) {
        AppIcon.entries.chunked(4).forEach { rowIcons ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 20f)) {
                rowIcons.forEach { icon ->
                    val on = icon == selected
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                if (icon != selected) {
                                    selected = icon
                                    IconSwitcher.apply(context, icon)
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(u * 10f),
                    ) {
                        Image(
                            painter = painterResource(icon.preview),
                            contentDescription = stringResource(icon.label),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .then(if (on) Modifier.border(u * 5f, Color.White, CircleShape) else Modifier),
                        )
                        Text(
                            stringResource(icon.label), color = Color.White.copy(alpha = if (on) 0.95f else 0.55f), style = label,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
