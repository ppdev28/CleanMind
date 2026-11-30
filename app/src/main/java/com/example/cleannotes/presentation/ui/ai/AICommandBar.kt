package com.example.cleannotes.presentation.ui.ai

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val BarShape = RoundedCornerShape(18.dp)

/** The collapsed entry point shown on the main screens. Its surroundings decide the margins. */
@Composable
fun AICommandBar(placeholder: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
	Surface(
		onClick = onClick,
		modifier =
			modifier
				.fillMaxWidth()
				.border(1.dp, MaterialTheme.colorScheme.outlineVariant, BarShape)
				.semantics { contentDescription = "Abrir asistente: $placeholder" },
		shape = BarShape,
		color = Color.Transparent,
	) {
		Row(
			Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Icon(
				AIIcons.Spark,
				null,
				Modifier.size(20.dp),
				tint = MaterialTheme.colorScheme.onSurfaceVariant,
			)
			Text(
				placeholder,
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
		}
	}
}

/** The expanding text field with its single action: send, or stop while generating. */
@Composable
fun AICommandField(
	value: String,
	placeholder: String,
	running: Boolean,
	canSend: Boolean,
	onChange: (String) -> Unit,
	onSend: () -> Unit,
	onCancel: () -> Unit,
	modifier: Modifier = Modifier,
	autoFocus: Boolean = false,
) {
	val focus = remember { FocusRequester() }
	LaunchedEffect(autoFocus) { if (autoFocus) focus.requestFocus() }
	OutlinedTextField(
		value,
		onChange,
		modifier =
			modifier.fillMaxWidth().focusRequester(focus).semantics {
				contentDescription = "Petición al asistente"
			},
		placeholder = { Text(placeholder) },
		minLines = 1,
		maxLines = 5,
		shape = BarShape,
		textStyle = MaterialTheme.typography.bodyLarge,
		trailingIcon = {
			if (running)
				FilledTonalIconButton(onClick = onCancel) {
					Icon(AIIcons.Stop, "Cancelar generación")
				}
			else
				FilledIconButton(onClick = onSend, enabled = canSend) {
					Icon(AIIcons.Send, "Enviar")
				}
		},
	)
}
