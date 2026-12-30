package com.example.cleannotes.presentation.ui.ai

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.cleannotes.ai.domain.AIRoutingMode
import com.example.cleannotes.ai.domain.AISettings
import com.example.cleannotes.presentation.ui.components.ContentSheet
import com.example.cleannotes.presentation.ui.components.ScreenTopBar
import com.example.cleannotes.presentation.ui.design.appSurface

private const val KEY_PAGE = "https://aistudio.google.com/apikey"
private const val TERMS_PAGE = "https://ai.google.dev/gemini-api/terms"

data class AISettingsCallbacks(
	val onBack: () -> Unit = {},
	val onEnabled: (Boolean) -> Unit = {},
	val onRoutingMode: (AIRoutingMode) -> Unit = {},
	val onModel: (String) -> Unit = {},
	val onKeyInput: (String) -> Unit = {},
	val onSaveKey: () -> Unit = {},
	val onDeleteKey: () -> Unit = {},
	val onTest: () -> Unit = {},
	val onNotes: (Boolean) -> Unit = {},
	val onTasks: (Boolean) -> Unit = {},
	val onSaveHistory: (Boolean) -> Unit = {},
	val onClearHistory: () -> Unit = {},
	val onSaveLimits: (String, String, String, String) -> Unit = { _, _, _, _ -> },
	val onSaveInstructions: (String) -> Unit = {},
)

@Composable
fun AISettingsScreen(state: AISettingsUiState, callbacks: AISettingsCallbacks) {
	val settings = state.settings
	val snackbar = remember { SnackbarHostState() }
	LaunchedEffect(state.message) {
		state.message?.takeUnless { it.aboutKey }?.let { snackbar.showSnackbar(it.text) }
	}
	Scaffold(
		containerColor = Color.Transparent,
		topBar = { ScreenTopBar("Inteligencia artificial", callbacks.onBack) },
		snackbarHost = { SnackbarHost(snackbar) },
	) { padding ->
		ContentSheet(padding) {
			if (state.loading) {
				CircularProgressIndicator(Modifier.align(Alignment.Center))
				return@ContentSheet
			}
			Column(
				Modifier.fillMaxSize()
					.verticalScroll(rememberScrollState())
					.navigationBarsPadding()
					.imePadding()
					.padding(24.dp),
				verticalArrangement = Arrangement.spacedBy(20.dp),
			) {
				Section {
					Toggle(
						"Activar la IA",
						"Muestra el botón del asistente. Solo se envían datos cuando pides algo.",
						settings.enabled,
						callbacks.onEnabled,
					)
				}
				RoutingSection(state, callbacks)
				ModelSection(state, callbacks)
				KeySection(state, callbacks)
				Section("Permisos") {
					Toggle(
						"Acceso a notas",
						"Leer notas y carpetas y proponer cambios.",
						settings.allowNotes,
						callbacks.onNotes,
					)
					Toggle(
						"Acceso a tareas",
						"Leer recordatorios y proponer cambios.",
						settings.allowTasks,
						callbacks.onTasks,
					)
					Body("Cada cambio necesita tu confirmación, y eliminar pide una segunda.")
				}
				Section("Historial de conversaciones") {
					Toggle(
						"Guardar en este dispositivo",
						"Cifrado. Si está desactivado, se olvida al cerrar la app.",
						settings.saveHistory,
						callbacks.onSaveHistory,
					)
					Body("Intercambios recordados: ${state.historyTurns} (máximo 4).")
					TextButton(
						onClick = callbacks.onClearHistory,
						enabled = state.historyTurns > 0,
					) {
						Text("Borrar historial")
					}
				}
				UsageSection(state)
				LimitsSection(settings, callbacks.onSaveLimits)
				InstructionsSection(settings.customInstructions, callbacks.onSaveInstructions)
				PrivacySection()
			}
		}
	}
}

@Composable
private fun RoutingSection(state: AISettingsUiState, callbacks: AISettingsCallbacks) {
	Section("Origen de la IA") {
		val statusText = when {
			!state.isServerLinked ->
				"Teléfono no vinculado con Clean Mind Web. En modo automático se usará tu clave local si está configurada."
			state.centralStatusLoading -> "Consultando la IA central de Clean Mind Web…"
			state.centralStatus != null -> {
				val cs = state.centralStatus
				when {
					cs.configured && cs.enabled ->
						"Servidor listo: ${cs.provider ?: "IA"} · ${cs.model ?: "modelo por defecto"} (sin clave en este teléfono)."
					!cs.configured -> "Clean Mind Web vinculado, pero sin proveedor de IA configurado."
					else -> "Clean Mind Web vinculado, pero la IA del servidor está desactivada."
				}
			}
			state.centralStatusError != null -> "Servidor vinculado · ${state.centralStatusError}"
			else -> "Vinculado con Clean Mind Web."
		}
		Body(statusText)
		HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
		Column(Modifier.selectableGroup()) {
			AIRoutingMode.entries.forEach { mode ->
				Choice(mode.label, mode.description, mode == state.settings.routingMode) {
					callbacks.onRoutingMode(mode)
				}
			}
		}
	}
}

