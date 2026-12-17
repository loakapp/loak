package eu.depau.loak.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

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
		shape = if (paper) RectangleShape else shape,
		leadingIcon = leadingIcon,
		trailingIcon = trailingIcon,
		border = if (paper) BorderStroke(if (selected) 2.dp else 1.dp, Color.Black)
			else FilterChipDefaults.filterChipBorder(enabled = true, selected = selected),
		colors = if (paper) FilterChipDefaults.filterChipColors(
			containerColor = Color.White,
			labelColor = Color.Black,
			iconColor = Color.Black,
			selectedContainerColor = Color.Black,
			selectedLabelColor = Color.White,
			selectedLeadingIconColor = Color.White,
			selectedTrailingIconColor = Color.White,
		) else FilterChipDefaults.filterChipColors(),
	)
}
