package eu.depau.loak.domain.manager

import androidx.compose.ui.graphics.ImageBitmap
import eu.depau.loak.ui.util.encodeToPng
import eu.depau.loak.util.pickSaveFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/**
 * Desktop: there is no share sheet, so sharing a file or an image saves it where the user picks
 * (the native save dialog, the XDG portal on Linux), and sharing a string copies it to the
 * clipboard.
 */
actual class ShareManager {
	actual fun canShareFile(fileName: String, mimeType: String) = false

	actual suspend fun shareImage(bitmap: ImageBitmap, fileName: String) {
		saveImage(bitmap, fileName)
	}

	actual suspend fun saveImage(bitmap: ImageBitmap, fileName: String): Boolean =
		shareFile(fileName, bitmap.encodeToPng(), "image/png")

	actual suspend fun shareFile(fileName: String, bytes: ByteArray, mimeType: String): Boolean {
		val file = pickSaveFile(fileName) ?: return false
		withContext(Dispatchers.IO) { file.writeBytes(bytes) }
		return true
	}

	actual suspend fun shareString(string: String) {
		Toolkit.getDefaultToolkit()
			.systemClipboard
			.setContents(StringSelection(string), null)
	}
}
