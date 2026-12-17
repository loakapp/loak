package eu.depau.loak.androidApp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.util.TypedValue
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import eu.depau.loak.App
import eu.depau.loak.di.LocalBackToCar
import eu.depau.loak.domain.manager.DownloadManager
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.EXTRA_OPEN_RECENTLY_ADDED
import eu.depau.loak.ui.screens.backup.readBackupLink
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get

class MainActivity : ComponentActivity() {
	private val askNotifications =
		registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

	/** A new-albums notification tap waiting to open Recently added, once past login. */
	private val openRecentlyAdded = mutableStateOf(false)

	/** A restore link (a backup QR code a camera app read) waiting to open on Review. */
	private val backupLink = mutableStateOf<String?>(null)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		if (get<PreferenceManager>().epaperMode) setEpaperStartupBackground()
		enableEdgeToEdge()
		if (savedInstanceState == null) {
			takeRecentlyAdded()
			takeBackupLink()
		}
		// the settings button of Android Automotive's media app, the way to this UI in a car
		val fromCarSettings = savedInstanceState == null &&
			intent?.action == Intent.ACTION_APPLICATION_PREFERENCES
		val backToCar = if (packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) {
			{
				openCarMediaApp()
				finish()
			}
		} else {
			null
		}
		setContent {
			CompositionLocalProvider(LocalBackToCar provides backToCar) {
				App { actions ->
					// on Settings, as its tab: back returns to the car. Signed out, the login
					// screen stays (the car's Log in button opens it this way too)
					LaunchedEffect(Unit) {
						if (fromCarSettings && actions.inApp) actions.settingsTab()
					}
					// the new-albums notification opens Recently added directly
					// (re)keyed: on cold start the session isn't restored yet at first composition
					LaunchedEffect(openRecentlyAdded.value, actions.inApp) {
						if (openRecentlyAdded.value && actions.inApp) {
							openRecentlyAdded.value = false
							actions.recentlyAdded()
						}
					}
					// signed in or not: restoring is how a new device signs in
					LaunchedEffect(backupLink.value) {
						val link = backupLink.value ?: return@LaunchedEffect
						readBackupLink(link)?.let(actions::openBackup)
						backupLink.value = null
					}
				}
			}
		}
		// for the download progress notification; downloads work without it
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) lifecycleScope.launch {
			get<DownloadManager>().queued.first { it }
			val permission = Manifest.permission.POST_NOTIFICATIONS
			if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
				askNotifications.launch(permission)
			}
		}
	}

	/** The first real app frame covers this naturally. No delayed overlay or extra refresh. */
	private fun setEpaperStartupBackground() {
		val mark = requireNotNull(getDrawable(R.drawable.splash)).mutate().apply { setTint(Color.BLACK) }
		val size = TypedValue.applyDimension(
			TypedValue.COMPLEX_UNIT_DIP, 288f, resources.displayMetrics
		).toInt()
		window.setBackgroundDrawable(LayerDrawable(arrayOf(ColorDrawable(Color.WHITE), mark)).apply {
			setLayerSize(1, size, size)
			setLayerGravity(1, Gravity.CENTER)
		})
	}

	/** Consumes the new-albums notification's extra, so recreation doesn't reopen it. */
	private fun takeRecentlyAdded() {
		if (intent?.getBooleanExtra(EXTRA_OPEN_RECENTLY_ADDED, false) != true) return
		intent.removeExtra(EXTRA_OPEN_RECENTLY_ADDED)
		openRecentlyAdded.value = true
	}

	/** Consumes a restore link (loak://restore or https://loak.app/r), so recreation doesn't read it again. */
	private fun takeBackupLink() {
		val link = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
		intent.data = null
		backupLink.value = link.toString()
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
		takeRecentlyAdded()
		takeBackupLink()
	}
}
