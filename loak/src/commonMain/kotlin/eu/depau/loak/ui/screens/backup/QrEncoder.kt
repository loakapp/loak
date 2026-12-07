/*
 * A QR code encoder, ported from Project Nayuki's QR Code generator library (Java),
 * https://www.nayuki.io/page/qr-code-generator-library
 *
 * Copyright (c) Project Nayuki. (MIT License)
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of
 * this software and associated documentation files (the "Software"), to deal in
 * the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
 * the Software, and to permit persons to whom the Software is furnished to do so,
 * subject to the following conditions:
 * - The above copyright notice and this permission notice shall be included in
 *   all copies or substantial portions of the Software.
 * - The Software is provided "as is", without warranty of any kind, express or
 *   implied, including but not limited to the warranties of merchantability,
 *   fitness for a particular purpose and noninfringement. In no event shall the
 *   authors or copyright holders be liable for any claim, damages or other
 *   liability, whether in an action of contract, tort or otherwise, arising from,
 *   out of or in connection with the Software or the use or other dealings in the
 *   Software.
 */
package eu.depau.loak.ui.screens.backup

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Error correction levels, weakest first; [formatBits] is what the code's format info carries. */
internal enum class QrEcc(val formatBits: Int) { LOW(1), MEDIUM(0), QUARTILE(3), HIGH(2) }

/**
 * One run of text in one encoding mode. A code may mix them: a lowercase link in byte mode
 * followed by a payload in the denser alphanumeric mode.
 */
internal class QrSegment private constructor(
	val modeBits: Int,
	private val countBits: IntArray,
	val numChars: Int,
	val bits: BooleanArray,
) {
	/** Bits of the character count field at [version]. */
	fun countBits(version: Int): Int = countBits[(version + 7) / 17]

	companion object {
		const val ALPHANUMERIC_CHARSET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"

		fun isAlphanumeric(text: String): Boolean = text.all { it in ALPHANUMERIC_CHARSET }

		/** 8 bits per byte of [text]'s UTF-8. */
		fun bytes(text: String): QrSegment {
			val data = text.encodeToByteArray()
			val out = BitList()
			data.forEach { out.append(it.toInt() and 0xFF, 8) }
			return QrSegment(0x4, intArrayOf(8, 16, 16), data.size, out.toArray())
		}

		/** 11 bits per pair of characters of [ALPHANUMERIC_CHARSET], 6 for an odd last one. */
		fun alphanumeric(text: String): QrSegment {
			require(isAlphanumeric(text)) { "not alphanumeric" }
			val out = BitList()
			var i = 0
			while (i + 1 < text.length) {
				val pair = ALPHANUMERIC_CHARSET.indexOf(text[i]) * 45 + ALPHANUMERIC_CHARSET.indexOf(text[i + 1])
				out.append(pair, 11)
				i += 2
			}
			if (i < text.length) out.append(ALPHANUMERIC_CHARSET.indexOf(text[i]), 6)
			return QrSegment(0x2, intArrayOf(9, 11, 13), text.length, out.toArray())
		}

		/** All the segments' bits at [version], or null when a count overflows its field. */
		fun totalBits(segments: List<QrSegment>, version: Int): Int? {
			var total = 0
			for (segment in segments) {
				val countBits = segment.countBits(version)
				if (segment.numChars >= 1 shl countBits) return null
				total += 4 + countBits + segment.bits.size
			}
			return total
		}
	}
}

/**
 * Encodes [segments] in the smallest version up to [maxVersion] that holds them at [minEcc],
 * then raises the error correction as far as that version still allows, and picks the mask
 * the spec's penalty rules prefer. The modules, one [BooleanArray] per row (true is dark),
 * or null when they don't fit.
 */
