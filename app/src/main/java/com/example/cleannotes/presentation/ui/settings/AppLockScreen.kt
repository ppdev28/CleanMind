package com.example.cleannotes.presentation.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.cleannotes.R

@Composable
internal fun AppLockScreen(settings: SettingsUiState, onUnlock: () -> Unit, onRetry: () -> Unit) {
	val preferencesUnavailable = settings.biometricLockEnabled == null
	Column(
		modifier = Modifier.fillMaxSize()
			.safeDrawingPadding()
			.verticalScroll(rememberScrollState())
			.padding(24.dp),
		verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Icon(
			painterResource(R.drawable.ic_launcher_foreground),
			contentDescription = null,
			modifier = Modifier.size(64.dp),
			tint = MaterialTheme.colorScheme.primary,
		)
		Text(
			stringResource(R.string.biometric_unlock_title),
			style = MaterialTheme.typography.headlineSmall,
			textAlign = TextAlign.Center,
		)
		Text(
			stringResource(
				if (preferencesUnavailable) R.string.preferences_read_error
				else R.string.biometric_unlock_body,
			),
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			textAlign = TextAlign.Center,
		)
		settings.authenticationError?.takeUnless { preferencesUnavailable }?.let { error ->
			Text(error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
		}
		Button(
			onClick = if (preferencesUnavailable) onRetry else onUnlock,
			enabled = preferencesUnavailable || !settings.isAuthenticating,
		) {
			Text(stringResource(if (preferencesUnavailable) R.string.retry else R.string.biometric_unlock))
		}
	}
}
