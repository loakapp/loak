package eu.depau.loak.domain.backup

import dev.whyoleg.cryptography.random.CryptographyRandom
import eu.depau.loak.domain.models.settings.EqualiserConfig
import eu.depau.loak.domain.models.settings.EqualiserMode
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * A backup as a QR code: a `https://loak.app/r#…` link, so any camera app can hand it to Lo'ak
 * (the page there only says so, and never reads the fragment).
 *
 * Built to keep the code small enough to scan off a phone's screen:
 * - The snapshot is packed by its own schema, not JSON: settings travel as their position in
 *   [INTEGRATION_SETTINGS] / [APP_SETTINGS] and a typed value, each text in the smallest
 *   alphabet that holds it (4 bits a character for a hex key, ~5.3 for a host name).
 * - Every field is one digit of a single mixed-radix number, so a value with 3 options costs
 *   log2(3) bits rather than 2, and the whole number is written in the 43 characters QR's
 *   alphanumeric mode takes that a link needs no escaping for (5.5 bits each).
 *
 * A backup with sign-ins is sealed under a random [codeLength]-character code, shown next to
 * the QR code and typed on the other device: a link a camera app opens in a browser lands in
 * its history (synced to the user's account), where it then holds only ciphertext.
 *
 * Downloads and history only travel in a file.
 *
 * ```
 * header (version << 4 | flags) | [salt | iv || ciphertext || tag] or body
 * ```
 */
internal object BackupQr {
	const val LINK = "https://loak.app/r#"

	/** The link, and what the loak.app page's "Open in Lo'ak" hands over. */
	private val PREFIXES = listOf(LINK, "loak://restore#")

	/** The most a QR code holds in alphanumeric mode: anything longer isn't one of ours. */
	private const val MAX_PAYLOAD = 4296

	private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ$*+-./:"
	private const val VERSION = 1
	private const val FLAG_LOCKED = 1
	private const val SALT_BYTES = 8

	const val codeLength = 8

	/** Crockford's base32: no I, L, O or U to misread. 40 bits in [codeLength] characters. */
	private const val CODE_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

	/** What to show: the QR code's text, and the code to type on the other device, if any. */
	class Encoded(val link: String, val code: String?)

	/**
	 * The snapshot as a link, sealed under a fresh code when it holds sign-ins; null when it
	 * holds what only a file carries (downloads, history).
	 */
	suspend fun encode(snapshot: BackupSnapshot): Encoded? {
		if (snapshot.downloads != null || snapshot.history != null) return null
		try {
			snapshot.validate()
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			throw BackupWriteException(BackupWriteReason.Invalid)
		}
		// the origin only travels with a sign-in, and then it is that sign-in's account
		if (snapshot.origin != null && snapshot.server == null) return null
		val body = RadixWriter().apply { writeSnapshot(snapshot) }.toBytes()
		if (!snapshot.hasSignIns) return Encoded(LINK + toText(byteArrayOf(header(0)) + body), null)
		val code = CharArray(codeLength) { CODE_ALPHABET[CryptographyRandom.Default.nextInt(32)] }.concatToString()
		val head = byteArrayOf(header(FLAG_LOCKED)) + BackupCrypto.randomSalt(SALT_BYTES)
		val sealed = BackupCrypto.encrypt(key(code, head), head, body)
		return Encoded(LINK + toText(head + sealed), code.chunked(4).joinToString("-"))
	}

	/** Whether [link] needs the code shown next to its QR code. Throws when it isn't a backup. */
	fun isLocked(link: String): Boolean = flags(bytes(link)) and FLAG_LOCKED != 0

	/** Reads [link], opening it with [code] when it is locked. Throws [BackupReadException]. */
	suspend fun decode(link: String, code: String = ""): BackupSnapshot {
		val bytes = bytes(link)
		val body = if (flags(bytes) and FLAG_LOCKED == 0) {
			bytes.copyOfRange(1, bytes.size)
		} else {
			if (code.isBlank()) throw BackupReadException(BackupReadReason.PasswordRequired)
			if (bytes.size < 1 + SALT_BYTES) throw BackupReadException(BackupReadReason.Truncated)
			// a mistyped code is told by its shape, before an expensive derivation
			val typed = normalizeCode(code) ?: throw BackupReadException(BackupReadReason.UnlockFailed)
			val head = bytes.copyOfRange(0, 1 + SALT_BYTES)
			BackupCrypto.decrypt(key(typed, head), head, bytes.copyOfRange(head.size, bytes.size))
				?: throw BackupReadException(BackupReadReason.UnlockFailed)
		}
		val snapshot = try {
			RadixReader(body).run { readSnapshot().also { check(isAtEnd) } }
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			throw BackupReadException(BackupReadReason.Corrupted)
		}
		try {
			snapshot.validate()
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			throw BackupReadException(BackupReadReason.Invalid)
		}
		return snapshot
	}

	/**
	 * Uppercase, letters and digits only (the separator, spaces, a keyboard's punctuation go),
	 * misreadable letters read as the digits they look like.
	 */
	private fun normalizeCode(code: String): String? {
		val typed = code.uppercase().filter { it.isLetterOrDigit() }
			.map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }
			.joinToString("")
		return typed.takeIf { it.length == codeLength && it.all { c -> c in CODE_ALPHABET } }
	}

	private suspend fun key(code: String, head: ByteArray) =
		BackupCrypto.deriveKey(code, head.copyOfRange(1, head.size), BackupFormat.defaultIterations)

	private fun header(flags: Int) = (VERSION shl 4 or flags).toByte()

	private fun flags(bytes: ByteArray): Int {
		val header = bytes[0].toInt() and 0xFF
		if (header ushr 4 != VERSION || header and 0xF and FLAG_LOCKED.inv() != 0) {
			throw BackupReadException(BackupReadReason.Unsupported)
		}
		return header and 0xF
	}

	/** The link's bytes. CR and LF around it, which scanners add, are dropped; nothing else is. */
	private fun bytes(link: String): ByteArray {
		val text = link.filter { it != '\r' && it != '\n' }
		val prefix = PREFIXES.firstOrNull { text.startsWith(it, ignoreCase = true) }
			?: throw BackupReadException(BackupReadReason.NotABackup)
		val payload = text.substring(prefix.length)
		if (payload.length > MAX_PAYLOAD) throw BackupReadException(BackupReadReason.TooLarge)
		if (payload.isEmpty() || payload[0] == '0' || payload.any { it !in ALPHABET }) {
			throw BackupReadException(BackupReadReason.NotABackup)
		}
		val number = BigNat()
		payload.forEach { number.mulAdd(ALPHABET.length, ALPHABET.indexOf(it)) }
		return number.toBytes()
	}

	/** [bytes] (the first one never zero) as one number, in [ALPHABET]. */
	private fun toText(bytes: ByteArray): String {
		val number = BigNat.of(bytes)
		val digits = StringBuilder()
		while (!number.isZero) digits.append(ALPHABET[number.divRem(ALPHABET.length)])
		return digits.reverse().toString()
	}
}

