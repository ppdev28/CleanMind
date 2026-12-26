package com.example.cleannotes.presentation.spaces

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.matches
import com.example.cleannotes.presentation.ui.design.DesignIcon
import com.example.cleannotes.presentation.ui.design.DesignIconButton
import com.example.cleannotes.presentation.ui.design.DesignRow
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.theme.labelTones
import com.example.cleannotes.workspace.clip
import java.util.Calendar
import java.util.Locale

/** An icon on the colour of its section, the same in the hub, the lists and the search. */
@Composable
internal fun SpaceIcon(icon: ImageVector, container: Color, content: Color, modifier: Modifier = Modifier) {
	Box(modifier.size(40.dp).background(container, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
		Icon(icon, null, Modifier.size(22.dp), tint = content)
	}
}

internal enum class Space(val title: String, val icon: ImageVector) {
	DOCUMENTS("Archivos", MindIcons.InsertDriveFile),
	PROJECTS("Proyectos", MindIcons.Board),
	SHEETS("Cuentas", MindIcons.Table),
	STUDY("Estudio", MindIcons.School),
}

@Composable
internal fun SpaceIcon(space: Space, modifier: Modifier = Modifier, icon: ImageVector = space.icon) {
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	when (space) {
		Space.DOCUMENTS -> SpaceIcon(icon, tones.lilac, tones.onLilac, modifier)
		Space.PROJECTS -> SpaceIcon(icon, colors.tertiaryContainer, colors.tertiary, modifier)
		Space.SHEETS -> SpaceIcon(icon, tones.green, tones.onGreen, modifier)
		Space.STUDY -> SpaceIcon(icon, colors.surfaceContainerHigh, colors.onSurface, modifier)
	}
}

/** A row of a list in a section: what it is, one line about it and its own menu. */
@Composable
internal fun SpaceRow(
	title: String,
	detail: String,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	leading: @Composable () -> Unit,
	onLongClick: (() -> Unit)? = null,
	trailing: @Composable () -> Unit = {},
	below: (@Composable () -> Unit)? = null,
) {
	val colors = MaterialTheme.colorScheme
	Row(
		modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick,
			onLongClickLabel = if (onLongClick == null) null else "Seleccionar").heightIn(min = 68.dp)
			.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(14.dp),
	) {
		leading()
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
			Text(
				title,
				style = MaterialTheme.typography.titleSmall,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
			if (detail.isNotEmpty()) Text(
				detail,
				style = MaterialTheme.typography.bodySmall,
				color = colors.onSurfaceVariant,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
			below?.invoke()
		}
		trailing()
	}
}

@Composable
internal fun SpaceMenu(label: String, enabled: Boolean = true, items: @Composable (close: () -> Unit) -> Unit) {
	var open by remember { mutableStateOf(false) }
	Box {
		DesignIconButton(MindIcons.MoreVert, label, enabled) { open = true }
		DropdownMenu(open, { open = false }) { items { open = false } }
	}
}

@Composable
internal fun MenuItem(label: String, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) =
	DropdownMenuItem(
		text = { Text(label) },
		onClick = onClick,
		enabled = enabled,
		leadingIcon = icon?.let { { Icon(it, null, Modifier.size(20.dp)) } },
	)

@Composable
internal fun SectionHeading(text: String, modifier: Modifier = Modifier, count: Int? = null) {
	Row(
		modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
		if (count != null && count > 0)
			Text("$count", style = MaterialTheme.typography.labelLarge, color = labelTones().muted)
	}
}

/** One choice in a row of filters. */
@Composable
internal fun ChoiceChip(
	label: String,
	selected: Boolean,
	modifier: Modifier = Modifier,
	role: Role = Role.Tab,
	leading: (@Composable () -> Unit)? = null,
	onClick: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	Surface(
		modifier = modifier.clip(CircleShape).selectable(selected, role = role, onClick = onClick),
		shape = CircleShape,
		color = if (selected) colors.tertiaryContainer else colors.surfaceContainerLowest,
		contentColor = if (selected) colors.tertiary else colors.onSurfaceVariant,
		border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) colors.tertiary else colors.surfaceVariant),
	) {
		Row(
			Modifier.heightIn(min = 40.dp).padding(horizontal = 14.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(6.dp),
		) {
			leading?.invoke()
			Text(label, style = MaterialTheme.typography.labelLarge, softWrap = false)
		}
	}
}

