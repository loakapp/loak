package eu.depau.loak.ui.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import eu.depau.loak.util.Logger

sealed class UiState<out T> {
	abstract val data: T?

	/**
	 * [fetchingChanges]: a refresh found changes on the server and is fetching them, past a
	 * light check of what changed; see [inBackground].
	 */
	data class Loading<T>(
		override val data: T? = null,
		val fetchingChanges: Boolean = false,
	) : UiState<T>()
	data class Success<T>(override val data: T) : UiState<T>()
	data class Error<T>(
		val error: Exception,
		override val data: T? = null,
	) : UiState<T>()
}

/**
 * For refreshing from the server on the screen's own: what is on screen (the cache) stays there
 * without the refresh indicator while the server is asked what changed, and without an error if
 * that fails. The indicator turns only once changes are fetched
 * ([UiState.Loading.fetchingChanges]). States without data, or with [isEmpty] data (nothing
 * cached yet), pass through.
 */
fun <T> Flow<UiState<T>>.inBackground(
	isEmpty: (T) -> Boolean = { false }
): Flow<UiState<T>> = map { state ->
	val data = state.data
	if (data == null || isEmpty(data)) return@map state
	when (state) {
		is UiState.Success -> state
		is UiState.Loading -> if (state.fetchingChanges) state else UiState.Success(data)
		is UiState.Error -> {
			Logger.w("UiState", "Background refresh failed", state.error)
			UiState.Success(data)
		}
	}
}
