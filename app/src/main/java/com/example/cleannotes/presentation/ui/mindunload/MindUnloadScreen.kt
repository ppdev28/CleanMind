package com.example.cleannotes.presentation.ui.mindunload

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cleannotes.mindunload.UnloadSaveMode
import com.example.cleannotes.presentation.ui.design.MindIcons

private enum class UnloadDialog { CONSENT, CLEAR, DISCARD, ORIGINAL, SAVE, RELEASE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindUnloadScreen(
	model: MindUnloadViewModel,
	onBack: () -> Unit,
	onSettings: () -> Unit,
	onVoiceCapture: (() -> Unit)? = null,
) {
	val state by model.state.collectAsStateWithLifecycle()
	val focus = LocalFocusManager.current
	val lifecycle = LocalLifecycleOwner.current.lifecycle
	var dialog by remember { mutableStateOf<UnloadDialog?>(null) }
	val review = state.draft.review?.takeIf { state.showReview }
	val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
	val leave = { model.leave(onBack) }
	BackHandler(onBack = leave)
	DisposableEffect(lifecycle, model) {
		val observer = LifecycleEventObserver { _, event ->
			if (event == Lifecycle.Event.ON_STOP) model.flush()
		}
		lifecycle.addObserver(observer)
		onDispose {
			lifecycle.removeObserver(observer)
			model.flush()
		}
	}

	fun show(next: UnloadDialog) {
		focus.clearFocus()
		dialog = next
	}

	Scaffold(
		modifier = Modifier.fillMaxSize().imePadding(),
		contentWindowInsets = WindowInsets.safeDrawing,
		containerColor = MaterialTheme.colorScheme.surface,
		topBar = {
			TopAppBar(
				title = { Text("Mind Unload") },
				navigationIcon = {
					IconButton(onClick = leave) { Icon(MindIcons.ArrowBack, "Volver") }
				},
				actions = {
					if (keyboard) IconButton(onClick = { focus.clearFocus() }) {
						Icon(MindIcons.KeyboardHide, "Ocultar teclado")
					} else if (!state.loading && !state.loadFailed && state.draft.text.isNotEmpty()) {
						Text(
							if (state.draftSaved) "Borrador guardado" else "Guardando borrador…",
							modifier = Modifier.padding(end = 16.dp),
							style = MaterialTheme.typography.labelSmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
						)
					}
				},
				colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
			)
		},
		bottomBar = {
			if (!state.loading && !state.loadFailed && !keyboard) {
				Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
					FlowRow(
						Modifier.fillMaxWidth()
							.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
							.padding(horizontal = 24.dp, vertical = 8.dp),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						when {
							state.phase == UnloadPhase.Processing ->
								OutlinedButton(onClick = model::cancelAnalysis) { Text("Cancelar análisis") }
							state.phase == UnloadPhase.Saving -> Text("Guardando…", Modifier.padding(vertical = 12.dp))
							state.draft.pending != null -> {
								Button(onClick = model::retrySave) { Text("Reintentar guardado") }
								TextButton(onClick = { show(UnloadDialog.RELEASE) }) { Text("Volver a revisar") }
							}
							review != null -> {
								val count = review.items.count { it.selected }
								Button(onClick = { show(UnloadDialog.SAVE) }, enabled = count > 0) {
									Text(if (count == 1) "Guardar 1 elemento" else "Guardar $count elementos")
								}
								TextButton(onClick = model::reviewOriginal) { Text("Editar original") }
							}
							else -> {
								val hasText = state.draft.text.isNotBlank()
								Button(onClick = { show(UnloadDialog.CONSENT) }, enabled = hasText) {
									Text("Organizar con IA")
								}
								OutlinedButton(onClick = { model.save(UnloadSaveMode.ORIGINAL) }, enabled = hasText) {
									Text("Guardar como nota")
								}
								TextButton(onClick = { show(UnloadDialog.CLEAR) }, enabled = state.draft.text.isNotEmpty()) {
									Text("Borrar borrador")
								}
								onVoiceCapture?.let { capture ->
									IconButton(onClick = capture) { Icon(MindIcons.Mic, "Capturar con voz") }
								}
							}
						}
					}
				}
			}
		},
	) { padding ->
		Column(
			Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
			horizontalAlignment = Alignment.CenterHorizontally,
		) {
			if (state.loading) {
				CircularProgressIndicator(Modifier.padding(24.dp).size(24.dp), strokeWidth = 2.dp)
				return@Column
			}
			if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
			UnloadStatus(state, onSettings = { model.leave(onSettings) }, onRetry = model::load)
			if (!state.loadFailed) {
				if (review != null) {
					MindUnloadReview(
						review = review,
						enabled = !state.busy && state.draft.pending == null,
						onOriginal = { show(UnloadDialog.ORIGINAL) },
						onReorganize = { show(UnloadDialog.CONSENT) },
						onDiscard = { show(UnloadDialog.DISCARD) },
						onSelectAll = model::selectAll,
						onUpdate = model::updateItem,
						onRemove = model::removeItem,
						onHideFirstStep = model::dismissFirstStep,
					)
				} else {
					Column(
						Modifier.widthIn(max = 680.dp).fillMaxWidth().weight(1f)
							.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
						verticalArrangement = Arrangement.spacedBy(20.dp),
					) {
						if (state.draft.text.isEmpty()) Text(
							"No necesitas ordenar tus pensamientos. Simplemente escríbelos.",
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
						)
						if (state.draft.review != null && !state.busy) {
							TextButton(onClick = model::returnToReview) { Text("Volver a las propuestas") }
						}
						MindUnloadCapture(
							text = state.draft.text,
							enabled = !state.busy && state.draft.pending == null,
							onText = model::editText,
						)
					}
				}
			}
		}
	}

