package com.example.cleannotes.presentation.navigation

import com.example.cleannotes.presentation.ui.components.SyncIndicator
import android.widget.Toast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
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
import com.example.cleannotes.presentation.spaces.DocumentViewerScreen
import com.example.cleannotes.presentation.spaces.LibraryReader
import com.example.cleannotes.presentation.spaces.ProjectBoardScreen
import com.example.cleannotes.presentation.spaces.SheetEditorScreen
import com.example.cleannotes.presentation.spaces.WithMessages
import com.example.cleannotes.presentation.spaces.WorkspaceViewModel
import com.example.cleannotes.presentation.spaces.spaceActions
import com.example.cleannotes.presentation.share.ShareSheet
import com.example.cleannotes.presentation.update.UpdateCard
import com.example.cleannotes.presentation.update.UpdateRow
import com.example.cleannotes.presentation.update.UpdateSheet
import com.example.cleannotes.share.ShareViewModel
import com.example.cleannotes.share.SharedContent
import com.example.cleannotes.update.AppUpdater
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
import com.example.cleannotes.unload.QuickUnloadSheet
import com.example.cleannotes.unload.UnloadScreen
import com.example.cleannotes.unload.UnloadViewModel
import com.example.cleannotes.workspace.toCsv

@Composable
fun NotesApp(
	settingsViewModel: SettingsViewModel,
	notificationNoteId: Int? = null,
	onNotificationOpened: () -> Unit = {},
	onReady: () -> Unit = {},
	biometricAvailabilityMessage: Int? = null,
	updater: AppUpdater,
	/** What another app shared, until this one has taken it. */
	shared: SharedContent? = null,
	onSharedReceived: () -> Unit = {},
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
				val workspaceViewModel = hiltViewModel<WorkspaceViewModel>()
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
				val shareViewModel = hiltViewModel<ShareViewModel>()
				val sharing by shareViewModel.state.collectAsStateWithLifecycle()
				// Counts the notes changed by sharing, so an editor already open reads its note again.
				var sharedInto by remember { mutableIntStateOf(0) }
				LaunchedEffect(shared) {
					shared?.let {
						shareViewModel.receive(it)
						onSharedReceived()
					}
				}
				val update by updater.state.collectAsStateWithLifecycle()
				var showUpdate by rememberSaveable { mutableStateOf(false) }
				val activity = LocalContext.current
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
								val spaces by workspaceViewModel.state.collectAsStateWithLifecycle()
								val studyViewModel = hiltViewModel<StudyViewModel>()
								val studying by studyViewModel.state.collectAsStateWithLifecycle()
								val unloadViewModel = hiltViewModel<UnloadViewModel>()
								val unloadState by unloadViewModel.uiState.collectAsStateWithLifecycle()
								var showQuickUnload by rememberSaveable { mutableStateOf(false) }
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
										onAssistant = openAssistant,
										sync = SyncIndicator(syncPhase, syncMessage),
										onSync = { SyncEngine.request(appContext) },
										onUploadDocuments = { files ->
											SyncEngine.uploadDocuments(appContext, files).message.also { SyncEngine.request(appContext) }
										},
										spaces = spaces,
										spaceActions = remember(workspaceViewModel, studyViewModel) {
											spaceActions(workspaceViewModel, open) { id, topicId ->
												studyViewModel.selectNotebook(id)
												studyViewModel.selectTopic(topicId)
												viewModel.onTabSelected(NotesTab.STUDY)
											}
										},
										messages = workspaceViewModel.messages,
										update = update.release?.version,
										onUpdate = { showUpdate = true },
										homeNotice = update.release?.version?.takeIf { it != update.dismissed }?.let { version ->
											{ UpdateCard(version, { showUpdate = true }, updater::dismissCard, Modifier.padding(bottom = 20.dp)) }
										},
										studyNested = studying.notebookId != null,
										studyContent = { bottomSpace ->
											StudyScreen(
												studyViewModel,
												bottomSpace = bottomSpace,
												active = backStack.lastOrNull() == Destination.Notebook &&
													state.selectedTab == NotesTab.STUDY,
												onOpenNote = openNote,
												onCreateNote = { open(Destination.Editor(studyTopicId = it)) },
												onAISettings = { open(Destination.AISettings) },
											)
										},
										unloadPendingCount = unloadState.pendingCount,
										onQuickUnload = { showQuickUnload = true },
										onVoiceUnload = { text ->
											unloadViewModel.captureThought(text, "voice", clearDraft = false)
										},
										unloadContent = { bottomSpace ->
											UnloadScreen(
												state = unloadState,
												bottomSpace = bottomSpace,
												onDraftChange = unloadViewModel::updateDraft,
												onCapture = { text, mode -> unloadViewModel.captureThought(text, mode) },
												onEditThought = unloadViewModel::editThought,
												onArchiveThought = unloadViewModel::archiveThought,
												onDeleteThought = unloadViewModel::deleteThought,
												onOrganize = { unloadViewModel.organizeWithAI() },
												onApplyProposal = unloadViewModel::applyProposal,
												onSync = unloadViewModel::syncNow,
												onDismissMessages = unloadViewModel::dismissMessages,
											)
										},
									)
									if (showQuickUnload) {
										QuickUnloadSheet(
											onDismiss = { showQuickUnload = false },
											onCapture = { text, mode ->
												unloadViewModel.captureThought(text, mode, clearDraft = false)
											},
										)
									}
								}
							}
							entry<Destination.Project> { destination ->
								val state by workspaceViewModel.state.collectAsStateWithLifecycle()
								val project = state.workspace.project(destination.id)
								if (project != null) ProjectBoardScreen(
									project.value, state, destination.cardId, goBack,
									onChange = { workspaceViewModel.store.updateProject(destination.id, it) },
									onDelete = { goBack(); workspaceViewModel.store.deleteProject(destination.id) },
									onOpenNote = openNote,
								)
								// Deleted on the web while it was open.
								else LaunchedEffect(state.loading) { if (!state.loading) backStack.remove(destination) }
							}
							entry<Destination.Sheet> { destination ->
								val state by workspaceViewModel.state.collectAsStateWithLifecycle()
								val sheet = state.workspace.sheet(destination.id)
								if (sheet != null) WithMessages(workspaceViewModel) {
									SheetEditorScreen(
										sheet.value, goBack,
										onChange = { workspaceViewModel.store.updateSheet(destination.id, it) },
										onDelete = { goBack(); workspaceViewModel.store.deleteSheet(destination.id) },
										onExport = { target ->
											workspaceViewModel.export({ workspaceViewModel.store.ready().sheet(destination.id)!!.value.toCsv() }, target)
										},
										onMessage = workspaceViewModel::say,
									)
								}
								else LaunchedEffect(state.loading) { if (!state.loading) backStack.remove(destination) }
							}
							entry<Destination.Document> { destination ->
								val state by workspaceViewModel.state.collectAsStateWithLifecycle()
								val document = state.workspace.documents.firstOrNull { it.id == destination.id }
								if (document != null) WithMessages(workspaceViewModel) {
									DocumentViewerScreen(
										document, remember(workspaceViewModel) { LibraryReader(workspaceViewModel) },
										remember(workspaceViewModel) { spaceActions(workspaceViewModel, open) { _, _ -> } }, goBack,
									)
								}
								else LaunchedEffect(state.loading) { if (!state.loading) backStack.remove(destination) }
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
									updateContent = { UpdateRow(update, onCheck = { updater.check() }, onOpen = { showUpdate = true }) },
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
										onRoutingMode = viewModel::setRoutingMode,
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
								LaunchedEffect(viewModel, sharedInto) { viewModel.refreshFromStorage() }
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
				sharing?.let { content ->
					val onSaved: (Int) -> Unit = { id ->
						sharedInto++
						openNote(id)
					}
					ShareSheet(
						content,
						onNewNote = { shareViewModel.createNote(onSaved) },
						onAddTo = { shareViewModel.addTo(it, onSaved) },
						onUpload = {
							shareViewModel.upload { Toast.makeText(activity.applicationContext, it, Toast.LENGTH_LONG).show() }
						},
						onDismiss = shareViewModel::dismiss,
					)
				}
				if (showUpdate && sharing == null)
					UpdateSheet(
						update,
						onDownload = updater::download,
						onCancel = updater::cancel,
						onInstall = { updater.install(activity) },
						onDismiss = { showUpdate = false },
					)
			}
		}
	}
}

private fun NotesTab.assistantScreen() =
	when (this) {
		NotesTab.HOME -> AIScreen.HOME
		NotesTab.UNLOAD -> AIScreen.HOME
		NotesTab.NOTES -> AIScreen.NOTES
		NotesTab.REMINDERS -> AIScreen.REMINDERS
		NotesTab.SEARCH -> AIScreen.SEARCH
		NotesTab.SPACES, NotesTab.DOCUMENTS, NotesTab.PROJECTS, NotesTab.SHEETS, NotesTab.STUDY -> AIScreen.HOME
	}