// The body's schema, version 1. Appending fields means a new version; settings may be
// appended to their lists (a reader skips positions it doesn't know).

private const val MAX_ENTRIES = 1024

private fun RadixWriter.writeSnapshot(snapshot: BackupSnapshot) {
	val server = snapshot.server
	writeBool(server != null)
	if (server != null) {
		writeBool(snapshot.origin != null)
		writeText(server.url)
		writeText(server.username)
		writeText(server.password)
		writeText(server.headers)
	}
	writeGroup(snapshot.integrations, INTEGRATION_SETTINGS)
	writeGroup(snapshot.appSettings, APP_SETTINGS)
	val equaliser = snapshot.equaliser
	writeBool(equaliser != null)
	if (equaliser != null) {
		writeText(equaliser.mode.name)
		writeVarint(equaliser.bandCount.toLong())
		writeVarint(equaliser.bandLevels.size.toLong())
		equaliser.bandLevels.forEach { (band, level) ->
			writeVarint(band.toLong())
			writeFloat(level)
		}
		writeVarint(equaliser.bandFrequencies.size.toLong())
		equaliser.bandFrequencies.forEach { writeVarint(zigzag(it.toLong())) }
		writeFloat(equaliser.bandLowerRange)
		writeFloat(equaliser.bandUpperRange)
	}
}

