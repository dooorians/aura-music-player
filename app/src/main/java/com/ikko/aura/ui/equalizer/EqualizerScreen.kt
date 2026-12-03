package com.ikko.aura.ui.equalizer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ikko.aura.core.audio.dsp.IsoBands
import com.ikko.aura.ui.components.GlassMenu
import com.ikko.aura.ui.components.GlassMenuItem
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.components.glassMenuAnchor
import com.ikko.aura.ui.components.rememberGlassMenuState
import com.ikko.aura.ui.screens.settings.ChevronTrailing
import com.ikko.aura.ui.screens.settings.LocalSettingsRise
import com.ikko.aura.ui.screens.settings.SettingsDangerColor
import com.ikko.aura.ui.screens.settings.SettingsDivider
import com.ikko.aura.ui.screens.settings.SettingsGlassDialog
import com.ikko.aura.ui.screens.settings.SettingsGlassTextField
import com.ikko.aura.ui.screens.settings.SettingsGroup
import com.ikko.aura.ui.screens.settings.SettingsHeader
import com.ikko.aura.ui.screens.settings.SettingsPillButton
import com.ikko.aura.ui.screens.settings.SettingsRise
import com.ikko.aura.ui.screens.settings.SettingsRow
import com.ikko.aura.ui.screens.settings.SettingsSwitchRow
import com.ikko.aura.ui.screens.settings.settingsAccent
import com.ikko.aura.ui.screens.settings.settingsPageBody
import com.ikko.aura.ui.theme.AuraFontFamily
import com.ikko.aura.ui.theme.CupertinoIcons
import com.ikko.aura.ui.theme.LocalPlayerPillHeight
import com.ikko.aura.ui.theme.TABULAR_NUMBERS
import java.util.Locale

