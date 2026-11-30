package com.example.cleannotes.presentation.ui.ai

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cleannotes.ai.domain.AIAction
import com.example.cleannotes.ai.services.AIScreenContext
import com.example.cleannotes.presentation.ui.design.AppBottomSheet

/**
 * Connects a screen to the assistant. [content] receives null while the AI is disabled, so the screen
 * shows no trace of it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AIAssistantHost(
	screen: AIScreenContext,
	onOpenNote: (Int) -> Unit,
	onOpenSettings: () -> Unit,
	/** Lets a screen store its draft first and report the id of the note being edited. */
	prepare: (open: (noteId: Int?) -> Unit) -> Unit = { it(screen.noteId) },
	onNotesChanged: (Set<Int>) -> Unit = {},
	viewModel: AICommandViewModel = hiltViewModel(),
	content: @Composable (open: (() -> Unit)?) -> Unit,
) {
	val enabled by viewModel.enabled.collectAsStateWithLifecycle()
	var open by rememberSaveable { mutableStateOf(false) }
	var noteId by rememberSaveable { mutableStateOf<Int?>(null) }
	val currentOnNotesChanged by rememberUpdatedState(onNotesChanged)
	var changed by remember { mutableStateOf(emptySet<Int>()) }
	LaunchedEffect(viewModel) { viewModel.changes.collect { changed = changed + it } }
	// Reported once the sheet is closed: a screen whose note was deleted leaves, and doing it
	// earlier would take the review with it.
	LaunchedEffect(open, changed) {
		if (!open && changed.isNotEmpty()) {
			currentOnNotesChanged(changed)
			changed = emptySet()
		}
	}

	content(
		if (enabled)
			({
				prepare {
					noteId = it
					open = true
				}
			})
		else null
	)

	if (!open || !enabled) return
	val state by viewModel.state.collectAsStateWithLifecycle()
	val context = LocalContext.current
	val current = screen.copy(noteId = noteId ?: screen.noteId)

	fun close() {
		viewModel.cancel()
		open = false
	}

	var confirmAll by rememberSaveable { mutableStateOf(false) }
	val notifications =
		rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
			if (!allowed)
				Toast.makeText(
						context,
						"Sin permiso de notificaciones no verás el aviso.",
						Toast.LENGTH_LONG,
					)
					.show()
			viewModel.confirm(confirmAll)
		}
	val callbacks =
		AICommandCallbacks(
			onInput = viewModel::onInput,
			onSend = { viewModel.send(current) },
			onCancel = viewModel::cancel,
			onRetry = viewModel::retry,
			onSuggestion = { viewModel.suggest(it, current) },
			onStepMinutes = viewModel::setStepMinutes,
			onToggle = viewModel::toggle,
			onEdit = viewModel::edit,
			onDiscard = viewModel::discard,
			onDiscardAll = viewModel::discardAll,
			onConfirm = { all ->
				val needsNotifications =
					Build.VERSION.SDK_INT >= 33 &&
						context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
							PackageManager.PERMISSION_GRANTED &&
						state.proposals.any {
							it.open && (all || it.selected) && it.action.setsReminder()
						}
				if (needsNotifications) {
					confirmAll = all
					notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
				} else viewModel.confirm(all)
			},
			onOpenNote = {
				close()
				onOpenNote(it)
			},
			onSettings = {
				close()
				onOpenSettings()
			},
		)
	AppBottomSheet(onDismissRequest = ::close) {
		AICommandPanel(
			state,
			current.screen,
			callbacks,
			Modifier.fillMaxHeight(0.94f).navigationBarsPadding().imePadding(),
			// Not while running: the field would take the focus back and cover the answer.
			autoFocus =
				!state.running && state.response.isEmpty() && state.proposals.isEmpty(),
		)
	}
}

private fun AIAction.setsReminder() =
	this is AIAction.CreateTask && dueAt != null || this is AIAction.UpdateTask && dueAt != null