private fun RadixReader.readSnapshot(): BackupSnapshot {
	var origin: BackupOrigin? = null
	val server = if (readBool()) {
		val withOrigin = readBool()
		BackupServer(readText(), readText(), readText(), readText()).also {
			if (withOrigin) origin = BackupOrigin(it.url, it.username)
		}
	} else null
	val integrations = readGroup(INTEGRATION_SETTINGS)
	val appSettings = readGroup(APP_SETTINGS)
	val equaliser = if (readBool()) {
		val mode = readText().let { name -> EqualiserMode.entries.first { it.name == name } }
		val bandCount = readVarint().toInt()
		val levels = (0 until readCount()).associate { readVarint().toInt() to readFloat() }
		val frequencies = List(readCount()) { unzigzag(readVarint()).toInt() }
		EqualiserConfig(levels, bandCount, frequencies, readFloat(), readFloat(), mode)
	} else null
	return BackupSnapshot(
		origin = origin,
		server = server,
		integrations = integrations,
		appSettings = appSettings,
		equaliser = equaliser,
	)
}

/** Present or not; then its entries in list order, each a position delta and a tagged value. */
private fun RadixWriter.writeGroup(group: JsonObject?, settings: List<BackupSetting>) {
	writeBool(group != null)
	if (group == null) return
	val entries = group.entries.map { (key, value) ->
		val index = settings.indexOfFirst { it.key == key }
		check(index >= 0 && value is JsonPrimitive) { "not a setting" }
		index to value
	}.sortedBy { it.first }
	writeVarint(entries.size.toLong())
	var previous = -1
	entries.forEach { (index, value) ->
		writeVarint((index - previous - 1).toLong())
		previous = index
		when {
			value.isString -> {
				write(0, 4)
				writeText(value.content)
			}
			value.booleanOrNull != null -> {
				write(1, 4)
				writeBool(value.booleanOrNull!!)
			}
			value.longOrNull != null -> {
				write(2, 4)
				writeVarint(zigzag(value.longOrNull!!))
			}
			else -> {
				write(3, 4)
				writeFloat(value.doubleOrNull!!.toFloat())
			}
		}
	}
}

private fun RadixReader.readGroup(settings: List<BackupSetting>): JsonObject? {
	if (!readBool()) return null
	val values = mutableMapOf<String, JsonPrimitive>()
	var index = -1
	repeat(readCount()) {
		index += readVarint().toInt() + 1
		val value = when (read(4)) {
			0 -> JsonPrimitive(readText())
			1 -> JsonPrimitive(readBool())
			2 -> JsonPrimitive(unzigzag(readVarint()))
			else -> JsonPrimitive(readFloat())
		}
		// a setting a newer Lo'ak added: nothing here to restore it into
		settings.getOrNull(index)?.let { values[it.key] = value }
	}
	return JsonObject(values)
}

/** The alphabets a text may travel in, smallest first; null is UTF-8 bytes. */
private val TEXT_ALPHABETS = listOf(
	"0123456789",
	"0123456789abcdef",
	"abcdefghijklmnopqrstuvwxyz0123456789-._",
	"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_",
	CharArray(95) { (32 + it).toChar() }.concatToString(),
	null,
)

private val URL_SCHEMES = listOf("", "https://", "http://")

/** Its scheme, if it's a link's; the smallest alphabet holding the rest; its characters and an end mark. */
private fun RadixWriter.writeText(text: String) {
	val scheme = URL_SCHEMES.indexOfLast { text.startsWith(it) }
	write(scheme, URL_SCHEMES.size)
	val rest = text.substring(URL_SCHEMES[scheme].length)
	val alphabet = TEXT_ALPHABETS.indexOfFirst { chars -> chars == null || rest.all { it in chars } }
	write(alphabet, TEXT_ALPHABETS.size)
	val chars = TEXT_ALPHABETS[alphabet]
	if (chars == null) {
		rest.encodeToByteArray().forEach { write(it.toInt() and 0xFF, 257) }
		write(256, 257)
	} else {
		rest.forEach { write(chars.indexOf(it), chars.length + 1) }
		write(chars.length, chars.length + 1)
	}
}

private fun RadixReader.readText(): String {
	val scheme = URL_SCHEMES[read(URL_SCHEMES.size)]
	val chars = TEXT_ALPHABETS[read(TEXT_ALPHABETS.size)]
	val radix = (chars?.length ?: 256) + 1
	val digits = mutableListOf<Int>()
	while (true) {
		val digit = read(radix)
		if (digit == radix - 1) break
		check(digits.size < BackupLimits.MAX_TEXT * 4) { "text too long" }
		digits += digit
	}
	val rest = if (chars == null) {
		ByteArray(digits.size) { digits[it].toByte() }.decodeToString(throwOnInvalidSequence = true)
	} else {
		CharArray(digits.size) { chars[digits[it]] }.concatToString()
	}
	return scheme + rest
}