internal fun encodeQr(
	segments: List<QrSegment>,
	minEcc: QrEcc = QrEcc.LOW,
	maxVersion: Int = 40,
): Array<BooleanArray>? {
	var version = 1
	var usedBits: Int
	while (true) {
		val bits = QrSegment.totalBits(segments, version)
		if (bits != null && bits <= dataCodewords(version, minEcc) * 8) {
			usedBits = bits
			break
		}
		if (version >= maxVersion) return null
		version++
	}
	val ecc = QrEcc.entries.last { it >= minEcc && usedBits <= dataCodewords(version, it) * 8 }

	val data = BitList()
	for (segment in segments) {
		data.append(segment.modeBits, 4)
		data.append(segment.numChars, segment.countBits(version))
		segment.bits.forEach { data.append(if (it) 1 else 0, 1) }
	}
	val capacity = dataCodewords(version, ecc) * 8
	data.append(0, min(4, capacity - data.size))
	data.append(0, (8 - data.size % 8) % 8)
	var pad = 0xEC
	while (data.size < capacity) {
		data.append(pad, 8)
		pad = pad xor 0xEC xor 0x11
	}
	val codewords = ByteArray(data.size / 8)
	for (i in 0 until data.size) {
		if (data[i]) codewords[i ushr 3] = (codewords[i ushr 3].toInt() or (1 shl (7 - (i and 7)))).toByte()
	}
	return QrMatrix(version, ecc).apply { draw(codewords) }.modules
}

private class BitList {
	private var bits = BooleanArray(256)
	var size = 0
		private set

	operator fun get(index: Int) = bits[index]

	fun append(value: Int, count: Int) {
		if (size + count > bits.size) bits = bits.copyOf(max(bits.size * 2, size + count))
		for (i in count - 1 downTo 0) bits[size++] = (value ushr i) and 1 != 0
	}

	fun toArray(): BooleanArray = bits.copyOf(size)
}

private class QrMatrix(private val version: Int, private val ecc: QrEcc) {
	val size = version * 4 + 17
	val modules = Array(size) { BooleanArray(size) }
	private val isFunction = Array(size) { BooleanArray(size) }

	fun draw(dataCodewords: ByteArray) {
		drawFunctionPatterns()
		drawCodewords(addEccAndInterleave(dataCodewords))
		var best = 0
		var minPenalty = Int.MAX_VALUE
		for (mask in 0 until 8) {
			applyMask(mask)
			drawFormatBits(mask)
			val penalty = penaltyScore()
			if (penalty < minPenalty) {
				best = mask
				minPenalty = penalty
			}
			applyMask(mask) // XOR: undoes it
		}
		applyMask(best)
		drawFormatBits(best)
	}

	private fun setFunction(x: Int, y: Int, dark: Boolean) {
		modules[y][x] = dark
		isFunction[y][x] = true
	}

	private fun drawFunctionPatterns() {
		for (i in 0 until size) {
			setFunction(6, i, i % 2 == 0)
			setFunction(i, 6, i % 2 == 0)
		}
		drawFinder(3, 3)
		drawFinder(size - 4, 3)
		drawFinder(3, size - 4)
		val positions = alignmentPositions()
		val last = positions.size - 1
		for (i in positions.indices) for (j in positions.indices) {
			if (!(i == 0 && j == 0 || i == 0 && j == last || i == last && j == 0)) {
				drawAlignment(positions[i], positions[j])
			}
		}
		drawFormatBits(0)
		drawVersion()
	}

	private fun drawFormatBits(mask: Int) {
		val data = ecc.formatBits shl 3 or mask
		var rem = data
		repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
		val bits = (data shl 10 or rem) xor 0x5412
		fun bit(i: Int) = (bits ushr i) and 1 != 0
		for (i in 0..5) setFunction(8, i, bit(i))
		setFunction(8, 7, bit(6))
		setFunction(8, 8, bit(7))
		setFunction(7, 8, bit(8))
		for (i in 9 until 15) setFunction(14 - i, 8, bit(i))
		for (i in 0 until 8) setFunction(size - 1 - i, 8, bit(i))
		for (i in 8 until 15) setFunction(8, size - 15 + i, bit(i))
		setFunction(8, size - 8, true)
	}

