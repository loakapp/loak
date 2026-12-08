package eu.depau.loak.ui.components.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.depau.loak.domain.manager.SyncManager
import eu.depau.loak.domain.manager.SyncState
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_retry
import eu.depau.loak.generated.resources.info_library_still_syncing
import eu.depau.loak.generated.resources.title_sync_failed
import eu.depau.loak.generated.resources.title_syncing_library
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * The library pull's progress, or why the last one failed, with [onRetry] (when given) to pull
 * again.
 */
@Composable
fun SyncingCard(sync: SyncState, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
	val failure = sync.failure?.takeIf { !sync.isSyncing }
	val colors = MaterialTheme.colorScheme
	// Surface hands its content the matching on-color: onErrorContainer, or onSecondaryContainer
	Surface(
		modifier = modifier.fillMaxWidth(),
		shape = MaterialTheme.shapes.large,
		color = if (failure != null) colors.errorContainer else colors.secondaryContainer
	) {
		Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
			Text(
				stringResource(
					if (failure != null) Res.string.title_sync_failed else Res.string.title_syncing_library
				),
				style = MaterialTheme.typography.titleMedium
			)
			Text(stringResource(failure ?: sync.message), style = MaterialTheme.typography.bodyMedium)
			if (failure == null) {
				LinearProgressIndicator(progress = { sync.progress }, modifier = Modifier.fillMaxWidth())
			} else if (onRetry != null) {
				Button(
					onClick = onRetry,
					colors = ButtonDefaults.buttonColors(
						containerColor = colors.error,
						contentColor = colors.onError
					)
				) { Text(stringResource(Res.string.action_retry)) }
			}
		}
	}
}

/** An empty library list's [label], unless the first sync is still filling it. */
@Composable
fun libraryEmptyLabel(label: String): String {
	val sync by koinInject<SyncManager>().syncState.collectAsStateWithLifecycle()
	return if (sync.isSyncing && sync.initial) {
		stringResource(Res.string.info_library_still_syncing)
	} else label
}
