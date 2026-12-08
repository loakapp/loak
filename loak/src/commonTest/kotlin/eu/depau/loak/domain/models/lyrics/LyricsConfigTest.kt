package eu.depau.loak.domain.models.lyrics

import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import kotlin.test.Test
import kotlin.test.assertEquals

class LyricsConfigTest {
	@Test
	fun anEmptySavedConfigLoadsTheDefault() {
		// what a backup restores when the backed-up device never changed the lyrics settings
		val settings = Settings().also { it.clear() }
		settings[LyricsConfig.KEY] = ""

		assertEquals(LyricsConfig.Default, LyricsConfig.load(settings))
	}
}
