package com.example.cleannotes.presentation.notebook

import androidx.activity.compose.BackHandler
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.isTask
import com.example.cleannotes.presentation.spaces.DocumentsScreen
import com.example.cleannotes.presentation.spaces.FileSelectionBar
import com.example.cleannotes.presentation.spaces.NameDialog
import com.example.cleannotes.presentation.spaces.NewSheetSheet
import com.example.cleannotes.presentation.spaces.NoSpaceActions
import com.example.cleannotes.presentation.spaces.ProjectsScreen
import com.example.cleannotes.presentation.spaces.SearchScreen
import com.example.cleannotes.presentation.spaces.SearchTarget
import com.example.cleannotes.presentation.spaces.SheetsScreen
import com.example.cleannotes.presentation.spaces.Space
import com.example.cleannotes.presentation.spaces.SpaceActions
import com.example.cleannotes.presentation.spaces.SpacesScreen
import com.example.cleannotes.presentation.spaces.SpacesState
import com.example.cleannotes.presentation.ui.home.HomeDashboard
import com.example.cleannotes.presentation.ui.home.HomeQuickBar
import com.example.cleannotes.presentation.ui.home.HomeTopBar
import com.example.cleannotes.presentation.ui.edit_note.rememberVoiceDictation
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.cleannotes.presentation.ui.components.CreateOption
import com.example.cleannotes.presentation.ui.components.ContentSheet
import com.example.cleannotes.presentation.ui.components.CustomTopBar
import com.example.cleannotes.presentation.ui.components.ListEndSpace
import com.example.cleannotes.presentation.ui.components.NewNoteFab
import com.example.cleannotes.presentation.ui.components.NoteCreationSheet
import com.example.cleannotes.presentation.ui.components.NotebookActionFab
import com.example.cleannotes.presentation.ui.components.NotebookBottomBar
import com.example.cleannotes.presentation.ui.components.SyncIndicator
import com.example.cleannotes.presentation.ui.components.AppMenuButton
import com.example.cleannotes.presentation.ui.design.DesignIcon
import com.example.cleannotes.presentation.ui.design.DesignNoteCard
import com.example.cleannotes.presentation.ui.design.DesignSnackbarHost
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.appSurface
import com.example.cleannotes.presentation.ui.edit_note.ExportMenu
import com.example.cleannotes.presentation.ui.folders.FolderFilters
import com.example.cleannotes.presentation.ui.folders.FolderHeader
import com.example.cleannotes.presentation.ui.folders.FolderManager
import com.example.cleannotes.presentation.ui.folders.FolderSection
import com.example.cleannotes.presentation.ui.folders.MoveNoteSheet
import com.example.cleannotes.presentation.ui.motion.AppMotion
import com.example.cleannotes.presentation.util.DateUtils
import java.text.SimpleDateFormat
import java.util.Date

typealias NoteChange = (Note, (NoteDocument) -> NoteDocument) -> Unit

