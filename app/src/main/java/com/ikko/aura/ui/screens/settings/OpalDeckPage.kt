package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ikko.aura.ai.deck.OpalDeck
import com.ikko.aura.ai.slm.SlmModelState
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.rememberPlayerAccent
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class OpalDeckSettingsViewModel @Inject constructor(val deck: OpalDeck) : ViewModel()

/** The Opal Deck page of the settings: the switch (which also fetches the model), and where the model stands. */
@Composable
internal fun OpalDeckPage(vm: OpalDeckSettingsViewModel = hiltViewModel()) {
    val deck = vm.deck
    val enabled by deck.enabled.collectAsStateWithLifecycle()
    val model by deck.model.collectAsStateWithLifecycle()
    val engine by deck.engineAvailable.collectAsStateWithLifecycle()
    val u = designUnit()
    val accent = rememberPlayerAccent()
    SettingsGroup(
        title = "Assistant",
        footer = when {
            engine == false -> "Le moteur local n'est pas disponible sur cet appareil : Opal Deck ne peut pas être activé."
            enabled -> "Une icône apparaît dans Playlists. Tout est calculé sur ton téléphone, sans interrompre la musique."
            else -> "Désactivé : l'icône n'est pas dans Playlists. L'activer télécharge le modèle (${deck.modelSizeMb} Mo), une seule fois."
        },
    ) {
        SettingsSwitchRow(
            title = "Opal Deck",
            summary = "Compose une playlist à partir d'une phrase",
            detail = "Décris une ambiance ou un tempo : la playlist est composée avec ta bibliothèque, par un petit modèle qui tourne sur ton téléphone. " +
                "Le désactiver supprime le modèle et libère sa place.",
            checked = enabled,
            onCheckedChange = { on -> if (engine != false || !on) { if (on) deck.enable() else deck.disable() } },
        )
    }
    if (enabled) {
        SettingsGroup(title = "Modèle local") {
            val name = deck.modelName
            val (summary, action) = when (val m = model) {
                is SlmModelState.Installed -> "Prêt · ${deck.modelSizeMb} Mo" to null
                is SlmModelState.Downloading -> (if (m.verifying) "Vérification du fichier…" else "Téléchargement… ${((m.fraction ?: 0f) * 100).toInt()} %") to "Annuler"
                is SlmModelState.Failed -> "${m.reason}" to "Réessayer"
                SlmModelState.Missing -> "Pas encore sur le téléphone" to "Télécharger"
            }
            SettingsRow(
                title = name, summary = summary,
                trailing = action?.let { label ->
                    {
                        Box(
                            Modifier
                                .height(u * 76f)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.22f))
                                .clickable { if (label == "Annuler") deck.disable() else deck.fetch() }
                                .padding(horizontal = u * 34f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, color = accent, style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(32f), lineHeight = designSp(40f)), maxLines = 1)
                        }
                    }
                },
            )
            if (model is SlmModelState.Downloading) {
                val fraction = (model as SlmModelState.Downloading).fraction ?: 0f
                Box(Modifier.fillMaxWidth().padding(horizontal = u * 28f, vertical = u * 20f).height(u * 10f).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))) {
                    Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(u * 10f).clip(CircleShape).background(accent))
                }
            }
        }
    }
}
