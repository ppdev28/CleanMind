package com.example.cleannotes.unload

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.RoundedIcons
import com.example.cleannotes.presentation.ui.edit_note.rememberVoiceDictation

@Composable
fun UnloadScreen(
	state: UnloadUiState,
	bottomSpace: Dp,
	onDraftChange: (String) -> Unit,
	onCapture: (text: String, inputMode: String) -> Unit,
	onEditThought: (id: String, newText: String) -> Unit,
	onArchiveThought: (id: String) -> Unit,
	onDeleteThought: (id: String) -> Unit,
	onOrganize: () -> Unit,
	onApplyProposal: (UnloadProposal, String) -> Unit,
	onSync: () -> Unit,
	onDismissMessages: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	var voiceError by rememberSaveable { mutableStateOf<String?>(null) }
	var editingThought by remember { mutableStateOf<UnloadThought?>(null) }
	var editedText by remember { mutableStateOf("") }

	val startDictation = rememberVoiceDictation(
		onText = { dictated ->
			voiceError = null
			val next = dictated.trim()
			if (next.isNotEmpty()) {
				onCapture(next, "voice")
			}
		},
		onError = { voiceError = it },
	)

	LazyColumn(
		modifier = Modifier.fillMaxSize(),
		contentPadding = PaddingValues(
			start = 16.dp,
			end = 16.dp,
			top = 12.dp,
			bottom = bottomSpace + 24.dp,
		),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		// ZONE 1: Top quick-capture bar
		item(key = "capture") {
			Surface(
				shape = RoundedCornerShape(18.dp),
				color = colors.surfaceContainerLowest,
				border = BorderStroke(1.dp, colors.surfaceVariant),
			) {
				Column(
					modifier = Modifier.fillMaxWidth().padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(10.dp),
				) {
					Text(
						stringResource(R.string.unload_capture_title),
						modifier = Modifier.semantics { heading() },
						style = MaterialTheme.typography.titleSmall,
						fontWeight = FontWeight.SemiBold,
						color = colors.onSurface,
					)
					OutlinedTextField(
						value = state.draftText,
						onValueChange = onDraftChange,
						modifier = Modifier.fillMaxWidth(),
						placeholder = { Text(stringResource(R.string.unload_capture_hint)) },
						minLines = 2,
						maxLines = 5,
						shape = RoundedCornerShape(12.dp),
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.SpaceBetween,
						verticalAlignment = Alignment.CenterVertically,
					) {
						Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
							val voiceLabel = stringResource(R.string.unload_voice_capture)
							IconButton(
								onClick = startDictation,
								modifier = Modifier.size(48.dp).semantics { contentDescription = voiceLabel },
							) {
								Icon(MindIcons.Mic, contentDescription = null, tint = colors.onSurface)
							}
							if (state.isLinked) {
								val syncLabel = stringResource(R.string.unload_sync)
								IconButton(
									onClick = onSync,
									enabled = !state.isSyncing,
									modifier = Modifier.size(48.dp).semantics { contentDescription = syncLabel },
								) {
									if (state.isSyncing) {
										CircularProgressIndicator(
											modifier = Modifier.size(20.dp),
											strokeWidth = 2.dp,
										)
									} else {
										Icon(RoundedIcons.CloudDone, contentDescription = null, tint = colors.onSurfaceVariant)
									}
								}
							}
						}
						Button(
							onClick = { onCapture(state.draftText, "text") },
							enabled = state.draftText.isNotBlank(),
							modifier = Modifier.heightIn(min = 48.dp),
							shape = RoundedCornerShape(12.dp),
						) {
							Text(stringResource(R.string.unload_send))
						}
					}
					val notice = voiceError ?: state.duplicateWarning ?: state.errorMessage ?: state.statusMessage
					if (!notice.isNullOrBlank()) {
						Surface(
							shape = RoundedCornerShape(10.dp),
							color = if (voiceError != null || state.errorMessage != null) {
								colors.errorContainer
							} else {
								colors.surfaceContainer
							},
						) {
							Row(
								modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.SpaceBetween,
							) {
								Text(
									notice,
									modifier = Modifier.weight(1f),
									style = MaterialTheme.typography.bodySmall,
									color = if (voiceError != null || state.errorMessage != null) {
										colors.onErrorContainer
									} else {
										colors.onSurfaceVariant
									},
								)
								TextButton(
									onClick = {
										voiceError = null
										onDismissMessages()
									},
									modifier = Modifier.heightIn(min = 36.dp),
								) {
									Text("OK", style = MaterialTheme.typography.labelSmall)
								}
							}
						}
					}
				}
			}
		}

		// ZONE 2: Chronological inbox of thoughts
		item(key = "inbox-header") {
			Row(
				modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
				horizontalArrangement = Arrangement.SpaceBetween,
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(
					stringResource(R.string.unload_inbox_title),
					modifier = Modifier.semantics { heading() },
					style = MaterialTheme.typography.titleMedium,
					fontWeight = FontWeight.SemiBold,
					color = colors.onSurface,
				)
				if (state.pendingCount > 0) {
					Text(
						stringResource(R.string.unload_pending_count, state.pendingCount),
						style = MaterialTheme.typography.labelMedium,
						color = colors.onSurfaceVariant,
					)
				}
			}
		}

		if (state.thoughts.isEmpty()) {
			item(key = "inbox-empty") {
				Surface(
					shape = RoundedCornerShape(14.dp),
					color = colors.surfaceContainerLow,
					modifier = Modifier.fillMaxWidth(),
				) {
					Text(
						stringResource(R.string.unload_inbox_empty),
						modifier = Modifier.padding(16.dp),
						style = MaterialTheme.typography.bodyMedium,
						color = colors.onSurfaceVariant,
					)
				}
			}
		} else {
			items(state.thoughts, key = { it.id }) { thought ->
				ThoughtCard(
					thought = thought,
					onEdit = {
						editingThought = thought
						editedText = thought.text
					},
					onArchive = { onArchiveThought(thought.id) },
					onDelete = { onDeleteThought(thought.id) },
				)
			}
		}

		// ZONE 3: Organize & Develop AI section
		item(key = "ai-section") {
			Spacer(Modifier.height(4.dp))
			Surface(
				shape = RoundedCornerShape(18.dp),
				color = colors.surfaceContainerLowest,
				border = BorderStroke(1.dp, colors.surfaceVariant),
			) {
				Column(
					modifier = Modifier.fillMaxWidth().padding(14.dp),
					verticalArrangement = Arrangement.spacedBy(12.dp),
				) {
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.SpaceBetween,
						verticalAlignment = Alignment.CenterVertically,
					) {
						Column(modifier = Modifier.weight(1f)) {
							Text(
								stringResource(R.string.unload_ai_title),
								modifier = Modifier.semantics { heading() },
								style = MaterialTheme.typography.titleMedium,
								fontWeight = FontWeight.SemiBold,
								color = colors.onSurface,
							)
							val subtitle = when {
								!state.isLinked -> stringResource(R.string.unload_ai_unlinked)
								state.aiUnavailable -> stringResource(R.string.unload_ai_unavailable)
								!state.snapshot.ai.model.isNullOrBlank() -> "Servidor · ${state.snapshot.ai.model}"
								else -> stringResource(R.string.unload_ai_ready)
							}
							Text(
								subtitle,
								style = MaterialTheme.typography.bodySmall,
								color = colors.onSurfaceVariant,
							)
						}
					}

					Button(
						onClick = onOrganize,
						enabled = !state.isOrganizing && state.thoughts.any { it.status != "archived" && it.status != "dismissed" },
						modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
						shape = RoundedCornerShape(12.dp),
					) {
						if (state.isOrganizing) {
							CircularProgressIndicator(
								modifier = Modifier.size(18.dp),
								strokeWidth = 2.dp,
								color = colors.onPrimary,
							)
							Spacer(Modifier.width(8.dp))
							Text(stringResource(R.string.unload_organizing))
						} else {
							Text(stringResource(R.string.unload_organize_button))
						}
					}

					state.localFallbackHint?.let { hint ->
						Text(
							hint,
							style = MaterialTheme.typography.bodySmall,
							color = colors.onSurfaceVariant,
						)
					}

					if (state.sessionDuplicates.isNotEmpty()) {
						Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
							Text(
								stringResource(R.string.unload_duplicates_title),
								style = MaterialTheme.typography.labelLarge,
								fontWeight = FontWeight.SemiBold,
								color = colors.onSurface,
							)
							state.sessionDuplicates.forEach { dup ->
								Surface(
									shape = RoundedCornerShape(10.dp),
									color = colors.surfaceContainer,
									modifier = Modifier.fillMaxWidth(),
								) {
									Text(
										dup.reason.ifBlank { "Pensamientos similares detectados." },
										modifier = Modifier.padding(10.dp),
										style = MaterialTheme.typography.bodySmall,
										color = colors.onSurfaceVariant,
									)
								}
							}
						}
					}

					val analysis = state.latestAnalysis
					if (analysis != null) {
						HorizontalDivider(color = colors.surfaceVariant)
						if (analysis.summary.isNotBlank()) {
							Text(
								analysis.summary,
								style = MaterialTheme.typography.bodyMedium,
								color = colors.onSurface,
							)
						}

						if (analysis.clusters.isNotEmpty()) {
							Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
								Text(
									stringResource(R.string.unload_clusters_title),
									style = MaterialTheme.typography.labelLarge,
									fontWeight = FontWeight.SemiBold,
									color = colors.onSurface,
								)
								analysis.clusters.forEach { cluster ->
									Surface(
										shape = RoundedCornerShape(10.dp),
										color = colors.surfaceContainerLow,
										modifier = Modifier.fillMaxWidth(),
									) {
										Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
											Text(
												"${cluster.label} · ${kindLabel(cluster.kind)}",
												style = MaterialTheme.typography.labelMedium,
												fontWeight = FontWeight.SemiBold,
												color = colors.onSurface,
											)
											if (cluster.theme.isNotBlank()) {
												Text(
													cluster.theme,
													style = MaterialTheme.typography.bodySmall,
													color = colors.onSurfaceVariant,
												)
											}
										}
									}
								}
							}
						}

						if (analysis.proposals.isNotEmpty()) {
							Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
								Text(
									stringResource(R.string.unload_proposals_title),
									style = MaterialTheme.typography.labelLarge,
									fontWeight = FontWeight.SemiBold,
									color = colors.onSurface,
								)
								analysis.proposals.forEach { proposal ->
									ProposalCard(
										proposal = proposal,
										busy = state.applyingProposalId == proposal.id,
										onAccept = { onApplyProposal(proposal, "accept") },
										onReject = { onApplyProposal(proposal, "reject") },
									)
								}
							}
						}
					}
				}
			}
		}
	}

	editingThought?.let { target ->
		AlertDialog(
			onDismissRequest = { editingThought = null },
			title = { Text(stringResource(R.string.unload_edit_title)) },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
					OutlinedTextField(
						value = editedText,
						onValueChange = { editedText = it },
						modifier = Modifier.fillMaxWidth(),
						minLines = 3,
						maxLines = 6,
					)
					Text(
						stringResource(R.string.unload_original_preserved),
						style = MaterialTheme.typography.bodySmall,
						color = colors.onSurfaceVariant,
					)
				}
			},
			confirmButton = {
				TextButton(
					onClick = {
						onEditThought(target.id, editedText)
						editingThought = null
					},
					enabled = editedText.isNotBlank(),
				) {
					Text(stringResource(R.string.unload_save))
				}
			},
			dismissButton = {
				TextButton(onClick = { editingThought = null }) {
					Text(stringResource(R.string.cancel))
				}
			},
		)
	}
}

