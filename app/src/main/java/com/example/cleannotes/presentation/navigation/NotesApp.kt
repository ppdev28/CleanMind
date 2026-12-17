package com.example.cleannotes.presentation.navigation

import com.example.cleannotes.presentation.ui.components.SyncIndicator
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.example.cleannotes.ai.services.AIScreen
import com.example.cleannotes.ai.services.AIScreenContext
import com.example.cleannotes.model.ThemeMode
import com.example.cleannotes.presentation.notebook.NotesTab
import com.example.cleannotes.presentation.notebook.NotebookScreen
import com.example.cleannotes.presentation.notebook.NotesViewModel
import com.example.cleannotes.presentation.study.StudyScreen
import com.example.cleannotes.presentation.study.StudyViewModel
import com.example.cleannotes.presentation.ui.ai.AIAssistantHost
import com.example.cleannotes.presentation.ui.ai.AISettingsCallbacks
import com.example.cleannotes.presentation.ui.ai.AISettingsScreen
import com.example.cleannotes.presentation.ui.ai.AISettingsViewModel
import com.example.cleannotes.presentation.ui.edit_note.EditNoteScreen
import com.example.cleannotes.presentation.ui.edit_note.EditorAIViewModel
import com.example.cleannotes.presentation.ui.edit_note.EditorActions
import com.example.cleannotes.presentation.ui.edit_note.viewmodel.EditNoteViewModel
import com.example.cleannotes.presentation.ui.motion.AppMotion
import com.example.cleannotes.presentation.ui.settings.AppLockScreen
import com.example.cleannotes.presentation.ui.settings.BiometricAction
import com.example.cleannotes.presentation.ui.settings.SettingsScreen
import com.example.cleannotes.presentation.ui.settings.SettingsViewModel
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme
import com.example.cleannotes.sync.SyncEngine

