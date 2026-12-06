package eu.depau.loak.domain.manager

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import eu.depau.loak.util.pickSaveFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/**
 * Desktop: there is no share sheet, so sharing an image saves it where the user picks (the
 * native save dialog, the XDG portal on Linux), and sharing a string copies it to the clipboard.
 */
actual class ShareManager {

	actual suspend fun shareImage(bitmap: ImageBitmap, fileName: String) {
		saveImage(bitmap, fileName)
	}

	actual suspend fun saveImage(bitmap: ImageBitmap, fileName: String): Boolean {
		val file = pickSaveFile(fileName) ?: return false
		val png = Image.makeFromBitmap(bitmap.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)
			?: error("couldn't encode the image")
		withContext(Dispatchers.IO) { file.writeBytes(png.bytes) }
		return true
	}

	actual suspend fun shareString(string: String) {
		Toolkit.getDefaultToolkit()
			.systemClipboard
			.setContents(StringSelection(string), null)
	}
}
