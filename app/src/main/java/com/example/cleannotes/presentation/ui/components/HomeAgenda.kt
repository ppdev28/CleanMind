package com.example.cleannotes.presentation.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.model.Note
import com.example.cleannotes.model.creationTimestamp
import com.example.cleannotes.presentation.ui.design.DesignNoteCard
import com.example.cleannotes.presentation.ui.motion.AppMotion
import com.example.cleannotes.presentation.util.DateUtils
import java.text.SimpleDateFormat
import java.util.Date

@Composable
private fun agendaDate(at: Long): String {
	val locale = LocalConfiguration.current.locales[0]
	return remember(at, locale) {
		SimpleDateFormat(
			if (locale.language == "es") "EEEE, d 'de' MMMM 'de' yyyy" else "EEEE, d MMMM yyyy",
			locale,
		).format(Date(at)).replaceFirstChar { it.titlecase(locale) }
	}
}

@Composable
private fun AgendaGroupDivider(label: String, noteCount: Int) {
	val countLabel = pluralStringResource(R.plurals.notebook_note_count, noteCount, noteCount)
	val colors = MaterialTheme.colorScheme
	Column(
		Modifier.fillMaxWidth().padding(top = 8.dp),
		verticalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Row(
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Text(
				label,
				style = MaterialTheme.typography.bodyMedium,
				color = colors.onSurfaceVariant,
				modifier = Modifier.weight(1f).semantics { heading() },
			)
			Surface(shape = CircleShape, color = colors.surfaceContainerLow, contentColor = colors.onSurface,
				border = BorderStroke(1.dp, colors.surfaceVariant)) {
				Text(
					countLabel,
					style = MaterialTheme.typography.bodySmall,
					modifier = Modifier.clearAndSetSemantics { contentDescription = countLabel }
						.padding(horizontal = 8.dp, vertical = 2.dp),
				)
			}
		}
		HorizontalDivider(color = colors.surfaceVariant)
	}
}

/** Cards share a creation-day header. Grid lanes restart at each full-width header. */
@Composable
fun HomeAgenda(
	notes: List<Note>,
	grid: Boolean,
	onOpen: (Note) -> Unit,
	onSelect: (Note) -> Unit,
	onCreate: () -> Unit,
	selectedIds: Set<Int> = emptySet(),
	bottomSpace: Dp = ListEndSpace,
) {
	val gridState = rememberLazyStaggeredGridState()
	val agendaState = rememberLazyStaggeredGridState()
	val sorted = remember(notes) {
		notes.sortedWith(compareByDescending<Note> { it.creationTimestamp() }.thenByDescending { it.id })
	}
	Crossfade(grid, animationSpec = tween(AppMotion.Short), label = "homeLayout") { gridMode ->
		val sections = remember(sorted, gridMode) {
			sorted.groupBy { gridMode && it.document.pinned }
				.toSortedMap(reverseOrder())
				.mapValues { (_, entries) -> entries.groupBy { DateUtils.dayKey(it.creationTimestamp()) } }
		}
		LazyVerticalStaggeredGrid(
			columns = if (gridMode) StaggeredGridCells.Adaptive(128.dp) else StaggeredGridCells.Fixed(1),
			state = if (gridMode) gridState else agendaState,
			contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bottomSpace),
			horizontalArrangement = Arrangement.spacedBy(12.dp),
			verticalItemSpacing = 8.dp,
		) {
			sections.forEach { (pinned, days) ->
				if (pinned || sections.size > 1) {
					item(key = "pin-section-$pinned", span = StaggeredGridItemSpan.FullLine) {
						Text(
							if (pinned) "Fijadas" else "Otras",
							modifier = Modifier.padding(top = 8.dp).semantics { heading() },
							style = MaterialTheme.typography.titleSmall,
						)
					}
				}
				days.forEach { (day, entries) ->
					item(key = "day-$pinned-$day", span = StaggeredGridItemSpan.FullLine) {
						AgendaGroupDivider(agendaDate(entries.first().creationTimestamp()), entries.size)
					}
					items(entries, key = { "note-${it.id}" }) { note ->
						DesignNoteCard(
							note,
							Modifier.animateItem(),
							{ onOpen(note) },
							{ onSelect(note) },
							compact = gridMode,
							containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
							selectionMode = selectedIds.isNotEmpty(), selected = note.id in selectedIds,
						)
					}
				}
			}
			if (notes.isEmpty()) item(key = "empty", span = StaggeredGridItemSpan.FullLine) {
				Column(
					Modifier.padding(vertical = 32.dp),
					verticalArrangement = Arrangement.spacedBy(16.dp)
				) {
					Text(
						"Todavía no hay notas.",
						style = MaterialTheme.typography.bodyMedium
					)
					Button(onClick = onCreate) { Text("Crear una nota") }
				}
			}
		}
	}
}
