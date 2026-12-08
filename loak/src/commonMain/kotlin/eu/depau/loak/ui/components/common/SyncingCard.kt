package eu.depau.loak.ui.components.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.SyncManager
import eu.depau.loak.domain.manager.SyncState
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_retry
import eu.depau.loak.generated.resources.info_library_after_first_sync
import eu.depau.loak.generated.resources.info_library_from_last_sync
import eu.depau.loak.generated.resources.info_library_still_syncing
import eu.depau.loak.generated.resources.title_library_unavailable
import eu.depau.loak.generated.resources.title_sync_failed
import eu.depau.loak.generated.resources.title_syncing_library
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Error
import eu.depau.loak.icons.outlined.Warning
import eu.depau.loak.ui.theme.warning
import eu.depau.loak.ui.util.timeAgo
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * The library pull's progress, or why the last one failed, with [onRetry] (when given) to pull
 * again. A failed first sync leaves no library: that's an error. A later one leaves the last
 * sync's library usable: that's a warning.
 */
@Composable
fun SyncingCard(sync: SyncState, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
	val failure = sync.failure?.takeIf { !sync.isSyncing }
	val colors = MaterialTheme.colorScheme
	// 0: no pull ever completed, so there's no last sync's library to fall back on
	val lastSyncMs = koinInject<PreferenceManager>().lastFullSyncTime
	when {
		failure == null -> Surface(
			modifier = modifier.fillMaxWidth(),
			shape = MaterialTheme.shapes.large,
			color = colors.secondaryContainer
		) {
			Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
				Text(
					stringResource(Res.string.title_syncing_library),
					style = MaterialTheme.typography.titleMedium
				)
				Text(stringResource(sync.message), style = MaterialTheme.typography.bodyMedium)
				LinearProgressIndicator(progress = { sync.progress }, modifier = Modifier.fillMaxWidth())
			}
		}
		sync.initial || lastSyncMs == 0L -> Surface(
			modifier = modifier.fillMaxWidth(),
			shape = MaterialTheme.shapes.large,
			// tinted like the warning: onSurface text stays readable, the icon carries the tone
			color = colors.error.copy(alpha = 0.12f),
			contentColor = colors.onSurface
		) {
			FailureContent(
				icon = { Icon(Icons.Outlined.Error, null, tint = colors.error) },
				title = stringResource(Res.string.title_library_unavailable),
				reason = stringResource(failure),
				consequence = stringResource(Res.string.info_library_after_first_sync),
			) {
				onRetry?.let {
					Button(
						onClick = it,
						colors = ButtonDefaults.buttonColors(
							containerColor = colors.error,
							contentColor = colors.onError
						)
					) { Text(stringResource(Res.string.action_retry)) }
				}
			}
		}
		else -> Surface(
			modifier = modifier.fillMaxWidth(),
			shape = MaterialTheme.shapes.large,
			color = colors.warning.copy(alpha = 0.16f),
			contentColor = colors.onSurface
		) {
			val lastSync = Instant.fromEpochMilliseconds(lastSyncMs)
			FailureContent(
				icon = { Icon(Icons.Outlined.Warning, null, tint = colors.warning) },
				title = stringResource(Res.string.title_sync_failed),
				reason = stringResource(failure),
				consequence = stringResource(Res.string.info_library_from_last_sync, lastSync.timeAgo()),
			) {
				onRetry?.let {
					OutlinedButton(onClick = it, border = BorderStroke(1.dp, colors.warning)) {
						Text(stringResource(Res.string.action_retry), color = colors.onSurface)
					}
				}
			}
		}
	}
}

/** What happened ([title], [reason]), what it means for the user ([consequence]), then [action]. */
@Composable
private fun FailureContent(
	icon: @Composable () -> Unit,
	title: String,
	reason: String,
	consequence: String,
	action: @Composable () -> Unit,
) {
	Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
		icon()
		Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
			Text(title, style = MaterialTheme.typography.titleMedium)
			Text(reason, style = MaterialTheme.typography.bodyMedium)
			Text(consequence, style = MaterialTheme.typography.bodyMedium)
			Row(Modifier.padding(top = 8.dp)) { action() }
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
