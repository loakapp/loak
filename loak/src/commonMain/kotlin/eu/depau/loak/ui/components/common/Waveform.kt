package eu.depau.loak.ui.components.common

import eu.depau.loak.ui.theme.LocalEpaperMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.depau.loak.di.LocalCoveredByPlayer

@Composable
fun Waveform(
	modifier: Modifier = Modifier,
	isPlaying: Boolean
) {
	val transition = rememberInfiniteTransition()
	val epaper = LocalEpaperMode.current
	val moving = isPlaying && !LocalCoveredByPlayer.current && !epaper
	val limit by animateFloatAsState(if (moving) 1f else .2f)
	Row(
		modifier = modifier.height(18.dp),
		horizontalArrangement = Arrangement.spacedBy(2.dp),
		verticalAlignment = Alignment.CenterVertically
	) {
		repeat(5) { index ->
			// paused bars rest at their floor: no endless animation asking for frames
			val fraction = if (epaper && isPlaying) {
				// A static equalizer still distinguishes the playing row from a paused one.
				when (index) {
					1, 3 -> .65f
					2 -> 1f
					else -> .35f
				}
			} else if (limit > .2f) transition.animateFloat(
				initialValue = 0.2f,
				targetValue = 1f,
				animationSpec = infiniteRepeatable(
					animation = tween(
						durationMillis = 400 + (index * 150),
						easing = FastOutSlowInEasing
					),
					repeatMode = RepeatMode.Reverse
				)
			).value else .2f
			Box(
				modifier = Modifier
					.width(3.dp)
					.fillMaxHeight(if (epaper) fraction else fraction.coerceAtMost(limit))
					.background(MaterialTheme.colorScheme.onSurface, shape = CircleShape)
			)
		}
	}
}
