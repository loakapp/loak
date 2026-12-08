package eu.depau.loak.domain.manager

import eu.depau.loak.util.IoDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.mp.KoinPlatform
import kotlin.time.Duration.Companion.seconds

/**
 * The daily full library pull BGTaskScheduler launches while charging on the network, so the
 * open app rarely has to run one (see [backgroundLibrarySync]).
 *
 * Not logged in, or still offline after 30 s: reports success anyway, so iOS doesn't retry at
 * once — the next scheduled run is only 24 h out either way.
 *
 * Returns the cancel function for the task's expiration handler: it stops the run (and its
 * report, which would land after the process is suspended) so the handler can finish the task.
 */
fun runBackgroundLibrarySync(onDone: (Boolean) -> Unit): () -> Unit {
	val scope = CoroutineScope(SupervisorJob() + IoDispatcher)
	scope.launch {
		val koin = KoinPlatform.getKoin()
		val success =
			if (!koin.get<SessionManager>().isLoggedIn.value) {
				true
			} else {
				// Offline mode, or the connection the constraint saw isn't up for the app yet
				val online = withTimeoutOrNull(30.seconds) {
					koin.get<ConnectivityManager>().isOnline.first { it }
				}
				online == null || koin.get<SyncManager>().pullLibrary().isSuccess
			}
		onDone(success)
	}
	return { scope.cancel() }
}
