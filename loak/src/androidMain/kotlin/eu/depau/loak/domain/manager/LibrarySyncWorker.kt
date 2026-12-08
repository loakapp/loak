package eu.depau.loak.domain.manager

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.mp.KoinPlatform
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

/**
 * The daily full library pull, while charging on an unmetered network, so the open app rarely
 * has to run one (see [backgroundLibrarySync]). A failed pull is retried with backoff.
 */
class LibrarySyncWorker(context: Context, params: WorkerParameters) :
	CoroutineWorker(context, params) {
	override suspend fun doWork(): Result {
		val koin = KoinPlatform.getKoin()
		if (!koin.get<SessionManager>().isLoggedIn.value) return Result.success()
		// offline mode, or the connection the constraint saw isn't up for the app yet
		withTimeoutOrNull(30.seconds) { koin.get<ConnectivityManager>().isOnline.first { it } }
			?: return Result.success()
		return if (koin.get<SyncManager>().pullLibrary().isSuccess) Result.success() else Result.retry()
	}
}

/** Keeps the daily [LibrarySyncWorker] scheduled; call once Koin is up. */
fun scheduleLibrarySync(context: Context) {
	val request = PeriodicWorkRequestBuilder<LibrarySyncWorker>(1, TimeUnit.DAYS)
		.setConstraints(
			Constraints(
				requiredNetworkType = NetworkType.UNMETERED,
				requiresCharging = true,
				requiresBatteryNotLow = true
			)
		)
		.build()
	WorkManager.getInstance(context)
		.enqueueUniquePeriodicWork("library-sync", ExistingPeriodicWorkPolicy.UPDATE, request)
}