	private fun drawVersion() {
		if (version < 7) return
		var rem = version
		repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
		val bits = version shl 12 or rem
		for (i in 0 until 18) {
			val bit = (bits ushr i) and 1 != 0
			val a = size - 11 + i % 3
			val b = i / 3
			setFunction(a, b, bit)
			setFunction(b, a, bit)
		}
	}

	private fun drawFinder(x: Int, y: Int) {
		for (dy in -4..4) for (dx in -4..4) {
			val distance = max(abs(dx), abs(dy))
			val xx = x + dx
			val yy = y + dy
			if (xx in 0 until size && yy in 0 until size) setFunction(xx, yy, distance != 2 && distance != 4)
		}
	}

	private fun drawAlignment(x: Int, y: Int) {
		for (dy in -2..2) for (dx in -2..2) setFunction(x + dx, y + dy, max(abs(dx), abs(dy)) != 1)
	}

	private fun alignmentPositions(): IntArray {
		if (version == 1) return IntArray(0)
		val count = version / 7 + 2
		val step = (version * 8 + count * 3 + 5) / (count * 4 - 4) * 2
		val result = IntArray(count)
		result[0] = 6
		var position = size - 7
		for (i in count - 1 downTo 1) {
			result[i] = position
			position -= step
		}
		return result
	}

	private fun addEccAndInterleave(data: ByteArray): ByteArray {
		val blocks = ECC_BLOCKS[ecc.ordinal][version]
		val eccLength = ECC_CODEWORDS_PER_BLOCK[ecc.ordinal][version]
		val raw = rawDataModules(version) / 8
		val shortBlocks = blocks - raw % blocks
		val shortLength = raw / blocks
		val divisor = reedSolomonDivisor(eccLength)
		var k = 0
		val all = Array(blocks) { i ->
			val dataLength = shortLength - eccLength + if (i < shortBlocks) 0 else 1
			val chunk = data.copyOfRange(k, k + dataLength)
			k += dataLength
			val block = chunk.copyOf(shortLength + 1)
			reedSolomonRemainder(chunk, divisor).copyInto(block, block.size - eccLength)
			block
		}
		val result = ByteArray(raw)
		var n = 0
		for (i in 0 until shortLength + 1) for (j in 0 until blocks) {
			// short blocks have no byte at the padding position
			if (i != shortLength - eccLength || j >= shortBlocks) result[n++] = all[j][i]
		}
		return result
	}

	private fun drawCodewords(data: ByteArray) {
		var i = 0
		var right = size - 1
		while (right >= 1) {
			if (right == 6) right = 5
			for (vertical in 0 until size) for (j in 0..1) {
				val x = right - j
				val upward = (right + 1) and 2 == 0
				val y = if (upward) size - 1 - vertical else vertical
				if (!isFunction[y][x] && i < data.size * 8) {
					modules[y][x] = (data[i ushr 3].toInt() ushr (7 - (i and 7))) and 1 != 0
					i++
				}
			}
			right -= 2
		}
	}

	private fun applyMask(mask: Int) {
		for (y in 0 until size) for (x in 0 until size) {
			val invert = when (mask) {
				0 -> (x + y) % 2 == 0
				1 -> y % 2 == 0
				2 -> x % 3 == 0
				3 -> (x + y) % 3 == 0
				4 -> (x / 3 + y / 2) % 2 == 0
				5 -> x * y % 2 + x * y % 3 == 0
				6 -> (x * y % 2 + x * y % 3) % 2 == 0
				else -> ((x + y) % 2 + x * y % 3) % 2 == 0
			}
			if (invert && !isFunction[y][x]) modules[y][x] = !modules[y][x]
		}
	}

