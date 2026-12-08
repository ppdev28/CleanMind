package com.example.cleannotes.presentation.ui.edit_note.blocks

import android.graphics.Bitmap
import android.graphics.Typeface
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.res.ResourcesCompat
import com.example.cleannotes.R
import com.example.cleannotes.data.attachments.NoteImages
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.blocks.*
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.edit_note.EditorContext
import com.example.cleannotes.presentation.ui.edit_note.LinkCard

/** Space on both sides of the text. The start side holds the contextual drag handle. */
internal val BlockGutter = 28.dp
internal val DepthIndent = 24.dp

/** Theme values the native text fields need. */
@Immutable
data class EditorPalette(
	val text: Int,
	val muted: Int,
	val spans: SpanColors,
	val regular: Typeface?,
	val semibold: Typeface?,
	val bold: Typeface?,
)

@Composable
fun rememberEditorPalette(): EditorPalette {
	val colors = MaterialTheme.colorScheme
	val context = LocalContext.current
	return remember(colors, context) {
		EditorPalette(
			text = colors.onSurface.toArgb(),
			muted = colors.onSurfaceVariant.toArgb(),
			spans =
				SpanColors(
					highlight = colors.surfaceContainerHighest.toArgb(),
					code = colors.surfaceContainerHigh.toArgb(),
					link = colors.primary.toArgb(),
					reference = colors.primary.toArgb(),
					missing = colors.onSurfaceVariant.toArgb(),
				),
			regular = ResourcesCompat.getFont(context, R.font.inter_regular),
			semibold = ResourcesCompat.getFont(context, R.font.inter_semibold),
			bold = ResourcesCompat.getFont(context, R.font.inter_bold),
		)
	}
}

/** Document-wide spacing settings. */
@Immutable
data class EditorSpacing(val lineMultiplier: Float, val lineExtra: Int, val paragraph: Int) {
	constructor(
		document: NoteDocument
	) : this(document.lineSpacing, document.extraLineSpacing, document.paragraphSpacing)
}

/** Only the active line explains itself, so that an idle note shows nothing but its content. */
private fun placeholder(type: BlockType, active: Boolean, solitary: Boolean) =
	when {
		type == BlockType.PARAGRAPH && (active || solitary) -> "Escribe, o «/» para bloques"
		!active && !type.heading -> ""
		else ->
			when (type) {
				BlockType.HEADING1 -> "Título 1"
				BlockType.HEADING2 -> "Título 2"
				BlockType.HEADING3 -> "Título 3"
				BlockType.BULLET,
				BlockType.NUMBERED -> "Elemento de lista"
				BlockType.CHECKLIST -> "Tarea"
				BlockType.TOGGLE -> "Plegable"
				BlockType.QUOTE -> "Cita"
				BlockType.CALLOUT -> "Destacado"
				BlockType.CODE -> "Código"
				else -> ""
			}
	}

private fun textStyle(
	block: Block,
	palette: EditorPalette,
	spacing: EditorSpacing,
	context: EditorContext,
	active: Boolean,
	solitary: Boolean,
): BlockTextStyle {
	val heading = block.type.heading
	val code = block.type == BlockType.CODE
	val done = block.type == BlockType.CHECKLIST && block.checked
	return BlockTextStyle(
		sizeSp =
			when (block.type) {
				BlockType.HEADING1 -> 26f
				BlockType.HEADING2 -> 21f
				BlockType.HEADING3 -> 18f
				BlockType.CODE -> 14f
				else -> 16f
			},
		typeface =
			when (block.type) {
				BlockType.HEADING1 -> palette.bold
				BlockType.HEADING2,
				BlockType.HEADING3 -> palette.semibold
				BlockType.CODE -> Typeface.MONOSPACE
				else -> palette.regular
			},
		color = if (done || block.type == BlockType.QUOTE) palette.muted else palette.text,
		hintColor = palette.muted,
		spans = palette.spans,
		hint = placeholder(block.type, active, solitary),
		name = SlashCommands.label(block.type),
		align = block.properties.align,
		struck = done,
		code = code,
		lineExtra = if (heading || code) 0f else spacing.lineExtra.toFloat(),
		lineMultiplier = if (heading) 1.15f else if (code) 1.2f else spacing.lineMultiplier,
		missing =
			if (!context.loaded) emptySet()
			else
				block.marks
					.filter {
						it.kind == MarkKind.REFERENCE &&
							context.target(it.value, it.target) == null
					}
					.mapTo(mutableSetOf()) { it.value to it.target },
	)
}

/** What a block can ask of the screen. */
@Stable
interface BlockActions {
	fun openReference(noteId: Int, createdAt: Long)

	fun openLink(url: String)

