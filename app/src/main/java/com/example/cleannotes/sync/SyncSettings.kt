package com.example.cleannotes.sync

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun SyncSettings() {
    val context = LocalContext.current
    var urls by remember { mutableStateOf(SyncEngine.configuredUrls(context)) }
    var code by remember { mutableStateOf("") }
    val status by SyncEngine.status.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Sincronización web", style = MaterialTheme.typography.titleLarge)
        Text(
            "Conecta tus notas al servidor por Tailscale o Wi-Fi local. Si hay cambios simultáneos, se conserva una copia del conflicto.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
            value = urls,
            onValueChange = { urls = it },
            label = { Text("Dirección del servidor") },
            placeholder = { Text("http://100.x.x.x:8086") },
            supportingText = {
                Text("Puedes añadir la dirección LAN en una segunda línea como alternativa.")
            },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.filter(Char::isDigit).take(8) },
            label = { Text("Código de vinculación de la web") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { SyncEngine.pair(context, urls, code) },
                enabled = code.length == 8 && urls.isNotBlank(),
            ) {
                Text("Vincular")
            }
            OutlinedButton(onClick = { SyncEngine.request(context) }) { Text("Sincronizar") }
        }
        Text(status, style = MaterialTheme.typography.bodySmall)
        Text(
            "Automática cada 20 segundos con la app abierta y fuera del editor. En segundo plano depende de Android (mínimo 15 minutos).",
            style = MaterialTheme.typography.bodySmall,
        )
        if (SyncEngine.configured(context))
            TextButton(onClick = { SyncEngine.disconnect(context) }) {
                Text("Desvincular sin borrar notas")
            }
    }
}