@Composable
private fun ThoughtCard(
	thought: UnloadThought,
	onEdit: () -> Unit,
	onArchive: () -> Unit,
	onDelete: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	Surface(
		shape = RoundedCornerShape(14.dp),
		color = colors.surfaceContainerLowest,
		border = BorderStroke(1.dp, colors.surfaceVariant),
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
			verticalArrangement = Arrangement.spacedBy(6.dp),
		) {
			Text(
				thought.text,
				modifier = Modifier.padding(end = 8.dp),
				style = MaterialTheme.typography.bodyMedium,
				color = colors.onSurface,
			)
			if (thought.originalText.isNotBlank() && thought.originalText != thought.text) {
				Text(
					"Original: ${thought.originalText}",
					modifier = Modifier.padding(end = 8.dp),
					style = MaterialTheme.typography.bodySmall,
					color = colors.onSurfaceVariant,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
			}
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.SpaceBetween,
				verticalAlignment = Alignment.CenterVertically,
			) {
				Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
					SubtleChip(inputModeLabel(thought.inputMode))
					SubtleChip(statusLabel(thought.status))
				}
				Row {
					IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
						Icon(MindIcons.EditNote, contentDescription = "Editar", tint = colors.onSurfaceVariant)
					}
					IconButton(onClick = onArchive, modifier = Modifier.size(48.dp)) {
						Icon(MindIcons.Bookmark, contentDescription = "Archivar", tint = colors.onSurfaceVariant)
					}
					IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
						Icon(MindIcons.Delete, contentDescription = "Eliminar", tint = colors.onSurfaceVariant)
					}
				}
			}
		}
	}
}

