package com.example.cleannotes.presentation.ui.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.services.AIReference
import com.example.cleannotes.presentation.ui.design.DesignRow
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.appSurface

/** A discreet sign that something is happening. */
@Composable
fun AIActivity(label: String?, modifier: Modifier = Modifier) {
	Column(
		modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
		verticalArrangement = Arrangement.spacedBy(6.dp),
	) {
		LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
		Text(
			label ?: "Escribiendo…",
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
		)
	}
}

/** Plain text, so nothing in a model answer becomes a link or an action. */
@Composable
fun AIResponseText(text: String) {
	SelectionContainer { Text(text, style = MaterialTheme.typography.bodyLarge) }
}

@Composable
fun AIErrorCard(error: AIErrorKind, onRetry: () -> Unit, onSettings: () -> Unit) {
	val shape = RoundedCornerShape(16.dp)
	Surface(
		modifier =
			Modifier.fillMaxWidth().appSurface(shape).semantics {
				liveRegion = LiveRegionMode.Polite
			},
		shape = shape,
		color = Color.Transparent,
	) {
		Column(Modifier.padding(16.dp)) {
			Text(
				error.message,
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.error,
			)
			Row {
				if (error != AIErrorKind.EMPTY_INPUT)
					TextButton(onClick = onRetry) { Text("Reintentar") }
				if (error.needsSettings) TextButton(onClick = onSettings) { Text("Abrir ajustes") }
			}
		}
	}
}

@Composable
fun AIReferences(references: List<AIReference>, onOpen: (Int) -> Unit) {
	Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
		Text("En tu libreta", style = MaterialTheme.typography.titleSmall)
		references.forEach { reference ->
			DesignRow(
				reference.title,
				if (reference.isTask) MindIcons.Notifications else MindIcons.StickyNote2,
			) {
				onOpen(reference.noteId)
			}
		}
	}
}
