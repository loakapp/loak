package eu.depau.loak.domain.backup

import eu.depau.loak.domain.models.settings.EqualiserConfig
import eu.depau.loak.domain.models.settings.EqualiserMode
import eu.depau.loak.ui.screens.backup.qrModules
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupQrTest {
	private val server = BackupServer("https://music.example.org:4533", "alice", "s3cret!Pass", "X-Auth: token")

	private val integrations = JsonObject(
		mapOf(
			"koitoUrl" to JsonPrimitive("https://koito.example.org"),
			"koitoApiKey" to JsonPrimitive("0123456789abcdef0123456789abcdef"),
			"listenBrainzUsername" to JsonPrimitive("alice"),
			"deezerEnabled" to JsonPrimitive(true),
		)
	)

	private val settings = JsonObject(
		mapOf(
			"swipeToSkip" to JsonPrimitive(false),
			"scrobblePercentage" to JsonPrimitive(0.75f),
			"customMaxBitrateWifi" to JsonPrimitive(320),
			"customFormatWifi" to JsonPrimitive("opus"),
		)
	)

	private val equaliser = EqualiserConfig(
		bandLevels = mapOf(0 to 3.5f, 4 to -2f),
		bandCount = 5,
		bandFrequencies = listOf(60, 230, 910, 3600, 14000),
		bandLowerRange = -15f,
		bandUpperRange = 15f,
		mode = EqualiserMode.BuiltIn,
	)

	private val withSignIns = BackupSnapshot(
		origin = BackupOrigin(server.url, server.username),
		server = server,
		integrations = integrations,
		appSettings = settings,
		equaliser = equaliser,
	)

	private val settingsOnly = BackupSnapshot(appSettings = settings, equaliser = equaliser)

	@Test
	fun settingsWithoutSignInsTravelOpenly() = runTest {
		val encoded = assertNotNull(BackupQr.encode(settingsOnly))
		assertNull(encoded.code)
		assertTrue(encoded.link.startsWith("https://loak.app/r#"))
		// QR's alphanumeric characters a link needs no escaping for
		assertTrue(encoded.link.removePrefix("https://loak.app/r#").all { it in "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ$*+-./:" })
		assertFalse(BackupQr.isLocked(encoded.link))
		assertEquals(settingsOnly, BackupQr.decode(encoded.link))
	}

	@Test
	fun signInsAreSealedUnderTheCode() = runTest {
		val encoded = assertNotNull(BackupQr.encode(withSignIns))
		val code = assertNotNull(encoded.code)
		assertTrue(Regex("[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}").matches(code))
		assertTrue(BackupQr.isLocked(encoded.link))
		assertFalse(encoded.link.contains("ALICE"))

		val missing = assertFailsWith<BackupReadException> { BackupQr.decode(encoded.link) }
		assertEquals(BackupReadReason.PasswordRequired, missing.reason)
		val wrong = assertFailsWith<BackupReadException> { BackupQr.decode(encoded.link, "0000-0000") }
		assertEquals(BackupReadReason.UnlockFailed, wrong.reason)
		// typed lowercase, a space for the dash, an O for a zero, and a keyboard's full stop
		val typed = code.lowercase().replace("-", " ").replace('0', 'o') + "."
		assertEquals(withSignIns, BackupQr.decode(encoded.link, typed))
	}

	@Test
	fun aTypicalBackupFitsASmallCode() = runTest {
		val encoded = assertNotNull(BackupQr.encode(withSignIns))
		val modules = assertNotNull(qrModules(encoded.link))
		// version 10 is 57 modules wide
		assertTrue(modules.size <= 57, "${modules.size} modules for ${encoded.link.length} characters")
	}

	@Test
	fun downloadsAndHistoryOnlyTravelInAFile() = runTest {
		assertNull(BackupQr.encode(withSignIns.copy(downloads = BackupDownloads(songIds = listOf("s1")))))
		assertNull(BackupQr.encode(withSignIns.copy(history = listOf(BackupPlay("s1", 1_000_000_000L)))))
	}

	@Test
	fun textInEveryAlphabetRoundTrips() = runTest {
		val texts = listOf("", "42", "deadbeef", "my-host.example", "Tok_en-42", "p@ss w0rd!", "pässwörd ✓", "http://x")
		texts.forEach { text ->
			val snapshot = BackupSnapshot(integrations = JsonObject(mapOf("lidarrUrl" to JsonPrimitive(text))))
			assertEquals(snapshot, BackupQr.decode(BackupQr.encode(snapshot)!!.link), text)
		}
	}

	@Test
	fun theFormatIsStable() = runTest {
		// a code shown by one version of Lo'ak is scanned by another: this text must keep reading
		val snapshot = BackupSnapshot(
			integrations = JsonObject(mapOf("listenBrainzUsername" to JsonPrimitive("alice"))),
			appSettings = JsonObject(mapOf("swipeToSkip" to JsonPrimitive(false))),
		)
		val link = BackupQr.encode(snapshot)!!.link
		assertEquals(GOLDEN, link)
		assertEquals(snapshot, BackupQr.decode(GOLDEN))
	}

	@Test
	fun linkPrefixesAndScannerLineBreaksAreAccepted() = runTest {
		val link = BackupQr.encode(settingsOnly)!!.link
		val payload = link.removePrefix("https://loak.app/r#")
		assertEquals(settingsOnly, BackupQr.decode("HTTPS://LOAK.APP/R#$payload"))
		assertEquals(settingsOnly, BackupQr.decode("loak://restore#$payload"))
		assertEquals(settingsOnly, BackupQr.decode("\r\n$link\n"))
		val error = assertFailsWith<BackupReadException> { BackupQr.decode(" $link") }
		assertEquals(BackupReadReason.NotABackup, error.reason)
	}

	@Test
	fun damagedLinksAreRefused() = runTest {
		val link = BackupQr.encode(settingsOnly)!!.link
		assertFailsWith<BackupReadException> { BackupQr.decode(link + "Z") }
		assertFailsWith<BackupReadException> { BackupQr.decode(link.dropLast(3)) }
		assertEquals(
			BackupReadReason.NotABackup,
			assertFailsWith<BackupReadException> { BackupQr.decode("https://loak.app/r#abc") }.reason
		)
	}

	private companion object {
		const val GOLDEN = "https://loak.app/r#63.5IF7Z5K:JFD/M"
	}
}
