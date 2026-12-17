package eu.depau.loak.domain.models.settings

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EpaperModeTest {
	@Test
	fun recognizesReaderIdsIncludingColorScreens() {
		assertTrue(isEpaperReader("ONYX", "Onyx", "GoColor7_2", "unknown"))
		assertTrue(isEpaperReader("onyx", "onyx", "Palma2", "unknown"))
		assertTrue(isEpaperReader("Onyx", "unknown", "unknown", "NoteAir"))
		assertTrue(isEpaperReader("Haoqing", "Meebook", "M6C", "unknown"))
		assertTrue(isEpaperReader("Lenovo", "Lenovo", "Lenovo SP101FU", "unknown"))
	}

	@Test
	fun genericAndUnrecognizedDevicesKeepTheUsualUi() {
		assertFalse(isEpaperReader("Other", "Other", "Page", "Note"))
		assertFalse(isEpaperReader("Onyx", "Onyx", "Unknown", "unknown"))
		assertFalse(isEpaperReader("Lenovo", "Lenovo", "Tab P11", "unknown"))
		assertFalse(isEpaperReader("", "", "", ""))
	}

	@Test
	fun manualChoiceWinsOnBothKindsOfDevice() {
		for (detected in listOf(true, false)) {
			assertTrue(EpaperMode.On.enabled(detected))
			assertFalse(EpaperMode.Off.enabled(detected))
		}
		assertTrue(EpaperMode.Auto.enabled(true))
		assertFalse(EpaperMode.Auto.enabled(false))
	}
}