	when (dialog) {
		UnloadDialog.CONSENT -> MindUnloadConsent(
			onDismiss = { dialog = null },
			onConfirm = { share -> dialog = null; model.organize(share) },
		)
		UnloadDialog.CLEAR -> UnloadConfirmation(
			"Borrar borrador", "Se borrarán el texto original y sus propuestas de esta pantalla.",
			"Borrar", { dialog = null }, { dialog = null; model.clearDraft() },
		)
		UnloadDialog.DISCARD -> UnloadConfirmation(
			"Descartar propuestas", "El texto original seguirá en el borrador.",
			"Descartar", { dialog = null }, { dialog = null; model.discardReview() },
		)
		UnloadDialog.RELEASE -> UnloadConfirmation(
			"Volver a revisar", "Los elementos ya guardados seguirán en tus notas o recordatorios.",
			"Revisar", { dialog = null }, { dialog = null; model.releasePendingSave() },
		)
		UnloadDialog.ORIGINAL -> UnloadReadOnly("Texto original", state.draft.text) { dialog = null }
		UnloadDialog.SAVE -> MindUnloadSaveDialog(
			count = review?.items.orEmpty().count { it.selected },
			onDismiss = { dialog = null },
			onSave = { mode, includeOriginal -> dialog = null; model.save(mode, includeOriginal) },
		)
		null -> Unit
	}
}

@Composable
internal fun MindUnloadCapture(text: String, enabled: Boolean, onText: (String) -> Unit) {
	val colors = MaterialTheme.colorScheme
	val typography = MaterialTheme.typography.bodyLarge
	BasicTextField(
		value = text,
		onValueChange = onText,
		enabled = enabled,
		modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp).semantics {
			contentDescription = "Texto de Mind Unload"
		},
		textStyle = typography.copy(color = colors.onSurface),
		cursorBrush = SolidColor(colors.primary),
		keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
		decorationBox = { input ->
			Box(Modifier.fillMaxWidth()) {
				if (text.isEmpty()) Text("¿Qué tienes en mente?", style = typography, color = colors.onSurfaceVariant)
				input()
			}
		},
	)
}

@Composable
private fun UnloadStatus(state: MindUnloadUiState, onSettings: () -> Unit, onRetry: () -> Unit) {
	val text = when {
		state.error != null -> state.error
		state.savedCount == 1 -> "1 elemento guardado"
		state.savedCount > 1 -> "${state.savedCount} elementos guardados"
		state.phase == UnloadPhase.Processing -> "Organizando tus pensamientos…"
		else -> null
	}
	if (text != null) {
		Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
			Text(
				text, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
				style = MaterialTheme.typography.bodyMedium,
				color = if (state.error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
			)
			if (state.error != null && state.savedCount > 0) Text("Ya se guardaron ${state.savedCount} elementos.")
			if (state.loadFailed) TextButton(onClick = onRetry) { Text("Reintentar") }
			if (state.needsAISettings) TextButton(onClick = onSettings) { Text("Ajustes de IA") }
		}
	}
}

@Composable
private fun MindUnloadConsent(onDismiss: () -> Unit, onConfirm: (Boolean) -> Unit) {
	var metadata by remember { mutableStateOf(false) }
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Organizar con Gemini") },
		text = {
			Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
				Text("El texto que ves se enviará a Google Gemini. Con la cuota gratuita, Google puede usarlo para mejorar sus servicios y someterlo a revisión humana. Si contiene información sensible, puedes guardarlo como nota en este dispositivo.")
				Row(verticalAlignment = Alignment.CenterVertically) {
					Checkbox(checked = metadata, onCheckedChange = { metadata = it })
					Text("Incluir títulos y etiquetas pertinentes según mis permisos de IA")
				}
			}
		},
		confirmButton = { TextButton(onClick = { onConfirm(metadata) }) { Text("Enviar a Gemini") } },
		dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
	)
}

@Composable
internal fun UnloadReadOnly(title: String, text: String, dismiss: () -> Unit) {
	AlertDialog(
		onDismissRequest = dismiss,
		title = { Text(title) },
		text = { Text(text, Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) },
		confirmButton = { TextButton(onClick = dismiss) { Text("Cerrar") } },
	)
}

@Composable
private fun UnloadConfirmation(
	title: String, text: String, action: String, dismiss: () -> Unit, confirm: () -> Unit,
) {
	AlertDialog(
		onDismissRequest = dismiss,
		title = { Text(title) },
		text = { Text(text) },
		confirmButton = { TextButton(onClick = confirm) { Text(action) } },
		dismissButton = { TextButton(onClick = dismiss) { Text("Cancelar") } },
	)
}

@Composable
private fun MindUnloadSaveDialog(
	count: Int, onDismiss: () -> Unit, onSave: (UnloadSaveMode, Boolean) -> Unit,
) {
	var include by remember { mutableStateOf(false) }
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Guardar $count elementos") },
		text = {
			Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
				Text("Por separado, las propuestas se guardan en Notas o Recordatorios y se aplican los vínculos elegidos.")
				OutlinedButton(onClick = { onSave(UnloadSaveMode.INDIVIDUAL, false) }, Modifier.fillMaxWidth()) {
					Text("Guardar por separado")
				}
				Text("En una nota, las propuestas se agrupan en bloques y los vínculos se guardan como referencias.")
				Row(verticalAlignment = Alignment.CenterVertically) {
					Checkbox(checked = include, onCheckedChange = { include = it })
					Text("Incluir el original en un bloque plegable")
				}
				Button(onClick = { onSave(UnloadSaveMode.GROUPED, include) }, Modifier.fillMaxWidth()) {
					Text("Guardar en una nota")
				}
			}
		},
		confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
	)
}
