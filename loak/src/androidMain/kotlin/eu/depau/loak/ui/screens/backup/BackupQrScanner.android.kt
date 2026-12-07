package eu.depau.loak.ui.screens.backup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Android: CameraX on the scan page, its frames decoded with ZXing on the device. The preview
 * follows the phone's rotation, the frames it reads are up to 1080p with continuous autofocus,
 * and nothing it reads is opened.
 */
@Composable
internal actual fun rememberBackupQrScanner(): BackupQrScanner? {
	val context = LocalContext.current
	if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) return null
	val lifecycle = LocalLifecycleOwner.current
	val pending = remember { PendingPermission() }
	val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
		pending.result?.complete(granted)
		pending.result = null
	}
	return remember(context, lifecycle, launcher) { AndroidBackupQrScanner(context, lifecycle, launcher, pending) }
}

private class PendingPermission {
	var result: CompletableDeferred<Boolean>? = null
}

private class AndroidBackupQrScanner(
	private val context: Context,
	private val lifecycle: LifecycleOwner,
	private val permission: ActivityResultLauncher<String>,
	private val pending: PendingPermission,
) : BackupQrScanner {
	private var previewUseCase by mutableStateOf<Preview?>(null)

	override suspend fun scan(): String? = withContext(Dispatchers.Main.immediate) {
		// refused: the scan page says it couldn't use the camera, with the way to allow it
		if (!hasPermission() && !requestPermission()) throw SecurityException("camera permission refused")
		val provider = ProcessCameraProvider.awaitInstance(context)
		val found = CompletableDeferred<String>()
		val executor = Executors.newSingleThreadExecutor()
		val preview = Preview.Builder().build()
		val analysis = ImageAnalysis.Builder()
			.setResolutionSelector(
				ResolutionSelector.Builder()
					.setResolutionStrategy(
						ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
					)
					.build()
			)
			.setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
			.build()
		analysis.setAnalyzer(executor) { image ->
			image.use { decodeQr(it) }?.let(found::complete)
		}
		try {
			provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
			previewUseCase = preview
			found.await()
		} finally {
			provider.unbind(preview, analysis)
			previewUseCase = null
			executor.shutdown()
		}
	}

	override val preview: @Composable (Modifier) -> Unit = { modifier ->
		BoxWithConstraints(modifier) {
			CameraFrame(if (maxWidth < maxHeight) 3f / 4f else 4f / 3f, Modifier.fillMaxSize()) {
				val useCase = previewUseCase
				AndroidView(
					factory = { PreviewView(it).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } },
					modifier = Modifier.fillMaxSize(),
					update = { view -> useCase?.surfaceProvider = view.surfaceProvider }
				)
			}
		}
	}

	private fun hasPermission() =
		ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

	private suspend fun requestPermission(): Boolean {
		val result = CompletableDeferred<Boolean>()
		pending.result = result
		permission.launch(Manifest.permission.CAMERA)
		return result.await()
	}
}

private val qrHints = mapOf(DecodeHintType.TRY_HARDER to true)

/** The QR code in a frame's luminance (its Y plane), or null when there's none readable. */
private fun decodeQr(image: ImageProxy): String? {
	val plane = image.planes[0]
	val buffer = plane.buffer
	val luma = ByteArray(buffer.remaining()).also(buffer::get)
	// the row stride may pad each row: the source reads the frame's own width out of it
	val source = PlanarYUVLuminanceSource(
		luma, plane.rowStride, image.height, 0, 0, image.width, image.height, false
	)
	return try {
		QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), qrHints).text
	} catch (_: ReaderException) {
		null
	}
}
