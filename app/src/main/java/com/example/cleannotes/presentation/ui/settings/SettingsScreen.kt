package com.example.cleannotes.presentation.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.model.BiometricLockDelay
import com.example.cleannotes.model.ThemeMode
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.components.ContentSheet
import com.example.cleannotes.presentation.ui.components.ScreenTopBar
import com.example.cleannotes.presentation.ui.design.DesignRow
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.appSurface
import com.example.cleannotes.sync.SyncSettings

@Composable
fun SettingsScreen(
	state: SettingsUiState,
	onThemeChange: (ThemeMode) -> Unit,
	onBack: () -> Unit,
	onRetry: () -> Unit,
	storageContent: @Composable () -> Unit = { StorageSettings() },
	onOpenAI: () -> Unit = {},
	biometricAvailabilityMessage: Int? = null,
	onBiometricLockChange: (Boolean) -> Unit = {},
	onBiometricLockDelayChange: (BiometricLockDelay) -> Unit = {},
	updateContent: @Composable () -> Unit = {},
) {
	val context = LocalContext.current
	Scaffold(
		containerColor = Color.Transparent,
		topBar = { ScreenTopBar(stringResource(R.string.settings), onBack) },
	) { padding ->
		ContentSheet(padding) {
			Column(
				Modifier.fillMaxSize()
					.verticalScroll(rememberScrollState())
					.navigationBarsPadding()
					.padding(24.dp),
				verticalArrangement = Arrangement.spacedBy(24.dp),
			) {
				if (state.hasError) {
					Text(
						stringResource(R.string.preferences_error),
						color = MaterialTheme.colorScheme.error,
						style = MaterialTheme.typography.bodyMedium,
					)
					TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
				}
				Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
					Text(
						stringResource(R.string.appearance),
						style = MaterialTheme.typography.headlineSmall,
					)
					Text(
						stringResource(R.string.appearance_body),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
				Surface(
					modifier = Modifier.appSurface(RoundedCornerShape(22.dp)),
					shape = RoundedCornerShape(22.dp),
					color = Color.Transparent,
				) {
					Column(Modifier.selectableGroup().padding(vertical = 8.dp)) {
						listOf(
							ThemeMode.SYSTEM to R.string.theme_system,
							ThemeMode.LIGHT to R.string.theme_light,
							ThemeMode.DARK to R.string.theme_dark,
						)
							.forEach { (mode, label) ->
								Row(
									Modifier.fillMaxWidth()
										.selectable(
											selected = state.themeMode == mode,
											onClick = { onThemeChange(mode) },
											role = Role.RadioButton,
										)
										.padding(horizontal = 20.dp, vertical = 16.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									Text(
										stringResource(label),
										style = MaterialTheme.typography.bodyLarge,
										modifier = Modifier.weight(1f),
									)
									RadioButton(selected = state.themeMode == mode, onClick = null)
								}
							}
					}
				}
				BiometricLockSettings(
					state, biometricAvailabilityMessage, onBiometricLockChange, onBiometricLockDelayChange,
				)
				DesignRow(
					"Inteligencia artificial",
					AIIcons.Spark,
					"Gemini, permisos, privacidad y límites",
					onClick = onOpenAI,
				)
				Surface(
					modifier = Modifier.appSurface(RoundedCornerShape(22.dp)),
					shape = RoundedCornerShape(22.dp),
					color = Color.Transparent,
				) {
					Column(Modifier.padding(20.dp)) { storageContent() }
				}
				Surface(
					modifier = Modifier.appSurface(RoundedCornerShape(22.dp)),
					shape = RoundedCornerShape(22.dp),
					color = Color.Transparent,
				) {
					Box(Modifier.padding(20.dp)) { SyncSettings() }
				}
				Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					Icon(
						MindIcons.Notifications,
						null,
						tint = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					Column {
						Text(
							"Los avisos se configuran desde cada nota o recordatorio.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
						)
						TextButton(
							onClick = {
								context.startActivity(
									if (Build.VERSION.SDK_INT >= 26)
										Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
											.putExtra(
												Settings.EXTRA_APP_PACKAGE,
												context.packageName,
											)
									else
										Intent(
											Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
											Uri.parse("package:${context.packageName}"),
										)
								)
							},
							contentPadding = PaddingValues(0.dp),
						) {
							Text("Ajustes de notificaciones")
						}
					}
				}
				updateContent()
				HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
				Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
					Text(
						stringResource(R.string.app_name),
						style = MaterialTheme.typography.titleMedium,
					)
					Text(
						stringResource(R.string.about_body),
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
			}
		}
	}
}

@Composable
private fun BiometricLockSettings(
	state: SettingsUiState,
	availabilityMessage: Int?,
	onChange: (Boolean) -> Unit,
	onDelayChange: (BiometricLockDelay) -> Unit,
) {
	val checked = state.biometricLockEnabled == true
	val enabled = state.biometricLockEnabled != null && !state.isAuthenticating &&
		(checked || availabilityMessage == null)
	val shape = RoundedCornerShape(22.dp)
	Surface(modifier = Modifier.appSurface(shape), shape = shape, color = Color.Transparent) {
		Column {
			Row(
				modifier = Modifier.fillMaxWidth()
					.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
					.padding(20.dp),
				horizontalArrangement = Arrangement.spacedBy(16.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
					Text(stringResource(R.string.biometric_lock), style = MaterialTheme.typography.bodyLarge)
					Text(
						stringResource(
							if (checked) R.string.biometric_lock_body
							else availabilityMessage ?: R.string.biometric_lock_body,
						),
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
				Switch(checked = checked, onCheckedChange = null, enabled = enabled)
			}
			if (checked) {
				HorizontalDivider(Modifier.padding(horizontal = 20.dp))
				Text(
					stringResource(R.string.biometric_lock_delay),
					modifier = Modifier.padding(start = 20.dp, top = 14.dp, end = 20.dp),
					style = MaterialTheme.typography.bodyMedium,
				)
				Column(Modifier.selectableGroup().padding(bottom = 8.dp)) {
					BiometricLockDelay.entries.forEach { delay ->
						val selected = state.biometricLockDelay == delay
						Row(
							modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
								.selectable(
									selected = selected,
									enabled = enabled,
									role = Role.RadioButton,
									onClick = { onDelayChange(delay) },
								)
								.padding(horizontal = 20.dp),
							horizontalArrangement = Arrangement.SpaceBetween,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(stringResource(R.string.biometric_lock_minutes, delay.minutes))
							RadioButton(selected = selected, onClick = null, enabled = enabled)
						}
					}
				}
			}
			state.authenticationError?.let { error ->
				Text(
					error,
					modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
					color = MaterialTheme.colorScheme.error,
					style = MaterialTheme.typography.bodySmall,
				)
			}
		}
	}
}
