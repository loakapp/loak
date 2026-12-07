package eu.depau.loak.ui.screens.backup

import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.Decoder
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The encoder's codes, read back by ZXing's decoder: every version, every level, both modes. */
class QrEncoderTest {
	private val random = Random(42)

	private fun read(modules: Array<BooleanArray>) = Decoder().decode(
		BitMatrix(modules.size).also { matrix ->
			for (y in modules.indices) for (x in modules.indices) if (modules[y][x]) matrix.set(x, y)
		}
	)

	private fun decode(modules: Array<BooleanArray>): String = read(modules).text

	private fun version(modules: Array<BooleanArray>) = (modules.size - 17) / 4

	@Test
	fun everyVersionAndLevelReadsBack() {
		val alphabet = QrSegment.ALPHANUMERIC_CHARSET.filter { it != ' ' && it != '%' }
		for (ecc in QrEcc.entries) {
			val versions = mutableSetOf<Int>()
			var length = 1
			while (true) {
				val tail = String(CharArray(length) { alphabet[random.nextInt(alphabet.length)] })
				// every other code behind the link prefix: mixed modes, and version 1 without it
				val prefix = if (length % 2 == 0) "https://loak.app/r#" else ""
				val segments = listOfNotNull(
					prefix.takeIf { it.isNotEmpty() }?.let(QrSegment::bytes),
					QrSegment.alphanumeric(tail)
				)
				val modules = encodeQr(segments, minEcc = ecc) ?: break
				assertEquals(prefix + tail, decode(modules), "$ecc, $length characters")
				versions += version(modules)
				length += length / 40 + 1
			}
			assertEquals((1..40).toSet() - versions, emptySet(), "$ecc: versions never reached")
		}
	}

	@Test
	fun byteModeReadsBack() {
		for (length in listOf(1, 17, 100, 500, 1500)) {
			val text = String(CharArray(length) { (32 + random.nextInt(95)).toChar() })
			assertEquals(text, decode(qrModules(text)!!))
		}
	}

	@Test
	fun errorCorrectionRisesWhileTheVersionHoldsIt() {
		// version 1 holds 25 alphanumeric characters at low, 10 at high
		val modules = encodeQr(listOf(QrSegment.alphanumeric("HELLO")))!!
		assertEquals(21, modules.size)
		assertEquals("H", read(modules).ecLevel)
	}

	@Test
	fun theLinkPrefixGoesInByteModeAndThePayloadInAlphanumeric() {
		val payload = "A".repeat(200)
		val mixed = qrModules("https://loak.app/r#$payload")!!
		val bytesOnly = encodeQr(listOf(QrSegment.bytes("https://loak.app/r#$payload")))!!
		assertTrue(mixed.size < bytesOnly.size)
	}

	@Test
	fun tooMuchForTheVersionCapIsNull() {
		assertNull(qrModules("x".repeat(500), maxVersion = 10))
	}
}