@Composable
internal fun SearchField(
	value: String,
	onChange: (String) -> Unit,
	hint: String,
	modifier: Modifier = Modifier,
	requester: FocusRequester = remember { FocusRequester() },
) {
	val colors = MaterialTheme.colorScheme
	val focus = LocalFocusManager.current
	Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLowest,
		border = androidx.compose.foundation.BorderStroke(1.dp, colors.surfaceVariant)) {
		Row(
			Modifier.heightIn(min = 52.dp).padding(start = 14.dp, end = 2.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(10.dp),
		) {
			DesignIcon(MindIcons.Search, tint = colors.onSurfaceVariant)
			BasicTextField(
				value, onChange,
				modifier = Modifier.weight(1f).focusRequester(requester).semantics { contentDescription = hint },
				singleLine = true,
				textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
				cursorBrush = SolidColor(colors.tertiary),
				keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
				keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
				decorationBox = { field ->
					Box(contentAlignment = Alignment.CenterStart) {
						if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge,
							color = labelTones().muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
						field()
					}
				},
			)
			if (value.isNotEmpty()) DesignIconButton(MindIcons.Close, "Borrar búsqueda") { onChange("") }
			else Spacer(Modifier.size(8.dp))
		}
	}
}

/** A name, and maybe a second field, asked before creating or renaming something. */
@Composable
internal fun NameDialog(
	title: String,
	label: String,
	initial: String = "",
	limit: Int = 120,
	action: String = "Guardar",
	secondLabel: String? = null,
	secondInitial: String = "",
	secondLimit: Int = 2000,
	onDismiss: () -> Unit,
	onConfirm: (String, String) -> Unit,
) {
	var name by rememberSaveable { mutableStateOf(initial) }
	var second by rememberSaveable { mutableStateOf(secondInitial) }
	val requester = remember { FocusRequester() }
	LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }
	val confirm = { if (name.isNotBlank()) onConfirm(name.trim(), second.trim()) }
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(title) },
		text = {
			Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
				OutlinedTextField(
					name, { name = it.clip(limit) },
					label = { Text(label) }, singleLine = true,
					modifier = Modifier.fillMaxWidth().focusRequester(requester),
					keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences,
						imeAction = if (secondLabel == null) ImeAction.Done else ImeAction.Next),
					keyboardActions = KeyboardActions(onDone = { confirm() }),
				)
				if (secondLabel != null) OutlinedTextField(
					second, { second = it.clip(secondLimit) },
					label = { Text(secondLabel) }, minLines = 2, maxLines = 5,
					modifier = Modifier.fillMaxWidth(),
					keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
				)
			}
		},
		confirmButton = { TextButton(confirm, enabled = name.isNotBlank()) { Text(action) } },
		dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
	)
}

@Composable
internal fun ConfirmDelete(title: String, text: String, onDismiss: () -> Unit, onConfirm: () -> Unit) =
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(title) },
		text = { Text(text) },
		confirmButton = {
			TextButton({ onDismiss(); onConfirm() }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
		},
		dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
	)

@Composable
internal fun NotePicker(notes: List<Note>, empty: String, onDismiss: () -> Unit, onPick: (Note) -> Unit) {
	var query by rememberSaveable { mutableStateOf("") }
	val matches = remember(notes, query) {
		val terms = query.trim().split(Regex("\\s+"))
		notes.filter { note -> terms.all(note::matches) }.sortedByDescending { it.timestamp }
	}
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Vincular nota") },
		text = {
			Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
				OutlinedTextField(query, { query = it }, label = { Text("Buscar nota") }, singleLine = true,
					modifier = Modifier.fillMaxWidth())
				if (matches.isEmpty()) Text(if (notes.isEmpty()) empty else "No hay notas para esta búsqueda.")
				else LazyColumn(Modifier.heightIn(max = 300.dp).weight(1f, fill = false),
					verticalArrangement = Arrangement.spacedBy(6.dp)) {
					items(matches, key = { requireNotNull(it.id) }) { note ->
						DesignRow(note.title.ifBlank { "Sin título" }, MindIcons.StickyNote2) { onPick(note) }
					}
				}
			}
		},
		confirmButton = { TextButton(onDismiss) { Text("Cancelar") } },
	)
}

private val DayShape = Regex("(\\d{4})-(\\d{2})-(\\d{2})")

/** The start of a `yyyy-MM-dd` day here, or null. */
internal fun dayMillis(day: String): Long? = DayShape.matchEntire(day)?.destructured?.let { (year, month, date) ->
	Calendar.getInstance().apply {
		clear()
		set(year.toInt(), month.toInt() - 1, date.toInt())
	}.timeInMillis
}

internal fun pickDay(context: Context, current: String, onPick: (String) -> Unit) {
	val calendar = Calendar.getInstance()
	dayMillis(current)?.let { calendar.timeInMillis = it }
	DatePickerDialog(
		context,
		{ _, year, month, day -> onPick(String.format(Locale.ROOT, "%04d-%02d-%02d", year, month + 1, day)) },
		calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH),
	).show()
}
