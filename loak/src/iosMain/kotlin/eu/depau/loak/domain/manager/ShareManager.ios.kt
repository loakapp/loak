package eu.depau.loak.domain.manager

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPad
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import kotlin.coroutines.resume

actual class ShareManager {
	/** As a PNG file: UIImage can't take Skia's raw pixels. */
	actual suspend fun shareImage(bitmap: ImageBitmap, fileName: String) {
		val png = Image.makeFromBitmap(bitmap.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)
			?: error("couldn't encode the image")
		shareFile(fileName, png.bytes, "image/png")
	}

	/** The share sheet has "Save Image" and "Save to Files". */
	actual suspend fun saveImage(bitmap: ImageBitmap, fileName: String): Boolean {
		shareImage(bitmap, fileName)
		return true
	}

	/**
	 * From a temporary file in a folder of its own, so the receiver sees [fileName] whatever
	 * other shares are pending; deleted once the sheet closes.
	 */
	private suspend fun shareFile(fileName: String, bytes: ByteArray, mimeType: String): Boolean {
		val folder = Path(NSTemporaryDirectory(), NSUUID().UUIDString)
		val file = Path(folder, fileName)
		try {
			SystemFileSystem.createDirectories(folder)
			SystemFileSystem.sink(file).buffered().use { it.write(bytes) }
			return presentShareSheet(NSURL.fileURLWithPath(file.toString()))
		} finally {
			SystemFileSystem.delete(file, mustExist = false)
			SystemFileSystem.delete(folder, mustExist = false)
		}
	}

	actual suspend fun shareString(string: String) {
		presentShareSheet(string)
	}
}

/**
 * The share sheet for [item], over the topmost screen; returns once it closes, true if the user
 * went through with it. False at once if there's no screen to show it over.
 */
internal suspend fun presentShareSheet(item: Any): Boolean = withContext(Dispatchers.Main) {
	val presenter = topViewController() ?: return@withContext false
	suspendCancellableCoroutine { continuation ->
		val sheet = UIActivityViewController(listOf(item), null)
		sheet.completionWithItemsHandler = { _, completed, _, _ ->
			if (continuation.isActive) continuation.resume(completed)
		}
		// iPadOS shows it as a popover, which needs an anchor or crashes
		if (UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad) {
			sheet.popoverPresentationController?.sourceView = presenter.view
		}
		presenter.presentViewController(sheet, true, null)
	}
}

private fun topViewController(): UIViewController? {
	val window = UIApplication.sharedApplication.connectedScenes
		.filterIsInstance<UIWindowScene>()
		.flatMap { it.windows }
		.filterIsInstance<UIWindow>()
		.firstOrNull { it.isKeyWindow() }
		?: return null
	var controller = window.rootViewController
	while (controller?.presentedViewController != null) {
		controller = controller.presentedViewController
	}
	return controller
}
