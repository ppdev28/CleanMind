package com.example.cleannotes.presentation.spaces

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.cleannotes.presentation.navigation.Destination
import com.example.cleannotes.presentation.ui.design.DesignSnackbarHost
import com.example.cleannotes.workspace.DocumentAnnotation
import com.example.cleannotes.workspace.DocumentItem
import com.example.cleannotes.workspace.Project
import com.example.cleannotes.workspace.ProjectLimits
import com.example.cleannotes.workspace.Sheet

/** The lists' actions on the real store and library. */
internal fun spaceActions(
	model: WorkspaceViewModel, open: (Destination) -> Unit, onNotebook: (String, String?) -> Unit,
): SpaceActions = object : SpaceActions {
	override fun openProject(id: String, cardId: String?) = open(Destination.Project(id, cardId))
	override fun openSheet(id: String) = open(Destination.Sheet(id))
	override fun openDocument(id: String) = open(Destination.Document(id))
	override fun openNotebook(id: String, topicId: String?) = onNotebook(id, topicId)

	override fun createProject(name: String, description: String) {
		if (model.state.value.workspace.liveProjects.size >= ProjectLimits.PROJECTS)
			model.say("Puedes tener hasta ${ProjectLimits.PROJECTS} proyectos.")
		else openProject(model.store.addProject(Project(name, description)))
	}

	override fun updateProject(id: String, transform: (Project) -> Project) = model.store.updateProject(id, transform)
	override fun deleteProject(id: String) = model.store.deleteProject(id)

	override fun createSheet(sheet: Sheet) {
		if (sheetsFull()) return
		openSheet(model.store.addSheet(sheet))
	}

	private fun sheetsFull() = (model.state.value.workspace.liveSheets.size >= 100).also { if (it) model.say("Puedes tener hasta 100 hojas.") }

	override fun updateSheet(id: String, transform: (Sheet) -> Sheet) = model.store.updateSheet(id, transform)
	override fun deleteSheet(id: String) = model.store.deleteSheet(id)
	override fun importSheet(uri: Uri) {
		if (!sheetsFull()) model.import(uri, ::openSheet)
	}

	override fun favorite(document: DocumentItem) = model.attempt { model.library.setFavorite(document.id, !document.favorite) }
	override fun editDocument(document: DocumentItem, name: String, tags: List<String>) =
		model.attempt { model.library.edit(document.id, name, tags) }

	override fun deleteDocument(document: DocumentItem) = model.attempt { model.library.delete(document.id) }
	override fun shareDocument(document: DocumentItem) = model.attempt { model.launch(model.library.shareIntent(document)) }
	override fun saveDocument(document: DocumentItem, target: Uri) = model.attempt {
		model.library.copyTo(document, target)
		model.say("Guardado en el móvil.")
	}
}

internal class LibraryReader(private val model: WorkspaceViewModel) : DocumentReader {
	override suspend fun file(document: DocumentItem) = model.library.file(document)
	override suspend fun annotations(id: String) = model.library.annotations(id)
	override suspend fun saveAnnotation(id: String, annotation: DocumentAnnotation) = model.library.saveAnnotation(id, annotation)
	override suspend fun deleteAnnotation(id: String, annotation: String) = model.library.deleteAnnotation(id, annotation)
	override fun openExternally(document: DocumentItem) = model.attempt { model.launch(model.library.openIntent(document)) }
	override fun onPage(document: DocumentItem, page: Int) = model.reading(document, page)
	override fun onPageCount(document: DocumentItem, count: Int) = model.attempt {
		// Only spares the web from counting them; nothing is lost without connection.
		runCatching { model.library.setPageCount(document.id, count) }
	}
}

/** Lets a screen of its own show what the model has to say. */
@Composable
internal fun WithMessages(model: WorkspaceViewModel, content: @Composable () -> Unit) {
	val snackbar = remember { SnackbarHostState() }
	LaunchedEffect(model) { model.messages.collect { snackbar.showSnackbar(it, withDismissAction = true) } }
	Box(Modifier.fillMaxSize()) {
		content()
		Box(Modifier.align(Alignment.BottomCenter).safeDrawingPadding()) { DesignSnackbarHost(snackbar) }
	}
}

internal fun Context.open(intent: Intent): Boolean = try {
	startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
	true
} catch (_: ActivityNotFoundException) {
	false
}
