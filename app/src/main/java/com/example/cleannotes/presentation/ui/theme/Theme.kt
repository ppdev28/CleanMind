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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors =
	lightColorScheme(
		primary = InkText,
		onPrimary = PaperBase,
		primaryContainer = PaperChip,
		onPrimaryContainer = InkText,
		inversePrimary = CarbonText,
		secondary = InkSecondary,
		onSecondary = PaperBase,
		secondaryContainer = PaperChip,
		onSecondaryContainer = InkText,
		// The accent: what is active and the button to create.
		tertiary = InkText,
		onTertiary = PaperBase,
		tertiaryContainer = PaperChip,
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
		inverseSurface = CarbonCard,
		inverseOnSurface = CarbonText,
		outline = PaperOutline,
		outlineVariant = PaperHairline,
		error = ErrorRed,
		onError = Gray0,
		errorContainer = ErrorContainerLight,
		onErrorContainer = ErrorInk,
		scrim = Color.Black,
		primaryFixed = CarbonText,
		primaryFixedDim = CarbonTextSecondary,
		onPrimaryFixed = CarbonBase,
		onPrimaryFixedVariant = CarbonCard,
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
		primary = CarbonText,
		onPrimary = CarbonBase,
		primaryContainer = CarbonChip,
		onPrimaryContainer = CarbonText,
		inversePrimary = InkText,
		secondary = CarbonTextSecondary,
		onSecondary = CarbonBase,
		secondaryContainer = CarbonChip,
		onSecondaryContainer = CarbonText,
		tertiary = CarbonAccent,
		onTertiary = CarbonOnAccent,
		tertiaryContainer = CarbonActive,
		onTertiaryContainer = CarbonText,
		background = CarbonBase,
		onBackground = CarbonText,
		surface = CarbonBase,
		onSurface = CarbonText,
		surfaceVariant = CarbonHairline,
		onSurfaceVariant = CarbonTextSecondary,
		surfaceDim = CarbonBase,
		surfaceBright = CarbonHigh,
		surfaceContainerLowest = CarbonCard,
		surfaceContainerLow = CarbonRaised,
		surfaceContainer = CarbonChip,
		surfaceContainerHigh = CarbonHigh,
		surfaceContainerHighest = CarbonHigh,
		surfaceTint = Color.Transparent,
		inverseSurface = PaperCard,
		inverseOnSurface = InkText,
		outline = CarbonOutline,
		outlineVariant = CarbonHairline,
		error = ErrorRedLight,
		onError = ErrorInk,
		errorContainer = ErrorContainerDark,
		onErrorContainer = ErrorContainerLight,
		scrim = Color.Black,
		primaryFixed = CarbonText,
		primaryFixedDim = CarbonTextSecondary,
		onPrimaryFixed = CarbonBase,
		onPrimaryFixedVariant = CarbonCard,
		secondaryFixed = PaperChip,
		secondaryFixedDim = PaperHairline,
		onSecondaryFixed = InkText,
		onSecondaryFixedVariant = InkSecondary,
		tertiaryFixed = PaperChip,
		tertiaryFixedDim = PaperHairline,
		onTertiaryFixed = InkText,
		onTertiaryFixedVariant = InkSecondary,
	)

/** Tones Material has no name for: quiet dates and counts, and the two label colours. */
class LabelTones(val muted: Color, val lilac: Color, val onLilac: Color, val green: Color, val onGreen: Color)

private val LightTones = LabelTones(InkMuted, LilacPale, LilacDeep, GreenPale, GreenDeep)
private val DarkTones = LabelTones(CarbonMuted, LilacDeep, LilacPale, GreenDeep, GreenPale)

@Composable
fun labelTones(): LabelTones =
	if (MaterialTheme.colorScheme.background.luminance() < 0.5f) DarkTones else LightTones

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
