package eu.depau.loak.ui.components.layouts

import eu.depau.loak.ui.theme.LocalEpaperMode
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.Icon
import eu.depau.loak.di.LocalMouseInUse
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_refresh
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Refresh
import org.jetbrains.compose.resources.stringResource
import kotlin.math.ceil
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.runtime.snapshotFlow
import eu.depau.loak.ui.util.Haptic
import eu.depau.loak.ui.util.rememberHaptics
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.compose.material3.pulltorefresh.PullToRefreshBox as M3PullToRefreshBox

/**
 * A screen's refresh action, filled in by its [PullToRefreshBox], so the top bar's refresh
 * button and F5 can run it without pulling.
 */
class RefreshSlot {
	var refresh by mutableStateOf<(() -> Unit)?>(null)
	var isRefreshing by mutableStateOf(false)
}

/** The screen's own slot; null outside a nav entry. */
val LocalRefreshSlot = staticCompositionLocalOf<RefreshSlot?> { null }

/** Every screen on display's slot, the newest entry last: F5 refreshes the newest that can. */
val refreshSlots = mutableStateListOf<RefreshSlot>()

/** Gives each nav entry a [RefreshSlot]. */
fun <T : Any> refreshNavEntryDecorator() = NavEntryDecorator<T> { entry ->
	val slot = remember { RefreshSlot() }
	DisposableEffect(slot) {
		refreshSlots += slot
		onDispose { refreshSlots -= slot }
	}
	CompositionLocalProvider(LocalRefreshSlot provides slot) { entry.Content() }
}

/** The screen's slot when its top bar shows a refresh button: it can refresh, with a mouse. */
@Composable
fun refreshButtonSlot(): RefreshSlot? =
	LocalRefreshSlot.current?.takeIf { it.refresh != null && (LocalMouseInUse.current || LocalEpaperMode.current) }

/** The refresh button's icon, turning while the screen refreshes. */
@Composable
fun RefreshIcon(slot: RefreshSlot) {
	if (LocalEpaperMode.current) {
		Icon(Icons.Outlined.Refresh, stringResource(Res.string.action_refresh))
		return
	}
	val angle = remember { Animatable(0f) }
	LaunchedEffect(slot.isRefreshing) {
		if (slot.isRefreshing) {
			val spin: suspend () -> Unit = {
				while (true) angle.animateTo(angle.value + 360f, tween(1000, easing = LinearEasing))
			}
			// an infinite animation, as the UI tests' clock knows to skip (it waits for idle)
			coroutineContext[InfiniteAnimationPolicy]?.onInfiniteOperation(spin) ?: spin()
		}
		else angle.animateTo(ceil(angle.value / 360f) * 360f) // finish the turn
	}
	Icon(
		Icons.Outlined.Refresh,
		contentDescription = stringResource(Res.string.action_refresh),
		modifier = Modifier.graphicsLayer { rotationZ = angle.value }
	)
}

/**
 * Pull to refresh, with its haptics. [indicatorTop] moves the indicator down, for content that
 * draws under a transparent top bar.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PullToRefreshBox(
	isRefreshing: Boolean,
	onRefresh: () -> Unit,
	modifier: Modifier = Modifier,
	indicatorTop: Dp = 0.dp,
	state: PullToRefreshState = rememberPullToRefreshState(),
	content: @Composable BoxScope.() -> Unit
) {
	LocalRefreshSlot.current?.let { slot ->
		val currentOnRefresh by rememberUpdatedState(onRefresh)
		DisposableEffect(slot) {
			slot.refresh = { currentOnRefresh() }
			onDispose { slot.refresh = null }
		}
		SideEffect { slot.isRefreshing = isRefreshing }
	}
	val haptics = rememberHaptics()
	val refreshing by rememberUpdatedState(isRefreshing)
	LaunchedEffect(state) {
		var wasPast = false
		var wasRefreshing = refreshing
		// whether letting go now would refresh: a pull past the trigger, not yet let go
		var armed = false
		snapshotFlow { (state.distanceFraction >= 1f) to refreshing }.collect { (past, now) ->
			if (now && !wasRefreshing) armed = false
			if (!now && wasRefreshing) haptics(Haptic.Refreshed)
			// the indicator going back after a refresh is no pull
			if (!now && past && !wasPast) {
				armed = true
				haptics(Haptic.Arm)
			}
			if (!past && wasPast && armed) {
				armed = false
				haptics(Haptic.Disarm)
			}
			wasPast = past
			wasRefreshing = now
		}
	}
	// A mouse can't pull (and scrolling up with the wheel would trigger it); the top bar's
	// refresh button and F5 still work. Touch devices stay pull-to-refresh.
	val mouseInUse = LocalMouseInUse.current
	M3PullToRefreshBox(
		modifier = modifier,
		state = state,
		isRefreshing = isRefreshing,
		onRefresh = onRefresh,
		enabled = !mouseInUse,
		indicator = {
			Box(
				Modifier.align(Alignment.TopCenter).padding(top = indicatorTop).graphicsLayer {
					val scaleFraction = if (isRefreshing) 1f
					else LinearOutSlowInEasing.transform(state.distanceFraction).coerceIn(0f, 1f)
					scaleX = scaleFraction
					scaleY = scaleFraction
				}
			) {
				PullToRefreshDefaults.LoadingIndicator(state = state, isRefreshing = isRefreshing)
			}
		},
		content = content
	)
}

/**
 * A refresh the screen's state drives: the indicator turns while not [finished], however the
 * refresh started (a pull, the refresh button, or changes the screen found on opening), and
 * gives the same haptic when it's done. [onlyWhenPulled] limits it to pulls, for screens whose
 * loading on opening isn't a refresh (Home, with its own sync box).
 */
@Composable
fun PullToRefreshBox(
	onRefresh: () -> Unit,
	finished: Boolean,
	modifier: Modifier = Modifier,
	key: Any? = finished,
	onlyWhenPulled: Boolean = false,
	state: PullToRefreshState = rememberPullToRefreshState(),
	content: @Composable BoxScope.() -> Unit
) {
	// set from the pull until the state catches up, so the indicator doesn't spring back
	var pulled by remember { mutableStateOf(false) }

	LaunchedEffect(key) {
		if (finished) {
			pulled = false
		}
	}

	PullToRefreshBox(
		isRefreshing = pulled || !onlyWhenPulled && !finished,
		onRefresh = {
			pulled = true
			onRefresh()
		},
		modifier = modifier,
		state = state,
		content = content
	)
}
