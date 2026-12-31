package com.example.cleannotes.presentation.ui.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R
import com.example.cleannotes.model.BiometricLockDelay
import com.example.cleannotes.model.ThemeMode
import com.example.cleannotes.presentation.ui.ai.AIIcons
import com.example.cleannotes.presentation.ui.design.AppBottomSheet
import com.example.cleannotes.presentation.ui.design.MindIcons
import com.example.cleannotes.presentation.ui.design.RoundedIcons
import com.example.cleannotes.presentation.ui.theme.labelTones
import com.example.cleannotes.sync.SyncEngine
import com.example.cleannotes.sync.SyncSettings

@OptIn(ExperimentalMaterial3Api::class)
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
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	val syncStatus by SyncEngine.status.collectAsState()
	var themeMenuOpen by remember { mutableStateOf(false) }
	var delayMenuOpen by remember { mutableStateOf(false) }
	var showStorageSheet by rememberSaveable { mutableStateOf(false) }
	var showSyncSheet by rememberSaveable { mutableStateOf(false) }

	val themeLabel = when (state.themeMode) {
		ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
		ThemeMode.LIGHT -> stringResource(R.string.theme_light)
		ThemeMode.DARK -> stringResource(R.string.theme_dark)
	}

	val biometricChecked = state.biometricLockEnabled == true
	val biometricEnabled = state.biometricLockEnabled != null && !state.isAuthenticating &&
		(biometricChecked || biometricAvailabilityMessage == null)

	Scaffold(
		containerColor = colors.background,
		topBar = {
			CenterAlignedTopAppBar(
				modifier = Modifier.fillMaxWidth().background(colors.background).statusBarsPadding(),
				windowInsets = WindowInsets(0.dp),
				colors = TopAppBarDefaults.topAppBarColors(
					containerColor = colors.background,
					scrolledContainerColor = colors.background,
					titleContentColor = colors.onSurface,
					navigationIconContentColor = colors.onSurface,
				),
				navigationIcon = {
					IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
						Icon(MindIcons.ArrowBack, stringResource(R.string.back))
					}
				},
				title = {
					Text(
						stringResource(R.string.settings),
						style = MaterialTheme.typography.titleLarge,
						fontWeight = FontWeight.Medium,
					)
				},
			)
		},
	) { padding ->
		Column(
			Modifier
				.fillMaxSize()
				.padding(padding)
				.verticalScroll(rememberScrollState())
				.navigationBarsPadding()
				.padding(bottom = 24.dp),
		) {
			if (state.hasError) {
				Row(
					Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp),
				) {
					Text(
						stringResource(R.string.preferences_error),
						Modifier.weight(1f),
						color = colors.error,
						style = MaterialTheme.typography.bodyMedium,
					)
					TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
				}
			}

			SettingsSectionLabel("Preferencias")

			Box {
				SettingsItemRow(
					title = "Tema",
					icon = RoundedIcons.Moon,
					onClick = { themeMenuOpen = true },
					trailing = {
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(4.dp),
						) {
							Text(
								themeLabel,
								style = MaterialTheme.typography.bodyMedium,
								color = tones.muted,
								softWrap = false,
							)
							Icon(
								RoundedIcons.UnfoldMore,
								null,
								Modifier.size(18.dp),
								tint = tones.muted,
							)
						}
					},
				)
				DropdownMenu(
					expanded = themeMenuOpen,
					onDismissRequest = { themeMenuOpen = false },
				) {
					listOf(
						ThemeMode.SYSTEM to R.string.theme_system,
						ThemeMode.LIGHT to R.string.theme_light,
						ThemeMode.DARK to R.string.theme_dark,
					).forEach { (mode, labelRes) ->
						DropdownMenuItem(
							text = { Text(stringResource(labelRes)) },
							onClick = {
								themeMenuOpen = false
								onThemeChange(mode)
							},
							trailingIcon = if (state.themeMode == mode) {
								{ Icon(MindIcons.Check, null, Modifier.size(18.dp), tint = colors.tertiary) }
							} else null,
						)
					}
				}
			}

			SettingsItemRow(
				title = "Inteligencia artificial",
				icon = AIIcons.Spark,
				subtitle = "Servidor, Gemini, privacidad y límites",
				onClick = onOpenAI,
			)

			SettingsItemRow(
				title = "Notificaciones",
				icon = RoundedIcons.Bell,
				subtitle = "Avisos y permisos del sistema",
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
			)

			SettingsDivider()
			SettingsSectionLabel("Seguridad y privacidad")

			Row(
				modifier = Modifier
					.fillMaxWidth()
					.heightIn(min = 60.dp)
					.toggleable(
						value = biometricChecked,
						enabled = biometricEnabled,
						role = Role.Switch,
						onValueChange = onBiometricLockChange,
					)
					.padding(horizontal = 20.dp, vertical = 14.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(16.dp),
			) {
				Icon(
					RoundedIcons.Lock,
					null,
					Modifier.size(22.dp),
					tint = colors.onSurfaceVariant,
				)
				Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
					Text(
						stringResource(R.string.biometric_lock),
						style = MaterialTheme.typography.bodyLarge,
						color = colors.onSurface,
					)
					Text(
						stringResource(
							if (biometricChecked) R.string.biometric_lock_body
							else biometricAvailabilityMessage ?: R.string.biometric_lock_body,
						),
						style = MaterialTheme.typography.bodySmall,
						color = tones.muted,
					)
				}
				Switch(
					checked = biometricChecked,
					onCheckedChange = null,
					enabled = biometricEnabled,
				)
			}

			if (biometricChecked) {
				Box {
					SettingsItemRow(
						title = stringResource(R.string.biometric_lock_delay),
						icon = MindIcons.Clock,
						enabled = biometricEnabled,
						onClick = { delayMenuOpen = true },
						trailing = {
							Row(
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(4.dp),
							) {
								Text(
									stringResource(R.string.biometric_lock_minutes, state.biometricLockDelay.minutes),
									style = MaterialTheme.typography.bodyMedium,
									color = tones.muted,
									softWrap = false,
								)
								Icon(
									RoundedIcons.UnfoldMore,
									null,
									Modifier.size(18.dp),
									tint = tones.muted,
								)
							}
						},
					)
					DropdownMenu(
						expanded = delayMenuOpen,
						onDismissRequest = { delayMenuOpen = false },
					) {
						BiometricLockDelay.entries.forEach { delay ->
							DropdownMenuItem(
								text = { Text(stringResource(R.string.biometric_lock_minutes, delay.minutes)) },
								onClick = {
									delayMenuOpen = false
									onBiometricLockDelayChange(delay)
								},
								trailingIcon = if (state.biometricLockDelay == delay) {
									{ Icon(MindIcons.Check, null, Modifier.size(18.dp), tint = colors.tertiary) }
								} else null,
							)
						}
					}
				}
			}

			state.authenticationError?.let { error ->
				Text(
					error,
					modifier = Modifier.padding(start = 58.dp, end = 20.dp, bottom = 12.dp),
					color = colors.error,
					style = MaterialTheme.typography.bodySmall,
				)
			}

			SettingsDivider()
			SettingsSectionLabel("Datos y sincronización")

			SettingsItemRow(
				title = "Sincronización web",
				icon = RoundedIcons.CloudDone,
				subtitle = syncStatus.ifBlank { "Conecta tus notas con Clean Mind Web" },
				onClick = { showSyncSheet = true },
			)

			SettingsItemRow(
				title = "Carpeta de las notas",
				icon = RoundedIcons.Folder,
				subtitle = "Copia automática en formato TXT",
				onClick = { showStorageSheet = true },
			)

			SettingsDivider()
			SettingsSectionLabel("Aplicación")

			updateContent()

			Column(
				Modifier
					.fillMaxWidth()
					.padding(horizontal = 20.dp, vertical = 16.dp),
				verticalArrangement = Arrangement.spacedBy(4.dp),
			) {
				Text(
					stringResource(R.string.app_name),
					style = MaterialTheme.typography.titleSmall,
					color = colors.onSurfaceVariant,
				)
				Text(
					stringResource(R.string.about_body),
					style = MaterialTheme.typography.bodySmall,
					color = tones.muted,
				)
			}
		}
	}

	if (showStorageSheet) {
		AppBottomSheet(onDismissRequest = { showStorageSheet = false }) {
			Column(
				Modifier
					.fillMaxWidth()
					.verticalScroll(rememberScrollState())
					.padding(horizontal = 24.dp, vertical = 8.dp)
					.padding(bottom = 24.dp),
			) {
				storageContent()
			}
		}
	}

	if (showSyncSheet) {
		AppBottomSheet(onDismissRequest = { showSyncSheet = false }) {
			Column(
				Modifier
					.fillMaxWidth()
					.verticalScroll(rememberScrollState())
					.padding(horizontal = 24.dp, vertical = 8.dp)
					.padding(bottom = 24.dp),
			) {
				SyncSettings()
			}
		}
	}
}