	private fun penaltyScore(): Int {
		var result = 0
		for (vertical in listOf(false, true)) {
			for (a in 0 until size) {
				var runColor = false
				var run = 0
				val history = IntArray(7)
				for (b in 0 until size) {
					val color = if (vertical) modules[b][a] else modules[a][b]
					if (color == runColor) {
						run++
						if (run == 5) result += PENALTY_N1 else if (run > 5) result++
					} else {
						addHistory(run, history)
						if (!runColor) result += countFinderPatterns(history) * PENALTY_N3
						runColor = color
						run = 1
					}
				}
				result += terminateAndCount(runColor, run, history) * PENALTY_N3
			}
		}
		for (y in 0 until size - 1) for (x in 0 until size - 1) {
			val color = modules[y][x]
			if (color == modules[y][x + 1] && color == modules[y + 1][x] && color == modules[y + 1][x + 1]) {
				result += PENALTY_N2
			}
		}
		val dark = modules.sumOf { row -> row.count { it } }
		val total = size * size
		val k = (abs(dark * 20 - total * 10) + total - 1) / total - 1
		return result + k * PENALTY_N4
	}

	private fun countFinderPatterns(history: IntArray): Int {
		val n = history[1]
		val core = n > 0 && history[2] == n && history[3] == n * 3 && history[4] == n && history[5] == n
		return (if (core && history[0] >= n * 4 && history[6] >= n) 1 else 0) +
			(if (core && history[6] >= n * 4 && history[0] >= n) 1 else 0)
	}

	private fun terminateAndCount(runColor: Boolean, runLength: Int, history: IntArray): Int {
		var length = runLength
		if (runColor) {
			addHistory(length, history)
			length = 0
		}
		addHistory(length + size, history) // the light border after the last run
		return countFinderPatterns(history)
	}

	private fun addHistory(runLength: Int, history: IntArray) {
		// the light border before the first run
		val length = if (history[0] == 0) runLength + size else runLength
		history.copyInto(history, 1, 0, history.size - 1)
		history[0] = length
	}
}

private const val PENALTY_N1 = 3
private const val PENALTY_N2 = 3
private const val PENALTY_N3 = 40
private const val PENALTY_N4 = 10

private fun rawDataModules(version: Int): Int {
	var result = (16 * version + 128) * version + 64
	if (version >= 2) {
		val count = version / 7 + 2
		result -= (25 * count - 10) * count - 55
		if (version >= 7) result -= 36
	}
	return result
}

private fun dataCodewords(version: Int, ecc: QrEcc): Int =
	rawDataModules(version) / 8 -
		ECC_CODEWORDS_PER_BLOCK[ecc.ordinal][version] * ECC_BLOCKS[ecc.ordinal][version]

private fun reedSolomonDivisor(degree: Int): IntArray {
	val result = IntArray(degree)
	result[degree - 1] = 1
	var root = 1
	repeat(degree) {
		for (j in result.indices) {
			result[j] = reedSolomonMultiply(result[j], root)
			if (j + 1 < result.size) result[j] = result[j] xor result[j + 1]
		}
		root = reedSolomonMultiply(root, 0x02)
	}
	return result
}

private fun reedSolomonRemainder(data: ByteArray, divisor: IntArray): ByteArray {
	val result = IntArray(divisor.size)
	for (b in data) {
		val factor = (b.toInt() and 0xFF) xor result[0]
		result.copyInto(result, 0, 1)
		result[result.size - 1] = 0
		for (i in result.indices) result[i] = result[i] xor reedSolomonMultiply(divisor[i], factor)
	}
	return ByteArray(result.size) { result[it].toByte() }
}

private fun reedSolomonMultiply(x: Int, y: Int): Int {
	var z = 0
	for (i in 7 downTo 0) {
		z = (z shl 1) xor ((z ushr 7) * 0x11D)
		z = z xor (((y ushr i) and 1) * x)
	}
	return z
}

// index 0 pads the version number; rows are QrEcc's order
private val ECC_CODEWORDS_PER_BLOCK = arrayOf(
	intArrayOf(-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
	intArrayOf(-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28),
	intArrayOf(-1, 13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30, 24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
	intArrayOf(-1, 17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24, 30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
)

private val ECC_BLOCKS = arrayOf(
	intArrayOf(-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25),
	intArrayOf(-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49),
	intArrayOf(-1, 1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18, 21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51, 53, 56, 59, 62, 65, 68),
	intArrayOf(-1, 1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19, 21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57, 60, 63, 66, 70, 74, 77, 81),
)