@Composable
fun EqualizerScreen(
    navController: NavHostController,
    viewModel: EqualizerViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val accent = settingsAccent()
    val u = designUnit()
    val presetMenu = rememberGlassMenuState()
    var dialog by rememberSaveable { mutableStateOf<EqDialog?>(null) }
    val rise = remember { SettingsRise() }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalSettingsRise provides rise) {
            Column(Modifier.fillMaxSize().settingsPageBody().verticalScroll(rememberScrollState(), flingBehavior = com.ikko.aura.ui.components.rememberGlideFling())) {
                SettingsHeader("Égaliseur", subtitle = "DSP 32 bits · AutoEq & R128", onBack = { navController.popBackStack() })

                SettingsGroup {
                    SettingsSwitchRow(
                        title = "Égaliseur",
                        summary = if (ui.enabled) "Traitement actif" else "Désactivé",
                        checked = ui.enabled,
                        onCheckedChange = viewModel::setEnabled,
                    )
                    SettingsDivider()
                    SettingsRow(
                        title = "Préréglage",
                        summary = ui.profileName ?: "Personnalisé",
                        onClick = presetMenu::open,
                        trailing = {
                            Box(Modifier.glassMenuAnchor(presetMenu)) {
                                ChevronTrailing()
                            }
                        },
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        title = "Normalisation (R128)",
                        summary = "Cible : ${formatLufs(ui.targetLufs)}",
                        checked = ui.normalizationEnabled,
                        onCheckedChange = viewModel::setNormalization,
                    )
                }

                SettingsGroup(title = "Réponse en fréquence") {
                    Column(Modifier.padding(horizontal = u * 28f, vertical = u * 24f)) {
                        ui.parametric?.let { filters ->
                            Text(
                                text = "AutoEq · ${filters.size} filtres",
                                color = lerp(accent, Color.White, 0.30f),
                                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(30f)),
                                modifier = Modifier.padding(bottom = u * 12f),
                            )
                        }
                        FrequencyResponseGraph(
                            bands = viewModel.bands,
                            parametric = ui.parametric,
                            active = ui.enabled,
                            accent = accent,
                            modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(u * 22f)),
                        )
                    }
                }

                SettingsGroup(
                    title = "Bandes",
                    footer = "Glisse pour ajuster · double-tap pour remettre à 0 dB.",
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = u * 12f, vertical = u * 28f),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        for (band in 0 until IsoBands.COUNT) {
                            BandSlider(
                                label = IsoBands.LABELS[band],
                                gain = viewModel.bands.gains[band],
                                accent = accent,
                                active = ui.enabled && ui.parametric == null,
                                onDragStart = { viewModel.onBandDragStart(band) },
                                onChange = { viewModel.onBandChange(band, it) },
                                onDragEnd = { viewModel.onBandDragEnd(band) },
                                onReset = { viewModel.resetBand(band) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(start = u * 28f, end = u * 28f, bottom = u * 28f),
                        horizontalArrangement = Arrangement.spacedBy(u * 16f),
                    ) {
                        SettingsPillButton(
                            label = "À plat",
                            icon = CupertinoIcons.Refresh,
                            onClick = viewModel::resetFlat,
                            modifier = Modifier.weight(1f),
                        )
                        SettingsPillButton(
                            label = "Sauver",
                            primary = true,
                            onClick = { dialog = EqDialog.Save },
                            modifier = Modifier.weight(1f),
                        )
                        SettingsPillButton(
                            label = "AutoEq",
                            onClick = { dialog = EqDialog.AutoEq },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                SettingsGroup(title = "Préampli & limiteur") {
                    SettingsSwitchRow(
                        title = "Préampli auto",
                        summary = if (ui.autoPreamp) "Compensation : ${formatDb(ui.headroomDb)}" else "Désactivé",
                        checked = ui.autoPreamp,
                        onCheckedChange = viewModel::setAutoPreamp,
                    )
                    SettingsDivider()
                    LabelledSlider(
                        title = "Préampli manuel",
                        value = ui.preampDb,
                        valueLabel = formatDb(ui.preampDb),
                        range = -12f..12f,
                        steps = 47,
                        onChange = viewModel::setPreamp,
                    )
                    if (ui.normalizationEnabled) {
                        SettingsDivider()
                        LabelledSlider(
                            title = "Loudness cible",
                            value = ui.targetLufs,
                            valueLabel = formatLufs(ui.targetLufs),
                            range = -23f..-8f,
                            steps = 14,
                            onChange = viewModel::setTargetLufs,
                        )
                    }
                }

                ui.bluetoothDevice?.let { device ->
                    val saved = ui.profileId != null
                    SettingsGroup(title = "Bluetooth") {
                        SettingsSwitchRow(
                            title = "Lier à « $device »",
                            summary = when {
                                ui.deviceProfileId != null -> "${profileName(ui, ui.deviceProfileId)} auto"
                                saved -> "Appliquer « ${ui.profileName} »"
                                else -> "Enregistre d'abord ce profil"
                            },
                            checked = ui.deviceProfileId != null,
                            onCheckedChange = { if (saved || !it) viewModel.setDeviceAssociation(it) },
                        )
                    }
                }

                if (ui.customProfiles.isNotEmpty()) {
                    SettingsGroup(title = "Profils enregistrés") {
                        ui.customProfiles.forEachIndexed { i, profile ->
                            if (i > 0) SettingsDivider()
                            SettingsRow(
                                title = profile.name,
                                summary = if (profile.isParametric) "AutoEq · ${profile.parametric!!.size} filtres" else "10 bandes",
                                onClick = { viewModel.applyProfile(profile) },
                                trailing = {
                                    Box(
                                        Modifier.size(36.dp).clip(CircleShape).clickable { viewModel.deleteProfile(profile.id) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(CupertinoIcons.Delete, "Supprimer ${profile.name}", tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(20.dp))
                                    }
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(LocalPlayerPillHeight.current + u * 64f))
            }
        }

        GlassMenu(presetMenu, width = 250.dp) {
            (ui.builtInProfiles + ui.customProfiles).forEach { profile ->
                GlassMenuItem(
                    label = profile.name,
                    selected = profile.id == ui.profileId,
                    onClick = {
                        viewModel.applyProfile(profile)
                        presetMenu.close()
                    },
                )
            }
        }

        when (dialog) {
            EqDialog.Save -> EqTextDialog(
                title = "Enregistrer le profil",
                namePlaceholder = "Nom du profil",
                initialName = ui.profileName.takeIf { ui.profileId?.startsWith("custom:") == true }.orEmpty(),
                onDismiss = { dialog = null },
                onConfirm = { name, _ ->
                    viewModel.saveAs(name)
                    true
                },
            )
            EqDialog.AutoEq -> EqTextDialog(
                title = "Importer AutoEq",
                namePlaceholder = "Nom (ex. modèle du casque)",
                bodyPlaceholder = "Coller ParametricEQ.txt\n\nPreamp: -6.2 dB\nFilter 1: ON LSC Fc 105 Hz Gain 6.0 dB Q 0.70",
                onDismiss = { dialog = null },
                onConfirm = { name, body -> viewModel.importAutoEq(name, body) },
            )
            null -> Unit
        }
    }
}

private enum class EqDialog { Save, AutoEq }

private fun profileName(ui: EqualizerUiState, id: String?): String =
    (ui.builtInProfiles + ui.customProfiles).firstOrNull { it.id == id }?.name ?: "Ce profil"

private fun formatDb(db: Float): String =
    if (kotlin.math.abs(db) < 0.05f) "0 dB" else String.format(Locale.FRANCE, "%+.1f dB", db).replace('-', '−')

private fun formatLufs(lufs: Float): String = String.format(Locale.FRANCE, "%.0f LUFS", lufs).replace('-', '−')

@Composable
private fun LabelledSlider(
    title: String,
    value: Float,
    valueLabel: String,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
) {
    val u = designUnit()
    val accent = settingsAccent()
    Column(Modifier.fillMaxWidth().padding(horizontal = u * 30f, vertical = u * 22f)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                color = Color.White,
                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = designSp(40f), lineHeight = designSp(48f)),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueLabel,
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
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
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

@Composable
private fun EqTextDialog(
    title: String,
    namePlaceholder: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, body: String) -> Boolean,
    initialName: String = "",
    bodyPlaceholder: String? = null,
) {
    var name by remember { mutableStateOf(initialName) }
    var body by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val canConfirm = if (bodyPlaceholder != null) body.isNotBlank() else name.isNotBlank()

    SettingsGlassDialog(
        title = title,
        onDismiss = onDismiss,
        actions = {
            SettingsPillButton(label = "Annuler", onClick = onDismiss, modifier = Modifier.weight(1f))
            SettingsPillButton(
                label = "Valider",
                primary = true,
                enabled = canConfirm,
                onClick = {
                    if (onConfirm(name, body)) onDismiss() else error = true
                },
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        SettingsGlassTextField(
            value = name,
            onValueChange = { name = it },
            label = "Nom",
            placeholder = namePlaceholder,
            singleLine = true,
        )
        if (bodyPlaceholder != null) {
            SettingsGlassTextField(
                value = body,
                onValueChange = { body = it; error = false },
                label = "Filtres AutoEq",
                placeholder = bodyPlaceholder,
                singleLine = false,
            )
        }
        if (error) {
            Text(
                text = "Aucun filtre AutoEq reconnu dans ce texte.",
                color = SettingsDangerColor,
                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(30f)),
            )
        }
    }
}
