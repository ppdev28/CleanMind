package com.example.cleannotes.presentation.ui.ai

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.example.cleannotes.presentation.ui.design.RoundedIcons

/** Kept apart from MindIcons, which a script regenerates from Material Symbols. */
internal object AIIcons {
	val Spark: ImageVector get() = RoundedIcons.SparklesOutline
	val Send by lazy { icon("Send", "M11 20V7.8L5.4 13.4L4 12L12 4L20 12L18.6 13.4L13 7.8V20Z") }
	val Stop by lazy { icon("Stop", "M7 7H17V17H7Z") }

	private fun icon(name: String, path: String) =
		ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
			.addPath(addPathNodes(path), fill = SolidColor(Color.Black))
			.build()
}
