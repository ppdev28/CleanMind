package com.example.cleannotes.presentation.ui.edit_note

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.cleannotes.data.reminders.ReminderScheduler
import com.example.cleannotes.model.NoteDocument
import com.example.cleannotes.model.ReminderConfig
import com.example.cleannotes.presentation.ui.design.AppBottomSheet
import com.example.cleannotes.presentation.ui.design.DesignGroup
import com.example.cleannotes.presentation.ui.design.DesignIconButton
import com.example.cleannotes.presentation.ui.design.GroupDivider
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.theme.labelTones

private data class RepeatPreset(val unit: String, val interval: Int, val label: String)

private val QuickPresets = listOf(
	RepeatPreset("none", 1, "No se repite"),
	RepeatPreset("day", 1, "Todos los días"),
	RepeatPreset("week", 1, "Cada semana"),
	RepeatPreset("month", 1, "Cada mes"),
)

private val RepeatUnits = listOf(
	"minute" to "Minutos",
	"hour" to "Horas",
	"day" to "Días",
	"week" to "Semanas",
	"month" to "Meses",
)

private val QuickIntervals = listOf(2, 3, 5, 15, 30)

private val SnoozeChoices = listOf(
	5 to "5 min",
	10 to "10 min",
	15 to "15 min",
	30 to "30 min",
	60 to "1 h",
)

/** Plain-Spanish summary for a reminder repeat schedule. */
fun repeatSummary(repeatUnit: String, interval: Int): String {
	val n = interval.coerceIn(1, 365)
	return when (repeatUnit) {
		"minute" -> if (n == 1) "Cada minuto" else "Cada $n minutos"
		"hour" -> if (n == 1) "Cada hora" else "Cada $n horas"
		"day" -> if (n == 1) "Todos los días" else "Cada $n días"
		"week" -> if (n == 1) "Cada semana" else "Cada $n semanas"
		"month" -> if (n == 1) "Cada mes" else "Cada $n meses"
		else -> "No se repite"
	}
}

private fun isCustomRepeat(config: ReminderConfig): Boolean =
	config.repeatUnit != "none" &&
		QuickPresets.none { it.unit == config.repeatUnit && it.interval == config.interval }

