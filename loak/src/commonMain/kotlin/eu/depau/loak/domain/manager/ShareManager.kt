package eu.depau.loak.domain.manager

import androidx.compose.ui.graphics.ImageBitmap

expect class ShareManager {
	suspend fun shareImage(bitmap: ImageBitmap, fileName: String)
	/** False if the user backed out of choosing where (desktop's save dialog). */
	suspend fun saveImage(bitmap: ImageBitmap, fileName: String): Boolean
	suspend fun shareString(string: String)
}
