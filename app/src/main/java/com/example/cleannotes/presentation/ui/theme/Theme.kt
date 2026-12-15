package com.example.cleannotes.presentation.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors =
	lightColorScheme(
		primary = InkText,
		onPrimary = PaperBase,
		primaryContainer = PaperChip,
		onPrimaryContainer = InkText,
		inversePrimary = ObsidianText,
		secondary = InkSecondary,
		onSecondary = PaperBase,
		secondaryContainer = PaperChip,
		onSecondaryContainer = InkText,
		tertiary = InkSecondary,
		onTertiary = PaperBase,
		tertiaryContainer = PaperHigh,
		onTertiaryContainer = InkText,
		background = PaperBase,
		onBackground = InkText,
		surface = PaperBase,
		onSurface = InkText,
		surfaceVariant = PaperHairline,
		onSurfaceVariant = InkSecondary,
		surfaceDim = PaperHigh,
		surfaceBright = PaperCard,
		surfaceContainerLowest = PaperCard,
		surfaceContainerLow = PaperRaised,
		surfaceContainer = PaperChip,
		surfaceContainerHigh = PaperHigh,
		surfaceContainerHighest = PaperHairline,
		surfaceTint = Color.Transparent,
		inverseSurface = ObsidianCard,
		inverseOnSurface = ObsidianText,
		outline = PaperOutline,
		outlineVariant = PaperHairline,
		error = ErrorRed,
		onError = Gray0,
		errorContainer = ErrorContainerLight,
		onErrorContainer = ErrorInk,
		scrim = Color.Black,
		primaryFixed = ObsidianText,
		primaryFixedDim = ObsidianTextSecondary,
		onPrimaryFixed = ObsidianBase,
		onPrimaryFixedVariant = ObsidianCard,
		secondaryFixed = PaperChip,
		secondaryFixedDim = PaperHairline,
		onSecondaryFixed = InkText,
		onSecondaryFixedVariant = InkSecondary,
		tertiaryFixed = PaperChip,
		tertiaryFixedDim = PaperHairline,
		onTertiaryFixed = InkText,
		onTertiaryFixedVariant = InkSecondary,
	)

private val DarkColors =
	darkColorScheme(
		primary = ObsidianText,
		onPrimary = ObsidianBase,
		primaryContainer = ObsidianChip,
		onPrimaryContainer = ObsidianText,
		inversePrimary = InkText,
		secondary = ObsidianTextSecondary,
		onSecondary = ObsidianBase,
		secondaryContainer = ObsidianChip,
		onSecondaryContainer = ObsidianText,
		tertiary = ObsidianTextSecondary,
		onTertiary = ObsidianBase,
		tertiaryContainer = ObsidianHigh,
		onTertiaryContainer = ObsidianText,
		background = ObsidianBase,
		onBackground = ObsidianText,
		surface = ObsidianBase,
		onSurface = ObsidianText,
		surfaceVariant = ObsidianHairline,
		onSurfaceVariant = ObsidianTextSecondary,
		surfaceDim = ObsidianBase,
		surfaceBright = ObsidianHairline,
		surfaceContainerLowest = ObsidianCard,
		surfaceContainerLow = ObsidianRaised,
		surfaceContainer = ObsidianChip,
		surfaceContainerHigh = ObsidianHigh,
		surfaceContainerHighest = ObsidianHairline,
		surfaceTint = Color.Transparent,
		inverseSurface = PaperCard,
		inverseOnSurface = InkText,
		outline = ObsidianOutline,
		outlineVariant = ObsidianHairline,
		error = ErrorRedLight,
		onError = ErrorInk,
		errorContainer = ErrorContainerDark,
		onErrorContainer = ErrorContainerLight,
		scrim = Color.Black,
		primaryFixed = ObsidianText,
		primaryFixedDim = ObsidianTextSecondary,
		onPrimaryFixed = ObsidianBase,
		onPrimaryFixedVariant = ObsidianCard,
		secondaryFixed = PaperChip,
		secondaryFixedDim = PaperHairline,
		onSecondaryFixed = InkText,
		onSecondaryFixedVariant = InkSecondary,
		tertiaryFixed = PaperChip,
		tertiaryFixedDim = PaperHairline,
		onTertiaryFixed = InkText,
		onTertiaryFixedVariant = InkSecondary,
	)

internal fun appColors(dark: Boolean): ColorScheme = if (dark) DarkColors else LightColors

@Composable
fun CleanMindTheme(
	darkTheme: Boolean = isSystemInDarkTheme(),
	content: @Composable () -> Unit,
) {
	val view = LocalView.current
	if (!view.isInEditMode) {
		SideEffect {
			val window = (view.context as Activity).window
			if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
			WindowCompat.getInsetsController(window, view).apply {
				isAppearanceLightStatusBars = !darkTheme
				isAppearanceLightNavigationBars = !darkTheme
			}
		}
	}
	MaterialTheme(
		colorScheme = appColors(darkTheme),
		typography = Typography,
		content = {
			CompositionLocalProvider(
				LocalContentColor provides MaterialTheme.colorScheme.onBackground,
			) {
				Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
			}
		},
	)
}
