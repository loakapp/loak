package eu.depau.loak.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

internal object EpaperControlTokens {
	val ink = Color.Black
	val paper = Color.White
	val fieldShape = RectangleShape
	val playerShape = CircleShape
	val outline = 1.dp
	val strongOutline = 2.dp

	fun border(strong: Boolean = false) = BorderStroke(if (strong) strongOutline else outline, ink)
}

@Composable
internal fun PaperAwareFilterChip(
	selected: Boolean,
	onClick: () -> Unit,
	label: @Composable () -> Unit,
	modifier: Modifier = Modifier,
	shape: Shape = FilterChipDefaults.shape,
	leadingIcon: @Composable (() -> Unit)? = null,
	trailingIcon: @Composable (() -> Unit)? = null,
) {
	val paper = LocalEpaperMode.current
	FilterChip(
		selected = selected,
		onClick = onClick,
		label = label,
		modifier = modifier,
		shape = if (paper) EpaperControlTokens.fieldShape else shape,
		leadingIcon = leadingIcon,
		trailingIcon = trailingIcon,
		border = if (paper) EpaperControlTokens.border(selected)
			else FilterChipDefaults.filterChipBorder(enabled = true, selected = selected),
		colors = if (paper) FilterChipDefaults.filterChipColors(
			containerColor = EpaperControlTokens.paper,
			labelColor = EpaperControlTokens.ink,
			iconColor = EpaperControlTokens.ink,
			selectedContainerColor = EpaperControlTokens.ink,
			selectedLabelColor = EpaperControlTokens.paper,
			selectedLeadingIconColor = EpaperControlTokens.paper,
			selectedTrailingIconColor = EpaperControlTokens.paper,
		) else FilterChipDefaults.filterChipColors(),
	)
}

internal data class SearchFieldStyle(
	val shape: Shape,
	val surface: Color,
	val content: Color,
	val border: BorderStroke?,
) {
	fun applyTo(modifier: Modifier): Modifier = modifier.background(surface, shape)
		.then(if (border != null) Modifier.border(border, shape) else Modifier)

	/** A compact field draws its frame inside its old bounds; its touch target does not shrink. */
	fun outlineCompact(modifier: Modifier, verticalInset: Dp): Modifier {
		val stroke = border ?: return modifier
		return modifier.drawBehind {
			val inset = verticalInset.toPx()
			val line = stroke.width.toPx()
			val h = (size.height - 2 * inset).coerceAtLeast(0f)
			drawRect(surface, Offset(0f, inset), Size(size.width, h))
			if (size.width > line && h > line) {
				drawRect(
					stroke.brush, Offset(line / 2, inset + line / 2),
					Size(size.width - line, h - line), style = Stroke(line)
				)
			}
		}
	}
}

@Composable
internal fun searchFieldStyle(): SearchFieldStyle =
	if (LocalEpaperMode.current) SearchFieldStyle(
		EpaperControlTokens.fieldShape, EpaperControlTokens.paper,
		EpaperControlTokens.ink, EpaperControlTokens.border()
	) else SearchFieldStyle(
		CircleShape, MaterialTheme.colorScheme.surfaceContainerHigh,
		MaterialTheme.colorScheme.onSurfaceVariant, null
	)

@Composable
internal fun PaperPlayerButton(
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	active: Boolean = false,
	visualSize: Dp? = null,
	normalColors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
	interactionSource: MutableInteractionSource? = null,
	content: @Composable () -> Unit,
) {
	val paper = LocalEpaperMode.current
	val shape = if (paper) EpaperControlTokens.playerShape else IconButtonDefaults.standardShape
	val sized = if (visualSize != null) modifier.size(visualSize) else modifier
	// Compact favorite/overflow have a 32 dp visual while Compose retains a larger
	// touch target. Paint the round fill/stroke at the visual size, not outside it.
	val treatment = when {
		paper && enabled && visualSize != null -> Modifier.drawWithContent {
			val radius = minOf(size.minDimension, visualSize.toPx()) / 2f
			val stroke = EpaperControlTokens.strongOutline.toPx()
			drawCircle(if (active) EpaperControlTokens.ink else EpaperControlTokens.paper, radius)
			drawContent()
			if (!active && radius > stroke / 2f) {
				drawCircle(EpaperControlTokens.ink, radius - stroke / 2f, style = Stroke(stroke))
			}
		}
		paper && enabled && !active -> Modifier.border(EpaperControlTokens.border(true), shape)
		else -> Modifier
	}
	IconButton(
		onClick = onClick,
		modifier = sized.then(treatment),
		enabled = enabled,
		shape = shape,
		interactionSource = interactionSource,
		colors = if (paper) IconButtonDefaults.iconButtonColors(
			containerColor = when {
				visualSize != null -> Color.Transparent
				active -> EpaperControlTokens.ink
				else -> EpaperControlTokens.paper
			},
			contentColor = if (active) EpaperControlTokens.paper else EpaperControlTokens.ink,
			disabledContainerColor = if (visualSize != null) Color.Transparent else EpaperControlTokens.paper,
			disabledContentColor = EpaperControlTokens.ink.copy(alpha = .38f),
		) else normalColors,
		content = content,
	)
}

@Composable
internal fun PaperPlayerToggleButton(
	checked: Boolean,
	onCheckedChange: (Boolean) -> Unit,
	enabled: Boolean = true,
	content: @Composable () -> Unit,
) {
	val paper = LocalEpaperMode.current
	val shape = if (paper) EpaperControlTokens.playerShape else IconButtonDefaults.standardShape
	IconToggleButton(
		checked = checked,
		onCheckedChange = onCheckedChange,
		enabled = enabled,
		shape = shape,
		modifier = if (paper && enabled && !checked) Modifier.border(EpaperControlTokens.border(true), shape) else Modifier,
		colors = if (paper) IconButtonDefaults.iconToggleButtonColors(
			containerColor = EpaperControlTokens.paper,
			contentColor = EpaperControlTokens.ink,
			checkedContainerColor = EpaperControlTokens.ink,
			checkedContentColor = EpaperControlTokens.paper,
			disabledContainerColor = EpaperControlTokens.paper,
			disabledContentColor = EpaperControlTokens.ink.copy(alpha = .38f),
		) else IconButtonDefaults.iconToggleButtonColors(),
		content = content,
	)
}
