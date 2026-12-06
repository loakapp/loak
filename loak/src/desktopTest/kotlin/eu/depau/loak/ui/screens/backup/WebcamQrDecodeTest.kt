package eu.depau.loak.ui.screens.backup

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The desktop scanner reads the RGBA frames loak_camera hands over, as the camera saw them. */
class WebcamQrDecodeTest {
	private val payload = "loak-backup:v1:eyJzZXJ2ZXIiOiJodHRwczovL211c2ljLmV4YW1wbGUifQ"
	private val size = 320

	/** The QR code drawn into an RGBA frame, dark modules in a dim colour on a lit one, like a screen on camera. */
	private fun frame(mirrored: Boolean = false): ByteArray {
		val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size)
		val rgba = ByteArray(size * size * 4)
		for (y in 0 until size) for (x in 0 until size) {
			val dark = matrix[if (mirrored) size - 1 - x else x, y]
			val p = (y * size + x) * 4
			val (r, g, b) = if (dark) Triple(40, 30, 60) else Triple(210, 220, 200)
			rgba[p] = r.toByte()
			rgba[p + 1] = g.toByte()
			rgba[p + 2] = b.toByte()
			rgba[p + 3] = -1
		}
		return rgba
	}

	@Test
	fun readsTheCodeInAFrame() {
		assertEquals(payload, decodeQr(frame(), size, size))
	}

	@Test
	fun readsACodeTheCameraMirrored() {
		assertEquals(payload, decodeQr(frame(mirrored = true), size, size))
	}

	@Test
	fun aFrameWithoutACodeReadsNothing() {
		assertNull(decodeQr(ByteArray(size * size * 4) { if (it % 4 == 3) -1 else 90 }, size, size))
	}
}
