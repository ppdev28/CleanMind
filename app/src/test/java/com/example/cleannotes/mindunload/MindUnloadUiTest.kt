package com.example.cleannotes.mindunload

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.example.cleannotes.presentation.notebook.NotebookScreen
import com.example.cleannotes.presentation.notebook.NotesUiState
import com.example.cleannotes.presentation.ui.mindunload.MindUnloadCapture
import com.example.cleannotes.presentation.ui.mindunload.MindUnloadReview
import com.example.cleannotes.presentation.ui.theme.CleanMindTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-w320dp-h740dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class MindUnloadUiTest {
	@get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

	@Test
	fun opensFromHomeAndCapturesMultilineText() {
		var captured = ""
		compose.setContent {
			var open by remember { mutableStateOf(false) }
			var text by remember { mutableStateOf("") }
			CleanMindTheme(darkTheme = false) {
				if (open) MindUnloadCapture(text, true) { text = it; captured = it }
				else NotebookScreen(
					NotesUiState(isLoading = false),
					{}, {}, {}, {}, {}, {}, {},
					onMindUnload = { open = true },
				)
			}
		}

		compose.onNodeWithContentDescription("Mind Unload").assertIsDisplayed().performClick()
		compose.onNodeWithText("¿Qué tienes en mente?").assertIsDisplayed()
		val text = "Una idea\ny otra distinta"
		compose.onNodeWithContentDescription("Texto de Mind Unload").performTextInput(text)
		compose.runOnIdle { assertEquals(text, captured) }
	}

	@Test
	@Config(qualifiers = "es-w740dp-h365dp-land-mdpi")
	fun reviewSupportsGroupedSelectionAtCompactLandscapeHeight() {
		var result by mutableStateOf(UnloadReview("review", items = listOf(
			UnloadItem("a", UnloadType.IDEA, "Dibujar", sourceExcerpt = "Dibujar"),
			UnloadItem("b", UnloadType.IDEA, "Escribir", sourceExcerpt = "Escribir"),
		)))
		compose.setContent {
			CleanMindTheme(darkTheme = true) {
				MindUnloadReview(
					review = result, enabled = true, onOriginal = {}, onReorganize = {}, onDiscard = {},
					onSelectAll = { selected -> result = result.copy(items = result.items.map { it.copy(selected = selected) }) },
					onUpdate = { updated -> result = result.copy(items = result.items.map { if (it.id == updated.id) updated else it }) },
					onRemove = {},
					onHideFirstStep = {},
				)
			}
		}

		compose.onNodeWithText("Organiza tus pensamientos").assertIsDisplayed()
		compose.onNode(hasScrollAction()).performScrollToNode(hasText("Deseleccionar todo"))
		compose.onNodeWithText("Deseleccionar todo").performClick()
		compose.runOnIdle { assertTrue(result.items.none { it.selected }) }
		compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Seleccionar Dibujar"))
		compose.onNodeWithContentDescription("Seleccionar Dibujar").performClick()
		compose.runOnIdle { assertEquals(listOf("a"), result.items.filter { it.selected }.map { it.id }) }
		compose.onNode(hasScrollAction()).performScrollToNode(hasText("Ideas"))
		compose.onNodeWithText("Ideas").performClick()
		compose.onNodeWithContentDescription("Seleccionar Dibujar").assertDoesNotExist()
	}

}
