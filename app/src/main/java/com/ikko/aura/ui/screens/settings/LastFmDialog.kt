package com.ikko.aura.ui.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.ikko.aura.lastfm.LastFm
import com.ikko.aura.ui.components.designSp
import com.ikko.aura.ui.theme.AuraFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LastFmDialog(lastFm: LastFm, onDismiss: () -> Unit) {
    var key by remember { mutableStateOf(lastFm.savedKey) }
    var secret by remember { mutableStateOf(lastFm.savedSecret) }
    var token by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val plain = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)

    LaunchedEffect(token) {
        val t = token ?: return@LaunchedEffect
        repeat(300) {
            val answer = lastFm.finishWebLogin(key, secret, t)
            when {
                answer.isFailure -> { status = "Échec : ${answer.exceptionOrNull()?.message}"; token = null; return@LaunchedEffect }
                answer.getOrNull() == true -> { onDismiss(); return@LaunchedEffect }
            }
            delay(2_000)
        }
        status = "Délai dépassé, recommence."
        token = null
    }

    SettingsGlassDialog(
        title = "Connecter Last.fm",
        subtitle = if (lastFm.hasBuiltInKey) {
            "Connecte-toi sur Last.fm dans le navigateur puis reviens ici."
        } else {
            "Renseigne ta clé d'API (last.fm/api/account/create) puis approuve l'accès."
        },
        onDismiss = onDismiss,
        actions = {
            SettingsPillButton(label = "Annuler", onClick = onDismiss, modifier = Modifier.weight(1f))
            SettingsPillButton(
                label = if (token == null) "Ouvrir" else "Rouvrir",
                primary = true,
                enabled = !working && key.isNotBlank() && secret.isNotBlank(),
                onClick = {
                    working = true
                    status = null
                    scope.launch {
                        lastFm.startWebLogin(key, secret)
                            .onSuccess { (t, url) ->
                                token = t
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }.onFailure { status = "Aucun navigateur trouvé."; token = null }
                            }
                            .onFailure { status = "Échec : ${it.message}" }
                        working = false
                    }
                },
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        if (!lastFm.hasBuiltInKey) {
            SettingsGlassTextField(
                value = key,
                onValueChange = { key = it.trim(); status = null },
                label = "Clé d'API",
                placeholder = "Clé Last.fm",
                enabled = token == null,
                keyboardOptions = plain,
            )
            SettingsGlassTextField(
                value = secret,
                onValueChange = { secret = it.trim(); status = null },
                label = "Secret partagé",
                placeholder = "Shared secret",
                enabled = token == null,
                keyboardOptions = plain,
            )
        }
        if (token != null) {
            Text(
                text = "En attente de validation sur Last.fm…",
                color = Color.White.copy(alpha = 0.78f),
                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(30f)),
            )
        }
        status?.let {
            Text(
                text = it,
                color = SettingsDangerColor,
                style = TextStyle(fontFamily = AuraFontFamily, fontWeight = FontWeight.SemiBold, fontSize = designSp(30f)),
            )
        }
    }
}
