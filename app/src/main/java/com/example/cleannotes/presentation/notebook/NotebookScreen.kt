package com.example.cleannotes.presentation.notebook

import androidx.activity.compose.BackHandler
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.isTask
import com.example.cleannotes.presentation.ui.home.HomeDashboard
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.components.ContentSheet
import com.example.cleannotes.presentation.ui.components.CustomTopBar
import com.example.cleannotes.presentation.ui.components.ListEndSpace
import com.example.cleannotes.presentation.ui.components.NewNoteFab
import com.example.cleannotes.presentation.ui.components.NoteCreationSheet
import com.example.cleannotes.presentation.ui.components.NotebookActionFab
import com.example.cleannotes.presentation.ui.components.NotebookBottomBar
import com.example.cleannotes.presentation.ui.components.SyncIndicator
import com.example.cleannotes.presentation.ui.components.SyncStatusButton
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
import androidx.compose.foundation.BorderStroke
import com.example.cleannotes.presentation.util.DateUtils
import java.text.SimpleDateFormat
import java.util.Date

typealias NoteChange = (Note, (NoteDocument) -> NoteDocument) -> Unit

/** The strip above the navigation row where scrolled content fades away. */
private val BottomFade = 4.dp
private val AssistantFabSize = 48.dp
private val BottomFabSpacing = 8.dp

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
	onQuickCreate: () -> Unit = { onCreate(false) },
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
	studyContent: @Composable (Dp) -> Unit = {},
	/** Web synchronisation, shown next to Settings while the phone is linked. */
	sync: SyncIndicator? = null,
	onSync: () -> Unit = {},
	/** Sends the chosen files to Documentos on the web and says how it went. */
	onUploadDocuments: (suspend (List<Uri>) -> String)? = null,
	/** The kinds of file offered by the picker for [onUploadDocuments]. */
	documentTypes: Array<String> = arrayOf("*/*"),
) {
	var searchFocusRequest by rememberSaveable { mutableIntStateOf(0) }
	val topBarScroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
		canScroll = { active && !state.isLoading && state.selectedTab != NotesTab.HOME }
	)
	LaunchedEffect(state.selectedTab, searchFocusRequest) {
		topBarScroll.state.heightOffset = 0f
		topBarScroll.state.contentOffset = 0f
	}
	BackHandler(enabled = active && state.selectedTab != NotesTab.HOME) {
		onTabSelected(NotesTab.HOME)
	}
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
	if (creating) NoteCreationSheet(
		onCreate = { reminder -> creating = false; onCreate(reminder) },
		onDismiss = { creating = false })
	val keyboardVisible =
		WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
	val folderName =
		if (state.selectedTab == NotesTab.NOTES)
			state.selectedFolderId?.let(folderNames::get)
		else null
	val create = { if (active && !state.deletion.busy) creating = true }
	// The status bar strip continues the header, so the clock sits on the same surface.
	val background = MaterialTheme.colorScheme.surface
	Scaffold(
		modifier = Modifier.nestedScroll(topBarScroll.nestedScrollConnection),
		containerColor = androidx.compose.ui.graphics.Color.Transparent,
		contentWindowInsets = WindowInsets.safeDrawing,
		snackbarHost = { DesignSnackbarHost(snackbar) },
		topBar = {
			Column {
				Box(
					Modifier
						.fillMaxWidth()
						.windowInsetsTopHeight(WindowInsets.statusBars)
						.background(background)
				)
				CustomTopBar(
					onSettings,
					scrollBehavior = topBarScroll,
					windowInsets = WindowInsets(0.dp),
					onToggleLayout = when (state.selectedTab) {
						NotesTab.HOME -> null
						NotesTab.NOTES, NotesTab.SEARCH -> ({ grid = !grid })
						NotesTab.REMINDERS, NotesTab.STUDY -> null
					},
					gridLayout = grid,
					// Home keeps the dock to navigation only, so the assistant moves up here.
					onAssistant = onAssistant.takeIf { state.selectedTab == NotesTab.HOME && !selecting },
					assistantEnabled = active && !state.deletion.busy,
					beforeSettings = sync?.takeIf { it.visible }?.let { indicator ->
						{ SyncStatusButton(indicator, onSync, onSettings) }
					},
					layoutLabel = if (grid) "Ver como lista" else "Ver en cuadrícula",
					title =
						when (state.selectedTab) {
							NotesTab.HOME -> stringResource(R.string.notebook)
							NotesTab.NOTES -> stringResource(R.string.notes)
							NotesTab.REMINDERS -> "Recordatorios"
							NotesTab.SEARCH -> stringResource(R.string.search)
							NotesTab.STUDY -> stringResource(R.string.study)
						},
				)
				HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
				if (selecting) NoteSelectionBar(
					selectedIds.size, !state.deletion.busy,
					onClose = { selectedIds = emptyList() },
					onSelectAll = {
						selectedIds = (selectedIds + visibleNotes.mapNotNull { it.id }).distinct()
					},
					onDelete = { onClearDeletionError(); confirmSelectionDelete = true },
					onShare = selectedNote?.let { note -> ({ sharing = note }) },
					onMove = selectedNote?.takeUnless { it.isReminder }
						?.let { note -> ({ moving = note; onClearFolderError() }) },
					onPin = selectedNote?.let { note -> ({ onUpdateNote(note) { it.copy(pinned = !it.pinned) } }) },
					pinned = selectedNote?.document?.pinned ?: false
				)
			}
		},
		bottomBar = {
			// Home creates notes from its header, so its dock holds navigation alone.
			val showNoteActions =
				!selecting && state.selectedTab != NotesTab.STUDY && state.selectedTab != NotesTab.HOME
			val assistant = onAssistant.takeIf { showNoteActions }
			if (!keyboardVisible) BoxWithConstraints(
				Modifier
					.fillMaxWidth()
					.padding(top = BottomFade)
					.windowInsetsPadding(
						WindowInsets.safeDrawing.only(
							WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
						)
					),
				contentAlignment = Alignment.TopCenter,
			) {
				val compact = maxWidth < 356.dp
				val sidePadding = if (compact && showNoteActions)
					((maxWidth - 312.dp) / 2).coerceIn(0.dp, 20.dp) else 20.dp
				Row(
					Modifier.padding(horizontal = sidePadding, vertical = 10.dp),
					horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
					verticalAlignment = Alignment.Bottom,
				) {
					NotebookBottomBar(
						selectedTab = state.selectedTab,
						onTabSelected = { tab ->
							onQueryChange(""); onTabSelected(tab)
							if (tab == NotesTab.SEARCH) searchFocusRequest++
						},
						modifier = Modifier.weight(1f, fill = false),
						enabled = !selecting && active && !state.deletion.busy,
					)
					if (showNoteActions) Column(
						horizontalAlignment = Alignment.CenterHorizontally,
						verticalArrangement = Arrangement.spacedBy(BottomFabSpacing),
					) {
						if (assistant != null) {
							NotebookActionFab(
								icon = AIIcons.Spark,
								label = "Abrir asistente",
								onClick = assistant,
								size = AssistantFabSize,
								containerColor = MaterialTheme.colorScheme.primary,
								contentColor = MaterialTheme.colorScheme.onPrimary,
								border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
								iconOffsetX = (-0.5).dp,
								enabled = active && !state.deletion.busy,
							)
						}
						NewNoteFab(create, folderName = folderName)
					}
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
					val notesTab = selectedTab in listOf(NotesTab.NOTES, NotesTab.SEARCH)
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
										onCreate = onQuickCreate,
										onToggleTask = { task ->
											onUpdateNote(task) {
												if (it.reminderCompleted) it.copy(reminderCompleted = false)
												else it.completeReminder(System.currentTimeMillis())
											}
										},
										onSeeAll = { onQueryChange(""); onTabSelected(NotesTab.NOTES) },
										selectedIds = selection,
										bottomSpace = listEnd,
										onUpload =
											if (onUploadDocuments != null && sync?.visible == true)
												({ uploadPicker.launch(documentTypes) })
											else null,
										uploading = uploading,
									)

								selectedTab == NotesTab.STUDY -> studyContent(listEnd)

								notesTab -> {
									val listLayoutState = rememberLazyStaggeredGridState()
									val gridLayoutState = rememberLazyStaggeredGridState()
									LaunchedEffect(searchFocusRequest) {
										if (selectedTab == NotesTab.SEARCH && searchFocusRequest > 0) {
											listLayoutState.requestScrollToItem(0)
											gridLayoutState.requestScrollToItem(0)
										}
									}
									val folderView = selectedTab == NotesTab.NOTES
									val sidePadding = if (folderView) 20.dp else 24.dp
									val searchHeader: @Composable () -> Unit = {
										Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
											SearchEntry(state.query, onQueryChange, focusRequest = searchFocusRequest)
											Row(
												Modifier
													.fillMaxWidth()
													.horizontalScroll(rememberScrollState())
													.selectableGroup(),
												horizontalArrangement = Arrangement.spacedBy(4.dp),
											) {
												listOf("Todas", "Fijadas", "Con imágenes")
													.forEach { label ->
														Surface(
															modifier =
																Modifier
																	.clip(RoundedCornerShape(12.dp))
																	.selectable(
																		filter == label,
																		role = Role.Tab,
																		onClick = { filter = label },
																	),
															color =
																if (filter == label)
																	MaterialTheme.colorScheme
																		.primaryContainer
																else androidx.compose.ui.graphics.Color.Transparent,
															shape = RoundedCornerShape(12.dp),
														) {
															Row(
																Modifier
																	.heightIn(min = 48.dp)
																	.padding(horizontal = 10.dp),
																verticalAlignment =
																	Alignment.CenterVertically,
																horizontalArrangement =
																	Arrangement.spacedBy(6.dp),
															) {
																if (filter == label)
																	Icon(
																		MindIcons.Check,
																		null,
																		Modifier.size(16.dp),
																	)
																Text(
																	label,
																	style =
																		MaterialTheme.typography
																			.bodySmall,
																)
															}
														}
													}
											}
											Text(
												if (state.query.isBlank()) "Busca en tu libreta" else "Coincidencias en título y contenido",
												style = MaterialTheme.typography.bodyMedium,
												color = MaterialTheme.colorScheme.onSurfaceVariant,
											)
										}
									}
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
													start = sidePadding,
													end = sidePadding,
													top = if (folderView) 18.dp else 8.dp,
													bottom = listEnd,
												),
											verticalItemSpacing = if (folderView) 8.dp else 16.dp,
											horizontalArrangement = Arrangement.spacedBy(16.dp),
										) {
											if (folderView) {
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
											} else {
												item(
													key = "collection-tools",
													span = StaggeredGridItemSpan.FullLine
												) { searchHeader() }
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
}

@Composable
private fun SearchEntry(
	value: String,
	onChange: (String) -> Unit,
	onClick: (() -> Unit)? = null,
	focusRequest: Int = 0
) {
	val requester = remember { FocusRequester() }
	val keyboard = LocalSoftwareKeyboardController.current
	LaunchedEffect(focusRequest) {
		if (onClick == null && focusRequest > 0) {
			requester.requestFocus()
			keyboard?.show()
		}
	}
	Surface(
		shape = RoundedCornerShape(14.dp),
		modifier = Modifier.appSurface(RoundedCornerShape(14.dp)),
		color = androidx.compose.ui.graphics.Color.Transparent,
	) {
		Row(
			Modifier
				.fillMaxWidth()
				.heightIn(min = 48.dp)
				.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
				.padding(horizontal = 12.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			DesignIcon(MindIcons.Search)
			if (onClick != null)
				Text("Buscar en tus notas", style = MaterialTheme.typography.bodyMedium)
			else
				BasicTextField(
					value,
					onChange,
					modifier = Modifier
						.weight(1f)
						.focusRequester(requester),
					singleLine = true,
					textStyle =
						MaterialTheme.typography.bodyMedium.copy(
							color = MaterialTheme.colorScheme.onSurface
						),
					cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
					decorationBox = { field ->
						Box {
							if (value.isBlank())
								Text(
									"Buscar en tus notas",
									style = MaterialTheme.typography.bodyMedium,
									color = MaterialTheme.colorScheme.onSurfaceVariant,
								)
							field()
						}
					},
				)
		}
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
