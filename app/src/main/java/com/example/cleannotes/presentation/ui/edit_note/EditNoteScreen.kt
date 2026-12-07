package com.example.cleannotes.presentation.ui.edit_note

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.cleannotes.data.links.LinkPreviews
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.components.ContentSheet
import com.example.cleannotes.presentation.ui.design.*
import com.example.cleannotes.presentation.ui.edit_note.blocks.*
import kotlinx.coroutines.launch

/** What the editor asks of the rest of the app. */
class EditorActions(
	val openNote: (Int) -> Unit = {},
	val moveToFolder: (Int?) -> Unit = {},
	val delete: () -> Unit = {},
	/** Store pending changes now: the editor may not be seen again. */
	val flush: () -> Unit = {},
	val discard: () -> Unit = {},
	val errorShown: () -> Unit = {},
	val openAISettings: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditNoteScreen(
	state: EditNoteUiState,
	onEvent: (EditNoteEvent) -> Unit,
	onSaveAndClose: () -> Unit,
	onBack: () -> Unit,
	quickCapture: Boolean = false,
	active: Boolean = true,
	onAssistant: (() -> Unit)? = null,
	editorContext: EditorContext = EditorContext(),
	actions: EditorActions = EditorActions(),
	/** Null while the AI is disabled, so the editor shows no trace of it. */
	ai: EditorAssistant? = null,
	history: EditorHistoryStore = remember { EditorHistoryStore() },
) {
	val event by rememberUpdatedState(onEvent)
	val callbacks by rememberUpdatedState(actions)
	val others by rememberUpdatedState(editorContext)
	val enabled = !state.isLoading && !state.loadFailed && !state.isClosing
	// A new controller only when the body is replaced from storage: edits never rebuild it.
	val controller =
		remember(state.revision) {
			BlockEditorController(state.body.document, history.forRevision(state.revision)).also {
				it.onChange = { document -> event(EditNoteEvent.EnteredDocument(document)) }
			}
		}
	SideEffect { controller.updateContext(editorContext) }
	val context = LocalContext.current
	val focusManager = LocalFocusManager.current
	val keyboard = LocalSoftwareKeyboardController.current
	val uriHandler = LocalUriHandler.current
	val scope = rememberCoroutineScope()
	val snackbar = remember { SnackbarHostState() }
	val list = rememberLazyListState()
	fun blur() {
		keyboard?.hide()
		focusManager.clearFocus()
	}
	fun message(text: String) {
		scope.launch {
			snackbar.currentSnackbarData?.dismiss()
			snackbar.showSnackbar(text)
		}
	}
	var imageAnchor by rememberSaveable { mutableStateOf<String?>(null) }
	val media =
		rememberEditorMedia { file ->
			controller.insert(imageBlock(file), imageAnchor ?: controller.anchorId)
			imageAnchor = null
		}
	val attach = rememberFileAttachments(media) { added ->
		controller.update { it.copy(files = it.files + added) }
	}
	val dictate = rememberVoiceDictation(controller::insertText) { media.error = it }

	var noteMenu by rememberSaveable { mutableStateOf(false) }
	var detailsMenu by rememberSaveable { mutableStateOf(false) }
	var reminder by rememberSaveable { mutableStateOf(false) }
	var share by rememberSaveable { mutableStateOf(false) }
	var addMenu by rememberSaveable { mutableStateOf(false) }
	var convertMenu by rememberSaveable { mutableStateOf(false) }
	var blockMenu by rememberSaveable { mutableStateOf(false) }
	var formatMenu by rememberSaveable { mutableStateOf(false) }
	var imageMenu by rememberSaveable { mutableStateOf(false) }
	var notePicker by rememberSaveable { mutableStateOf(false) }
	var linkDialog by rememberSaveable { mutableStateOf(false) }
	var folderMenu by rememberSaveable { mutableStateOf(false) }
	var confirmDelete by rememberSaveable { mutableStateOf(false) }
	var discard by remember { mutableStateOf(false) }
	/** What the assistant may receive, captured before its sheet takes the focus. */
	var aiTargets by remember(controller) { mutableStateOf<Map<AIScope, AITarget>?>(null) }
	val openAI: (() -> Unit)? =
		if (ai == null) null
		else
			({
				aiTargets = controller.aiTargets()
				keyboard?.hide()
			})

	fun openLink(url: String) {
		try {
			require(isOpenableUrl(url))
			uriHandler.openUri(url)
		} catch (_: Exception) {
			message("No hay una aplicación disponible para abrir el enlace.")
		}
	}
	fun follow(noteId: Int, createdAt: Long) {
		val target = others.target(noteId, createdAt)
		if (target == null) {
			if (others.loaded) message("La nota referenciada ya no existe.")
		} else {
			blur()
			callbacks.flush()
			callbacks.openNote(target.id)
		}
	}
	/** Removes the chosen blocks and offers to bring them back. */
	fun delete() {
		controller.delete()
		scope.launch {
			snackbar.currentSnackbarData?.dismiss()
			if (
				snackbar.showSnackbar("Bloque eliminado", "Deshacer", duration = SnackbarDuration.Short) ==
					SnackbarResult.ActionPerformed
			)
				controller.undo()
		}
	}
	fun copy() {
		ClipboardBlocks.write(context, controller.selectedBlocks())
		message("Bloques copiados")
	}
	val listener =
		remember(controller, media) {
			EditorViewListener(controller, media, context, { imageAnchor = it }, ::follow)
		}
	val blockActions =
		remember(controller) {
			object : BlockActions {
				override fun openReference(noteId: Int, createdAt: Long) = follow(noteId, createdAt)

				override fun showBlockMenu(id: String) {
					if (controller.selecting) controller.toggleSelected(id)
					else {
						if (controller.activeId != id || !controller.focused)
							controller.highlight(id)
						keyboard?.hide()
						blockMenu = true
					}
				}

				override fun showError(message: String) = message(text = message)
			}
		}
	SideEffect {
		controller.onBlur = ::blur
		controller.onRequest = { request ->
			keyboard?.hide()
			when (request) {
				BlockRequest.IMAGE -> {
					imageAnchor = controller.anchorId
					imageMenu = true
				}
				BlockRequest.LINK -> linkDialog = true
				BlockRequest.NOTE -> notePicker = true
			}
		}
	}

	val close: () -> Unit = {
		when {
			state.loadFailed -> onBack()
			state.saveStatus == SaveStatus.ERROR && state.hasChanges -> discard = true
			else -> {
				blur()
				onSaveAndClose()
			}
		}
	}
	BackHandler(enabled = active) {
		when {
			controller.trigger != null -> controller.closeMenu()
			controller.selecting -> controller.endSelection()
			else -> close()
		}
	}
	LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { callbacks.flush() }
	// Writing can start at once: a new note opens with the cursor in its first line.
	LaunchedEffect(controller) {
		val fresh =
			state.revision == 0 && state.title.isBlank() && state.body.document.isEmpty
		if (!state.isLoading && !state.loadFailed && (fresh || quickCapture)) {
			withFrameNanos {}
			controller.blocks
				.lastOrNull { it.type.textual }
				?.let { controller.focus(Caret(it.id, it.text.length)) }
		}
	}
	LaunchedEffect(media.error) {
		media.error?.let {
			media.error = null
			message(it)
		}
	}
	LaunchedEffect(state.actionError) {
		state.actionError?.let {
			message(it)
			callbacks.errorShown()
		}
	}
	val notifications =
		androidx.activity.compose.rememberLauncherForActivityResult(
			androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
		) { allowed ->
			if (!allowed) message("Activa las notificaciones en Ajustes para recibir el aviso.")
		}

	val document = controller.document
	if (noteMenu && enabled) {
		val groups = if (controller.selecting) {
			val hasSelection = controller.selected.isNotEmpty()
			listOf(
				listOf(
					NoteAction("Seleccionar todos", MindIcons.SelectAll) { controller.selectAll() },
					NoteAction("Subir bloques", MindIcons.ArrowUpward, enabled = hasSelection) {
						controller.move(up = true)
					},
					NoteAction("Bajar bloques", MindIcons.ArrowDownward, enabled = hasSelection) {
						controller.move(up = false)
					},
					NoteAction("Aumentar nivel", MindIcons.FormatIndentIncrease, enabled = hasSelection) {
						controller.indent()
					},
					NoteAction("Reducir nivel", MindIcons.FormatIndentDecrease, enabled = hasSelection) {
						controller.outdent()
					},
				),
				buildList {
					add(NoteAction("Convertir bloques", MindIcons.SwapHoriz, enabled = hasSelection) {
						convertMenu = true
					})
					add(NoteAction("Duplicar bloques", MindIcons.Duplicate, enabled = hasSelection) {
						controller.duplicate()
					})
					add(NoteAction("Copiar bloques", MindIcons.ContentCopy, enabled = hasSelection, onClick = ::copy))
					if (openAI != null)
						add(NoteAction("Acciones de IA", AIIcons.Spark, enabled = hasSelection, onClick = openAI))
					add(NoteAction("Eliminar bloques", MindIcons.Delete, destructive = true, enabled = hasSelection, onClick = ::delete))
				},
			)
		} else {
			listOf(
				buildList {
					add(NoteAction("Añadir bloque", MindIcons.Add) { addMenu = true })
					add(NoteAction("Formato y espaciado", MindIcons.TextFormat) { formatMenu = true })
					add(NoteAction("Acciones del bloque", MindIcons.DragIndicator) { blockMenu = true })
					add(NoteAction("Seleccionar bloques", MindIcons.SelectAll) { controller.startSelection() })
					if (openAI != null) add(NoteAction("Acciones de IA", AIIcons.Spark, onClick = openAI))
				},
				buildList {
					add(NoteAction(if (document.pinned) "Desfijar nota" else "Fijar nota", MindIcons.PushPin) {
						controller.update { it.copy(pinned = !it.pinned) }
					})
					add(NoteAction("Editar detalles", MindIcons.EditNote) { blur(); detailsMenu = true })
					add(NoteAction("Mover a carpeta", MindIcons.FolderOpen) { blur(); folderMenu = true })
					add(NoteAction("Recordatorio", MindIcons.Notifications) { blur(); reminder = true })
					add(NoteAction("Compartir o exportar", MindIcons.Share) { blur(); share = true })
					onAssistant?.let { add(NoteAction("Asistente", AIIcons.Spark, onClick = it)) }
				},
				listOf(
					NoteAction("Lista de tareas", MindIcons.Checklist) { controller.add(BlockType.CHECKLIST) },
					NoteAction("Referenciar nota", MindIcons.AlternateEmail) { notePicker = true },
					NoteAction("Imágenes y archivos", MindIcons.Image, enabled = !media.importing) {
						imageAnchor = controller.anchorId
						imageMenu = true
					},
					NoteAction("Dictar por voz", MindIcons.Mic, onClick = dictate),
				),
				listOf(
					NoteAction("Deshacer", MindIcons.Undo, enabled = controller.canUndo) { controller.undo() },
					NoteAction("Rehacer", MindIcons.Redo, enabled = controller.canRedo) { controller.redo() },
					NoteAction("Eliminar nota", MindIcons.Delete, destructive = true) { blur(); confirmDelete = true },
				),
			)
		}
		NoteActionsSheet(
			if (controller.selecting) "Acciones de bloques" else "Acciones de la nota",
			groups,
			onDismiss = { noteMenu = false },
		)
	}
	if (detailsMenu)
		NoteDetailsSheet(document, editorContext, enabled, controller::update) { detailsMenu = false }

	if (discard)
		AlertDialog(
			onDismissRequest = { discard = false },
			title = { Text("Hay cambios sin guardar") },
			text = { Text("Puedes seguir editando o descartar los cambios pendientes.") },
			confirmButton = {
				TextButton(
					onClick = {
						discard = false
						actions.discard()
						onBack()
					}
				) {
					Text("Descartar")
				}
			},
			dismissButton = {
				TextButton(onClick = { discard = false }) { Text("Seguir editando") }
			},
		)
	if (confirmDelete)
		AlertDialog(
			onDismissRequest = { confirmDelete = false },
			title = { Text("¿Eliminar esta nota?") },
			text = { Text("Se borrará la nota y su aviso. No se puede deshacer.") },
			confirmButton = {
				TextButton(
					onClick = {
						confirmDelete = false
						actions.delete()
					}
				) {
					Text("Eliminar", color = MaterialTheme.colorScheme.error)
				}
			},
			dismissButton = {
				TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") }
			},
		)
	if (share) ExportMenu(state.title, document) { share = false }
	if (reminder)
		ReminderSheet(
			state.title,
			document,
			onConfirm = { draft ->
				controller.update {
					it.copy(reminder = draft.reminder, reminderCompleted = draft.reminderCompleted)
				}
				reminder = false
				if (
					draft.reminder != null &&
						android.os.Build.VERSION.SDK_INT >= 33 &&
						context.checkSelfPermission(
							android.Manifest.permission.POST_NOTIFICATIONS
						) != android.content.pm.PackageManager.PERMISSION_GRANTED
				)
					notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
			},
			onDismiss = { reminder = false },
		)
	if (addMenu)
		BlockGridSheet(
			"Añadir bloque",
			onChoose = {
				addMenu = false
				imageAnchor = controller.anchorId
				controller.add(it)
			},
			onDismiss = { addMenu = false },
		)
	if (convertMenu)
		BlockGridSheet(
			"Convertir en",
			SlashCommands.all.filter { it.type.textual || it.type == BlockType.DIVIDER },
			onChoose = {
				convertMenu = false
				controller.convert(it)
			},
			onDismiss = { convertMenu = false },
		)
	if (blockMenu)
		BlockActionsSheet(
			controller,
			onConvert = { convertMenu = true },
			onCopy = ::copy,
			onDelete = ::delete,
			onOpenLink = ::openLink,
			onOpenNote = ::follow,
			onAssistant = openAI,
			onDismiss = { blockMenu = false },
		)
	if (formatMenu) FormatSheet(controller, enabled) { formatMenu = false }
	if (imageMenu)
		ImageSheet(
			media,
			onAttach = attach,
			onPaste = {
				if (!media.pasteImages(context)) media.error = "Copia una imagen para pegarla aquí."
			},
			onDismiss = { imageMenu = false },
		)
	if (notePicker)
		NotePickerSheet(
			controller,
			onPick = {
				notePicker = false
				controller.reference(it)
			},
			onDismiss = { notePicker = false },
		)
	if (linkDialog) {
		// Either a link block chosen from its menu, or the link in the text being written.
		val card = controller.chosenLink
		val content = card?.content as? BlockContent.Link
		val link = controller.activeLink.takeIf { card == null }
		LinkSheet(
			url = content?.url ?: link?.url.orEmpty(),
			label =
				content?.title
					?: link?.let { controller.activeBlock?.text?.substring(it.start, it.end) }
					?: controller.selectedText,
			existing = card != null || link != null,
			onSave = { url, label ->
				linkDialog = false
				controller.link(url, label)
			},
			onOpen = ::openLink,
			onRemove = {
				linkDialog = false
				if (card != null) controller.delete(card.id) else controller.removeLink()
			},
			onDismiss = { linkDialog = false },
		)
	}
	if (folderMenu)
		FolderSheet(editorContext, actions.moveToFolder) { folderMenu = false }
	aiTargets?.let { targets ->
		if (ai != null)
			EditorAISheet(
				ai,
				targets,
				editorContext.noteId,
				onApply = { target, lines, mode ->
					if (!controller.applyDraft(target, lines, mode))
						message("El contenido ha cambiado. Vuelve a pedir la propuesta.")
				},
				onTitle = { event(EditNoteEvent.EnteredTitle(it)) },
				onTags = { added ->
					controller.update { it.copy(tags = addTag(it.tags, added.joinToString(","))) }
				},
				onSettings = actions.openAISettings,
				onDismiss = { aiTargets = null },
			)
	}

	Scaffold(
		containerColor = MaterialTheme.colorScheme.surface,
		contentWindowInsets =
			WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
		snackbarHost = { DesignSnackbarHost(snackbar) },
		topBar = {
			EditorTopBar(
				state,
				controller.selected.size.takeIf { controller.selecting },
				enabled,
				onBack = { if (controller.selecting) controller.endSelection() else close() },
				onRetry = onSaveAndClose,
				onOptions = {
					controller.closeMenu()
					keyboard?.hide()
					noteMenu = true
				},
			)
		},
	) { padding ->
		ContentSheet(padding, flat = true) {
			if (state.isLoading)
				Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
					CircularProgressIndicator()
				}
			else if (state.loadFailed)
				Column(
					Modifier.fillMaxSize().padding(32.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
					horizontalAlignment = Alignment.CenterHorizontally,
				) {
					Text("No se pudo abrir la nota", style = MaterialTheme.typography.titleMedium)
					Text(
						"Su contenido no se ha modificado.",
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
			else {
				// Addresses written anywhere in the note, each shown with a preview below it.
				val addresses =
					remember(state.title, controller.blocks, document.subtitle) {
						val source = buildList {
							add(state.title)
							add(document.subtitle)
							controller.blocks.forEach { block ->
								if (block.type != BlockType.CODE) {
									add(block.text)
									block.marks
										.filter { it.kind == MarkKind.LINK }
										.forEach { add(it.url) }
								}
							}
						}
						source.joinToString("\n")
					}
				val attached =
					remember(addresses, document.files) {
						document.files.isNotEmpty() || LinkPreviews.urls(addresses).isNotEmpty()
					}
				BlockList(
					controller,
					listener,
					blockActions,
					editorContext,
					list,
					enabled,
					Modifier.fillMaxSize(),
					endSpace = if (attached) 48.dp else 160.dp,
					header = {
						NoteHeader(
							state.title,
							document,
							enabled,
							onTitle = { event(EditNoteEvent.EnteredTitle(it)) },
							onNext = {
								controller.blocks
									.firstOrNull { it.type.textual }
									?.let { controller.focus(Caret(it.id, 0)) }
									?: controller.writeAtEnd()
							},
						)
					},
					footer = {
						Column(
							Modifier.fillMaxWidth().padding(horizontal = BlockGutter),
							verticalArrangement = Arrangement.spacedBy(12.dp),
						) {
							NoteFileList(document.files, enabled, { media.error = it }) { removed ->
								controller.update {
									it.copy(
										files = it.files.filterNot { file -> file.name == removed.name }
									)
								}
							}
							NoteLinkPreviews(addresses) { media.error = it }
							if (quickCapture)
								Text(
									"Puedes organizarlo después.",
									style = MaterialTheme.typography.bodySmall,
									color = MaterialTheme.colorScheme.onSurfaceVariant,
								)
							if (media.importing) LinearProgressIndicator(Modifier.fillMaxWidth())
						}
					},
				)
			}
		}
	}
}
