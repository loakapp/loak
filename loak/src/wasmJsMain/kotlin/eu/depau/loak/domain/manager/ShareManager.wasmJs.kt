package eu.depau.loak.domain.manager

import androidx.compose.ui.graphics.ImageBitmap
import eu.depau.loak.util.browserCanShareFile
import eu.depau.loak.util.shareFileInBrowser

/**
 * Web: files go through the browser's share sheet (Web Share) where it takes them. Images and
 * strings are no-ops for now.
 */
actual class ShareManager {
	actual suspend fun shareImage(bitmap: ImageBitmap, fileName: String) {}
	actual suspend fun saveImage(bitmap: ImageBitmap, fileName: String): Boolean = false
	actual suspend fun shareString(string: String) {}

	actual fun canShareFile(fileName: String, mimeType: String) = browserCanShareFile(fileName, mimeType)

	actual suspend fun shareFile(fileName: String, bytes: ByteArray, mimeType: String) =
		shareFileInBrowser(fileName, bytes, mimeType)
}