/** The strip above the navigation row where scrolled content fades away. */
private val BottomFade = 4.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebookScreen(
	state: NotesUiState,
	onTabSelected: (NotesTab) -> Unit,
	onQueryChange: (String) -> Unit,
	onRetry: () -> Unit,
	onDismissError: () -> Unit,
	onOpenNote: (Note) -> Unit,
	onCreate: (Boolean) -> Unit,
	onSettings: () -> Unit,
	onUpdateNote: NoteChange = { _, _ -> },
	onFolderSelected: (Int?) -> Unit = {},
	onSaveFolder: (Int?, String) -> Unit = { _, _ -> },
	onDeleteFolder: (Int) -> Unit = {},
	onMoveNote: (Note, Int?) -> Unit = { _, _ -> },
	onClearFolderError: () -> Unit = {},
	active: Boolean = true,
	onDeleteSelection: (Set<Int>) -> Unit = {},
	onClearDeletionError: () -> Unit = {},
	/** Entry point to the assistant, absent while the AI is disabled. */
	onAssistant: (() -> Unit)? = null,
	/** Inside a study notebook, which shows its own way back. */
	studyNested: Boolean = false,
	studyContent: @Composable (Dp) -> Unit = {},
	/** Mind Unload destination content and subtle pending badge. */
	unloadContent: @Composable (Dp) -> Unit = {},
	unloadPendingCount: Int = 0,
	onQuickUnload: (() -> Unit)? = null,
	onVoiceUnload: ((String) -> Unit)? = null,
	/** Web synchronisation, shown in the menu while the phone is linked. */
	sync: SyncIndicator? = null,
	onSync: () -> Unit = {},
	/** Sends the chosen files to Archivos on the web and says how it went. */
	onUploadDocuments: (suspend (List<Uri>) -> String)? = null,
	spaces: SpacesState = SpacesState(loading = false),
	spaceActions: SpaceActions = NoSpaceActions,
	/** What the spaces have to say, shown over the list. */
	messages: Flow<String> = emptyFlow(),
	/** The version that can be installed, if there is one. */
	update: String? = null,
	onUpdate: () -> Unit = {},
	/** A notice above the day on Inicio. */
	homeNotice: (@Composable () -> Unit)? = null,
) {
	var searchFocusRequest by rememberSaveable { mutableIntStateOf(0) }
	val topBarScroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
		canScroll = { active && !state.isLoading && state.selectedTab != NotesTab.HOME }
	)
	LaunchedEffect(state.selectedTab, searchFocusRequest) {
		topBarScroll.state.heightOffset = 0f
		topBarScroll.state.contentOffset = 0f
	}
	// The search opens over whatever was on screen, and closing it goes back there.
	var searchedFrom by rememberSaveable { mutableStateOf(NotesTab.HOME) }
	val goBack = {
		when {
			state.selectedTab == NotesTab.SEARCH -> {
				onQueryChange("")
				onTabSelected(searchedFrom)
			}
			state.selectedTab.isSection -> onTabSelected(NotesTab.SPACES)
			else -> onTabSelected(NotesTab.HOME)
		}
	}
	BackHandler(enabled = active && state.selectedTab != NotesTab.HOME) { goBack() }
	var filter by rememberSaveable { mutableStateOf("Todas") }
	var grid by rememberSaveable { mutableStateOf(false) }
	var selectedIds by rememberSaveable { mutableStateOf(listOf<Int>()) }
	var confirmSelectionDelete by rememberSaveable { mutableStateOf(false) }
	var deletionRevision by rememberSaveable { mutableIntStateOf(state.deletion.revision) }
	val latestState by rememberUpdatedState(state)
	val selection = remember(selectedIds) { selectedIds.toSet() }
	val selecting = selection.isNotEmpty()
	val visibleNotes = remember(
		state.allNotes,
		state.selectedTab,
		state.selectedFolderId,
		state.query,
		filter
	) { visibleNotes(state, filter) }
	val selectedNote =
		if (selectedIds.size == 1) state.allNotes.firstOrNull { it.id == selectedIds.first() } else null

	fun toggleSelection(note: Note) {
		if (latestState.deletion.busy) return
		val id = note.id ?: return
		selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
	}

	fun openOrSelect(note: Note) {
		if (selectedIds.isNotEmpty()) toggleSelection(note) else onOpenNote(note)
	}
	LaunchedEffect(state.deletion.revision) {
		if (deletionRevision != state.deletion.revision) {
			selectedIds = emptyList(); confirmSelectionDelete = false; deletionRevision =
				state.deletion.revision
		}
	}
	LaunchedEffect(state.allNotes, state.isLoading, state.deletion.busy) {
		if (!state.isLoading && !state.deletion.busy) {
			val available = state.allNotes.mapNotNull { it.id }.toHashSet()
			selectedIds = selectedIds.filter { it in available }
		}
		if (selectedIds.isEmpty()) confirmSelectionDelete = false
	}
	var selectedFiles by rememberSaveable { mutableStateOf(listOf<String>()) }
	var shownFiles by remember { mutableStateOf(listOf<String>()) }
	val chosenFiles = remember(selectedFiles, spaces.workspace.documents) {
		spaces.workspace.documents.filter { it.id in selectedFiles }
	}
	val choosing = selecting || chosenFiles.isNotEmpty()
	BackHandler(enabled = active && chosenFiles.isNotEmpty()) { selectedFiles = emptyList() }
	BackHandler(enabled = active && selecting) {
		if (!state.deletion.busy) {
			selectedIds = emptyList(); confirmSelectionDelete = false
		}
	}
	var sharing by remember { mutableStateOf<Note?>(null) }
	var managingFolders by rememberSaveable { mutableStateOf(false) }
	var moving by remember { mutableStateOf<Note?>(null) }
	if (managingFolders)
		FolderManager(
			state.folders,
			state.folderOperation,
			onSaveFolder,
			onDeleteFolder,
			onClearFolderError,
		) {
			managingFolders = false
			onClearFolderError()
		}
	moving?.let { original ->
		val note = state.allNotes.firstOrNull { it.id == original.id } ?: original
		MoveNoteSheet(
			note,
			state.folders,
			state.folderOperation,
			onMove = { onMoveNote(note, it) },
			onManage = {
				moving = null
				managingFolders = true
				onClearFolderError()
			},
			onDismiss = {
				moving = null
				onClearFolderError()
			},
		)
	}
	val snackbar = remember { SnackbarHostState() }
	LaunchedEffect(messages) { messages.collect { snackbar.showSnackbar(it, withDismissAction = true) } }
	val linked = sync?.visible == true
	val uploadScope = rememberCoroutineScope()
	var uploading by remember { mutableStateOf(false) }
	val uploadPicker =
		rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files ->
			val upload = onUploadDocuments
			if (files.isEmpty() || upload == null) return@rememberLauncherForActivityResult
			uploading = true
			uploadScope.launch {
				val message =
					try {
						upload(files)
					} finally {
						uploading = false
					}
				snackbar.showSnackbar(message, withDismissAction = true)
			}
		}
	val tabStates = rememberSaveableStateHolder()
	val notes = remember(state.allNotes) { state.allNotes.filterNot { it.isReminder } }
	val tasks = remember(state.allNotes) { state.allNotes.filter { it.isTask } }
	val folderCounts = remember(notes) { notes.groupingBy { it.folderId }.eachCount() }
	val folderNames = remember(state.folders) { state.folders.associate { it.id to it.name } }
	if (confirmSelectionDelete && selecting) BatchDeleteDialog(
		selectedIds.size,
		state.deletion,
		onDismiss = { confirmSelectionDelete = false },
		onConfirm = { onDeleteSelection(selection) })
	sharing?.let { note ->
		ExportMenu(note.title, note.document) {
			sharing = null
		}
	}
	var creating by rememberSaveable { mutableStateOf(false) }
	var newProject by rememberSaveable { mutableStateOf(false) }
	var newSheet by rememberSaveable { mutableStateOf(false) }
	val upload = { uploadPicker.launch(arrayOf("*/*")) }
	if (creating) {
		fun option(title: String, icon: ImageVector, detail: String, action: () -> Unit) =
			CreateOption(title, icon, detail) { creating = false; action() }
		val note = option("Nueva nota", MindIcons.EditNote, "Guarda una idea o una lista") { onCreate(false) }
		val reminder = option("Nuevo recordatorio", MindIcons.Notifications, "Programa un aviso") { onCreate(true) }
		val project = option("Nuevo proyecto", MindIcons.Board, "Un tablero con columnas y tareas") { newProject = true }
		val sheet = option("Nueva hoja", MindIcons.Table, "Deudas, gastos o una tabla en blanco") { newSheet = true }
		val file =
			if (onUploadDocuments != null && linked && !uploading)
				option("Subir archivo", MindIcons.Upload, "A Archivos, también en la web", upload)
			else null
		val first = when (state.selectedTab) {
			NotesTab.REMINDERS -> reminder
			NotesTab.DOCUMENTS -> file
			NotesTab.PROJECTS -> project
			NotesTab.SHEETS -> sheet
			else -> null
		}
		NoteCreationSheet(listOfNotNull(first, note, reminder, project, sheet, file).distinct(), onDismiss = { creating = false })
	}
	if (newProject) NameDialog(
		"Nuevo proyecto", "Nombre", action = "Crear", secondLabel = "Descripción (opcional)", onDismiss = { newProject = false },
	) { name, description -> newProject = false; spaceActions.createProject(name, description) }
	if (newSheet) NewSheetSheet(
		onDismiss = { newSheet = false },
		onImport = { newSheet = false; spaceActions.importSheet(it) },
	) { newSheet = false; spaceActions.createSheet(it) }
	val keyboardVisible =
		WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
	val folderName =
		if (state.selectedTab == NotesTab.NOTES)
			state.selectedFolderId?.let(folderNames::get)
		else null
	val create = { if (active && !state.deletion.busy) creating = true }
	val openSearch: () -> Unit = {
		searchedFrom = state.selectedTab
		onQueryChange("")
		onTabSelected(NotesTab.SEARCH)
		searchFocusRequest++
	}
	val voiceSavedMessage = stringResource(R.string.home_voice_saved)
	val startHomeVoiceDictation = rememberVoiceDictation(
		onText = { dictated ->
			val clean = dictated.trim()
			if (clean.isNotEmpty()) {
				onVoiceUnload?.invoke(clean)
				uploadScope.launch { snackbar.showSnackbar(voiceSavedMessage, withDismissAction = true) }
			}
		},
		onError = { error ->
			uploadScope.launch { snackbar.showSnackbar(error, withDismissAction = true) }
		},
	)
	val controlsEnabled = !choosing && active && !state.deletion.busy
	// The status bar strip continues the header, so the clock sits on the same surface.
	val background = MaterialTheme.colorScheme.surface
	Box(Modifier.fillMaxSize()) {
	Scaffold(
		modifier = Modifier.nestedScroll(topBarScroll.nestedScrollConnection),
		containerColor = androidx.compose.ui.graphics.Color.Transparent,
		contentWindowInsets = WindowInsets.safeDrawing,
		snackbarHost = { DesignSnackbarHost(snackbar) },
		floatingActionButton = {
			if (!keyboardVisible && state.selectedTab != NotesTab.HOME && state.selectedTab != NotesTab.SEARCH) {
				NewNoteFab(create, folderName = folderName, enabled = controlsEnabled)
			}
		},
		topBar = {
			// Covered while something is selected, so it is not there for TalkBack either.
			Column(if (choosing) Modifier.clearAndSetSemantics {} else Modifier) {
				Box(
					Modifier
						.fillMaxWidth()
						.windowInsetsTopHeight(WindowInsets.statusBars)
						.background(background)
				)
				if (state.selectedTab == NotesTab.HOME) {
					HomeTopBar(
						onSettings = onSettings,
						sync = sync,
						onSync = onSync,
						onAssistant = onAssistant,
						enabled = active && !selecting && !state.deletion.busy,
						update = update,
					)
				} else {
					CustomTopBar(
						scrollBehavior = topBarScroll,
						windowInsets = WindowInsets(0.dp),
						searchEnabled = active && !selecting && !state.deletion.busy,
						onSearch = if (state.selectedTab == NotesTab.SEARCH) null else openSearch,
						onQuickUnload = onQuickUnload.takeIf { state.selectedTab != NotesTab.SEARCH && state.selectedTab != NotesTab.UNLOAD },
						onBack = goBack.takeIf {
							state.selectedTab == NotesTab.SEARCH ||
								state.selectedTab.isSection && !(state.selectedTab == NotesTab.STUDY && studyNested)
						},
						backLabel = if (state.selectedTab.isSection) "Volver a Espacios" else "Cerrar búsqueda",
						menu = {
							AppMenuButton(
								onSettings,
								sync = sync,
								onSync = onSync,
								onAssistant = onAssistant,
								assistantEnabled = active && !selecting && !state.deletion.busy,
								onToggleLayout = if (state.selectedTab == NotesTab.NOTES) ({ grid = !grid }) else null,
								gridLayout = grid,
								update = update,
								onUpdate = onUpdate,
							)
						},
						title =
							when (state.selectedTab) {
								NotesTab.HOME -> stringResource(R.string.notebook)
								NotesTab.UNLOAD -> stringResource(R.string.unload_title)
								NotesTab.NOTES -> stringResource(R.string.notes)
								NotesTab.REMINDERS -> "Recordatorios"
								NotesTab.SPACES -> stringResource(R.string.spaces)
								NotesTab.DOCUMENTS -> Space.DOCUMENTS.title
								NotesTab.PROJECTS -> Space.PROJECTS.title
								NotesTab.SHEETS -> Space.SHEETS.title
								NotesTab.SEARCH -> stringResource(R.string.search)
								NotesTab.STUDY -> stringResource(R.string.study)
							},
					)
				}
			}
		},
		bottomBar = {
			if (!keyboardVisible) {
				Column(Modifier.fillMaxWidth()) {
					if (state.selectedTab == NotesTab.HOME) {
						Box(
							Modifier
								.fillMaxWidth()
								.background(
									Brush.verticalGradient(
										listOf(Color.Transparent, background.copy(alpha = 0.88f), background)
									)
								)
								.padding(top = BottomFade, bottom = 10.dp)
						) {
							HomeQuickBar(
								onSearch = openSearch,
								onUnload = { onQuickUnload?.invoke() ?: openSearch() },
								onVoice = {
									when {
										onVoiceUnload != null -> startHomeVoiceDictation()
										onQuickUnload != null -> onQuickUnload()
										else -> openSearch()
									}
								},
								enabled = controlsEnabled,
							)
						}
					}
					NotebookBottomBar(
						selectedTab = if (state.selectedTab == NotesTab.SEARCH) searchedFrom else state.selectedTab,
						onTabSelected = { tab -> onQueryChange(""); onTabSelected(tab) },
						enabled = controlsEnabled,
						unloadPendingCount = unloadPendingCount,
					)
				}
			}
		},
	) { padding ->
		val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
		// The bottom bar floats: content runs behind it, and lists end far enough above it.
		val behindBar =
			PaddingValues(
				start = padding.calculateStartPadding(direction),
				top = padding.calculateTopPadding(),
				end = padding.calculateEndPadding(direction),
			)
		// With the keyboard open there is no bar, and imePadding already keeps clear of it.
		val listEnd =
			if (keyboardVisible) ListEndSpace
			else padding.calculateBottomPadding() + ListEndSpace
		ContentSheet(behindBar, flat = true) {
			Column(
				Modifier
					.fillMaxSize()
					.imePadding()
			) {
				if (state.error != null)
					Row(
						Modifier.padding(horizontal = 24.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Text(
							"No se pudo completar la operación",
							Modifier.weight(1f),
							color = MaterialTheme.colorScheme.error,
						)
						TextButton(
							onClick = if (state.error == NotesError.LOAD) onRetry else onDismissError
						) {
							Text("Reintentar")
						}
					}
				AnimatedContent(
					targetState = state.isLoading to state.selectedTab,
					modifier = Modifier.fillMaxSize(),
					transitionSpec = {
						AppMotion.content(targetState.second.ordinal >= initialState.second.ordinal)
					},
					label = "notebookSection",
				) { (loading, selectedTab) ->
					if (loading)
						Box(
							Modifier.fillMaxSize(),
							contentAlignment = Alignment.Center,
						) {
							CircularProgressIndicator()
						}
					else
						tabStates.SaveableStateProvider(selectedTab) {
							when {
								selectedTab == NotesTab.HOME -> HomeDashboard(
										notes = notes,
										tasks = tasks,
										folderNames = folderNames,
										onOpen = ::openOrSelect,
										onSelect = { toggleSelection(it); onClearDeletionError() },
										onToggleTask = { task ->
											onUpdateNote(task) {
												if (it.reminderCompleted) it.copy(reminderCompleted = false)
												else it.completeReminder(System.currentTimeMillis())
											}
										},
										onSeeAll = { onQueryChange(""); onTabSelected(NotesTab.NOTES) },
										onCreateTask = { onCreate(true) },
										onCreateNote = { onCreate(false) },
										selectedIds = selection,
										bottomSpace = listEnd,
										notice = homeNotice,
									)

								selectedTab == NotesTab.UNLOAD -> unloadContent(listEnd)

								selectedTab == NotesTab.STUDY -> studyContent(listEnd)

								selectedTab == NotesTab.SPACES -> SpacesScreen(
									spaces, linked, listEnd, spaceActions,
									onOpen = { onTabSelected(NotesTab.valueOf(it)) }, onSettings = onSettings,
								)

								selectedTab == NotesTab.DOCUMENTS -> DocumentsScreen(
									spaces, linked, listEnd, spaceActions, uploading, onUpload = upload, onSettings = onSettings,
									selected = remember(chosenFiles) { chosenFiles.mapTo(HashSet()) { it.id } },
									onSelect = { selectedFiles = if (it.id in selectedFiles) selectedFiles - it.id else selectedFiles + it.id },
									onShown = { shownFiles = it },
								)

								selectedTab == NotesTab.PROJECTS ->
									ProjectsScreen(spaces, listEnd, spaceActions) { newProject = true }

								selectedTab == NotesTab.SHEETS ->
									SheetsScreen(spaces, listEnd, spaceActions) { newSheet = true }

								selectedTab == NotesTab.SEARCH -> SearchScreen(
									state.query, onQueryChange, state.allNotes, state.folders, spaces,
									searchFocusRequest, listEnd, selection,
									onSelect = { toggleSelection(it); onClearDeletionError() },
								) { target ->
									when (target) {
										is SearchTarget.OpenNote -> openOrSelect(target.note)
										is SearchTarget.Folder -> {
											onQueryChange("")
											onFolderSelected(target.id)
											onTabSelected(NotesTab.NOTES)
										}
										is SearchTarget.Project -> spaceActions.openProject(target.id, target.card)
										is SearchTarget.Document -> spaceActions.openDocument(target.id)
										is SearchTarget.Sheet -> spaceActions.openSheet(target.id)
										is SearchTarget.Notebook -> spaceActions.openNotebook(target.id, target.topic)
									}
								}

								selectedTab == NotesTab.NOTES -> {
									val listLayoutState = rememberLazyStaggeredGridState()
									val gridLayoutState = rememberLazyStaggeredGridState()
									Crossfade(
										targetState = grid,
										animationSpec = tween(AppMotion.Short),
										label = "noteCollectionLayout",
									) { gridMode ->
										LazyVerticalStaggeredGrid(
											columns = if (gridMode) StaggeredGridCells.Adaptive(128.dp) else StaggeredGridCells.Fixed(
												1
											),
											state = if (gridMode) gridLayoutState else listLayoutState,
											contentPadding =
												PaddingValues(
													start = 20.dp,
													end = 20.dp,
													top = 18.dp,
													bottom = listEnd,
												),
											verticalItemSpacing = 8.dp,
											horizontalArrangement = Arrangement.spacedBy(16.dp),
										) {
											item(key = "folder-header", span = StaggeredGridItemSpan.FullLine) {
												FolderHeader {
													managingFolders = true
													onClearFolderError()
												}
											}
											item(key = "folder-filters", span = StaggeredGridItemSpan.FullLine) {
												FolderFilters(
													state.folders,
													notes.size,
													folderCounts,
													state.selectedFolderId,
													onFolderSelected
												)
											}
											item(key = "folder-section", span = StaggeredGridItemSpan.FullLine) {
												val name = folderName
													?: if (state.selectedFolderId == 0) "Sin carpeta" else "Todas las notas"
												FolderSection(name, visibleNotes.size, filter, onFilter = { filter = it })
											}

											items(
												visibleNotes,
												key = { requireNotNull(it.id) },
											) { note ->
												DesignNoteCard(
													note,
													modifier = Modifier.animateItem(),
													onClick = { openOrSelect(note) },
													onLongClick = { toggleSelection(note); onClearDeletionError() },
													selectionMode = selecting, selected = note.id in selection,
													containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
													compact = gridMode,
													folder = note.folderId?.let(folderNames::get),
												)
											}
											if (visibleNotes.isEmpty())
												item(span = StaggeredGridItemSpan.FullLine) {
													EmptyDesignState(
														"Sin notas aquí",
														"Prueba otra búsqueda o guarda una nueva idea.",
														"Crear una nota",
													) {
														onCreate(false)
													}
												}
										}
									}
								}

								else ->
									ReminderCollection(
										visibleNotes, ::openOrSelect, onCreate, onUpdateNote,
										selectedIds = selection, onToggleSelection = ::toggleSelection,
										onSelect = { toggleSelection(it); onClearDeletionError() },
										bottomSpace = listEnd,
									)
							}
						}
				}
			}
		}
	}
		if (selecting) NoteSelectionBar(
				selectedIds.size, !state.deletion.busy,
				onClose = { selectedIds = emptyList() },
				onSelectAll = if (state.selectedTab == NotesTab.SEARCH) null else ({
					selectedIds = (selectedIds + visibleNotes.mapNotNull { it.id }).distinct()
				}),
				onDelete = { onClearDeletionError(); confirmSelectionDelete = true },
				onShare = selectedNote?.let { note -> ({ sharing = note }) },
				onMove = selectedNote?.takeUnless { it.isReminder }
					?.let { note -> ({ moving = note; onClearFolderError() }) },
				onPin = selectedNote?.let { note -> ({ onUpdateNote(note) { it.copy(pinned = !it.pinned) } }) },
				pinned = selectedNote?.document?.pinned ?: false
			)
		else if (chosenFiles.isNotEmpty()) FileSelectionBar(
			chosenFiles, spaceActions,
			onClose = { selectedFiles = emptyList() },
			onSelectAll = { selectedFiles = (selectedFiles + shownFiles).distinct() },
		)
	}
}

