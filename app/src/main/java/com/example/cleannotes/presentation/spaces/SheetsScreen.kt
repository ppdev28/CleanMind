package com.example.cleannotes.presentation.spaces

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.*
import com.example.cleannotes.presentation.util.DateUtils
import com.example.cleannotes.workspace.*

internal val SheetFileTypes = arrayOf("text/csv", "text/comma-separated-values", "text/tab-separated-values", "text/plain", "application/csv", "application/vnd.ms-excel")

@Composable
fun SheetsScreen(state: SpacesState, bottomSpace: Dp, actions: SpaceActions, onNew: () -> Unit) {
	val sheets = state.workspace.liveSheets
	var renaming by rememberSaveable { mutableStateOf<String?>(null) }
	var deleting by rememberSaveable { mutableStateOf<String?>(null) }
	LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = bottomSpace)) {
		if (sheets.isEmpty()) item(key = "empty") {
			EmptySpace(Space.SHEETS, "Sin hojas", "Lleva deudas, gastos o cualquier tabla con fórmulas, y añade filas desde el móvil como en un formulario.",
				"Nueva hoja", MindIcons.Add, onNew)
		}
		else item(key = "sheets") {
			DesignGroup {
				sheets.forEachIndexed { index, (id, sheet, _, _, _, updatedAt) ->
					if (index > 0) GroupDivider()
					val filled = remember(sheet) { sheet.nextFormRow() - if (sheet.headerRow) 1 else 0 }
					SpaceRow(
						sheet.name,
						listOfNotNull(if (filled == 0) "Vacía" else count(filled, "fila", "filas"), isoMillis(updatedAt)?.let(DateUtils::recent))
							.joinToString(" · "),
						onClick = { actions.openSheet(id) },
						leading = { SpaceIcon(Space.SHEETS) },
						trailing = {
							SpaceMenu("Acciones de ${sheet.name}") { close ->
								MenuItem("Cambiar nombre", MindIcons.EditNote) { close(); renaming = id }
								MenuItem("Duplicar", MindIcons.Duplicate) { close(); actions.createSheet(sheet.duplicate()) }
								MenuItem("Eliminar", MindIcons.Delete) { close(); deleting = id }
							}
						},
					)
				}
			}
		}
	}
	renaming?.let(state.workspace::sheet)?.let { RenameSheet(it.value, { renaming = null }) { change -> actions.updateSheet(it.id, change) } }
	deleting?.let(state.workspace::sheet)?.let { DeleteSheet(it.value, { deleting = null }) { actions.deleteSheet(it.id) } }
}

@Composable
internal fun RenameSheet(sheet: Sheet, onDismiss: () -> Unit, onChange: ((Sheet) -> Sheet) -> Unit) =
	NameDialog("Cambiar nombre", "Nombre de la hoja", sheet.name, SheetLimits.NAME, onDismiss = onDismiss) { name, _ ->
		onDismiss()
		onChange { it.copy(name = name) }
	}

@Composable
internal fun DeleteSheet(sheet: Sheet, onDismiss: () -> Unit, onConfirm: () -> Unit) = ConfirmDelete(
	"Eliminar hoja", "«${sheet.name}» se eliminará también en la web. No se puede deshacer.", onDismiss, onConfirm,
)

/** Name, a ready-made table to start from, or a file. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewSheetSheet(onDismiss: () -> Unit, onImport: (Uri) -> Unit, onCreate: (Sheet) -> Unit) {
	var name by rememberSaveable { mutableStateOf("") }
	val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(onImport) }
	AppBottomSheet(onDismiss) {
		Column(
			Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).imePadding(),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Text("Nueva hoja", style = MaterialTheme.typography.titleLarge)
			OutlinedTextField(name, { name = it.clip(SheetLimits.NAME) }, label = { Text("Nombre (opcional)") }, singleLine = true,
				modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
			Text("Empieza con", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
			SheetTemplate.entries.forEach { template ->
				DesignRow(template.label, MindIcons.Table, template.description) {
					onCreate(template.sheet(name.trim().ifEmpty { if (template == SheetTemplate.BLANK) "Hoja nueva" else template.label }))
				}
			}
			DesignRow("Importar archivo", MindIcons.Upload, "CSV o TSV exportado de otra hoja") { importer.launch(SheetFileTypes) }
		}
	}
}