@Composable
private fun ModelSection(state: AISettingsUiState, callbacks: AISettingsCallbacks) {
	var custom by rememberSaveable { mutableStateOf("") }
	Section("Proveedor y modelo") {
		Column(Modifier.selectableGroup()) {
			state.providers.forEach { provider ->
				Choice(provider.label, "Proveedor activo", provider == state.settings.provider) {}
			}
		}
		HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
		Column(Modifier.selectableGroup()) {
			state.models.forEach { model ->
				Choice(model.label, model.description, model.id == state.model) {
					callbacks.onModel(model.id)
				}
			}
			if (state.models.none { it.id == state.model })
				Choice(state.model, "Modelo personalizado", true) {}
		}
		OutlinedTextField(
			custom,
			{ custom = it.take(80) },
			label = { Text("Otro modelo Flash") },
			placeholder = { Text("gemini-…-flash") },
			singleLine = true,
			modifier = Modifier.fillMaxWidth(),
		)
		TextButton(onClick = { callbacks.onModel(custom) }, enabled = custom.isNotBlank()) {
			Text("Usar este modelo")
		}
	}
}

@Composable
private fun KeySection(state: AISettingsUiState, callbacks: AISettingsCallbacks) {
	val uris = LocalUriHandler.current
	Section("Clave de API") {
		Body(
			state.keyEnding?.let { "Clave guardada, termina en ····$it" }
				?: "No hay ninguna clave guardada."
		)
		OutlinedTextField(
			state.keyInput,
			callbacks.onKeyInput,
			label = { Text("Pegar clave de Gemini") },
			singleLine = true,
			visualTransformation = PasswordVisualTransformation(),
			keyboardOptions =
				KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
			modifier = Modifier.fillMaxWidth(),
		)
		val usesCentral =
			state.settings.routingMode == AIRoutingMode.CENTRAL_ONLY ||
				(state.settings.routingMode == AIRoutingMode.AUTO && state.isServerLinked)
		FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			Button(onClick = callbacks.onSaveKey, enabled = state.keyInput.isNotBlank()) {
				Text("Guardar clave")
			}
			OutlinedButton(
				onClick = callbacks.onTest,
				enabled =
					!state.testing &&
						(usesCentral || state.keyInput.isNotBlank() || state.keyEnding != null),
			) {
				Text(if (state.testing) "Comprobando…" else "Comprobar conexión")
			}
			if (state.keyEnding != null)
				TextButton(onClick = callbacks.onDeleteKey) { Text("Eliminar clave") }
		}
		state.message?.takeIf { it.aboutKey }?.let {
			Text(
				it.text,
				Modifier.semantics { liveRegion = LiveRegionMode.Polite },
				style = MaterialTheme.typography.bodySmall,
				color =
					if (it.isError) MaterialTheme.colorScheme.error
					else MaterialTheme.colorScheme.onSurface,
			)
		}
		Body(
			"La clave se cifra en este dispositivo y no entra en las copias de seguridad. " +
				"Con un proyecto sin facturación solo dispones de la cuota gratuita."
		)
		TextButton(
			onClick = { uris.openSafely(KEY_PAGE) },
			contentPadding = PaddingValues(0.dp),
		) {
			Text("Crear una clave en Google AI Studio")
		}
	}
}

@Composable
private fun UsageSection(state: AISettingsUiState) {
	val usage = state.usage
	val settings = state.settings
	Section("Consumo estimado") {
		Body(
			"Hoy: ${usage.requestsToday} de ${settings.requestsPerDay} peticiones · " +
				"${usage.tokensToday} de ${settings.dailyTokenLimit} tokens"
		)
		Body(
			"Total: ${usage.totalRequests} peticiones · ${usage.totalInputTokens} tokens de " +
				"entrada · ${usage.totalOutputTokens} de salida"
		)
		Body(
			"Son los datos que informa Gemini; una petición cancelada puede no contarse. Tu cuota " +
				"real se consulta en Google AI Studio."
		)
	}
}

