package com.example.cleannotes.presentation.ui.ai

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Kept apart from MindIcons, which a script regenerates from Material Symbols. */
internal object AIIcons {
	val Spark by lazy {
		icon(
			"Spark",
			"M10 3C10.6 8 13 10.4 18 11C13 11.6 10.6 14 10 19C9.4 14 7 11.6 2 11" +
				"C7 10.4 9.4 8 10 3ZM18.5 14C18.8 16.6 19.9 17.7 22.5 18C19.9 18.3 18.8 19.4 " +
				"18.5 22C18.2 19.4 17.1 18.3 14.5 18C17.1 17.7 18.2 16.6 18.5 14Z",
		)
	}
	val Send by lazy { icon("Send", "M11 20V7.8L5.4 13.4L4 12L12 4L20 12L18.6 13.4L13 7.8V20Z") }
	val Stop by lazy { icon("Stop", "M7 7H17V17H7Z") }

	private fun icon(name: String, path: String) =
		ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
			.addPath(addPathNodes(path), fill = SolidColor(Color.Black))
			.build()
}
