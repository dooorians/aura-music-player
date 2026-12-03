package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ikko.aura.ai.deck.WispDeck
import com.ikko.aura.ai.slm.SlmModelState
import com.ikko.aura.ui.components.designUnit
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class WispDeckSettingsViewModel @Inject constructor(val deck: WispDeck) : ViewModel()

@Composable
internal fun WispDeckPage(vm: WispDeckSettingsViewModel = hiltViewModel()) {
    val deck = vm.deck
    val enabled by deck.enabled.collectAsStateWithLifecycle()
    val model by deck.model.collectAsStateWithLifecycle()
    val engine by deck.engineAvailable.collectAsStateWithLifecycle()
    val u = designUnit()
    val accent = settingsAccent()

    SettingsGroup(
        title = "Assistant local",
        footer = when {
            engine == false -> "Le moteur local n'est pas disponible sur cet appareil."
            enabled -> "Accessible depuis Playlists. Fonctionne 100 % hors-ligne."
            else -> "Télécharge le modèle local (${deck.modelSizeMb} Mo) une seule fois."
        },
    ) {
        SettingsSwitchRow(
            title = "Wisp Deck",
            summary = "Crée une playlist à partir d'une phrase",
            checked = enabled,
            onCheckedChange = { on -> if (engine != false || !on) { if (on) deck.enable() else deck.disable() } },
        )
    }

    if (enabled) {
        SettingsGroup(title = "Modèle local") {
            val (summary, action) = when (val m = model) {
                is SlmModelState.Installed -> "Prêt · ${deck.modelSizeMb} Mo" to null
                is SlmModelState.Downloading -> (if (m.verifying) "Vérification…" else "Téléchargement · ${((m.fraction ?: 0f) * 100).toInt()} %") to "Annuler"
                is SlmModelState.Failed -> m.reason to "Réessayer"
                SlmModelState.Missing -> "Non téléchargé" to "Télécharger"
            }
            SettingsRow(
                title = deck.modelName,
                summary = summary,
                trailing = action?.let { label ->
                    {
                        SettingsPillButton(
                            label = label,
                            primary = label != "Annuler",
                            danger = label == "Annuler",
                            onClick = { if (label == "Annuler") deck.disable() else deck.fetch() },
                        )
                    }
                },
            )
            if (model is SlmModelState.Downloading) {
                val fraction = (model as SlmModelState.Downloading).fraction ?: 0f
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = u * 30f, vertical = u * 20f)
                        .height(u * 14f)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
                            .height(u * 14f)
                            .clip(CircleShape)
                            .background(lerp(accent, Color.White, 0.25f)),
                    )
                }
            }
        }
    }
}
