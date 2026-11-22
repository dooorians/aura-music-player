package com.ikko.aura.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ikko.aura.listenbrainz.ListenBrainz
import kotlinx.coroutines.launch

/**
 * Connects a ListenBrainz account with its token, copied from listenbrainz.org/settings and pasted here. The token is checked with
 * ListenBrainz and kept on the device only; there is no password and no key of the app's own.
 */
@Composable
fun ListenBrainzDialog(listenBrainz: ListenBrainz, onDismiss: () -> Unit) {
    var token by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val plain = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Se connecter à ListenBrainz") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Ouvre listenbrainz.org/settings, copie ton jeton d'utilisateur et colle-le ici. Il reste sur ce téléphone.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    token, { token = it.trim(); status = null },
                    label = { Text("Jeton ListenBrainz") }, singleLine = true, enabled = !working,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = plain, modifier = Modifier.fillMaxWidth(),
                )
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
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
            ) { Text("Connecter") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