@Composable
fun NotesApp(
	settingsViewModel: SettingsViewModel,
	notificationNoteId: Int? = null,
	onNotificationOpened: () -> Unit = {},
	onReady: () -> Unit = {},
	biometricAvailabilityMessage: Int? = null,
	onAuthenticate: (BiometricAction) -> Unit,
) {
	val settings by settingsViewModel.uiState.collectAsState()
	val latestBiometricAvailabilityMessage by rememberUpdatedState(biometricAvailabilityMessage)
	// Keep navigation and editor state while protected screens leave the composition.
	val backStack = rememberNavBackStack(Destination.Notebook)
	SideEffect { com.example.cleannotes.sync.SyncEngine.protectEditor(backStack.any { it is Destination.Editor }) }
	val saveableStateDecorator = rememberSaveableStateHolderNavEntryDecorator<NavKey>()
	val viewModelStoreDecorator = rememberViewModelStoreNavEntryDecorator<NavKey>()
	val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
	LaunchedEffect(settings.isLoading) { if (!settings.isLoading) onReady() }
	val dark =
		when (settings.themeMode) {
			ThemeMode.SYSTEM -> isSystemInDarkTheme()
			ThemeMode.LIGHT -> false
			ThemeMode.DARK -> true
		}
	CleanMindTheme(darkTheme = dark) {
		Surface(
			color = androidx.compose.ui.graphics.Color.Transparent,
			modifier = Modifier.fillMaxSize(),
		) {
			if (settings.isLoading) {
				Box(
					Modifier.fillMaxSize(),
					contentAlignment = Alignment.Center,
				) {
					CircularProgressIndicator()
				}
			} else if (settings.biometricLockEnabled == null || settings.isLocked) {
				AppLockScreen(
					settings,
					onUnlock = { onAuthenticate(BiometricAction.UNLOCK) },
					onRetry = settingsViewModel::retry,
				)
			} else {
				val backStack = rememberNavBackStack(Destination.Notebook)
				val notebookViewModel = hiltViewModel<NotesViewModel>()
				val editorOpen = backStack.any { it is Destination.Editor }
				SideEffect { SyncEngine.protectEditor(editorOpen) }
				DisposableEffect(Unit) {
					onDispose { SyncEngine.protectEditor(false) }
				}
				LaunchedEffect(notificationNoteId) {
					notificationNoteId?.let { id ->
						val destination = Destination.Editor(noteId = id)
						if (backStack.lastOrNull() != destination) backStack.add(destination)
						onNotificationOpened()
					}
				}
				val open: (Destination) -> Unit = { destination ->
					if (backStack.lastOrNull() != destination) backStack.add(destination)
				}
				val goBack: () -> Unit = { if (backStack.size > 1) backStack.removeLastOrNull() }
				// References can lead back to a note that is already open further down.
				val openNote: (Int) -> Unit = { id ->
					val existing =
						backStack.indexOfLast { it is Destination.Editor && it.noteId == id }
					if (existing < 0) open(Destination.Editor(noteId = id))
					else while (backStack.size > existing + 1) backStack.removeLastOrNull()
				}
				NavDisplay(
					backStack = backStack,
					transitionSpec = { AppMotion.navigation(direction = direction) },
					popTransitionSpec = {
						AppMotion.navigation(forward = false, direction = direction)
					},
					predictivePopTransitionSpec = {
						AppMotion.navigation(forward = false, direction = direction)
					},
					onBack = goBack,
					entryDecorators = listOf(saveableStateDecorator, viewModelStoreDecorator),
					entryProvider =
						entryProvider {
							entry<Destination.Notebook> {
								val viewModel = notebookViewModel
								val state by viewModel.uiState.collectAsStateWithLifecycle()
								val screen = AIScreenContext(state.selectedTab.assistantScreen())
								val syncPhase by SyncEngine.phase.collectAsStateWithLifecycle()
								val syncMessage by SyncEngine.status.collectAsStateWithLifecycle()
								val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
								AIAssistantHost(
									screen,
									onOpenNote = { open(Destination.Editor(noteId = it)) },
									onOpenSettings = { open(Destination.AISettings) },
								) { openAssistant ->
									NotebookScreen(
										state,
										viewModel::onTabSelected,
										viewModel::onQueryChange,
										viewModel::retry,
										viewModel::dismissError,
										onOpenNote = { open(Destination.Editor(noteId = it.id)) },
										onCreate = { reminder ->
											open(
												Destination.Editor(
													isReminder = reminder,
													folderId =
														if (
															!reminder &&
															state.selectedTab ==
															com.example.cleannotes.presentation
																.notebook
																.NotesTab
																.NOTES
														)
															state.selectedFolderId?.takeIf { it > 0 }
														else null,
												)
											)
										},
										onFolderSelected = viewModel::selectFolder,
										onSaveFolder = viewModel::saveFolder,
										onDeleteFolder = viewModel::deleteFolder,
										onDeleteSelection = viewModel::deleteNotes,
										onClearDeletionError = viewModel::clearDeletionError,
										onMoveNote = viewModel::moveNote,
										onClearFolderError = viewModel::clearFolderError,
										active = backStack.lastOrNull() == Destination.Notebook,
										onSettings = { open(Destination.Settings) },
										onUpdateNote = viewModel::updateNote,
										onQuickCreate = {
											open(Destination.Editor(quickCapture = true))
										},
										onAssistant = openAssistant,
										sync = SyncIndicator(syncPhase, syncMessage),
										onSync = { SyncEngine.request(appContext) },
										onUploadDocuments = { SyncEngine.uploadDocuments(appContext, it).message },
										documentTypes = SyncEngine.documentTypes,
										studyContent = { bottomSpace ->
											StudyScreen(
												hiltViewModel<StudyViewModel>(),
												bottomSpace = bottomSpace,
												active = backStack.lastOrNull() == Destination.Notebook &&
													state.selectedTab == NotesTab.STUDY,
												onOpenNote = openNote,
												onCreateNote = { open(Destination.Editor(studyTopicId = it)) },
												onAISettings = { open(Destination.AISettings) },
											)
										},
									)
								}
							}
							entry<Destination.Settings> {
								SettingsScreen(
									settings,
									settingsViewModel::setThemeMode,
									goBack,
									settingsViewModel::retry,
									onOpenAI = { open(Destination.AISettings) },
									biometricAvailabilityMessage = latestBiometricAvailabilityMessage,
									onBiometricLockChange = { enabled ->
										onAuthenticate(if (enabled) BiometricAction.ENABLE else BiometricAction.DISABLE)
									},
										onBiometricLockDelayChange = settingsViewModel::setBiometricLockDelay,
								)
							}
							entry<Destination.AISettings> {
								val viewModel = hiltViewModel<AISettingsViewModel>()
								val state by viewModel.state.collectAsStateWithLifecycle()
								LaunchedEffect(viewModel) { viewModel.refreshHistory() }
								AISettingsScreen(
									state,
									AISettingsCallbacks(
										onBack = goBack,
										onEnabled = viewModel::setEnabled,
										onModel = viewModel::setModel,
										onKeyInput = viewModel::onKeyInput,
										onSaveKey = viewModel::saveKey,
										onDeleteKey = viewModel::deleteKey,
										onTest = viewModel::testConnection,
										onNotes = viewModel::setAllowNotes,
										onTasks = viewModel::setAllowTasks,
										onSaveHistory = viewModel::setSaveHistory,
										onClearHistory = viewModel::clearHistory,
										onSaveLimits = viewModel::saveLimits,
										onSaveInstructions = viewModel::saveInstructions,
									),
								)
							}
							entry<Destination.Editor> { destination ->
								val viewModel =
									hiltViewModel<EditNoteViewModel, EditNoteViewModel.Factory>(
										creationCallback = {
											it.create(destination.noteId, destination.isReminder, destination.studyTopicId)
										}
									)
								val state by viewModel.uiState.collectAsStateWithLifecycle()
								val editorContext by viewModel.context.collectAsStateWithLifecycle()
								var openedInStudy by rememberSaveable { mutableStateOf(false) }
								SideEffect { if (editorContext.inStudy) openedInStudy = true }
								val closeEditor: () -> Unit = {
									val index = backStack.lastIndexOf(destination)
									if (index > 0) {
										if (index == backStack.lastIndex && (openedInStudy || editorContext.inStudy)) {
											notebookViewModel.onTabSelected(NotesTab.STUDY)
											while (backStack.size > 1) backStack.removeLastOrNull()
										} else {
											backStack.removeAt(index)
										}
									}
								}
								val latestCloseEditor by rememberUpdatedState(closeEditor)
								LaunchedEffect(viewModel, destination.folderId) {
									viewModel.setInitialFolder(destination.folderId)
								}
								// Runs again when the editor returns to the front.
								LaunchedEffect(viewModel) { viewModel.refreshFromStorage() }
								LaunchedEffect(state.exitRequested) {
									if (state.exitRequested) latestCloseEditor()
								}
								if (state.isReminder)
									com.example.cleannotes.presentation.ui.edit_note
										.ReminderEditorScreen(
											state,
											viewModel::onEvent,
											viewModel::saveAndClose,
										closeEditor,
											active = backStack.lastOrNull() == destination,
										)
								else {
									AIAssistantHost(
										AIScreenContext(AIScreen.EDITOR, destination.noteId),
										onOpenNote = openNote,
										onOpenSettings = { open(Destination.AISettings) },
										prepare = viewModel::saveForAssistant,
										onNotesChanged = viewModel::reloadAfterExternalChange,
									) { openAssistant ->
										EditNoteScreen(
											state,
											viewModel::onEvent,
											viewModel::saveAndClose,
											closeEditor,
											destination.quickCapture,
											active = backStack.lastOrNull() == destination,
											onAssistant = openAssistant,
											editorContext = editorContext,
											actions =
												EditorActions(
													openNote = openNote,
													moveToFolder = viewModel::moveToFolder,
													delete = viewModel::delete,
													flush = viewModel::flush,
													discard = viewModel::discard,
													errorShown = viewModel::clearActionError,
													openAISettings = {
														open(Destination.AISettings)
													},
												),
											ai =
												openAssistant?.let {
													hiltViewModel<EditorAIViewModel>()
												},
											history = viewModel.history,
										)
									}
								}
							}
						},
				)
			}
		}
	}
}

private fun NotesTab.assistantScreen() =
	when (this) {
		NotesTab.HOME -> AIScreen.HOME
		NotesTab.NOTES -> AIScreen.NOTES
		NotesTab.REMINDERS -> AIScreen.REMINDERS
		NotesTab.SEARCH -> AIScreen.SEARCH
		NotesTab.STUDY -> AIScreen.HOME
	}
