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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors =
	lightColorScheme(
		primary = AccentBlue,
		onPrimary = Gray0,
		primaryContainer = BlueContainer,
		onPrimaryContainer = BlueInk,
		inversePrimary = AccentBlueLight,
		secondary = Gray600,
		onSecondary = Gray0,
		secondaryContainer = Gray150,
		onSecondaryContainer = Gray900,
		tertiary = AccentBlue,
		onTertiary = Gray0,
		tertiaryContainer = BlueContainer,
		onTertiaryContainer = BlueInk,
		background = Gray200,
		onBackground = Gray900,
		surface = Gray50,
		onSurface = Gray900,
		surfaceVariant = Gray200,
		onSurfaceVariant = Gray600,
		surfaceDim = Gray200,
		surfaceBright = Gray0,
		surfaceContainerLowest = Gray0,
		surfaceContainerLow = Gray100,
		surfaceContainer = Gray150,
		surfaceContainerHigh = Gray200,
		surfaceContainerHighest = Gray300,
		surfaceTint = Color.Transparent,
		inverseSurface = Gray800,
		inverseOnSurface = Gray100,
		outline = Gray500,
		outlineVariant = Gray400,
		error = ErrorRed,
		onError = Gray0,
		errorContainer = ErrorContainerLight,
		onErrorContainer = ErrorInk,
		scrim = Color.Black,
		primaryFixed = BlueContainer,
		primaryFixedDim = AccentBlueLight,
		onPrimaryFixed = BlueInk,
		onPrimaryFixedVariant = BlueInk,
		secondaryFixed = Gray200,
		secondaryFixedDim = Gray300,
		onSecondaryFixed = Gray900,
		onSecondaryFixedVariant = Gray600,
		tertiaryFixed = BlueContainer,
		tertiaryFixedDim = AccentBlueLight,
		onTertiaryFixed = BlueInk,
		onTertiaryFixedVariant = BlueInk,
	)

private val DarkColors =
	darkColorScheme(
		primary = AccentBlueLight,
		onPrimary = Gray950,
		primaryContainer = BlueInk,
		onPrimaryContainer = BlueInkDark,
		inversePrimary = AccentBlue,
		secondary = Gray300,
		onSecondary = Gray950,
		secondaryContainer = Gray800,
		onSecondaryContainer = Gray200,
		tertiary = AccentBlueLight,
		onTertiary = Gray950,
		tertiaryContainer = BlueContainerDark,
		onTertiaryContainer = BlueInkDark,
		background = Gray950,
		onBackground = Gray100,
		surface = Gray975,
		onSurface = Gray100,
		surfaceVariant = Gray800,
		onSurfaceVariant = Gray300,
		surfaceDim = Gray975,
		surfaceBright = Gray750,
		surfaceContainerLowest = Gray900,
		surfaceContainerLow = Gray850,
		surfaceContainer = Gray800,
		surfaceContainerHigh = Gray780,
		surfaceContainerHighest = Gray750,
		surfaceTint = Color.Transparent,
		inverseSurface = Gray200,
		inverseOnSurface = Gray900,
		outline = Gray550,
		outlineVariant = Gray600,
		error = ErrorRedLight,
		onError = ErrorInk,
		errorContainer = ErrorContainerDark,
		onErrorContainer = ErrorContainerLight,
		scrim = Color.Black,
		primaryFixed = BlueContainer,
		primaryFixedDim = AccentBlueLight,
		onPrimaryFixed = BlueInk,
		onPrimaryFixedVariant = BlueInk,
		secondaryFixed = Gray200,
		secondaryFixedDim = Gray300,
		onSecondaryFixed = Gray900,
		onSecondaryFixedVariant = Gray600,
		tertiaryFixed = BlueContainer,
		tertiaryFixedDim = AccentBlueLight,
		onTertiaryFixed = BlueInk,
		onTertiaryFixedVariant = BlueInk,
	)

internal fun appColors(dark: Boolean): ColorScheme = if (dark) DarkColors else LightColors
internal val LocalNoteCardContainer = staticCompositionLocalOf { AccentBlueLightDimmed }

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
				LocalNoteCardContainer provides
					if (darkTheme) MaterialTheme.colorScheme.surfaceContainerLow else AccentBlueLightDimmed,
			) {
				Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
			}
		},
	)
}