@Composable
private fun ProposalCard(
	proposal: UnloadProposal,
	busy: Boolean,
	onAccept: () -> Unit,
	onReject: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val pending = proposal.status == "pending"
	Surface(
		shape = RoundedCornerShape(12.dp),
		color = colors.surfaceContainerLow,
		border = BorderStroke(1.dp, colors.surfaceVariant),
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier.fillMaxWidth().padding(12.dp),
			verticalArrangement = Arrangement.spacedBy(6.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.SpaceBetween,
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(
					proposal.title,
					modifier = Modifier.weight(1f),
					style = MaterialTheme.typography.titleSmall,
					fontWeight = FontWeight.SemiBold,
					color = colors.onSurface,
				)
				SubtleChip(kindLabel(proposal.kind))
			}
			if (proposal.body.isNotBlank()) {
				Text(
					proposal.body,
					style = MaterialTheme.typography.bodySmall,
					color = colors.onSurfaceVariant,
				)
			}
			if (pending) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
				) {
					TextButton(
						onClick = onReject,
						enabled = !busy,
						modifier = Modifier.heightIn(min = 48.dp),
					) {
						Text(stringResource(R.string.unload_reject))
					}
					Button(
						onClick = onAccept,
						enabled = !busy,
						modifier = Modifier.heightIn(min = 48.dp),
						shape = RoundedCornerShape(10.dp),
					) {
						if (busy) {
							CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
						} else {
							Text(stringResource(R.string.unload_accept))
						}
					}
				}
			} else {
				Text(
					if (proposal.status == "rejected") "Rechazada" else "Aplicada",
					style = MaterialTheme.typography.labelSmall,
					color = colors.onSurfaceVariant,
				)
			}
		}
	}
}

@Composable
private fun SubtleChip(text: String) {
	val colors = MaterialTheme.colorScheme
	Box(
		modifier = Modifier
			.background(colors.surfaceContainer, RoundedCornerShape(8.dp))
			.padding(horizontal = 8.dp, vertical = 3.dp),
	) {
		Text(
			text,
			style = MaterialTheme.typography.labelSmall,
			color = colors.onSurfaceVariant,
			maxLines = 1,
		)
	}
}

private fun inputModeLabel(mode: String): String = when (mode) {
	"voice" -> "Voz"
	"watch" -> "Reloj"
	else -> "Texto"
}

private fun statusLabel(status: String): String = when (status) {
	"grouped" -> "Agrupado"
	"developed" -> "Desarrollado"
	"archived" -> "Archivado"
	"dismissed" -> "Descartado"
	else -> "Capturado"
}

private fun kindLabel(kind: String): String = when (kind) {
	"task" -> "Tarea"
	"project" -> "Proyecto"
	"research" -> "Investigación"
	"brainstorm" -> "Idea"
	"archive" -> "Archivo"
	else -> "Nota"
}
