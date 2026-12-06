package eu.depau.loak.domain.manager

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import eu.depau.loak.ui.util.encodeToPng
import java.io.File

actual class ShareManager(
	private val context: Context
) {
	private val dispatcher = Dispatchers.IO

	actual fun canShareFile(fileName: String, mimeType: String) = true

	actual suspend fun shareImage(bitmap: ImageBitmap, fileName: String) {
		shareFile(fileName, withContext(dispatcher) { bitmap.encodeToPng() }, "image/png")
	}

	/**
	 * Through the app's FileProvider, from the cache: the chooser gives no word on whether the
	 * user went through with it, so this is true once it's shown.
	 */
	actual suspend fun shareFile(fileName: String, bytes: ByteArray, mimeType: String): Boolean {
		val file = withContext(dispatcher) {
			// one shared file at a time: the previous one (maybe a backup) goes as the next is shared
			val folder = File(context.cacheDir, "shared")
			folder.deleteRecursively()
			folder.mkdirs()
			File(folder, fileName).apply { writeBytes(bytes) }
		}
		val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
		val intent = Intent(Intent.ACTION_SEND).apply {
			type = mimeType
			putExtra(Intent.EXTRA_STREAM, contentUri)
			addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
		}
		val chooser = Intent.createChooser(intent, null)
		chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		context.startActivity(chooser)
		return true
	}

	actual suspend fun saveImage(bitmap: ImageBitmap, fileName: String): Boolean {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			val androidBitmap = bitmap.asAndroidBitmap()
			val resolver = context.contentResolver
			val contentValues = ContentValues().apply {
				put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
				put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
				put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
			}
			val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)!!
			withContext(dispatcher) {
				resolver.openOutputStream(uri)!!.use { androidBitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
			}
		} else {
			// older sdks needs file management perms (I don't feel like accounting for that)
			shareImage(bitmap, fileName)
		}
		return true
	}

	actual suspend fun shareString(string: String) {
		val intent = Intent(Intent.ACTION_SEND).apply {
			type = "text/plain"
			putExtra(Intent.EXTRA_TEXT, string)
		}

		val chooser = Intent.createChooser(intent, "Share")
		chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		context.startActivity(chooser)
	}
}