	fun showBlockMenu(id: String)

	fun showError(message: String)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BlockRow(
	block: Block,
	number: Int?,
	controller: BlockEditorController,
	listener: BlockEditText.Listener,
	actions: BlockActions,
	context: EditorContext,
	palette: EditorPalette,
	spacing: EditorSpacing,
	enabled: Boolean,
	solitary: Boolean,
	modifier: Modifier = Modifier,
	drag: BlockDragState = remember { BlockDragState() },
	row: String = block.id,
	menu: @Composable (BlockEditText) -> Unit = {},
) {
	val active = controller.activeId == block.id && controller.focused
	val selecting = controller.selecting
	val selected = selecting && block.id in controller.selected
	val highlighted = controller.highlighted == block.id
	// A row stays alive while it is written or dragged, even when scrolled away: the keyboard
	// stays open and the gesture is not cut off.
	val pinnable = LocalPinnableContainer.current
	val keep = controller.activeId == block.id || drag.dragged == block.id
	DisposableEffect(pinnable, keep) {
		val pin = if (keep) pinnable?.pin() else null
		onDispose { pin?.release() }
	}
	// Rows with their own control are taller, so that it is comfortable to touch.
	val control = block.type == BlockType.CHECKLIST || block.type == BlockType.TOGGLE
	val vertical = if (control) 7.dp else 3.dp
	val pointer = remember { MutableInteractionSource() }
	val hovered by pointer.collectIsHoveredAsState()
	Box(
		modifier
			.fillMaxWidth()
			.testTag("block")
			.hoverable(pointer)
			.background(
				if (selected) MaterialTheme.colorScheme.tertiaryContainer
				else androidx.compose.ui.graphics.Color.Transparent
			)
	) {
		Row(
			Modifier.fillMaxWidth()
				.padding(
					start = BlockGutter + DepthIndent * block.depth,
					end = BlockGutter,
					top = if (block.type.heading) 12.dp else vertical,
					bottom =
						vertical + if (block.type.textual) spacing.paragraph.dp else 0.dp,
				),
			verticalAlignment = Alignment.Top,
		) {
			Prefix(block, number, controller, enabled && !selecting)
			val frame =
				Modifier.weight(1f)
					.then(
						if (highlighted)
							Modifier.border(
								2.dp,
								MaterialTheme.colorScheme.primary,
								RoundedCornerShape(12.dp),
							)
						else Modifier
					)
			if (block.type.textual) {
				val style = textStyle(block, palette, spacing, context, active, solitary)
				TextContainer(block.type, frame) {
					TextBlock(
						block,
						row,
						style,
						controller,
						listener,
						active,
						enabled && !selecting,
						menu,
					)
				}
			} else
				Box(
					frame.holdToDrag(block.id, drag, controller, enabled && !selecting) {
						actions.showBlockMenu(block.id)
					}
				) {
					MediaBlock(block, controller, actions, context, enabled && !selecting)
				}
			if (selecting)
				Box(
					Modifier.padding(start = 12.dp)
						.size(20.dp, with(LocalDensity.current) { 20.sp.toDp() }),
					contentAlignment = Alignment.Center,
				) {
					Checkbox(selected, null)
				}
		}
		if (selecting)
			Box(
				Modifier.matchParentSize()
					.toggleable(selected, role = Role.Checkbox) {
						controller.toggleSelected(block.id)
					}
					.semantics {
						contentDescription =
							"Seleccionar bloque ${SlashCommands.label(block.type)} ${block.text.take(40)}"
								.trim()
					}
			)
		// Only the block in use, or under the mouse, offers its handle.
		if (selecting || enabled && (active || highlighted || hovered || drag.dragged == block.id))
			// Laid over the row, so that showing the handle never moves the text.
			Box(Modifier.matchParentSize()) {
				DragHandle(
					block.id,
					drag,
					controller,
					onMenu = { actions.showBlockMenu(block.id) },
					modifier =
						Modifier.align(if (selecting) Alignment.TopEnd else Alignment.TopStart)
							.padding(
								start = if (selecting) 0.dp else DepthIndent * block.depth,
								top = if (block.type.heading) 8.dp else 0.dp,
							),
				)
			}
	}
}

@Composable
private fun Prefix(block: Block, number: Int?, controller: BlockEditorController, enabled: Boolean) {
	val color = MaterialTheme.colorScheme.onSurfaceVariant
	// Markers are centred on the first line of text, whatever the system text size.
	val line = with(LocalDensity.current) { 20.sp.toDp() }
	// The same line height as the box, so numbers sit on the baseline of their text.
	val marker = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 20.sp)
	when (block.type) {
		BlockType.BULLET ->
			Box(Modifier.width(24.dp).height(line), contentAlignment = Alignment.CenterStart) {
				Text(listOf("•", "◦", "▪")[block.depth % 3], color = color, style = marker)
			}
		BlockType.NUMBERED ->
			Box(
				// The gap stays the same however wide the number is.
				Modifier.padding(end = 8.dp)
					.widthIn(min = with(LocalDensity.current) { 16.sp.toDp() })
					.height(line),
				contentAlignment = Alignment.CenterStart,
			) {
				Text("$number.", color = color, style = marker)
			}
		// Compose enlarges the touch area of these small controls to 48 dp.
		BlockType.CHECKLIST ->
			Box(
				Modifier.padding(end = 12.dp)
					.size(20.dp, line)
					.toggleable(block.checked, enabled, Role.Checkbox) {
						controller.toggleChecked(block.id)
					}
					.semantics {
						contentDescription = "Tarea: ${block.text.ifBlank { "sin texto" }}"
					},
				contentAlignment = Alignment.Center,
			) {
				Checkbox(block.checked, null, enabled = enabled)
			}
		BlockType.TOGGLE ->
			Box(
				Modifier.padding(end = 8.dp)
					.size(24.dp, line)
					.clip(RoundedCornerShape(8.dp))
					.clickable(
						enabled = enabled,
						role = Role.Button,
						onClickLabel = if (block.collapsed) "Desplegar" else "Plegar",
					) {
						controller.toggleCollapsed(block.id)
					}
					.semantics {
						contentDescription = if (block.collapsed) "Desplegar" else "Plegar"
						stateDescription = if (block.collapsed) "Plegado" else "Desplegado"
					},
				contentAlignment = Alignment.Center,
			) {
				Icon(
					MindIcons.Arrow,
					null,
					Modifier.rotate(if (block.collapsed) 0f else 90f),
					tint = color,
				)
			}
		else -> Unit
	}
}

