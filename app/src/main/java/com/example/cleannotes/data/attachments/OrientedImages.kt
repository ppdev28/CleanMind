package com.example.cleannotes.data.attachments

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File

/** What the camera noted about how the photo was held, as the turn that puts it upright. */
internal fun orientationMatrix(orientation: Int) = Matrix().apply {
	when (orientation) {
		2 -> setScale(-1f, 1f)
		3 -> setRotate(180f)
		4 -> setScale(1f, -1f)
		5 -> {
			setRotate(90f)
			postScale(-1f, 1f)
		}
		6 -> setRotate(90f)
		7 -> {
			setRotate(270f)
			postScale(-1f, 1f)
		}
		8 -> setRotate(270f)
	}
}

/** The image upright, reduced while it is still larger than [maxSide]; null when Android cannot read it. */
internal fun decodeUpright(file: File, maxSide: Int): Bitmap? {
	val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
	BitmapFactory.decodeFile(file.path, bounds)
	if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
	var sample = 1
	while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
	val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
	val matrix = orientationMatrix(
		runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
	)
	return if (matrix.isIdentity) bitmap
	else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}
