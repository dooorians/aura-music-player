package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.ikko.aura.listenbrainz.ListenBrainz
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.theme.AuraFontFamily
import kotlinx.coroutines.launch

@Composable
fun ListenBrainzDialog(listenBrainz: ListenBrainz, onDismiss: () -> Unit) {
    var token by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val plain = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)

    SettingsGlassDialog(
        title = "Connecter ListenBrainz",
        subtitle = "Copie ton jeton sur listenbrainz.org/settings et colle-le ci-dessous.",
        onDismiss = onDismiss,
        actions = {
            SettingsPillButton(label = "Annuler", onClick = onDismiss, modifier = Modifier.weight(1f))
            SettingsPillButton(
                label = if (working) "Connexion…" else "Connecter",
                primary = true,
                enabled = !working && token.isNotBlank(),
                onClick = {
                    working = true
                    status = null
                    scope.launch {
                        listenBrainz.connect(token)
                            .onSuccess { onDismiss() }
                            .onFailure { status = "Échec : ${it.message}" }
                        working = false
                    }
                },
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        SettingsGlassTextField(
            value = token,
            onValueChange = { token = it.trim(); status = null },
            label = "Jeton personnel",
            placeholder = "Coller le jeton",
            enabled = !working,
            isPassword = true,
            keyboardOptions = plain,
        )
        status?.let {
            Text(
                text = it,
                color = SettingsDangerColor,
                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(30f)),
            )
        }
    }
}
