package com.example.cleannotes.presentation

import android.app.Application
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.example.cleannotes.presentation.ui.theme.AccentBlue
import com.example.cleannotes.presentation.ui.theme.AccentViolet
import com.example.cleannotes.presentation.ui.theme.Gray0
import com.example.cleannotes.presentation.ui.theme.appColors
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppColorsTest {
	@Test
	fun steelBlueKeepsTextAndActionsReadableInBothAppearances() {
		for (dark in listOf(false, true)) {
			val colors = appColors(dark)
			assertTrue(
				"dark=$dark: inactive navigation icons",
				ColorUtils.calculateContrast(colors.onSurfaceVariant.toArgb(), colors.surfaceContainerLow.toArgb()) >= 7.0,
			)
			assertTrue(
				"dark=$dark: active navigation indicator",
				ColorUtils.calculateContrast(colors.onSurface.toArgb(), colors.surfaceContainerLow.toArgb()) >= 3.0,
			)
			assertTrue(
				"dark=$dark: control outline",
				ColorUtils.calculateContrast(colors.outline.toArgb(), colors.surfaceContainerHighest.toArgb()) >= 3.0,
			)
			listOf(
				colors.onSurface to colors.surface, colors.onBackground to colors.background,
				colors.onSurfaceVariant to colors.surfaceContainerHighest,
				colors.primary to colors.surface, colors.onPrimary to colors.primary,
				colors.onPrimaryContainer to colors.primaryContainer,
				colors.primaryFixed to colors.onPrimaryFixed,
				colors.onErrorContainer to colors.errorContainer,
				colors.onSurfaceVariant to colors.surface, colors.surface to colors.onSurface,
				Gray0 to AccentBlue, Gray0 to AccentViolet,
				colors.primary to colors.surfaceContainer,
			).forEach { (text, background) ->
				assertTrue(
					"dark=$dark: text contrast",
					ColorUtils.calculateContrast(text.toArgb(), background.toArgb()) >= 4.5
				)
			}
		}
	}
}
