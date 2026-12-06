@file:OptIn(ExperimentalWasmJsInterop::class)

package eu.depau.loak.domain.manager

import androidx.compose.ui.graphics.ImageBitmap
import eu.depau.loak.ui.util.encodeToPng
import eu.depau.loak.util.browserCanShareFile
import eu.depau.loak.util.downloadFile
import eu.depau.loak.util.shareFileInBrowser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import kotlin.js.JsAny
import kotlin.js.Promise

/**
 * Web: the browser's share sheet (Web Share) where it has one and takes the file; otherwise
 * images download and strings go to the clipboard.
 */
actual class ShareManager {
	actual suspend fun shareImage(bitmap: ImageBitmap, fileName: String) {
		val png = bitmap.encodeToPng()
		if (browserCanShareFile(fileName, PNG)) shareFileInBrowser(fileName, png, PNG)
		else downloadFile(fileName, png, PNG)
	}

	actual suspend fun saveImage(bitmap: ImageBitmap, fileName: String): Boolean {
		downloadFile(fileName, bitmap.encodeToPng(), PNG)
		return true
	}

	actual suspend fun shareString(string: String) {
		try {
			shareTextJs(string).await<JsAny?>()
		} catch (e: CancellationException) {
			throw e
		} catch (_: Throwable) {
			// the user closed the sheet, or the clipboard was refused: nothing else to try
		}
	}

	actual fun canShareFile(fileName: String, mimeType: String) = browserCanShareFile(fileName, mimeType)

	actual suspend fun shareFile(fileName: String, bytes: ByteArray, mimeType: String) =
		shareFileInBrowser(fileName, bytes, mimeType)
}

private const val PNG = "image/png"

/** The share sheet where the browser has one, else the clipboard. */
@JsFun(
	"""(text) => navigator.share
	? navigator.share({ text })
	: navigator.clipboard.writeText(text)"""
)
private external fun shareTextJs(text: String): Promise<JsAny?>
