package com.example.cleannotes.unload

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.edit_note.rememberVoiceDictation

/**
 * Lightweight modal bottom sheet for capturing a thought from any screen.
 * Zero required fields: free text or voice dictation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickUnloadSheet(
	onDismiss: () -> Unit,
	onCapture: (text: String, inputMode: String) -> Unit,
) {
	var text by rememberSaveable { mutableStateOf("") }
	var inputMode by rememberSaveable { mutableStateOf("text") }
	var voiceError by rememberSaveable { mutableStateOf<String?>(null) }

	val startDictation = rememberVoiceDictation(
		onText = { dictated ->
			voiceError = null
			val next = dictated.trim()
			if (next.isNotEmpty()) {
				text = if (text.isBlank()) next else "$text $next"
				inputMode = "voice"
			}
		},
		onError = { voiceError = it },
	)

	ModalBottomSheet(onDismissRequest = onDismiss) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 20.dp)
				.padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Text(
				stringResource(R.string.unload_quick_title),
				style = MaterialTheme.typography.titleMedium,
				fontWeight = FontWeight.SemiBold,
			)
			OutlinedTextField(
				value = text,
				onValueChange = {
					text = it
					if (inputMode != "text" && it.isBlank()) inputMode = "text"
				},
				modifier = Modifier.fillMaxWidth(),
				placeholder = { Text(stringResource(R.string.unload_capture_hint)) },
				minLines = 3,
				maxLines = 6,
				shape = RoundedCornerShape(12.dp),
			)
			voiceError?.let { error ->
				Text(
					error,
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.error,
				)
			}
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.SpaceBetween,
				verticalAlignment = Alignment.CenterVertically,
			) {
				val voiceLabel = stringResource(R.string.unload_voice_capture)
				IconButton(
					onClick = startDictation,
					modifier = Modifier.size(48.dp).semantics { contentDescription = voiceLabel },
				) {
					Icon(MindIcons.Mic, contentDescription = null)
				}
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					TextButton(
						onClick = onDismiss,
						modifier = Modifier.heightIn(min = 48.dp),
					) {
						Text(stringResource(R.string.cancel))
					}
					Button(
						onClick = {
							val clean = text.trim()
							if (clean.isNotEmpty()) {
								onCapture(clean, inputMode)
								onDismiss()
							}
						},
						enabled = text.isNotBlank(),
						modifier = Modifier.heightIn(min = 48.dp),
						shape = RoundedCornerShape(12.dp),
					) {
						Text(stringResource(R.string.unload_send))
					}
				}
			}
		}
	}
}
