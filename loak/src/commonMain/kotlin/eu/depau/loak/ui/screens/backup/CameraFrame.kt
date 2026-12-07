package eu.depau.loak.ui.screens.backup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Where a scanner's camera picture goes: rounded, [aspectRatio] wide, under the scan frame's corners. */
@Composable
internal fun CameraFrame(aspectRatio: Float, modifier: Modifier, picture: @Composable () -> Unit) {
	Box(modifier, contentAlignment = Alignment.Center) {
		Box(
			Modifier.widthIn(max = 576.dp).fillMaxWidth()
				.aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
				.clip(RoundedCornerShape(28.dp))
				.background(MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.08f)),
			contentAlignment = Alignment.Center
		) {
			picture()
			ScanCorners(Modifier.fillMaxSize(0.65f).aspectRatio(1f))
		}
	}
}

@Composable
private fun ScanCorners(modifier: Modifier) {
	val color = MaterialTheme.colorScheme.inverseOnSurface
	Canvas(modifier) {
		val stroke = 4.dp.toPx()
		val arm = size.minDimension * 0.15f
		val radius = 16.dp.toPx()
		val inset = stroke / 2
		val corners = listOf(
			Offset(inset, inset) to Offset(1f, 1f),
			Offset(size.width - inset, inset) to Offset(-1f, 1f),
			Offset(inset, size.height - inset) to Offset(1f, -1f),
			Offset(size.width - inset, size.height - inset) to Offset(-1f, -1f),
		)
		for ((corner, toward) in corners) {
			val path = Path().apply {
				moveTo(corner.x, corner.y + toward.y * arm)
				lineTo(corner.x, corner.y + toward.y * radius)
				quadraticTo(corner.x, corner.y, corner.x + toward.x * radius, corner.y)
				lineTo(corner.x + toward.x * arm, corner.y)
			}
			drawPath(path, color, style = Stroke(stroke))
		}
	}
}
