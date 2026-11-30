package com.example.cleannotes.presentation.ui.ai

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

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
		shape = RoundedCornerShape(18.dp),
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
