package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.RecoSettingsViewModel

/** Visual profile of what the recommendation engine learned, using Settings' unified light frosted glass. */
@Composable
fun TasteProfileScreen(navController: NavHostController, vm: RecoSettingsViewModel = hiltViewModel()) {
    val summary = vm.profileSummary.collectAsStateWithLifecycle().value
    val u = designUnit()
    val ink = rememberListInk()

    SettingsPageScaffold(
        title = "Ton profil",
        subtitle = "Ce que les recommandations ont appris",
        onBack = { navController.popBackStack() },
    ) {
        val s = summary
        if (s == null) {
            SettingsGroup {
                Text(
                    text = "Lecture du profil…",
                    color = ink.secondary,
                    style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(34f)),
                    modifier = Modifier.padding(u * 30f),
                )
            }
        } else {
            WeightedBlockGroup(
                title = "Tes artistes",
                items = s.topArtists.map { (n, w) -> n to w.toFloat() },
            )
            WeightedBlockGroup(
                title = "Tes styles",
                items = s.genres.map { (n, w) -> n to w.toFloat() },
            )
            WeightedBlockGroup(
                title = "Tes décennies",
                items = s.decades.map { (y, w) -> "${y}s" to w.toFloat() },
            )
        }
    }
}

@Composable
private fun WeightedBlockGroup(title: String, items: List<Pair<String, Float>>) {
    val u = designUnit()
    val ink = rememberListInk()
    val accent = settingsAccent()
    val brightAccent = remember(accent) { lerp(accent, Color.White, 0.34f) }
    val maxWeight = remember(items) { (items.maxOfOrNull { it.second } ?: 1f).coerceAtLeast(0.01f) }

    SettingsGroup(title = title) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = u * 30f, vertical = u * 26f),
            verticalArrangement = Arrangement.spacedBy(u * 20f),
        ) {
            if (items.isEmpty()) {
                Text(
                    text = "Aucune donnée pour l'instant",
                    color = ink.secondary,
                    style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Medium, fontSize = designSp(32f)),
                )
            } else {
                items.forEachIndexed { idx, (name, weight) ->
                    val pct = (weight * 100f).toInt().coerceIn(0, 100)
                    val frac = (weight / maxWeight).coerceIn(0.08f, 1f)
                    Column(verticalArrangement = Arrangement.spacedBy(u * 8f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = name,
                                color = ink.title,
                                style = TextStyle(
                                    fontFamily = AuraFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = designSp(36f),
                                    lineHeight = designSp(44f),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(u * 16f))
                            Text(
                                text = "$pct %",
                                color = if (idx == 0) brightAccent else ink.secondary,
                                style = TextStyle(
                                    fontFamily = AuraFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = designSp(32f),
                                    fontFeatureSettings = TABULAR_NUMBERS,
                                ),
                            )
                        }
                        Canvas(Modifier.fillMaxWidth().height(u * 14f)) {
                            val r = size.height * 0.5f
                            drawRoundRect(Color.White.copy(alpha = 0.09f), size = size, cornerRadius = CornerRadius(r, r))
                            val fw = (size.width * frac).coerceAtLeast(size.height)
                            val c0 = if (idx == 0) accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.18f)
                            val c1 = if (idx == 0) brightAccent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.44f)
                            drawRoundRect(
                                brush = Brush.horizontalGradient(listOf(c0, c1), endX = fw),
                                size = Size(fw, size.height),
                                cornerRadius = CornerRadius(r, r),
                            )
                        }
                    }
                }
            }
        }
    }
}