/**
 * The quiet decoration of quotes, callouts and code. Every type shares one layout structure, so
 * converting a block never recreates its text field.
 */
@Composable
private fun TextContainer(type: BlockType, modifier: Modifier, content: @Composable () -> Unit) {
	val colors = MaterialTheme.colorScheme
	val decoration =
		when (type) {
			BlockType.QUOTE ->
				Modifier.drawBehind {
						val width = 3.dp.toPx()
						val x =
							if (layoutDirection == LayoutDirection.Ltr) width / 2
							else size.width - width / 2
						drawLine(colors.outline, Offset(x, 0f), Offset(x, size.height), width)
					}
					.padding(start = 16.dp, top = 2.dp, bottom = 2.dp)
			BlockType.CALLOUT ->
				Modifier.background(colors.surfaceContainer, RoundedCornerShape(12.dp))
					.padding(12.dp)
			BlockType.CODE ->
				Modifier.background(colors.surfaceContainerHigh, RoundedCornerShape(12.dp))
					.padding(12.dp)
			else -> Modifier
		}
	Row(modifier.then(decoration)) {
		if (type == BlockType.CALLOUT)
			Icon(
				MindIcons.Callout,
				null,
				Modifier.padding(end = 12.dp).size(20.dp),
				tint = colors.onSurfaceVariant,
			)
		Box(Modifier.weight(1f)) { content() }
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TextBlock(
	block: Block,
	row: String,
	style: BlockTextStyle,
	controller: BlockEditorController,
	listener: BlockEditText.Listener,
	active: Boolean,
	enabled: Boolean,
	menu: @Composable (BlockEditText) -> Unit,
) {
	val requester = remember { BringIntoViewRequester() }
	var field by remember { mutableStateOf<BlockEditText?>(null) }
	AndroidView(
		factory = { BlockEditText(it) },
		modifier = Modifier.fillMaxWidth().bringIntoViewRequester(requester),
		onReset = {
			controller.detach(it.blockId, it)
			it.listener = null
		},
		onRelease = {
			controller.detach(it.blockId, it)
			it.listener = null
		},
		update = { view ->
			// Splitting or joining blocks hands this field to another row's block. Until the list
			// catches up, this row must not take it back.
			if (controller.rowKey(block.id) != row) return@AndroidView
			field = view
			view.listener = listener
			view.isEnabled = enabled
			view.show(block, style)
			controller.attach(block.id, view)
			controller.focusRequest
				?.takeIf { it.caret.blockId == block.id }
				// The view can only take the cursor once it is on screen.
				?.let { request -> view.post { controller.deliver(request) } }
		},
	)
	if (active) {
		// Keeps the cursor above the keyboard and the toolbar while writing.
		val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
		val margin = with(LocalDensity.current) { 24.dp.toPx() }
		val cursor = controller.selection
		LaunchedEffect(cursor, block.text, keyboard) {
			withFrameNanos {}
			field?.cursorRect()?.let {
				requester.bringIntoView(
					Rect(it.left.toFloat(), it.top - margin, it.right.toFloat(), it.bottom + margin)
				)
			}
		}
	}
	if (controller.trigger?.blockId == block.id) field?.let { menu(it) }
}

@Composable
private fun MediaBlock(
	block: Block,
	controller: BlockEditorController,
	actions: BlockActions,
	context: EditorContext,
	enabled: Boolean,
) {
	val menu = { actions.showBlockMenu(block.id) }
	when (val content = block.content) {
		BlockContent.Divider ->
			Box(
				Modifier.fillMaxWidth()
					.height(32.dp)
					.clickable(
						enabled = enabled,
						onClickLabel = "Acciones del separador",
						onClick = menu,
					)
					.semantics { contentDescription = "Separador" },
				contentAlignment = Alignment.Center,
			) {
				HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
			}
		is BlockContent.Image -> ImageBlock(content.file, enabled, menu)
		is BlockContent.Link ->
			LinkCard(
				content.url,
				Modifier.fillMaxWidth(),
				content.title,
				onError = actions::showError,
				onClick = { actions.openLink(content.url) },
			)
		is BlockContent.NoteReference -> {
			val target = context.target(content.noteId, content.noteCreatedAt)
			val missing = context.loaded && target == null
			val title = target?.title ?: content.title
			Surface(
				shape = RoundedCornerShape(12.dp),
				color = MaterialTheme.colorScheme.surfaceContainer,
			) {
				Row(
					Modifier.fillMaxWidth()
						.heightIn(min = 56.dp)
						.clickable(enabled = enabled, onClickLabel = "Abrir nota") {
							actions.openReference(content.noteId, content.noteCreatedAt)
						}
						.padding(horizontal = 16.dp, vertical = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					Icon(
						MindIcons.Notes,
						null,
						tint = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Column(Modifier.weight(1f)) {
						Text(
							title.ifBlank { "Sin título" },
							style = MaterialTheme.typography.titleSmall,
							color =
								if (missing) MaterialTheme.colorScheme.onSurfaceVariant
								else MaterialTheme.colorScheme.onSurface,
						)
						if (missing)
							Text(
								"Nota eliminada",
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
							)
					}
				}
			}
		}
		is BlockContent.Text -> Unit
	}
}

@Composable
private fun ImageBlock(file: String, enabled: Boolean, onMenu: () -> Unit) {
	val context = LocalContext.current
	var bitmap by remember(file) { mutableStateOf<Bitmap?>(null) }
	var loaded by remember(file) { mutableStateOf(false) }
	var fullScreen by remember { mutableStateOf(false) }
	LaunchedEffect(file) {
		bitmap = NoteImages.preview(context, file)
		loaded = true
	}
	val picture = bitmap
	if (fullScreen && picture != null)
		Dialog(
			onDismissRequest = { fullScreen = false },
			properties = DialogProperties(usePlatformDefaultWidth = false),
		) {
			Box(
				Modifier.fillMaxSize()
					.background(MaterialTheme.colorScheme.background)
					.systemBarsPadding()
			) {
				Image(
					picture.asImageBitmap(),
					"Imagen ampliada",
					Modifier.fillMaxSize().padding(16.dp),
					contentScale = ContentScale.Fit,
				)
				FilledTonalIconButton(
					onClick = { fullScreen = false },
					modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
				) {
					Icon(MindIcons.Close, "Cerrar imagen")
				}
			}
		}
	// Holding is left to the row, which moves the block or offers its actions.
	val gestures =
		Modifier.clickable(enabled = enabled, onClickLabel = "Ampliar imagen") {
			if (picture != null) fullScreen = true else onMenu()
		}
	if (picture != null)
		BoxWithConstraints(Modifier.fillMaxWidth()) {
			// The picture keeps its shape up to a height that leaves the text around it in view.
			val ratio = (picture.width.toFloat() / picture.height).coerceIn(0.25f, 3f)
			Image(
				picture.asImageBitmap(),
				"Imagen de la nota",
				Modifier.fillMaxWidth()
					.height(minOf(maxWidth / ratio, 280.dp))
					.clip(RoundedCornerShape(16.dp))
					.then(gestures),
				contentScale = ContentScale.Crop,
			)
		}
	else
		Text(
			if (loaded) "Imagen no disponible" else "Cargando imagen…",
			Modifier.fillMaxWidth().heightIn(min = 72.dp).then(gestures).padding(24.dp),
			textAlign = TextAlign.Center,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
		)
}