@Composable
private fun EmptyDesignState(title: String, body: String, action: String, onAction: () -> Unit) {
	Column(
		Modifier
			.fillMaxWidth()
			.animateContentSize()
			.padding(vertical = 32.dp),
		verticalArrangement = Arrangement.spacedBy(16.dp),
	) {
		Text(title, style = MaterialTheme.typography.titleLarge)
		Text(
			body,
			style = MaterialTheme.typography.bodyMedium,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
		)
		Button(onClick = onAction, shape = RoundedCornerShape(16.dp)) { Text(action) }
	}
}

@Composable
private fun ReminderCollection(
	notes: List<Note>,
	onOpen: (Note) -> Unit,
	onCreate: (Boolean) -> Unit,
	update: NoteChange,
	selectedIds: Set<Int>,
	onToggleSelection: (Note) -> Unit,
	onSelect: (Note) -> Unit,
	bottomSpace: Dp,
) {
	val selecting = selectedIds.isNotEmpty()
	val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
	var editing by remember { mutableStateOf<Note?>(null) }
	var snoozing by remember { mutableStateOf<Int?>(null) }
	editing?.let { note ->
		com.example.cleannotes.presentation.ui.edit_note.ReminderSheet(
			note.title,
			note.document,
			onConfirm = { draft ->
				update(note) { it.copy(reminder = draft.reminder, reminderCompleted = false) }
				editing = null
			},
			onDismiss = { editing = null },
		)
	}
	val reminders = remember(notes) { notes.sortedBy { it.document.reminder?.at ?: Long.MAX_VALUE } }
	val groups = remember(reminders) {
		reminders.groupBy {
			it.document.reminder?.at?.let(DateUtils::dayKey) ?: "Sin fecha"
		}
	}
	LazyColumn(
		contentPadding =
			PaddingValues(
				start = 24.dp,
				end = 24.dp,
				top = 8.dp,
				bottom = bottomSpace
			),
		verticalArrangement = Arrangement.spacedBy(8.dp),
	) {
		item {
			Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
				Text(
					"Tus pendientes, en orden.",
					Modifier.weight(1f),
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
				FilledTonalIconButton(
					onClick = { onCreate(true) },
					enabled = !selecting
				) { Icon(MindIcons.Add, "Nuevo recordatorio") }
			}
		}


		groups.forEach { (_, group) ->
			val at = group.first().document.reminder?.at
			item {
				Column(
					Modifier.padding(top = 12.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text(
						if (at == null) "Sin aviso"
						else SimpleDateFormat("d MMMM", locale).format(Date(at)),
						style = MaterialTheme.typography.labelLarge,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
				}
			}
			items(group, key = { requireNotNull(it.id) }) { note ->
				val doc = note.document
				Row(
					Modifier
						.fillMaxWidth()
						.heightIn(min = 72.dp)
						.animateItem(),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Checkbox(
						if (selecting) note.id in selectedIds else false,
						{ if (selecting) onToggleSelection(note) else update(note) { it.completeReminder(System.currentTimeMillis()) } },
						modifier =
							Modifier.semantics {
								contentDescription =
									if (selecting) "Seleccionar ${note.title}" else "Completar ${note.title}"
							},
					)
					Column(
						Modifier
							.weight(1f)
							.clip(RoundedCornerShape(12.dp))
							.combinedClickable(
								onClick = {
									if (selecting || note.isReminder) onOpen(note) else editing = note
								},
								onLongClick = { onSelect(note) },
								onLongClickLabel = "Seleccionar recordatorio",
							)
							.padding(vertical = 12.dp),
						verticalArrangement = Arrangement.spacedBy(4.dp),
					) {
						Text(note.title, style = MaterialTheme.typography.titleSmall)
						Text(
							doc.reminder?.let {
								DateUtils.getTime(it.at) +
										(if (it.repeatUnit == "none") "" else " · Repite")
							} ?: "Sin notificación",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
						)
					}
					// Its room stays while selecting, so the text does not reflow.
					if (doc.reminder != null && selecting) Spacer(Modifier.size(48.dp))
					if (doc.reminder != null && !selecting)
						Box {
							IconButton(onClick = { snoozing = note.id }) {
								Icon(
									MindIcons.Clock,
									"Posponer ${note.title}",
								)
							}
							DropdownMenu(snoozing == note.id, { snoozing = null }) {
								listOf(
									10 to "10 minutos",
									60 to "1 hora",
									1440 to "1 día",
								)
									.forEach { (minutes, label) ->
										DropdownMenuItem(
											text = { Text(label) },
											onClick = {
												snoozing = null
												update(note) { latest ->
													latest.copy(
														reminder =
															latest.reminder?.copy(
																at =
																	System.currentTimeMillis() +
																			minutes * 60_000L
															)
													)
												}
											},
										)
									}
							}
						}
				}
			}
		}
		if (reminders.isEmpty())
			item {
				EmptyDesignState(
					"Todo al día",
					"Añade un aviso para lo que quieras retomar.",
					"Añadir recordatorio",
				) {
					onCreate(true)
				}
			}
	}
}
