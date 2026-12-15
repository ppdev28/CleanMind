package com.example.cleannotes.sync

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
fun SyncSettings() {
    val context = LocalContext.current
    var urls by rememberSaveable { mutableStateOf(SyncEngine.configuredUrls(context)) }
    var code by rememberSaveable { mutableStateOf("") }
    var scanMessage by rememberSaveable { mutableStateOf("") }
    var scanFailed by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents
        if (raw != null) scope.launch {
            withContext(Dispatchers.IO) { runCatching { decodePairingQr(raw) } }
                .onSuccess { pairing ->
                    urls = pairing.urls.joinToString("\n")
                    code = pairing.code
                    scanFailed = false
                    scanMessage = "QR leído. Revisa las direcciones y pulsa Vincular."
                }
                .onFailure {
                    scanFailed = true
                    scanMessage = it.message ?: "El QR de vinculación no es válido."
                }
        }
    }
    val status by SyncEngine.status.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Sincronización web", style = MaterialTheme.typography.titleLarge)
        Text(
            "Conecta tus notas al servidor por Tailscale o Wi-Fi local. Si hay cambios simultáneos, se conserva una copia del conflicto.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            OutlinedButton(
                onClick = {
                    scanMessage = ""
                    scanner.launch(
                        ScanOptions()
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setPrompt("Escanea el QR de Clean Mind Web")
                            .setBeepEnabled(false)
                            .setOrientationLocked(false),
                    )
                },
            ) {
                Text("Escanear QR")
            }
        }
        if (scanMessage.isNotEmpty())
            Text(
                scanMessage,
                style = MaterialTheme.typography.bodySmall,
                color = if (scanFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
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
                onClick = {
                    scanMessage = ""
                    SyncEngine.pair(context, urls, code)
                },
                enabled = code.matches(Regex("[0-9]{8}")) && urls.isNotBlank(),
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
