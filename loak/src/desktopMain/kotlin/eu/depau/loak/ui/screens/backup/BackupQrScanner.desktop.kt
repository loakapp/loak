package eu.depau.loak.ui.screens.backup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import eu.depau.loak.domain.manager.PermissionManager
import eu.depau.loak.util.isApplePlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.io.IOException

/** How long to wait between frames; decoding is the slow part, the camera runs on its own. */
private const val FRAME_INTERVAL = 100L

/** `loak_camera` (loakDesktop/native/camera): see its lib.rs for what each call returns. */
@Suppress("FunctionName")
private interface LoakCamera : Library {
	/** A C `bool`, one byte: JNA would read a Kotlin Boolean as a 4-byte int. */
	fun loak_camera_present(): Byte
	fun loak_camera_open(): Pointer
	fun loak_camera_frame(camera: Pointer, buffer: Pointer, capacity: Long, width: IntByReference, height: IntByReference): Int
	fun loak_camera_close(camera: Pointer)

	companion object {
		const val FRAME = 1
		const val RESIZE = 2
	}
}

/** The library, or null where it isn't built in or won't load (e.g. Linux without PipeWire). */
private val loakCamera: LoakCamera? by lazy {
	runCatching { Native.load("loak_camera", LoakCamera::class.java) }.getOrNull()
}

/**
 * Desktop: the webcam through `loak_camera`, decoded with ZXing on the device. Null when the
 * library didn't load or the machine has no camera: the QR is still shown, and restoring goes
 * through the file.
 */
@Composable
internal actual fun rememberBackupQrScanner(): BackupQrScanner? = remember {
	// ponytail: checked once per screen, so a camera plugged in meanwhile shows up on the next visit
	loakCamera?.takeIf { it.loak_camera_present() != 0.toByte() }?.let(::DesktopBackupQrScanner)
}

private class DesktopBackupQrScanner(private val camera: LoakCamera) : BackupQrScanner {
	private var frame by mutableStateOf<ImageBitmap?>(null)

	override suspend fun scan(): String? = withContext(Dispatchers.IO) {
		val handle = camera.loak_camera_open()
		try {
			read(handle)
		} finally {
			camera.loak_camera_close(handle)
			frame = null
		}
	}

	/** Shows each new frame and reads it until one holds a QR code; ends only with one, or by throwing. */
	private suspend fun read(handle: Pointer): String {
		val width = IntByReference()
		val height = IntByReference()
		var buffer = Memory(640L * 480 * 4)
		while (true) {
			when (val status = camera.loak_camera_frame(handle, buffer, buffer.size(), width, height)) {
				LoakCamera.RESIZE -> {
					buffer = Memory(width.value.toLong() * height.value * 4)
					continue
				}
				LoakCamera.FRAME -> {
					val rgba = buffer.getByteArray(0, width.value * height.value * 4)
					frame = rgbaBitmap(rgba, width.value, height.value)
					decodeQr(rgba, width.value, height.value)?.let { return it }
				}
				// refused, gone or broken: the scan screen says it couldn't use the camera
				in Int.MIN_VALUE..-1 -> throw IOException("camera unavailable ($status)")
			}
			delay(FRAME_INTERVAL)
		}
	}

	override val preview: @Composable (Modifier) -> Unit = { modifier -> CameraPreview(frame, modifier) }

	override fun settings(permissions: PermissionManager): (() -> Unit)? = cameraPrivacySettings()
}

/**
 * The camera privacy page, where macOS and Windows let an app use the camera. Linux has none
 * to open: a refused portal is reset in the desktop's app permissions.
 */
private fun cameraPrivacySettings(): (() -> Unit)? {
	val command = when {
		isApplePlatform -> listOf("open", "x-apple.systempreferences:com.apple.preference.security?Privacy_Camera")
		System.getProperty("os.name").startsWith("Windows") -> listOf("explorer", "ms-settings:privacy-webcam")
		else -> return null
	}
	return { runCatching { ProcessBuilder(command).start() } }
}

private fun rgbaBitmap(rgba: ByteArray, width: Int, height: Int): ImageBitmap {
	val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
	return Bitmap().apply {
		allocPixels(info)
		installPixels(info, rgba, width * 4)
	}.asComposeImageBitmap()
}

private val qrHints = mapOf(DecodeHintType.TRY_HARDER to true)

/**
 * The QR code in an RGBA frame, or null when there's none readable. A code seen in a mirror
 * (some cameras flip their picture) is read too.
 */
internal fun decodeQr(rgba: ByteArray, width: Int, height: Int): String? {
	val luma = ByteArray(width * height) { i ->
		val p = i * 4
		((rgba[p].toInt() and 0xff) * 77 + (rgba[p + 1].toInt() and 0xff) * 150 + (rgba[p + 2].toInt() and 0xff) * 29 shr 8).toByte()
	}
	fun read(source: PlanarYUVLuminanceSource): String? = try {
		QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), qrHints).text
	} catch (_: ReaderException) {
		null
	}
	return read(PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false))
		?: read(PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, true))
}

/** The camera picture, mirrored like a selfie so moving the phone feels natural, under the scan frame's corners. */
@Composable
private fun CameraPreview(frame: ImageBitmap?, modifier: Modifier) {
	Box(modifier, contentAlignment = Alignment.Center) {
		val shape = RoundedCornerShape(28.dp)
		val ratio = frame?.let { it.width.toFloat() / it.height } ?: (4f / 3f)
		Box(
			Modifier.widthIn(max = 576.dp).fillMaxWidth().aspectRatio(ratio, matchHeightConstraintsFirst = true).clip(shape)
				.background(MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.08f)),
			contentAlignment = Alignment.Center
		) {
			if (frame != null) {
				Image(
					frame,
					contentDescription = null,
					modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = -1f },
					contentScale = ContentScale.Crop
				)
			}
			ScanCorners(Modifier.fillMaxSize(0.65f).aspectRatio(1f))
		}
	}
}

@Composable
private fun ScanCorners(modifier: Modifier) {
	val color = MaterialTheme.colorScheme.inverseOnSurface
	Canvas(modifier) {
		val stroke = 4.dp.toPx()
		val arm = size.minDimension * 0.15f
		val radius = 16.dp.toPx()
		val inset = stroke / 2
		val corners = listOf(
			Offset(inset, inset) to Offset(1f, 1f),
			Offset(size.width - inset, inset) to Offset(-1f, 1f),
			Offset(inset, size.height - inset) to Offset(1f, -1f),
			Offset(size.width - inset, size.height - inset) to Offset(-1f, -1f),
		)
		for ((corner, toward) in corners) {
			val path = Path().apply {
				moveTo(corner.x, corner.y + toward.y * arm)
				lineTo(corner.x, corner.y + toward.y * radius)
				quadraticTo(corner.x, corner.y, corner.x + toward.x * radius, corner.y)
				lineTo(corner.x + toward.x * arm, corner.y)
			}
			drawPath(path, color, style = Stroke(stroke))
		}
	}
}
