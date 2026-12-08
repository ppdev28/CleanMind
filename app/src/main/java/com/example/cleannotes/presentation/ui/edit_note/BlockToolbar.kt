package com.example.cleannotes.presentation.ui.edit_note

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.blocks.MarkKind
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.edit_note.blocks.BlockEditorController
import com.example.cleannotes.presentation.ui.edit_note.blocks.BlockRequest

internal class ToolbarActions(
	val add: () -> Unit,
	val format: () -> Unit,
	val reference: () -> Unit,
	val image: () -> Unit,
	val dictate: () -> Unit,
	val blockMenu: () -> Unit,
	val convert: () -> Unit,
	val delete: () -> Unit,
	val copy: () -> Unit,
	val hideKeyboard: () -> Unit,
	/** Null while no assistant is available, so no control without a purpose is shown. */
	val assistant: (() -> Unit)? = null,
)

/**
 * One row above the keyboard whose tools follow what is being done: writing, formatting a text
 * selection or arranging selected blocks.
 */
@Composable
internal fun BlockToolbar(
	controller: BlockEditorController,
	enabled: Boolean,
	importing: Boolean,
	actions: ToolbarActions,
) {
	val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
	val formatting =
		controller.focused && !controller.selection.collapsed && !controller.selecting
	val mode = if (controller.selecting) 2 else if (formatting) 1 else 0
	val colors = MaterialTheme.colorScheme
	Surface(
		modifier = Modifier.fillMaxWidth()
			.windowInsetsPadding(
				WindowInsets.ime
					.union(WindowInsets.navigationBars)
					.union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
			)
			.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
		shape = RoundedCornerShape(24.dp),
		color = colors.surfaceContainer,
		contentColor = colors.onSurface,
		border = BorderStroke(2.dp, colors.outline),
	) {
		key(mode) {
			Row(
				Modifier.fillMaxWidth()
					.horizontalScroll(rememberScrollState())
					.padding(horizontal = 8.dp, vertical = 4.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				@Composable
				fun tool(
					icon: ImageVector,
					label: String,
					available: Boolean = true,
					onClick: () -> Unit,
				) {
					IconButton(onClick = onClick, enabled = enabled && available) {
						Icon(icon, label)
					}
				}
				@Composable
				fun style(icon: ImageVector, label: String, kind: String) {
					IconToggleButton(
						checked = kind in controller.activeKinds,
						onCheckedChange = { controller.format(kind) },
						enabled = enabled,
					) {
						Icon(icon, label)
					}
				}
				when (mode) {
					2 -> {
						val some = controller.selected.isNotEmpty()
						tool(MindIcons.Close, "Terminar selección") { controller.endSelection() }
						Text(
							"${controller.selected.size}",
							Modifier.padding(horizontal = 4.dp).semantics {
								contentDescription = "${controller.selected.size} bloques seleccionados"
							},
							style = MaterialTheme.typography.titleSmall,
						)
						tool(MindIcons.ArrowUpward, "Subir bloques", some) {
							controller.move(up = true)
						}
						tool(MindIcons.ArrowDownward, "Bajar bloques", some) {
							controller.move(up = false)
						}
						tool(MindIcons.FormatIndentDecrease, "Reducir nivel", some) {
							controller.outdent()
						}
						tool(MindIcons.FormatIndentIncrease, "Aumentar nivel", some) {
							controller.indent()
						}
						tool(MindIcons.SwapHoriz, "Convertir bloques", some, actions.convert)
						tool(MindIcons.Duplicate, "Duplicar bloques", some) {
							controller.duplicate()
						}
						tool(MindIcons.ContentCopy, "Copiar bloques", some, actions.copy)
						tool(MindIcons.Delete, "Eliminar bloques", some, actions.delete)
						tool(MindIcons.SelectAll, "Seleccionar todos") { controller.selectAll() }
						actions.assistant?.let {
							tool(AIIcons.Spark, "Acciones de IA", some, it)
						}
					}
					1 -> {
						style(MindIcons.FormatBold, "Negrita", MarkKind.BOLD)
						style(MindIcons.FormatItalic, "Cursiva", MarkKind.ITALIC)
						style(MindIcons.FormatUnderlined, "Subrayado", MarkKind.UNDERLINE)
						style(MindIcons.StrikethroughS, "Tachado", MarkKind.STRIKE)
						style(MindIcons.Highlight, "Resaltado", MarkKind.HIGHLIGHT)
						style(MindIcons.Code, "Código en línea", MarkKind.CODE)
						tool(MindIcons.Link, "Enlace") { controller.onRequest(BlockRequest.LINK) }
						tool(MindIcons.FormatClear, "Borrar formato") { controller.clearFormat() }
						tool(MindIcons.Undo, "Deshacer", controller.canUndo) { controller.undo() }
						tool(MindIcons.Redo, "Rehacer", controller.canRedo) { controller.redo() }
						actions.assistant?.let {
							tool(AIIcons.Spark, "Acciones de IA", onClick = it)
						}
					}
					else -> {
						tool(MindIcons.Add, "Añadir bloque", onClick = actions.add)
						tool(MindIcons.TextFormat, "Formato y tipo de bloque", onClick = actions.format)
						tool(MindIcons.Checklist, "Lista de tareas") {
							controller.add(com.example.cleannotes.model.blocks.BlockType.CHECKLIST)
						}
						tool(MindIcons.Undo, "Deshacer", controller.canUndo) { controller.undo() }
						tool(MindIcons.Redo, "Rehacer", controller.canRedo) { controller.redo() }
						tool(MindIcons.AlternateEmail, "Referenciar nota", onClick = actions.reference)
						tool(MindIcons.Image, "Imágenes y archivos", !importing, actions.image)
						tool(MindIcons.Mic, "Dictar por voz", onClick = actions.dictate)
						actions.assistant?.let {
							tool(AIIcons.Spark, "Acciones de IA", onClick = it)
						}
						tool(MindIcons.DragIndicator, "Acciones del bloque", onClick = actions.blockMenu)
						if (keyboard)
							tool(MindIcons.KeyboardHide, "Ocultar teclado", onClick = actions.hideKeyboard)
					}
				}
			}
		}
	}
}