private fun RadixWriter.writeBool(value: Boolean) = write(if (value) 1 else 0, 2)

private fun RadixReader.readBool() = read(2) == 1

/** 7 bits at a time, low first, each followed by whether more follow. */
private fun RadixWriter.writeVarint(value: Long) {
	require(value >= 0)
	var rest = value
	do {
		write((rest and 0x7F).toInt(), 128)
		rest = rest ushr 7
		writeBool(rest != 0L)
	} while (rest != 0L)
}

private fun RadixReader.readVarint(): Long {
	var value = 0L
	var shift = 0
	do {
		check(shift < 63) { "varint too long" }
		value = value or (read(128).toLong() shl shift)
		shift += 7
	} while (readBool())
	return value
}

private fun RadixReader.readCount(): Int =
	readVarint().also { check(it <= MAX_ENTRIES) { "too many entries" } }.toInt()

private fun zigzag(value: Long) = (value shl 1) xor (value shr 63)

private fun unzigzag(value: Long) = (value ushr 1) xor -(value and 1)

private fun RadixWriter.writeFloat(value: Float) {
	val bits = value.toRawBits()
	write(bits and 0xFFFF, 0x10000)
	write(bits ushr 16, 0x10000)
}

private fun RadixReader.readFloat(): Float =
	Float.fromBits(read(0x10000) or (read(0x10000) shl 16)).also { check(it.isFinite()) }

/** Digits of a mixed-radix number, first written is least significant. */
private class RadixWriter {
	private val digits = mutableListOf<Int>()
	private val radices = mutableListOf<Int>()

	fun write(digit: Int, radix: Int) {
		require(digit in 0 until radix)
		digits += digit
		radices += radix
	}

	fun toBytes(): ByteArray {
		val number = BigNat()
		for (i in digits.indices.reversed()) number.mulAdd(radices[i], digits[i])
		return number.toBytes()
	}
}

private class RadixReader(bytes: ByteArray) {
	private val number = BigNat.of(bytes)

	/** True once every digit was read: what's left of a well-formed body is zero. */
	val isAtEnd get() = number.isZero

	fun read(radix: Int): Int = number.divRem(radix)
}

/** A natural number in base-65536 limbs, least significant first; only what the codec needs. */
private class BigNat {
	private var limbs = IntArray(8)
	private var size = 0

	val isZero get() = size == 0

	/** this = this * [factor] + [addend], with both at most 65536. */
	fun mulAdd(factor: Int, addend: Int) {
		var carry = addend.toLong()
		for (i in 0 until size) {
			val value = limbs[i].toLong() * factor + carry
			limbs[i] = (value and 0xFFFF).toInt()
			carry = value ushr 16
		}
		while (carry != 0L) {
			if (size == limbs.size) limbs = limbs.copyOf(size * 2)
			limbs[size++] = (carry and 0xFFFF).toInt()
			carry = carry ushr 16
		}
	}

	/** this = this / [divisor]; the remainder. */
	fun divRem(divisor: Int): Int {
		var remainder = 0L
		for (i in size - 1 downTo 0) {
			val value = (remainder shl 16) or limbs[i].toLong()
			limbs[i] = (value / divisor).toInt()
			remainder = value % divisor
		}
		while (size > 0 && limbs[size - 1] == 0) size--
		return remainder.toInt()
	}

	/** Big-endian, without leading zeros. */
	fun toBytes(): ByteArray {
		val out = ByteArray(size * 2)
		for (i in 0 until size) {
			out[out.size - 2 * i - 1] = limbs[i].toByte()
			out[out.size - 2 * i - 2] = (limbs[i] ushr 8).toByte()
		}
		val start = out.indexOfFirst { it != 0.toByte() }
		return if (start < 0) ByteArray(0) else out.copyOfRange(start, out.size)
	}

	companion object {
		fun of(bytes: ByteArray) = BigNat().apply { bytes.forEach { mulAdd(256, it.toInt() and 0xFF) } }
	}
}
