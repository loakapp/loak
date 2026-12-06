package eu.depau.loak.domain.manager

import androidx.compose.ui.graphics.ImageBitmap

expect class ShareManager {
	suspend fun shareImage(bitmap: ImageBitmap, fileName: String)
	/** False if the user backed out of choosing where (desktop's save dialog). */
	suspend fun saveImage(bitmap: ImageBitmap, fileName: String): Boolean
	suspend fun shareString(string: String)

	/**
	 * Whether [shareFile] opens a share sheet for such a file: not on desktop, nor in browsers
	 * that can't share files or files of that type (Chrome takes only some).
	 */
	fun canShareFile(fileName: String, mimeType: String): Boolean

	/**
	 * Hands [bytes] to the platform's share sheet as a file called [fileName]. False if the user
	 * backed out, where the platform tells (iOS, the web; Android's sheet doesn't say).
	 */
	suspend fun shareFile(fileName: String, bytes: ByteArray, mimeType: String): Boolean
}
