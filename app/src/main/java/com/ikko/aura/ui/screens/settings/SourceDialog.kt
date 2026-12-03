package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.ikko.aura.source.remote.RemoteKind
import com.ikko.aura.source.remote.SourceConfigEntity
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.components.designUnit
import com.ikko.aura.ui.theme.AuraFontFamily
import kotlinx.coroutines.launch

@Composable
fun SourceDialog(
    initial: SourceConfigEntity?,
    onDismiss: () -> Unit,
    onTest: suspend (RemoteKind, String, String, String) -> String?,
    onSave: (RemoteKind, String, String, String, String) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val kind = RemoteKind.SUBSONIC
    val u = designUnit()
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.baseUrl.orEmpty()) }
    var user by remember { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var statusOk by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val canSave = url.isNotBlank() && user.isNotBlank() && (initial != null || password.isNotEmpty())

    SettingsGlassDialog(
        title = if (initial == null) "Ajouter un serveur" else "Modifier le serveur",
        subtitle = "${kind.label} · ${kind.hint}",
        onDismiss = onDismiss,
        actions = {
            SettingsPillButton(label = "Annuler", onClick = onDismiss, modifier = Modifier.weight(1f))
            SettingsPillButton(
                label = "Enregistrer",
                primary = true,
                enabled = canSave,
                onClick = { onSave(kind, name, url, user, password) },
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        SettingsGlassTextField(
            value = name,
            onValueChange = { name = it },
            label = "Nom (facultatif)",
            placeholder = "Mon Navidrome",
        )
        SettingsGlassTextField(
            value = url,
            onValueChange = { url = it; status = null },
            label = "Adresse du serveur",
            placeholder = "http://192.168.1.20:4533",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
        )
        SettingsGlassTextField(
            value = user,
            onValueChange = { user = it; status = null },
            label = "Utilisateur",
            placeholder = "Identifiant",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        )
        SettingsGlassTextField(
            value = password,
            onValueChange = { password = it; status = null },
            label = if (initial == null) "Mot de passe" else "Mot de passe (vide : inchangé)",
            placeholder = "••••••••",
            isPassword = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        )
        status?.let {
            Text(
                text = it,
                color = if (statusOk) Color(0xFF7BE89A) else SettingsDangerColor,
                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(30f)),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(u * 16f),
        ) {
            SettingsPillButton(
                label = if (testing) "Test…" else "Tester",
                enabled = !testing && url.isNotBlank() && user.isNotBlank() && password.isNotEmpty(),
                onClick = {
                    testing = true
                    status = "Test de connexion…"
                    statusOk = true
                    scope.launch {
                        val error = onTest(kind, url, user, password)
                        statusOk = error == null
                        status = if (error == null) "Connexion réussie" else "Échec : $error"
                        testing = false
                    }
                },
                modifier = Modifier.weight(1f),
            )
            if (onDelete != null) {
                SettingsPillButton(
                    label = "Supprimer",
                    danger = true,
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