@Composable
private fun SettingsSectionLabel(text: String) {
	Text(
		text = text,
		modifier = Modifier
			.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp)
			.semantics { heading() },
		style = MaterialTheme.typography.labelLarge,
		color = labelTones().muted,
	)
}

@Composable
private fun SettingsDivider() {
	HorizontalDivider(
		modifier = Modifier.padding(top = 8.dp),
		color = MaterialTheme.colorScheme.surfaceVariant,
	)
}

/** Flat classic settings row with leading icon, title, optional subtitle, and trailing indicator. */
@Composable
fun SettingsItemRow(
	title: String,
	icon: ImageVector,
	subtitle: String? = null,
	enabled: Boolean = true,
	onClick: () -> Unit,
	trailing: @Composable (() -> Unit)? = null,
) {
	val colors = MaterialTheme.colorScheme
	val tones = labelTones()
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.heightIn(min = 56.dp)
			.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
			.padding(horizontal = 20.dp, vertical = 14.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(16.dp),
	) {
		Icon(
			icon,
			null,
			Modifier.size(22.dp),
			tint = colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f),
		)
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(
				title,
				style = MaterialTheme.typography.bodyLarge,
				color = colors.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			subtitle?.let {
				Text(
					it,
					style = MaterialTheme.typography.bodySmall,
					color = tones.muted,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
		if (trailing != null) {
			trailing()
		} else {
			Icon(
				MindIcons.Arrow,
				null,
				Modifier.size(18.dp),
				tint = tones.muted,
			)
		}
	}
}
