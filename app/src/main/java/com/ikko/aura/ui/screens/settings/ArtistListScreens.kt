package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.data.rememberArtistImage
import com.ikko.aura.navigation.AuraDestination
import com.ikko.aura.ui.components.AlbumArt
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.wispGlassButton
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.rememberListInk
import com.ikko.aura.viewmodel.RecoSettingsViewModel

@Composable
fun LikedArtistsScreen(navController: NavHostController, vm: RecoSettingsViewModel = hiltViewModel()) {
    val seeds = vm.seeds.collectAsStateWithLifecycle().value
    ArtistListPage(
        title = "Artistes aimés",
        subtitle = if (seeds.isEmpty()) "Aucun artiste sélectionné" else "${seeds.size} artiste${if (seeds.size > 1) "s" else ""}",
        empty = "Aucun artiste sélectionné pour l'instant.",
        entries = seeds.map { ArtistEntry(it, it) },
        removeLabel = "Retirer",
        onRemove = { entry -> vm.setSeeds(seeds.filterNot { it == entry.id }) },
        onAddRoute = AuraDestination.TastePicker.route,
        onAdd = { navController.navigate(AuraDestination.TastePicker.route) },
        addLabel = "Choisir d'autres artistes",
        onBack = { navController.popBackStack() },
    )
}

@Composable
fun BlockedArtistsScreen(navController: NavHostController, vm: RecoSettingsViewModel = hiltViewModel()) {
    val blocked = vm.blocked.collectAsStateWithLifecycle().value
    ArtistListPage(
        title = "Artistes bloqués",
        subtitle = if (blocked.isEmpty()) "Aucun artiste bloqué" else "${blocked.size} exclu${if (blocked.size > 1) "s" else ""}",
        empty = "Aucun artiste bloqué. Maintiens un artiste dans tes recommandations pour le masquer.",
        entries = blocked.map { ArtistEntry(it.key, it.name) },
        removeLabel = "Débloquer",
        onRemove = { entry -> vm.unblock(entry.id) },
        onBack = { navController.popBackStack() },
    )
}

private data class ArtistEntry(val id: String, val name: String)

@Composable
private fun ArtistListPage(
    title: String,
    subtitle: String,
    empty: String,
    entries: List<ArtistEntry>,
    removeLabel: String,
    onRemove: (ArtistEntry) -> Unit,
    onAddRoute: String? = null,
    onAdd: (() -> Unit)? = null,
    addLabel: String = "",
    onBack: () -> Unit,
) {
    val u = designUnit()
    val ink = rememberListInk()

    SettingsPageScaffold(title = title, subtitle = subtitle, onBack = onBack) {
        SettingsGroup {
            if (entries.isEmpty()) {
                Text(
                    text = empty,
                    color = ink.secondary,
                    style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Medium, fontSize = designSp(32f), lineHeight = designSp(42f)),
                    modifier = Modifier.padding(u * 30f),
                )
            }
            entries.forEachIndexed { i, entry ->
                if (i > 0) SettingsDivider()
                ArtistRow(entry, removeLabel) { onRemove(entry) }
            }
            if (onAdd != null) {
                if (entries.isNotEmpty()) SettingsDivider()
                SettingsRow(
                    title = addLabel,
                    icon = CupertinoIcons.Person,
                    tripRoute = onAddRoute,
                    onClick = onAdd,
                    trailing = { ChevronTrailing() },
                )
            }
        }
    }
}

@Composable
private fun ArtistRow(entry: ArtistEntry, removeLabel: String, onRemove: () -> Unit) {
    val u = designUnit()
    val photo = rememberArtistImage(entry.name)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = u * 30f, vertical = u * 22f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 24f),
    ) {
        Box(Modifier.size(u * 108f).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Text(
                text = entry.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#",
                color = Color(0xFFD6D6DF),
                fontFamily = AuraFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = designSp(44f),
            )
            photo?.let {
                AlbumArt(
                    uri = it,
                    contentDescription = entry.name,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxSize(),
                    targetSizeDp = u * 108f,
                    cacheKey = it.toString(),
                )
            }
        }
        Text(
            text = entry.name,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(40f), lineHeight = designSp(48f)),
        )
        Box(
            Modifier.size(u * 84f).wispGlassButton(CircleShape, onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(CupertinoIcons.Close, removeLabel, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(u * 36f))
        }
    }
}
