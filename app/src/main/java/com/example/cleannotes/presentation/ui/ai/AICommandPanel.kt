package com.example.cleannotes.presentation.ui.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.ai.services.AIMode
import com.example.cleannotes.ai.services.AIScreen
import com.example.cleannotes.presentation.ui.design.MindIcons

data class AICommandCallbacks(
	val onInput: (String) -> Unit = {},
	val onSend: () -> Unit = {},
	val onCancel: () -> Unit = {},
	val onRetry: () -> Unit = {},
	val onSuggestion: (AISuggestion) -> Unit = {},
	val onStepMinutes: (Int) -> Unit = {},
	val onToggle: (String) -> Unit = {},
	val onEdit: (String, AIAction) -> Unit = { _, _ -> },
	val onDiscard: (String) -> Unit = {},
	val onDiscardAll: () -> Unit = {},
	val onConfirm: (all: Boolean) -> Unit = {},
	val onOpenNote: (Int) -> Unit = {},
	val onSettings: () -> Unit = {},
)

/** The expanded command bar: input on top, then the answer and what it proposes. */
@Composable
fun AICommandPanel(
	state: AICommandUiState,
	screen: AIScreen,
	callbacks: AICommandCallbacks,
	modifier: Modifier = Modifier,
	autoFocus: Boolean = false,
) {
	var editing by rememberSaveable { mutableStateOf<String?>(null) }
	state.proposals
		.firstOrNull { it.id == editing && it.open }
		?.let { proposal ->
			AIEditProposalDialog(
				proposal.action,
				onSave = {
					callbacks.onEdit(proposal.id, it)
					editing = null
				},
				onDismiss = { editing = null },
			)
		}
	// Null while nothing is being asked; otherwise whether "confirm all" was pressed.
	var deleting by rememberSaveable { mutableStateOf<Boolean?>(null) }
	fun chosen(all: Boolean) = state.proposals.filter { it.open && (all || it.selected) }
	fun confirm(all: Boolean) {
		if (chosen(all).any { it.action.destructive }) deleting = all else callbacks.onConfirm(all)
	}
	deleting?.let { all ->
		val lost = chosen(all).filter { it.action.destructive }
		if (lost.isNotEmpty())
			AIDestructiveDialog(
				lost,
				onConfirm = {
					deleting = null
					callbacks.onConfirm(all)
				},
				onDismiss = { deleting = null },
			)
	}
	val focus = LocalFocusManager.current
	val idle = !state.running && !state.applying
	val takesText = state.mode == AIMode.ASK || state.mode == AIMode.BRAIN_DUMP
	Column(
		modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Text(
				"Asistente",
				Modifier.weight(1f).semantics { heading() },
				style = MaterialTheme.typography.titleLarge,
			)
			IconButton(onClick = callbacks.onSettings) {
				Icon(MindIcons.Settings, "Ajustes de IA")
			}
		}
		AICommandField(
			state.input,
			placeholderFor(screen, state.mode),
			state.running,
			canSend = idle && (state.input.isNotBlank() || !takesText),
			onChange = callbacks.onInput,
			onSend = {
				// The keyboard would cover what there is to review.
				focus.clearFocus()
				callbacks.onSend()
			},
			onCancel = callbacks.onCancel,
			autoFocus = autoFocus,
		)
		if (state.running) AIActivity(state.activity)
		LazyColumn(
			Modifier.weight(1f, fill = false),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			// While there is something to decide, nothing else competes for attention.
			if (idle && state.proposals.none { it.open })
				item(key = "suggestions") {
					Column {
						FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
							suggestionsFor(screen).forEach { suggestion ->
								FilterChip(
									selected =
										!suggestion.immediate && state.mode == suggestion.mode,
									onClick = { callbacks.onSuggestion(suggestion) },
									label = { Text(suggestion.label) },
								)
							}
						}
						if (
							state.mode == AIMode.BREAKDOWN ||
								screen == AIScreen.EDITOR ||
								screen == AIScreen.REMINDERS
						)
							FlowRow(
								horizontalArrangement = Arrangement.spacedBy(8.dp),
								itemVerticalAlignment = Alignment.CenterVertically,
							) {
								Text("Pasos de hasta", style = MaterialTheme.typography.bodySmall)
								listOf(5, 15, 30).forEach { minutes ->
									FilterChip(
										selected = state.stepMinutes == minutes,
										onClick = { callbacks.onStepMinutes(minutes) },
										label = { Text("$minutes min") },
									)
								}
							}
					}
				}
			state.error?.let { error ->
				item(key = "error") {
					AIErrorCard(error, callbacks.onRetry, callbacks.onSettings)
				}
			}
			if (state.response.isNotBlank())
				item(key = "response") { AIResponseText(state.response) }
			state.notice?.let {
				item(key = "notice") {
					Text(
						it,
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
			}
			if (state.proposals.isNotEmpty()) {
				item(key = "proposal-title") {
					Text(
						"Propuesta · nada cambia hasta que confirmes",
						Modifier.semantics { heading() },
						style = MaterialTheme.typography.titleSmall,
					)
				}
				items(state.proposals, key = { it.id }) { proposal ->
					AIActionPreview(
						proposal,
						enabled = idle,
						onToggle = { callbacks.onToggle(proposal.id) },
						onEdit = { editing = proposal.id },
						onDiscard = { callbacks.onDiscard(proposal.id) },
						onOpen = callbacks.onOpenNote,
					)
				}
			}
			if (state.references.isNotEmpty())
				item(key = "references") {
					AIReferences(state.references, callbacks.onOpenNote)
				}
			item(key = "footer") {
				Text(
					listOfNotNull(
							"${state.tokens} tokens".takeIf { state.tokens > 0 },
							"Lo que escribes y el contexto permitido se envían a Google Gemini.",
						)
						.joinToString(" · "),
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
			}
		}
		if (state.proposals.any { it.open })
			AIProposalActions(
				state.proposals,
				enabled = idle,
				onConfirmAll = { confirm(true) },
				onConfirmSelected = { confirm(false) },
				onDiscardAll = callbacks.onDiscardAll,
			)
	}
}