@Composable
private fun LimitsSection(
	settings: AISettings,
	onSave: (String, String, String, String) -> Unit,
) {
	var perMinute by
		rememberSaveable(settings.requestsPerMinute) {
			mutableStateOf(settings.requestsPerMinute.toString())
		}
	var perDay by
		rememberSaveable(settings.requestsPerDay) {
			mutableStateOf(settings.requestsPerDay.toString())
		}
	var tokens by
		rememberSaveable(settings.dailyTokenLimit) {
			mutableStateOf(settings.dailyTokenLimit.toString())
		}
	var output by
		rememberSaveable(settings.maxOutputTokens) {
			mutableStateOf(settings.maxOutputTokens.toString())
		}
	Section("Límites de uso") {
		NumberField("Peticiones por minuto", perMinute) { perMinute = it }
		NumberField("Peticiones por día", perDay) { perDay = it }
		NumberField("Tokens por día", tokens) { tokens = it }
		NumberField("Tokens máximos por respuesta", output) { output = it }
		TextButton(onClick = { onSave(perMinute, perDay, tokens, output) }) {
			Text("Guardar límites")
		}
		Body("Una petición puede usar varias llamadas cuando consulta tus datos.")
	}
}

@Composable
private fun InstructionsSection(saved: String, onSave: (String) -> Unit) {
	var value by rememberSaveable(saved) { mutableStateOf(saved) }
	Section("Instrucciones personales") {
		OutlinedTextField(
			value,
			{ value = it.take(AISettings.MAX_INSTRUCTIONS) },
			label = { Text("Cómo quieres que te ayude (opcional)") },
			minLines = 2,
			maxLines = 6,
			modifier = Modifier.fillMaxWidth(),
		)
		TextButton(onClick = { onSave(value) }, enabled = value.trim() != saved) {
			Text("Guardar instrucciones")
		}
		Body("Se añaden a las reglas del asistente, sin sustituirlas.")
	}
}

@Composable
private fun PrivacySection() {
	val uris = LocalUriHandler.current
	Section("Privacidad") {
		Body(
			"Al pedir algo se envía a Google Gemini: lo que escribes, la fecha y zona horaria, la " +
				"pantalla y, según tus permisos, la nota abierta, nombres de carpetas, tus tareas " +
				"más próximas y lo que el asistente consulte. No se envía el contenido de imágenes " +
				"ni adjuntos, aunque sí los nombres de los adjuntos. Nada se envía en segundo plano."
		)
		Body(
			"Según las condiciones de la API de Gemini (23 de marzo de 2026), en el Espacio " +
				"Económico Europeo, Suiza y Reino Unido la cuota gratuita sigue las reglas de datos " +
				"del servicio de pago: Google no usa tus peticiones para mejorar sus productos y las " +
				"registra durante un tiempo limitado por seguridad. En otros países, Google puede " +
				"usar los datos gratuitos para mejorar productos y revisarlos personas."
		)
		Body(
			"Las mismas condiciones exigen usar el servicio de pago para ofrecer una app a usuarios " +
				"de esas regiones europeas, y ser mayor de 18 años. El asistente no ofrece consejo " +
				"médico."
		)
		TextButton(
			onClick = { uris.openSafely(TERMS_PAGE) },
			contentPadding = PaddingValues(0.dp),
		) {
			Text("Leer las condiciones de Google")
		}
	}
}

private fun androidx.compose.ui.platform.UriHandler.openSafely(url: String) {
	try {
		openUri(url)
	} catch (_: ActivityNotFoundException) {
		// A device without a browser keeps the screen open.
	} catch (_: IllegalArgumentException) {}
}

@Composable
private fun Section(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
	val shape = RoundedCornerShape(22.dp)
	Surface(modifier = Modifier.appSurface(shape), shape = shape, color = Color.Transparent) {
		Column(
			Modifier.fillMaxWidth().padding(20.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
		) {
			title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
			content()
		}
	}
}

@Composable
private fun Body(text: String) {
	Text(
		text,
		style = MaterialTheme.typography.bodySmall,
		color = MaterialTheme.colorScheme.onSurfaceVariant,
	)
}

@Composable
private fun Toggle(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
	Row(
		Modifier.fillMaxWidth()
			.toggleable(checked, role = Role.Switch, onValueChange = onChange)
			.heightIn(min = 48.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Column(Modifier.weight(1f)) {
			Text(title, style = MaterialTheme.typography.bodyLarge)
			Body(body)
		}
		Switch(checked, null)
	}
}

@Composable
private fun Choice(title: String, body: String, selected: Boolean, onClick: () -> Unit) {
	Row(
		Modifier.fillMaxWidth()
			.selectable(selected, role = Role.RadioButton, onClick = onClick)
			.heightIn(min = 48.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp),
	) {
		RadioButton(selected, null)
		Column {
			Text(title, style = MaterialTheme.typography.bodyLarge)
			Body(body)
		}
	}
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
	OutlinedTextField(
		value,
		{ text -> onChange(text.filter(Char::isDigit).take(8)) },
		label = { Text(label) },
		singleLine = true,
		keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
		modifier = Modifier.fillMaxWidth(),
	)
}
