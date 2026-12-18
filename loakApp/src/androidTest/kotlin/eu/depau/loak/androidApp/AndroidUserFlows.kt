package eu.depau.loak.androidApp

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.File
import android.media.AudioManager
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnitRunner
import eu.depau.loak.di.SENTRY_ENABLED_KEY
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.uitest.LargeLibraryFlows
import eu.depau.loak.uitest.UserFlows
import org.koin.mp.KoinPlatform
import androidx.compose.ui.test.hasClickAction
import eu.depau.loak.uitest.click
import eu.depau.loak.uitest.description
import eu.depau.loak.uitest.logIn
import eu.depau.loak.uitest.navigateUp
import eu.depau.loak.uitest.await
import eu.depau.loak.uitest.longClick
import eu.depau.loak.uitest.openPlayer
import eu.depau.loak.uitest.pauseIfPlaying
import eu.depau.loak.uitest.tab
import eu.depau.loak.uitest.openSettings
import eu.depau.loak.uitest.openTab
import eu.depau.loak.uitest.text
import eu.depau.loak.uitest.type
import eu.depau.loak.uitest.waitForText
import org.junit.Test
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * The user flows on the real Android app: MainActivity in the debug build, with the
 * real Application, Koin graph, database, OkHttp and ExoPlayer. The test orchestrator
 * clears the app's data before each flow (see loakApp/build.gradle.kts), so every
 * flow starts as a fresh install.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidUserFlows : UserFlows() {
	override fun runApp(flow: suspend ComposeUiTest.() -> Unit) = runAndroidApp(flow)

	@Test
	fun epaperModeKeepsLibraryNavigationAndOffersManualRefresh() = runAndroidApp({
		logIn()
		setPaperMode(on = true)

		openTab("Home")
		waitForText("Quick picks")
		click(description("Refresh") and hasClickAction())
		waitForText("Quick picks")
		recordEpaperScreenshot("home-on")

		openTab("Playlists")
		waitForText("UI Test Mix")
		recordEpaperScreenshot("playlists-on")
		openTab("Explore")
		waitForText("In your library")
		openTab("Library")
		click("Artists")
		click("Aurora Test")
		waitForText("Second Wind")
		navigateUp()
		waitForText("Artists")
		navigateUp()
		waitForText("Recently added")

		openTab("Home")
		waitForText("Quick picks")
		click(text("Search your library") or description("Search"))
		type(text("Search", substring = true), "Copper")
		waitForText("Copper Lines")
		recordEpaperScreenshot("search-on")

		navigateUp()
		waitForText("Quick picks")
		setPaperMode(on = false)
		openTab("Home")
		waitForText("Quick picks")
		onNode(description("Refresh") and hasClickAction()).assertDoesNotExist()
		recordEpaperScreenshot("home-off")
	}, 3.minutes)

	@Test
	fun epaperModeKeepsAlbumMenuAndPlayerUsable() = runAndroidApp({
		logIn()
		setPaperMode(on = true)
		openTab("Library")
		click("Albums")
		click("First Light")
		waitForText("Morning Static")
		longClick("Morning Static")
		waitForText("Add to playlist")
		recordEpaperScreenshot("song-menu-on")
		InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(
			android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
		)
		await({ "The album's track menu didn't dismiss" }) {
			onAllNodes(text("Add to playlist")).fetchSemanticsNodes().isEmpty()
		}
		click("Morning Static")
		openPlayer("Morning Static")
		pauseIfPlaying()
		recordEpaperScreenshot("player-on")
		click(tab("Lyrics"))
		waitForText("First line of the test lyrics")
		click(tab("Up next"))
		waitForText("Low Tide")
	}, 3.minutes)

	private suspend fun ComposeUiTest.setPaperMode(on: Boolean) {
		openSettings()
		click("Appearance")
		click(if (on) "On" else "Off")
		waitForText(if (on) "On BOOX, use Full Refresh" else "Auto uses black on white", substring = true)
		leaveAppearance()
	}

	private suspend fun ComposeUiTest.leaveAppearance() {
		navigateUp()
		waitForText("Appearance")
		// Compact Settings has no app tabs; an expanded window keeps its navigation rail.
		if (onAllNodes(tab("Home")).fetchSemanticsNodes().isEmpty()) navigateUp()
	}

	// the emulator has an audio output
	override fun playbackProgress() =
		KoinPlatform.getKoin().get<MediaPlayerViewModel>().uiState.value.progress
}

/** Gradle managed devices collect this directory as additional test output. */
@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.recordEpaperScreenshot(name: String) {
	val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
	if (output.isNullOrBlank()) {
		Log.w("EpaperScreenshot", "No additional test output directory")
		return
	}
	runCatching {
		val file = File(output, "epaper-$name.png")
		file.parentFile?.mkdirs()
		val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
			?: onRoot().captureToImage().asAndroidBitmap()
		try {
			file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
		} finally {
			bitmap.recycle()
		}
	}.onFailure { Log.w("EpaperScreenshot", "Could not capture $name", it) }
}

/** The large-library flows on the real Android app, like [AndroidUserFlows]. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidLargeLibraryFlows : LargeLibraryFlows() {
	// the large library's first sync alone can take a minute on an emulator
	override fun runApp(flow: suspend ComposeUiTest.() -> Unit) = runAndroidApp(flow, 10.minutes)

	// the app runs in the test's own process: a real restart would end the test with it
	override suspend fun ComposeUiTest.restartApp() =
		assumeTrue("restarting the app needs a new process", false)

	override fun queue() = KoinPlatform.getKoin().get<MediaPlayerViewModel>().uiState.value
		.let { it.queue.size to it.currentSong?.title }
}

@OptIn(ExperimentalTestApi::class)
private fun runAndroidApp(flow: suspend ComposeUiTest.() -> Unit, testTimeout: Duration = 1.minutes) =
	runAndroidComposeUiTest<MainActivity>(testTimeout = testTimeout) {
		// flows play songs: keep them silent
		InstrumentationRegistry.getInstrumentation().targetContext
			.getSystemService(AudioManager::class.java)
			.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
		flow()
	}

/** Runs the flows with crash reporting off, so test crashes never reach the real Sentry project. */
class UserFlowsRunner : AndroidJUnitRunner() {
	override fun callApplicationOnCreate(app: Application) {
		// the store Application.onCreate reads the toggle from, before Koin starts
		app.getSharedPreferences("${app.packageName}_preferences", Context.MODE_PRIVATE)
			.edit().putBoolean(SENTRY_ENABLED_KEY, false).commit()
		super.callApplicationOnCreate(app)
	}
}