/**
 * Accessible bottom-sheet modal to pick how a reminder repeats and tune alert options.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderRepeatSheet(
	config: ReminderConfig,
	enabled: Boolean = true,
	showMessageField: Boolean = false,
	onChange: (ReminderConfig) -> Unit,
	onDismiss: () -> Unit,
) {
	AppBottomSheet(
		onDismissRequest = onDismiss,
		sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
	) {
		Column(
			Modifier
				.fillMaxWidth()
				.verticalScroll(rememberScrollState())
				.navigationBarsPadding()
				.padding(horizontal = 20.dp)
				.padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(16.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(
					"Repetición y aviso",
					Modifier.weight(1f).semantics { heading() },
					style = MaterialTheme.typography.headlineSmall,
					fontWeight = FontWeight.SemiBold,
				)
				DesignIconButton(MindIcons.Close, "Cerrar opciones de repetición", onClick = onDismiss)
			}
			ReminderRepeatContent(
				config = config,
				enabled = enabled,
				showMessageField = showMessageField,
				onChange = onChange,
			)
			Button(
				onClick = onDismiss,
				shape = RoundedCornerShape(16.dp),
				modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
			) {
				Text("Listo", fontWeight = FontWeight.SemiBold)
			}
		}
	}
}

@Composable
fun ReminderOptions(
	document: NoteDocument,
	enabled: Boolean,
	showMessageField: Boolean = true,
	onChange: (String) -> Unit,
) {
	val context = LocalContext.current
	val config = document.reminder
	val permission =
		rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

	fun update(value: ReminderConfig?) = onChange(document.copy(reminder = value).encode())

	if (config == null) {
		Row(
			Modifier
				.fillMaxWidth()
				.heightIn(min = 52.dp)
				.toggleable(
					value = false,
					enabled = enabled,
					role = Role.Switch,
					onValueChange = { checked ->
						if (checked) {
							update(ReminderConfig(System.currentTimeMillis() + 3_600_000))
							if (
								Build.VERSION.SDK_INT >= 33 &&
								context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
								PackageManager.PERMISSION_GRANTED
							) {
								permission.launch(Manifest.permission.POST_NOTIFICATIONS)
							}
						}
					},
				),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Text("Activar aviso", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
			Switch(checked = false, enabled = enabled, onCheckedChange = null)
		}
		return
	}

	ReminderRepeatContent(
		config = config,
		enabled = enabled,
		showMessageField = showMessageField,
		onChange = { update(it) },
	)
}

@Composable
private fun ReminderRepeatContent(
	config: ReminderConfig,
	enabled: Boolean,
	showMessageField: Boolean,
	onChange: (ReminderConfig) -> Unit,
) {
	val context = LocalContext.current
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	var customOpen by remember(config.repeatUnit, config.interval) {
		mutableStateOf(isCustomRepeat(config))
	}
	var allowed by remember {
		mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
	}
	var exact by remember { mutableStateOf(ReminderScheduler.exactAllowed(context)) }
	LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
		allowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
		exact = ReminderScheduler.exactAllowed(context)
	}

	Column(
		Modifier.fillMaxWidth(),
		verticalArrangement = Arrangement.spacedBy(16.dp),
	) {
		if (!allowed) {
			Surface(
				shape = RoundedCornerShape(14.dp),
				color = colors.errorContainer,
				contentColor = colors.onErrorContainer,
			) {
				Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
					Text(
						"Las notificaciones están desactivadas. Actívalas para recibir el aviso.",
						style = MaterialTheme.typography.bodySmall,
					)
					TextButton(
						onClick = {
							context.startActivity(
								if (Build.VERSION.SDK_INT >= 26)
									Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
										.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
								else
									Intent(
										Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
										"package:${context.packageName}".toUri(),
									)
							)
						},
						contentPadding = PaddingValues(0.dp),
					) {
						Text("Permitir notificaciones")
					}
				}
			}
		}

		// --- 1. Repeat cadence (1-tap presets + accessible custom builder) ---
		Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
			Text(
				"Frecuencia",
				Modifier.semantics { heading() },
				style = MaterialTheme.typography.labelLarge,
				color = tones.muted,
			)
			DesignGroup {
				Column(Modifier.selectableGroup()) {
					QuickPresets.forEachIndexed { index, preset ->
						if (index > 0) GroupDivider()
						val selected = !customOpen &&
							config.repeatUnit == preset.unit &&
							(preset.unit == "none" || config.interval == preset.interval)
						RepeatChoiceRow(
							label = preset.label,
							selected = selected,
							enabled = enabled,
							onClick = {
								customOpen = false
								onChange(config.copy(repeatUnit = preset.unit, interval = preset.interval))
							},
						)
					}
					GroupDivider()
					val customSelected = customOpen || isCustomRepeat(config)
					RepeatChoiceRow(
						label = "Personalizar…",
						subtitle = if (customSelected && config.repeatUnit != "none") {
							repeatSummary(config.repeatUnit, config.interval)
						} else null,
						selected = customSelected,
						enabled = enabled,
						onClick = {
							customOpen = true
							if (config.repeatUnit == "none") {
								onChange(config.copy(repeatUnit = "day", interval = 2))
							}
						},
					)
				}
			}
		}

		AnimatedVisibility(visible = customOpen || isCustomRepeat(config)) {
			val activeUnit = if (config.repeatUnit == "none") "day" else config.repeatUnit
			val activeInterval = config.interval.coerceIn(1, 365)
			val summaryText = "Se repetirá ${repeatSummary(activeUnit, activeInterval).lowercase()}"

			DesignGroup {
				Column(
					Modifier.fillMaxWidth().padding(16.dp),
					verticalArrangement = Arrangement.spacedBy(14.dp),
				) {
					Text(
						summaryText,
						Modifier.semantics { liveRegion = LiveRegionMode.Polite },
						style = MaterialTheme.typography.titleSmall,
						fontWeight = FontWeight.SemiBold,
						color = colors.tertiary,
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Text(
							"Repetir cada",
							style = MaterialTheme.typography.bodyLarge,
							color = colors.onSurface,
						)
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(12.dp),
						) {
							FilledTonalIconButton(
								onClick = {
									onChange(config.copy(repeatUnit = activeUnit, interval = (activeInterval - 1).coerceAtLeast(1)))
								},
								enabled = enabled && activeInterval > 1,
								modifier = Modifier.size(48.dp).semantics {
									contentDescription = "Reducir intervalo"
								},
							) {
								Text("−", style = MaterialTheme.typography.titleLarge)
							}
							Text(
								"$activeInterval",
								style = MaterialTheme.typography.headlineSmall,
								fontWeight = FontWeight.SemiBold,
								color = colors.onSurface,
							)
							FilledTonalIconButton(
								onClick = {
									onChange(config.copy(repeatUnit = activeUnit, interval = (activeInterval + 1).coerceAtMost(365)))
								},
								enabled = enabled && activeInterval < 365,
								modifier = Modifier.size(48.dp).semantics {
									contentDescription = "Aumentar intervalo"
								},
							) {
								Icon(MindIcons.Add, null, Modifier.size(20.dp))
							}
						}
					}

					// Quick number shortcuts to avoid repeated taps.
					FlowRow(
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalArrangement = Arrangement.spacedBy(6.dp),
					) {
						QuickIntervals.forEach { presetNum ->
							FilterChip(
								selected = activeInterval == presetNum,
								enabled = enabled,
								onClick = {
									onChange(config.copy(repeatUnit = activeUnit, interval = presetNum))
								},
								label = { Text("$presetNum") },
							)
						}
					}

					HorizontalDivider(color = colors.surfaceVariant)

					Text(
						"Unidad",
						style = MaterialTheme.typography.labelLarge,
						color = tones.muted,
					)
					FlowRow(
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalArrangement = Arrangement.spacedBy(6.dp),
					) {
						RepeatUnits.forEach { (unit, label) ->
							FilterChip(
								selected = activeUnit == unit,
								enabled = enabled,
								onClick = { onChange(config.copy(repeatUnit = unit, interval = activeInterval)) },
								label = { Text(label) },
							)
						}
					}
				}
			}
		}

		// --- 2. Quick Snooze selector (1-tap chips) ---
		Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
			Text(
				"Posponer aviso",
				Modifier.semantics { heading() },
				style = MaterialTheme.typography.labelLarge,
				color = tones.muted,
			)
			FlowRow(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(6.dp),
			) {
				SnoozeChoices.forEach { (minutes, label) ->
					FilterChip(
						selected = config.snoozeMinutes == minutes,
						enabled = enabled,
						onClick = { onChange(config.copy(snoozeMinutes = minutes)) },
						label = { Text(label) },
					)
				}
			}
		}

		// --- 3. Alert toggles (full-row 52dp touch targets) ---
		Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
			Text(
				"Notificación",
				Modifier.semantics { heading() },
				style = MaterialTheme.typography.labelLarge,
				color = tones.muted,
			)
			DesignGroup {
				AlertSwitchRow("Sonido", config.sound, enabled) {
					onChange(config.copy(sound = it))
				}
				GroupDivider()
				AlertSwitchRow("Vibración", config.vibrate, enabled) {
					onChange(config.copy(vibrate = it))
				}
				GroupDivider()
				AlertSwitchRow("Prioridad alta", config.highPriority, enabled) {
					onChange(config.copy(highPriority = it))
				}
			}
		}

		if (showMessageField) {
			OutlinedTextField(
				value = config.message,
				onValueChange = { onChange(config.copy(message = it)) },
				enabled = enabled,
				label = { Text("Mensaje de la notificación (opcional)") },
				modifier = Modifier.fillMaxWidth(),
				minLines = 2,
				shape = RoundedCornerShape(14.dp),
			)
		}

		Row(
			Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			TextButton(
				onClick = {
					context.startActivity(
						if (Build.VERSION.SDK_INT >= 26)
							Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
								.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
								.putExtra(
									Settings.EXTRA_CHANNEL_ID,
									ReminderScheduler.ensureChannel(context, config),
								)
						else
							Intent(
								Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
								"package:${context.packageName}".toUri(),
							)
					)
				},
			) {
				Text("Personalizar tono en Android")
			}
		}

		if (!exact && Build.VERSION.SDK_INT >= 31) {
			Surface(
				shape = RoundedCornerShape(14.dp),
				color = colors.surfaceContainer,
				border = BorderStroke(1.dp, colors.surfaceVariant),
			) {
				Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
					Text(
						"Sin permiso de alarmas exactas Android puede retrasar el aviso.",
						style = MaterialTheme.typography.bodySmall,
						color = tones.muted,
					)
					TextButton(
						onClick = {
							context.startActivity(
								Intent(
									Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
									"package:${context.packageName}".toUri(),
								)
							)
						},
						contentPadding = PaddingValues(0.dp),
					) {
						Text("Permitir avisos exactos")
					}
				}
			}
		}
	}
}

@Composable
private fun RepeatChoiceRow(
	label: String,
	subtitle: String? = null,
	selected: Boolean,
	enabled: Boolean,
	onClick: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.background(if (selected) colors.tertiaryContainer.copy(alpha = 0.45f) else Color.Transparent)
			.heightIn(min = 52.dp)
			.selectable(
				selected = selected,
				enabled = enabled,
				role = Role.RadioButton,
				onClick = onClick,
			)
			.padding(horizontal = 16.dp, vertical = 12.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(
				label,
				style = MaterialTheme.typography.bodyLarge,
				fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
				color = if (selected) colors.tertiary else colors.onSurface,
			)
			subtitle?.let {
				Text(
					it,
					style = MaterialTheme.typography.bodySmall,
					color = tones.muted,
				)
			}
		}
		if (selected) {
			Box(
				Modifier
					.size(22.dp)
					.clip(CircleShape)
					.background(colors.tertiary),
				contentAlignment = Alignment.Center,
			) {
				Icon(MindIcons.Check, null, Modifier.size(14.dp), tint = colors.onTertiary)
			}
		}
	}
}

@Composable
private fun AlertSwitchRow(
	label: String,
	checked: Boolean,
	enabled: Boolean,
	onCheckedChange: (Boolean) -> Unit,
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.heightIn(min = 54.dp)
			.toggleable(
				value = checked,
				enabled = enabled,
				role = Role.Switch,
				onValueChange = onCheckedChange,
			)
			.padding(horizontal = 16.dp, vertical = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(
			label,
			Modifier.weight(1f),
			style = MaterialTheme.typography.bodyLarge,
		)
		Switch(
			checked = checked,
			enabled = enabled,
			onCheckedChange = null,
		)
	}
}
